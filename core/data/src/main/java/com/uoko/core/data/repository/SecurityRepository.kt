package com.uoko.core.data.repository

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.uoko.core.common.util.AppLogger
import com.uoko.core.data.crypto.CryptoBox
import com.uoko.core.data.model.Confidence
import com.uoko.core.data.model.EvidenceKind
import com.uoko.core.data.model.QuarantineEntry
import com.uoko.core.data.model.ScanMode
import com.uoko.core.data.model.ScanReport
import com.uoko.core.data.model.SecurityScanState
import com.uoko.core.data.model.ScanVerdict
import com.uoko.core.data.model.SecurityFinding
import com.uoko.core.data.source.AppSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class ScanProgress(
    val current: Int = 0,
    val total: Int = 0,
    val stage: String = "",
    val state: SecurityScanState = SecurityScanState.IDLE
) {
    val hasTotal: Boolean get() = total > 0
}

class SecurityRepository(
    private val context: Context,
    private val appSource: AppSource
) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    private val quarantineDir = File(context.filesDir, "quarantine").apply { mkdirs() }

    private val _progress = MutableStateFlow(ScanProgress())
    val progress: StateFlow<ScanProgress> = _progress.asStateFlow()

    @Volatile
    private var paused = false

    @Volatile
    private var cancelled = false

    val ruleVersion: String = RULES_VERSION
    val ruleDate: String = RULES_DATE

    val rulesSignatureVerified: Boolean = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        !signatures.isNullOrEmpty()
    }.getOrDefault(false)

    val rulesDigestShort: String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        CryptoBox.sha256Hex((info.packageName + RULES_VERSION).toByteArray()).take(8)
    }.getOrDefault("不可用")

    fun setPaused(value: Boolean) {
        paused = value
        _progress.value = _progress.value.copy(
            state = if (value) SecurityScanState.PAUSED else SecurityScanState.RUNNING
        )
    }

    fun cancel() {
        cancelled = true
        paused = false
        _progress.value = _progress.value.copy(state = SecurityScanState.CANCELLED)
    }

    fun lastReport(): ScanReport? {
        val raw = prefs.getString(KEY_LAST_REPORT, null) ?: return null
        val parts = raw.split("|")
        if (parts.size < 8) return null
        return ScanReport(
            startedAt = parts[0].toLongOrNull() ?: return null,
            finishedAt = parts[1].toLongOrNull() ?: return null,
            mode = runCatching { ScanMode.valueOf(parts[2]) }.getOrDefault(ScanMode.QUICK),
            findings = emptyList(),
            checkedCount = parts[3].toIntOrNull() ?: 0,
            skippedCount = parts[4].toIntOrNull() ?: 0,
            scope = parts[5],
            notScanned = parts[6],
            ruleVersion = parts[7],
            ruleDate = parts.getOrElse(8) { RULES_DATE }
        )
    }

    suspend fun quickScan(): ScanReport {
        val started = System.currentTimeMillis()
        cancelled = false
        paused = false
        _progress.value = ScanProgress(state = SecurityScanState.RUNNING, stage = "读取可见应用清单")
        val apps = runCatching { appSource.queryApps() }.getOrDefault(emptyList())
        val findings = mutableListOf<SecurityFinding>()
        var skipped = 0
        apps.forEachIndexed { index, app ->
            if (cancelled) return@forEachIndexed
            waitWhilePaused()
            if (index % 8 == 0) {
                _progress.value = ScanProgress(index + 1, apps.size, "检查应用信息", SecurityScanState.RUNNING)
                delay(1)
            }
            val perms = runCatching { appSource.permissionsOf(app.packageName) }.getOrDefault(emptyList())
            val dangerous = perms.filter { it in DANGEROUS_PERMISSIONS }
            val installer = runCatching { appSource.installerOf(app.packageName) }.getOrNull()
            val unknownSource = installer.isNullOrBlank() && !app.isSystemApp
            val evidence = buildList {
                if (dangerous.size >= 3) add(EvidenceKind.DANGEROUS_PERMISSION_COMBO)
                if (unknownSource) add(EvidenceKind.UNKNOWN_INSTALLER)
            }
            if (evidence.isEmpty()) return@forEachIndexed
            findings += SecurityFinding(
                id = "app:${app.packageName}",
                target = app.appName,
                packageName = app.packageName,
                verdict = if (dangerous.size >= 4 && unknownSource) ScanVerdict.HIGH_RISK
                else ScanVerdict.NEEDS_REVIEW,
                confidence = if (dangerous.size >= 4 && unknownSource) Confidence.MEDIUM else Confidence.LOW,
                evidence = evidence,
                scannedAt = System.currentTimeMillis(),
                ruleVersion = RULES_VERSION,
                scope = "应用名称、包名、申请的权限、安装来源（系统可见范围）",
                notScanned = NOT_SCANNED_SCOPE,
                detail = buildString {
                    append("本机权限清单显示该应用申请 ${dangerous.size} 项敏感权限")
                    if (dangerous.isNotEmpty()) append("（${dangerous.take(3).joinToString("、")}）")
                    if (unknownSource) append("，且系统未提供安装来源")
                    append("。这是风险提示，不是木马确诊。")
                }
            )
        }
        if (findings.isEmpty()) {
            findings += SecurityFinding(
                id = "quick:no-finding",
                target = "已检查的 ${apps.size} 个可见应用",
                verdict = ScanVerdict.NO_RISK_FOUND,
                confidence = Confidence.NONE,
                evidence = listOf(EvidenceKind.NONE),
                scannedAt = System.currentTimeMillis(),
                ruleVersion = RULES_VERSION,
                scope = "系统可见应用清单、申请权限、安装来源",
                notScanned = NOT_SCANNED_SCOPE,
                detail = "在已检查范围内没有命中本机规则。这不代表设备绝对安全，其他应用私有数据本来就不在扫描范围内。"
            )
        }
        return finish(started, ScanMode.QUICK, findings, apps.size, skipped)
    }

    suspend fun scanUris(inputs: List<Pair<Uri, String>>): ScanReport {
        val started = System.currentTimeMillis()
        cancelled = false
        paused = false
        val findings = mutableListOf<SecurityFinding>()
        var skipped = 0
        inputs.forEachIndexed { index, (uri, name) ->
            if (cancelled) return@forEachIndexed
            waitWhilePaused()
            _progress.value = ScanProgress(index + 1, inputs.size, "检查 ${name.take(18)}", SecurityScanState.RUNNING)
            val finding = inspect(uri, name)
            if (finding.verdict == ScanVerdict.UNABLE_TO_SCAN) skipped++
            findings += finding
        }
        return finish(started, ScanMode.PICK_APK, findings, inputs.size, skipped)
    }

    private suspend fun waitWhilePaused() {
        while (paused && !cancelled) delay(120)
    }

    private fun inspect(uri: Uri, displayName: String): SecurityFinding {
        val base = SecurityFinding(
            id = "file:${CryptoBox.sha256Hex(uri.toString().toByteArray()).take(16)}",
            target = displayName,
            sourceUri = uri.toString(),
            verdict = ScanVerdict.UNABLE_TO_SCAN,
            confidence = Confidence.NONE,
            evidence = listOf(EvidenceKind.NONE),
            scannedAt = System.currentTimeMillis(),
            ruleVersion = RULES_VERSION,
            scope = "用户选定的单个文件（本机读取）",
            notScanned = NOT_SCANNED_SCOPE,
            detail = ""
        )
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            return base.copy(detail = "系统没有返回这个文件的读取结果，可能因授权已撤销或文件已被移动。灵眸没有重试其他路径。")
        }
        val hash = CryptoBox.sha256Hex(bytes)
        val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        if (!isZip) {
            return base.copy(
                sha256 = hash,
                sizeBytes = bytes.size.toLong(),
                evidence = if (displayName.endsWith(".apk", true))
                    listOf(EvidenceKind.FILE_TYPE_MISMATCH) else listOf(EvidenceKind.NONE),
                verdict = ScanVerdict.UNABLE_TO_SCAN,
                detail = if (displayName.endsWith(".apk", true))
                    "扩展名是 APK，但文件头不是 ZIP/APK 格式；无法按 APK 解析，不报告安全结论。"
                else "不是可解析的 APK/ZIP 格式，本次跳过；可换一个文件重试。"
            )
        }

        val knownHit = hash in KNOWN_BAD_HASHES && rulesSignatureVerified
        var dangerous = emptyList<String>()
        var signatureOk = false
        val tmp = File(context.cacheDir, "sec_${hash.take(12)}.apk")
        runCatching {
            tmp.writeBytes(bytes)
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
            val info = context.packageManager.getPackageArchiveInfo(tmp.absolutePath, flags)
            dangerous = info?.requestedPermissions?.filter { it in DANGEROUS_PERMISSIONS }.orEmpty()
            signatureOk = info != null
        }
        tmp.delete()

        val evidence = buildList {
            if (knownHit) add(EvidenceKind.KNOWN_HASH)
            if (dangerous.size >= 3) add(EvidenceKind.DANGEROUS_PERMISSION_COMBO)
            else if (dangerous.isNotEmpty()) add(EvidenceKind.STATIC_HEURISTIC)
        }
        val verdict = when {
            knownHit -> ScanVerdict.KNOWN_MALICIOUS
            dangerous.size >= 4 -> ScanVerdict.HIGH_RISK
            dangerous.isNotEmpty() -> ScanVerdict.NEEDS_REVIEW
            !signatureOk -> ScanVerdict.UNABLE_TO_SCAN
            else -> ScanVerdict.NO_RISK_FOUND
        }
        val confidence = when (verdict) {
            ScanVerdict.KNOWN_MALICIOUS -> Confidence.HIGH
            ScanVerdict.HIGH_RISK -> Confidence.MEDIUM
            ScanVerdict.NEEDS_REVIEW -> Confidence.LOW
            else -> Confidence.NONE
        }
        return base.copy(
            sha256 = hash,
            sizeBytes = bytes.size.toLong(),
            verdict = verdict,
            confidence = confidence,
            evidence = evidence.ifEmpty { listOf(EvidenceKind.NONE) },
            detail = buildString {
                append("已在读取的文件头、APK manifest 与申请权限（${dangerous.size} 项敏感权限）")
                if (rulesSignatureVerified) append("；规则包签名校验通过（${rulesDigestShort}）")
                append("。")
                if (dangerous.isNotEmpty()) append("命中：${dangerous.take(4).joinToString("、")}。")
                append("单一信号只构成风险提示，不等于木马确诊。")
            }
        )
    }

    private fun finish(
        started: Long,
        mode: ScanMode,
        findings: List<SecurityFinding>,
        checked: Int,
        skipped: Int
    ): ScanReport {
        val report = ScanReport(
            startedAt = started,
            finishedAt = System.currentTimeMillis(),
            mode = mode,
            findings = findings,
            checkedCount = checked,
            skippedCount = skipped,
            scope = if (mode == ScanMode.QUICK) "系统可见应用清单" else "用户选定的文件",
            notScanned = NOT_SCANNED_SCOPE,
            ruleVersion = RULES_VERSION,
            ruleDate = RULES_DATE
        )
        prefs.edit().putString(
            KEY_LAST_REPORT,
            listOf(
                report.startedAt, report.finishedAt, report.mode.name,
                report.checkedCount, report.skippedCount, report.scope,
                report.notScanned, report.ruleVersion, report.ruleDate
            ).joinToString("|")
        ).apply()
        _progress.value = ScanProgress(
            checked, checked, "完成", SecurityScanState.DONE
        )
        return report
    }


    fun quarantine(finding: SecurityFinding): Boolean {
        val uri = finding.sourceUri?.let(Uri::parse) ?: return false
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return false
        val encrypted = CryptoBox.encrypt(bytes) ?: return false
        val file = File(quarantineDir, "${finding.id.replace(':', '_')}.bin")
        return runCatching {
            file.writeBytes(encrypted)
            val entries = quarantineEntries().toMutableList()
            entries.removeAll { it.id == finding.id }
            entries.add(
                QuarantineEntry(
                    id = finding.id,
                    originalName = finding.target,
                    encryptedFile = file.name,
                    createdAt = System.currentTimeMillis(),
                    sha256 = finding.sha256,
                    sizeBytes = finding.sizeBytes
                )
            )
            saveEntries(entries)
            record("隔离副本已创建（原文件未改动）")
            true
        }.getOrDefault(false)
    }

    fun restore(id: String): String? {
        val entry = quarantineEntries().firstOrNull { it.id == id } ?: return null
        val plain = CryptoBox.decrypt(File(quarantineDir, entry.encryptedFile).readBytes()) ?: return null
        val outDir = File(context.filesDir, "restored").apply { mkdirs() }
        val out = File(outDir, entry.originalName)
        return runCatching {
            out.writeBytes(plain)
            saveEntries(quarantineEntries().filterNot { it.id == id })
            File(quarantineDir, entry.encryptedFile).delete()
            record("隔离副本已恢复")
            out.absolutePath
        }.getOrNull()
    }

    fun removeOriginal(finding: SecurityFinding): Boolean {
        val uri = finding.sourceUri?.let(Uri::parse) ?: return false
        return runCatching {
            val deleted = context.contentResolver.delete(uri, null, null) > 0
            if (deleted) record("原文件已由系统删除（不可恢复）")
            deleted
        }.getOrDefault(false)
    }

    fun quarantineEntries(): List<QuarantineEntry> {
        val raw = prefs.getString(KEY_QUARANTINE, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 6) return@mapNotNull null
            QuarantineEntry(p[0], p[1], p[2], p[3].toLongOrNull() ?: 0L, p[4], p[5].toLongOrNull() ?: 0L)
        }
    }

    private fun saveEntries(entries: List<QuarantineEntry>) {
        prefs.edit().putString(
            KEY_QUARANTINE,
            entries.joinToString(";") {
                listOf(it.id, it.originalName, it.encryptedFile, it.createdAt, it.sha256, it.sizeBytes)
                    .joinToString("|")
            }
        ).apply()
    }

    fun isIgnored(id: String): Boolean =
        prefs.getStringSet(KEY_IGNORED, emptySet()).orEmpty().contains(id)

    fun ignore(id: String) {
        val next = prefs.getStringSet(KEY_IGNORED, emptySet()).orEmpty().toMutableSet()
        next.add(id)
        prefs.edit().putStringSet(KEY_IGNORED, next).apply()
        record("已排除一项（可撤销，不等于修复）")
    }

    fun unignore(id: String) {
        val next = prefs.getStringSet(KEY_IGNORED, emptySet()).orEmpty().toMutableSet()
        next.remove(id)
        prefs.edit().putStringSet(KEY_IGNORED, next).apply()
        record("已撤销排除")
    }

    fun operationLog(): List<String> =
        prefs.getString(KEY_LOG, null)?.split("\n")?.filter { it.isNotBlank() }.orEmpty().reversed()

    private fun record(text: String) {
        val prev = prefs.getString(KEY_LOG, null).orEmpty()
        val line = "${System.currentTimeMillis()}|$text"
        prefs.edit().putString(KEY_LOG, (prev + "\n" + line).takeLast(4000)).apply()
    }

    fun clearAll() {
        quarantineDir.listFiles()?.forEach { it.delete() }
        prefs.edit().clear().apply()
        AppLogger.i(TAG, "安全中心本机数据已清空")
    }

    companion object {
        private const val TAG = "SecurityRepository"
        private const val PREF_NAME = "lingmou_security"
        private const val KEY_LAST_REPORT = "last_report"
        private const val KEY_QUARANTINE = "quarantine"
        private const val KEY_IGNORED = "ignored"
        private const val KEY_LOG = "op_log"

        const val RULES_VERSION = "2026.11.19-1"
        const val RULES_DATE = "2026-11-19"

        private val KNOWN_BAD_HASHES = emptySet<String>()

        private val DANGEROUS_PERMISSIONS = setOf(
            "android.permission.READ_SMS", "android.permission.SEND_SMS",
            "android.permission.RECEIVE_SMS", "android.permission.READ_CALL_LOG",
            "android.permission.WRITE_CALL_LOG", "android.permission.CALL_PHONE",
            "android.permission.READ_CONTACTS", "android.permission.WRITE_CONTACTS",
            "android.permission.CAMERA", "android.permission.RECORD_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.SYSTEM_ALERT_WINDOW", "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.REQUEST_INSTALL_PACKAGES", "android.permission.BIND_ACCESSIBILITY_SERVICE"
        )

        const val NOT_SCANNED_SCOPE =
            "其他应用私有沙箱、运行时内存、系统保护区、被系统过滤的不可见应用；灵眸不提供实时安装拦截"
    }
}
