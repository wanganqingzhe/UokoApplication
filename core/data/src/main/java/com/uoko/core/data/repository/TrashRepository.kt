package com.uoko.core.data.repository

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.uoko.core.common.util.AppLogger
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.data.db.dao.MediaIndexDao
import com.uoko.core.data.db.dao.TrashDao
import com.uoko.core.data.model.CleanupResult
import com.uoko.core.data.model.OperationType
import com.uoko.core.data.model.TrashEntry
import com.uoko.core.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class TrashRepository(
    private val context: Context,
    private val trashDao: TrashDao,
    private val mediaDao: MediaIndexDao,
    private val duplicateRepository: DuplicateRepository,
    private val operationLog: OperationLogRepository,
    private val settings: AppSettings
) {

    private val resolver get() = context.contentResolver

    private fun trashDir(): File = File(context.filesDir, "trash").apply { if (!exists()) mkdirs() }

    suspend fun entries(): List<TrashEntry> = withContext(Dispatchers.IO) { trashDao.all() }

    suspend fun totalBytes(): Long = withContext(Dispatchers.IO) { trashDao.totalBytes() }

    suspend fun count(): Int = withContext(Dispatchers.IO) { trashDao.count() }

    suspend fun entriesOfBatch(batchId: String): List<TrashEntry> = withContext(Dispatchers.IO) {
        trashDao.byBatch(batchId)
    }

    suspend fun moveToTrash(mediaIds: Collection<Long>): CleanupResult = withContext(Dispatchers.IO) {
        if (mediaIds.isEmpty()) {
            return@withContext CleanupResult("", 0, 0, 0, message = "没有选中的内容")
        }
        val batchId = "batch_${System.currentTimeMillis()}"
        val retention = settings.current.trashRetentionDays
        val now = System.currentTimeMillis()
        val expireAt = now + retention * 24L * 60 * 60 * 1000

        var failed = 0
        val prepared = mutableListOf<TrashEntry>()

        mediaIds.forEach { mediaId ->
            val media = mediaDao.findById(mediaId)
            if (media == null) {
                failed++
                return@forEach
            }
            val target = File(trashDir(), "${mediaId}_${now}.bin")
            val copied = runCatching {
                resolver.openInputStream(media.uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } != null && target.length() > 0
            }.onFailure { AppLogger.w(TAG, "copy to trash failed: ${media.uri}", it) }
                .getOrDefault(false)

            if (!copied) {
                target.delete()
                failed++
                return@forEach
            }

            val entry = TrashEntry(
                id = 0L,
                displayName = media.displayName,
                typeLabel = if (media.isVideo) "视频" else "照片",
                sizeBytes = media.sizeBytes,
                trashPath = target.absolutePath,
                originalUri = media.uri.toString(),
                originalMediaId = media.mediaId,
                relativePath = media.relativePath,
                bucketName = media.bucketName,
                mimeType = media.mimeType,
                deletedAt = now,
                expireAt = expireAt,
                batchId = batchId
            )
            val rowId = trashDao.insert(entry)
            prepared.add(entry.copy(id = rowId))
        }

        if (prepared.isEmpty()) {
            return@withContext CleanupResult(batchId, 0, 0, failed, message = "没有可以安全移入回收站的文件")
        }

        val consent = buildDeleteConsent(prepared)
        if (consent != null) {
            return@withContext CleanupResult(
                batchId = batchId,
                trashedCount = prepared.size,
                freedBytes = 0L,
                failedCount = failed,
                requiresConsent = true,
                consentIntent = consent
            )
        }

        var deletedCount = 0
        var freedBytes = 0L
        val deletedIds = mutableListOf<Long>()
        prepared.forEach { entry ->
            val deleted = runCatching {
                resolver.delete(Uri.parse(entry.originalUri), null, null) > 0
            }.getOrDefault(false)
            if (deleted) {
                deletedCount++
                freedBytes += entry.sizeBytes
                deletedIds += entry.originalMediaId
            } else {
                failed++
            }
        }
        finalizeInternal(batchId, deletedIds, deletedCount, freedBytes, failed, prepared.size)

        CleanupResult(
            batchId = batchId,
            trashedCount = deletedCount,
            freedBytes = freedBytes,
            failedCount = failed,
            message = if (deletedCount == 0) "文件已放入回收站，但系统未允许删除原文件，可稍后在系统相册中处理" else null
        )
    }

    suspend fun finalizeDelete(batchId: String): CleanupResult = withContext(Dispatchers.IO) {
        val entries = trashDao.byBatch(batchId)
        var deletedCount = 0
        var freedBytes = 0L
        val deletedIds = mutableListOf<Long>()

        entries.forEach { entry ->
            val stillExists = exists(Uri.parse(entry.originalUri))
            if (!stillExists) {
                deletedCount++
                freedBytes += entry.sizeBytes
                deletedIds += entry.originalMediaId
            }
        }
        finalizeInternal(batchId, deletedIds, deletedCount, freedBytes, 0, entries.size)
        CleanupResult(batchId, deletedCount, freedBytes, entries.size - deletedCount)
    }

    suspend fun abortPending(batchId: String) = withContext(Dispatchers.IO) {
        trashDao.byBatch(batchId).forEach { entry ->
            runCatching { File(entry.trashPath).delete() }
            trashDao.delete(entry.id)
        }
    }

    suspend fun restore(trashId: Long): Boolean = withContext(Dispatchers.IO) {
        val entry = trashDao.findById(trashId) ?: return@withContext false
        val file = File(entry.trashPath)
        if (!file.exists()) {
            trashDao.delete(trashId)
            return@withContext false
        }
        val restored = insertIntoMediaStore(entry, file)
        if (restored) {
            file.delete()
            trashDao.markRestored(trashId)
            operationLog.record(
                type = OperationType.RESTORE_MEDIA,
                summary = "恢复 1 项：${entry.displayName}",
                affectedCount = 1,
                freedBytes = 0
            )
        }
        restored
    }

    suspend fun restoreBatch(batchId: String): Int = withContext(Dispatchers.IO) {
        var restored = 0
        trashDao.byBatch(batchId).forEach { entry -> if (restore(entry.id)) restored++ }
        restored
    }

    suspend fun purge(trashId: Long): Boolean = withContext(Dispatchers.IO) {
        val entry = trashDao.findById(trashId) ?: return@withContext false
        val file = File(entry.trashPath)
        val deleted = file.delete() || !file.exists()
        if (deleted) {
            trashDao.delete(trashId)
            operationLog.record(
                type = OperationType.PURGE_MEDIA,
                summary = "永久删除 1 项：${entry.displayName}",
                affectedCount = 1,
                freedBytes = entry.sizeBytes
            )
        }
        deleted
    }

    suspend fun purgeExpired(): Int = withContext(Dispatchers.IO) {
        var count = 0
        trashDao.expired(System.currentTimeMillis()).forEach { entry ->
            val file = File(entry.trashPath)
            if (file.delete() || !file.exists()) {
                trashDao.delete(entry.id)
                count++
            }
        }
        if (count > 0) {
            operationLog.record(
                type = OperationType.PURGE_MEDIA,
                summary = "自动清理 $count 项超过保留期的回收站内容",
                affectedCount = count
            )
        }
        count
    }

    private suspend fun finalizeInternal(
        batchId: String,
        deletedIds: List<Long>,
        deletedCount: Int,
        freedBytes: Long,
        failedCount: Int,
        totalCount: Int
    ) {
        if (deletedIds.isNotEmpty()) {
            mediaDao.deleteByIds(deletedIds)
            duplicateRepository.dropMedia(deletedIds)
        }
        if (deletedCount > 0) {
            operationLog.record(
                type = OperationType.TRASH_MEDIA,
                summary = "移入回收站 $deletedCount 项，释放 ${FormatUtils.formatFileSize(freedBytes)}",
                detail = "保留 ${settings.current.trashRetentionDays} 天，可在回收站恢复",
                affectedCount = deletedCount,
                freedBytes = freedBytes,
                undoable = true,
                batchId = batchId
            )
        }
    }

    private fun buildDeleteConsent(entries: List<TrashEntry>): IntentSender? {
        val uris = entries.mapNotNull { runCatching { Uri.parse(it.originalUri) }.getOrNull() }
        if (uris.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return runCatching {
                MediaStore.createDeleteRequest(resolver, uris).intentSender
            }.onFailure { AppLogger.w(TAG, "createDeleteRequest failed", it) }.getOrNull()
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            entries.forEach { entry ->
                val attempt = runCatching { resolver.delete(Uri.parse(entry.originalUri), null, null) }
                val error = attempt.exceptionOrNull()
                if (error is android.app.RecoverableSecurityException) {
                    return error.userAction.actionIntent.intentSender
                }
            }
        }
        return null
    }

    private fun exists(uri: Uri): Boolean = runCatching {
        resolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.moveToFirst() }
            ?: false
    }.getOrDefault(false)

    private fun insertIntoMediaStore(entry: TrashEntry, file: File): Boolean = runCatching {
        val isVideo = entry.mimeType.startsWith("video/")
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val relativePath = entry.relativePath.ifBlank { "Pictures/LingMou/" }
            .let { if (it.endsWith("/")) it else "$it/" }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, entry.displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, entry.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val targetUri = resolver.insert(collection, values) ?: return false
        resolver.openOutputStream(targetUri)?.use { output ->
            file.inputStream().use { input -> input.copyTo(output) }
        } ?: return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val clear = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(targetUri, clear, null, null)
        }
        true
    }.onFailure { AppLogger.w(TAG, "restore failed for ${entry.displayName}", it) }.getOrDefault(false)

    private companion object {
        const val TAG = "TrashRepository"
    }
}
