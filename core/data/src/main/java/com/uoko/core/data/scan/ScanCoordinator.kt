package com.uoko.core.data.scan

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.StatFs
import com.uoko.core.common.util.AppLogger
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.data.db.dao.MediaIndexDao
import com.uoko.core.data.db.dao.ScanStateDao
import com.uoko.core.data.model.IndexPhase
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.OperationType
import com.uoko.core.data.model.ScanError
import com.uoko.core.data.model.ScanGate
import com.uoko.core.data.model.ScanState
import com.uoko.core.data.model.ScanStatus
import com.uoko.core.data.repository.DuplicateRepository
import com.uoko.core.data.repository.OperationLogRepository
import com.uoko.core.data.settings.AppSettings
import com.uoko.core.data.source.MediaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ScanCoordinator(
    private val context: Context,
    private val mediaSource: MediaSource,
    private val mediaDao: MediaIndexDao,
    private val duplicateRepository: DuplicateRepository,
    private val operationLog: OperationLogRepository,
    private val settings: AppSettings,
    private val scanStateDao: ScanStateDao,
    private val scope: CoroutineScope
) {

    private val _state = MutableStateFlow(ScanState())
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private var job: Job? = null

    @Volatile
    private var paused: Boolean = false

    @Volatile
    private var deepBudget: Int = MAX_DEEP_ANALYSIS_PER_SCAN

    val isRunning: Boolean get() = job?.isActive == true

    fun refreshFromCache() {
        if (isRunning) return
        val count = runCatching { mediaDao.count() }.getOrDefault(0)
        val lastScan = scanStateDao.getLong(KEY_LAST_SCAN_AT)
        _state.value = ScanState(
            status = if (count > 0) ScanStatus.COMPLETED else ScanStatus.IDLE,
            phase = IndexPhase.DONE,
            processed = count,
            total = count,
            duplicateGroupCount = runCatching { duplicateRepository.activeGroupCountBlocking() }.getOrDefault(0),
            gate = evaluateGate(force = false),
            finishedAt = lastScan
        )
    }

    fun gate(): ScanGate = evaluateGate(force = false)

    fun start(force: Boolean = false) {
        if (isRunning) return
        val gate = evaluateGate(force)
        if (gate != ScanGate.READY) {
            _state.value = ScanState(status = ScanStatus.PAUSED, gate = gate)
            return
        }
        paused = false
        deepBudget = MAX_DEEP_ANALYSIS_PER_SCAN
        job = scope.launch(Dispatchers.IO) { runPipeline() }
    }

    fun pause() {
        paused = true
        settings.setScanPausedByUser(true)
        _state.update { it.copy(status = ScanStatus.PAUSED) }
    }

    fun resume() {
        paused = false
        settings.setScanPausedByUser(false)
        if (!isRunning) {
            start(force = true)
        } else {
            _state.update { it.copy(status = ScanStatus.SCANNING) }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        paused = false
        _state.update { it.copy(status = ScanStatus.CANCELLED) }
    }

    private suspend fun runPipeline() {
        val startedAt = System.currentTimeMillis()
        try {
            _state.value = ScanState(
                status = ScanStatus.SCANNING,
                phase = IndexPhase.METADATA,
                startedAt = startedAt
            )
            scanMetadata()
            awaitIfPaused()
            hashContents()
            awaitIfPaused()
            classifyContents()
            awaitIfPaused()
            buildSuggestions()

            val finishedAt = System.currentTimeMillis()
            settings.recordScanFinished(startedAt, finishedAt)
            scanStateDao.put(KEY_LAST_SCAN_AT, finishedAt.toString())
            val stats = _state.value
            operationLog.record(
                type = OperationType.SCAN,
                summary = "完成扫描：索引 ${stats.processed} 项，生成 ${stats.duplicateGroupCount} 组建议",
                affectedCount = stats.processed
            )
            _state.update {
                it.copy(
                    status = ScanStatus.COMPLETED,
                    phase = IndexPhase.DONE,
                    finishedAt = finishedAt,
                    gate = ScanGate.READY
                )
            }
        } catch (cancellation: CancellationException) {
            _state.update { it.copy(status = ScanStatus.CANCELLED) }
            throw cancellation
        } catch (t: Throwable) {
            AppLogger.e(TAG, "scan failed", t)
            _state.update { it.copy(status = ScanStatus.FAILED, error = mapError(t)) }
        } finally {
            job = null
        }
    }

    private suspend fun scanMetadata() {
        val items = mediaSource.queryAll()
        val existing = mediaDao.existingMeta()
        val liveIds = items.map { it.id }.toHashSet()

        val removed = existing.keys.filter { it !in liveIds }
        if (removed.isNotEmpty()) mediaDao.deleteByIds(removed)

        _state.update {
            it.copy(
                phase = IndexPhase.METADATA,
                processed = 0,
                total = items.size,
                addedCount = 0,
                updatedCount = 0
            )
        }

        var added = 0
        var updated = 0
        var processed = 0

        items.chunked(CHUNK_SIZE).forEach { chunk ->
            awaitIfPaused()
            if (!isActiveNow()) return

            val dirty = chunk.filter { item ->
                val previous = existing[item.id] ?: return@filter true
                previous[0] != item.sizeBytes ||
                    previous[1] != item.dateModifiedSeconds * 1000L
            }

            val indexed = dirty.map { item ->
                val classification = MediaClassifier.classify(item)
                val quality = MediaClassifier.qualityOf(item, analysis = null)
                mediaSource.toIndexed(
                    item = item,
                    tags = classification.tags,
                    quality = quality,
                    isSensitive = classification.isSensitive
                )
            }
            mediaDao.upsertBatch(indexed)

            dirty.forEach { if (existing.containsKey(it.id)) updated++ else added++ }
            processed += chunk.size
            _state.update {
                it.copy(
                    processed = processed,
                    addedCount = added,
                    updatedCount = updated
                )
            }
        }
    }

    private suspend fun hashContents() {
        val total = mediaDao.countPendingHashCandidates(MediaHasher.MAX_HASH_BYTES)
        if (total == 0) return
        _state.update { it.copy(phase = IndexPhase.HASHING, processed = 0, total = total) }

        var processed = 0
        var hashed = 0
        while (true) {
            awaitIfPaused()
            if (!isActiveNow()) return
            val batch = mediaDao.pendingHashCandidates(MediaHasher.MAX_HASH_BYTES, HASH_BATCH_SIZE)
            if (batch.isEmpty()) break
            batch.forEach { media ->
                val hash = MediaHasher.md5(context, media.uri, media.sizeBytes)
                if (hash.isNullOrBlank()) {
                    mediaDao.markHashSkipped(media.mediaId)
                } else {
                    mediaDao.updateHash(media.mediaId, hash)
                    hashed++
                }
                processed++
            }
            _state.update { it.copy(processed = processed.coerceAtMost(total), hashedCount = hashed) }
        }
    }

    private suspend fun classifyContents() {
        val total = mediaDao.countPendingClassify()
        if (total == 0) return
        _state.update { it.copy(phase = IndexPhase.CLASSIFY, processed = 0, total = total) }

        val deepEnabled = settings.current.deepRecognition
        var processed = 0
        while (true) {
            awaitIfPaused()
            if (!isActiveNow()) return
            val batch = mediaDao.pendingClassify(CLASSIFY_BATCH_SIZE)
            if (batch.isEmpty()) break

            batch.forEach { media ->
                applyClassification(media, deepEnabled && deepBudget > 0)
                if (deepEnabled && deepBudget > 0 && !media.isVideo) deepBudget--
                processed++
            }
            _state.update { it.copy(processed = processed.coerceAtMost(total)) }
        }
    }

    private fun applyClassification(media: IndexedMedia, allowDeepAnalysis: Boolean) {
        val classification = MediaClassifier.classify(
            displayName = media.displayName,
            bucketName = media.bucketName,
            relativePath = media.relativePath,
            type = media.type
        )
        val analysis = if (allowDeepAnalysis && !media.isVideo) {
            ImageQualityAnalyzer.analyze(context, media.uri)
        } else {
            null
        }
        val quality = MediaClassifier.qualityOf(media.width, media.height, analysis)
        mediaDao.updateClassification(
            mediaId = media.mediaId,
            tags = classification.tags,
            quality = quality,
            isSensitive = classification.isSensitive,
            ocrText = null
        )
    }

    private suspend fun buildSuggestions() {
        _state.update { it.copy(phase = IndexPhase.DUPLICATE, processed = 0, total = 0) }
        val groups = duplicateRepository.rebuild()
        _state.update { it.copy(phase = IndexPhase.DUPLICATE, duplicateGroupCount = groups) }
    }

    private suspend fun awaitIfPaused() {
        while (paused) {
            if (!isActiveNow()) return
            delay(300)
        }
    }

    private suspend fun isActiveNow(): Boolean = kotlin.coroutines.coroutineContext.isActive

    private fun evaluateGate(force: Boolean): ScanGate {
        if (!mediaSource.hasPermission()) return ScanGate.NEEDS_PERMISSION
        if (!force) {
            val config = settings.current
            if (config.scanOnChargingOnly && !isCharging()) return ScanGate.NEEDS_CHARGING
            if (config.scanOnWifiOnly && isOnWifi() == false) return ScanGate.NEEDS_WIFI
        }
        if (availableStorageBytes() < MIN_FREE_STORAGE) return ScanGate.LOW_STORAGE
        return ScanGate.READY
    }

    private fun isCharging(): Boolean {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        return runCatching { manager?.isCharging == true }.getOrDefault(false)
    }

    private fun isOnWifi(): Boolean? = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching null
        val network = manager.activeNetwork ?: return@runCatching false
        val capabilities = manager.getNetworkCapabilities(network) ?: return@runCatching false
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }.getOrNull()

    fun availableStorageBytes(): Long = runCatching {
        val stat = StatFs(context.filesDir.absolutePath)
        stat.availableBytes
    }.getOrDefault(0L)

    fun storageSummary(): String = FormatUtils.formatFileSize(availableStorageBytes())

    private fun mapError(t: Throwable): ScanError = when (t) {
        is SecurityException -> ScanError.PERMISSION_DENIED
        is java.io.IOException -> ScanError.STORAGE_FULL
        is android.database.sqlite.SQLiteException -> ScanError.DATABASE_FAILED
        else -> ScanError.UNKNOWN
    }

    private companion object {
        const val TAG = "ScanCoordinator"
        const val CHUNK_SIZE = 120
        const val HASH_BATCH_SIZE = 24
        const val CLASSIFY_BATCH_SIZE = 60
        const val MAX_DEEP_ANALYSIS_PER_SCAN = 600
        const val MIN_FREE_STORAGE = 300L * 1024 * 1024
        const val KEY_LAST_SCAN_AT = "last_scan_at"
    }
}
