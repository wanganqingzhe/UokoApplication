package com.uoko.core.data.model

data class IndexStats(
    val mediaCount: Int = 0,
    val imageCount: Int = 0,
    val videoCount: Int = 0,
    val screenshotCount: Int = 0,
    val sensitiveCount: Int = 0,
    val duplicateGroupCount: Int = 0,
    val duplicateMediaCount: Int = 0,
    val reclaimableBytes: Long = 0L,
    val totalMediaBytes: Long = 0L,
    val indexSizeBytes: Long = 0L,
    val lastIndexedAt: Long = 0L,
    val unhashedCount: Int = 0
) {
    val hasIndex: Boolean get() = mediaCount > 0
}

data class StorageOverview(
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val mediaBytes: Long = 0L,
    val indexBytes: Long = 0L
) {
    val usedPercent: Int
        get() = if (totalBytes <= 0) 0 else (((totalBytes - freeBytes) * 100) / totalBytes).toInt()

    val freePercent: Int
        get() = if (totalBytes <= 0) 0 else ((freeBytes * 100) / totalBytes).toInt()
}

enum class Capability(val label: String) {
    MEDIA("照片与视频读取"),
    APP_LIST("应用列表读取"),
    USAGE_ACCESS("应用使用情况")
}

data class CapabilityState(
    val capability: Capability,
    val granted: Boolean,
    val detail: String? = null
)
