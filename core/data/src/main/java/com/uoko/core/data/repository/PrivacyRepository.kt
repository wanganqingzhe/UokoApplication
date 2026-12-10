package com.uoko.core.data.repository

import android.content.Context
import com.uoko.core.common.util.PermissionUtils
import com.uoko.core.data.model.Capability
import com.uoko.core.data.model.CapabilityState
import com.uoko.core.data.model.IndexStats
import com.uoko.core.data.model.OperationType
import com.uoko.core.data.settings.AppSettings
import com.uoko.core.data.source.AppSource
import com.uoko.feature.media.util.MediaStoreQueryHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PrivacyRepository(
    private val context: Context,
    private val settings: AppSettings,
    private val appSource: AppSource,
    private val mediaIndexRepository: MediaIndexRepository,
    private val appRepository: AppRepository,
    private val trashRepository: TrashRepository,
    private val operationLog: OperationLogRepository
) {

    suspend fun capabilities(): List<CapabilityState> = withContext(Dispatchers.IO) {
        val mediaGranted = MediaStoreQueryHelper.hasPermission(context)
        val usageGranted = appSource.hasUsageAccess()

        listOf(
            CapabilityState(
                Capability.MEDIA,
                mediaGranted,
                if (mediaGranted) "仅用于本机索引" else "未授权，媒体页不可用"
            ),
            CapabilityState(Capability.APP_LIST, true, "仅读取名称、版本与权限"),
            CapabilityState(
                Capability.USAGE_ACCESS,
                usageGranted,
                if (usageGranted) "显示最近使用时间" else "未授权，使用时间未知"
            )
        )
    }

    suspend fun indexStats(): IndexStats = mediaIndexRepository.stats()

    suspend fun trashCount(): Int = trashRepository.count()

    suspend fun trashBytes(): Long = trashRepository.totalBytes()

    suspend fun operationCount(): Int = operationLog.count()

    suspend fun appCount(): Int = appRepository.cached().size

    suspend fun deleteIndex() = withContext(Dispatchers.IO) {
        mediaIndexRepository.clearIndex()
        operationLog.record(
            type = OperationType.INDEX_DELETE,
            summary = "删除本机媒体索引（原始文件未受影响）"
        )
    }

    suspend fun clearOperationLog() = withContext(Dispatchers.IO) {
        operationLog.clear()
    }

    fun setSensitiveMaskEnabled(enabled: Boolean) = settings.setSensitiveMaskEnabled(enabled)

    val settingsState: kotlinx.coroutines.flow.StateFlow<com.uoko.core.data.settings.SettingsSnapshot> =
        settings.state

    fun openUsageAccessSettings() = appSource.openUsageAccessSettings()

    fun openAppSettings() = PermissionUtils.openAppSettings(context)

    fun openMediaPermissionSettings() = PermissionUtils.openAppSettings(context)
}
