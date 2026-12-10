package com.uoko.core.data.model

enum class ScanVerdict(val label: String) {
    KNOWN_MALICIOUS("已知恶意匹配"),
    HIGH_RISK("高风险可疑"),
    NEEDS_REVIEW("需要复核"),
    NO_RISK_FOUND("暂未发现风险"),
    UNABLE_TO_SCAN("无法扫描")
}

enum class Confidence(val label: String) {
    HIGH("高"), MEDIUM("中"), LOW("低"), NONE("无")
}

enum class EvidenceKind(val label: String) {
    KNOWN_HASH("已知风险指纹"),
    DANGEROUS_PERMISSION_COMBO("危险权限组合"),
    UNKNOWN_INSTALLER("安装来源不明"),
    SIGNATURE_MISMATCH("签名异常"),
    FILE_TYPE_MISMATCH("文件类型与扩展名不符"),
    STATIC_HEURISTIC("静态启发式特征"),
    NONE("未命中证据")
}

enum class ScanMode(val label: String) {
    QUICK("快速检查"),
    PICK_APK("自选文件扫描"),
    FOLDER("已授权目录扫描")
}

enum class SecurityScanState(val label: String) {
    IDLE("尚未检查"),
    RUNNING("扫描中"),
    PAUSED("已暂停"),
    DONE("已完成"),
    CANCELLED("已取消")
}

data class SecurityFinding(
    val id: String,
    val target: String,
    val packageName: String? = null,
    val sourceUri: String? = null,
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val verdict: ScanVerdict,
    val confidence: Confidence,
    val evidence: List<EvidenceKind>,
    val scannedAt: Long,
    val ruleVersion: String,
    val scope: String,
    val notScanned: String,
    val detail: String,
    val quarantined: Boolean = false,
    val ignored: Boolean = false,
    val originalRemoved: Boolean = false
)

data class ScanReport(
    val startedAt: Long,
    val finishedAt: Long,
    val mode: ScanMode,
    val findings: List<SecurityFinding>,
    val checkedCount: Int,
    val skippedCount: Int,
    val scope: String,
    val notScanned: String,
    val ruleVersion: String,
    val ruleDate: String
)

data class QuarantineEntry(
    val id: String,
    val originalName: String,
    val encryptedFile: String,
    val createdAt: Long,
    val sha256: String,
    val sizeBytes: Long
)
