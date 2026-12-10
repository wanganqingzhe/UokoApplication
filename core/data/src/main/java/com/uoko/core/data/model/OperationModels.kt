package com.uoko.core.data.model

enum class OperationType(val label: String) {
    TRASH_MEDIA("移入回收站"),
    RESTORE_MEDIA("从回收站恢复"),
    PURGE_MEDIA("永久删除"),
    INDEX_REBUILD("重建索引"),
    INDEX_DELETE("删除索引"),
    VAULT_ADD("加入私密空间"),
    VAULT_REMOVE("移出私密空间"),
    CLEAR_LOG("清空操作记录"),
    SCAN("扫描"),
    SETTING_CHANGE("设置变更")
}

data class OperationRecord(
    val id: Long,
    val type: OperationType,
    val summary: String,
    val detail: String? = null,
    val affectedCount: Int = 0,
    val freedBytes: Long = 0L,
    val createdAt: Long = 0L,
    val undoable: Boolean = false,
    val undone: Boolean = false,
    val batchId: String? = null
) {
    val typeLabel: String get() = type.label
}

data class TrashEntry(
    val id: Long,
    val displayName: String,
    val typeLabel: String,
    val sizeBytes: Long,
    val trashPath: String,
    val originalUri: String,
    val originalMediaId: Long,
    val relativePath: String,
    val bucketName: String,
    val mimeType: String,
    val deletedAt: Long,
    val expireAt: Long,
    val batchId: String,
    val restored: Boolean = false
) {
    val daysLeft: Long get() = com.uoko.core.common.util.TimeUtils.daysUntil(expireAt)
}

data class CleanupResult(
    val batchId: String,
    val trashedCount: Int,
    val freedBytes: Long,
    val failedCount: Int,
    val requiresConsent: Boolean = false,
    val consentIntent: android.content.IntentSender? = null,
    val message: String? = null
) {
    val pendingCount: Int get() = if (requiresConsent) trashedCount else 0
}
