package com.uoko.core.data.model

enum class IndexPhase(val label: String) {
    METADATA("读取媒体元数据"),
    HASHING("比较文件内容"),
    CLASSIFY("整理内容标签"),
    DUPLICATE("生成清理建议"),
    DONE("完成")
}

enum class ScanStatus {
    IDLE,
    SCANNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class ScanGate {
    READY,
    NEEDS_PERMISSION,
    NEEDS_CHARGING,
    NEEDS_WIFI,
    LOW_STORAGE,
    DEVICE_HOT
}

enum class ScanError {
    PERMISSION_DENIED,
    MEDIA_QUERY_FAILED,
    DATABASE_FAILED,
    STORAGE_FULL,
    UNKNOWN
}

data class ScanState(
    val status: ScanStatus = ScanStatus.IDLE,
    val phase: IndexPhase = IndexPhase.METADATA,
    val processed: Int = 0,
    val total: Int = 0,
    val addedCount: Int = 0,
    val updatedCount: Int = 0,
    val hashedCount: Int = 0,
    val duplicateGroupCount: Int = 0,
    val gate: ScanGate = ScanGate.READY,
    val error: ScanError? = null,
    val startedAt: Long = 0L,
    val finishedAt: Long = 0L
) {
    val progressPercent: Int
        get() = if (total <= 0) 0 else ((processed.toFloat() / total) * 100).toInt().coerceIn(0, 100)

    val isRunning: Boolean get() = status == ScanStatus.SCANNING
    val isPaused: Boolean get() = status == ScanStatus.PAUSED

    val phaseText: String
        get() = when (status) {
            ScanStatus.SCANNING -> phase.label
            ScanStatus.PAUSED -> "已暂停 · ${phase.label}"
            ScanStatus.COMPLETED -> "最近一次扫描已完成"
            ScanStatus.FAILED -> "扫描中断"
            ScanStatus.CANCELLED -> "扫描已取消"
            ScanStatus.IDLE -> "尚未建立索引"
        }
}
