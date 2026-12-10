package com.uoko.core.data.repository

import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.db.dao.AppSnapshotDao
import com.uoko.core.data.model.AppCategory
import com.uoko.core.data.model.AppEntry
import com.uoko.core.data.model.AppQuickFilter
import com.uoko.core.data.model.AppSortOption
import com.uoko.core.data.model.ExplainCode
import com.uoko.core.data.model.ExplainItem
import com.uoko.core.data.model.LifecycleHint
import com.uoko.core.data.model.PermissionGroup
import com.uoko.core.data.model.RiskLevel
import com.uoko.core.data.model.SensitivePermission
import com.uoko.core.data.source.AppSource
import com.uoko.core.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppRepository(
    private val appSource: AppSource,
    private val appDao: AppSnapshotDao,
    private val settings: AppSettings
) {

    suspend fun snapshot(): List<AppEntry> = withContext(Dispatchers.IO) {
        val usageEnabled = settings.current.usageStatsEnabled
        val usage = if (usageEnabled) appSource.usageLast7Days() else emptyMap()
        val apps = appSource.queryApps()
        val now = System.currentTimeMillis()

        val entries = apps.map { info ->
            val permissions = appSource.permissionsOf(info.packageName)
            val sensitive = permissions.mapNotNull { SensitivePermission.of(it) }.distinct()
            val usageInfo = usage[info.packageName]
            val storage = if (usageEnabled) appSource.storageOf(info.packageName) else null
            val installer = appSource.installerOf(info.packageName)

            AppEntry(
                info = info,
                category = AppCategory.classify(info.packageName, info.appName, info.isSystemApp),
                lastUsedAt = usageInfo?.lastUsedAt?.takeIf { it > 0 },
                usageMinutes7d = usageInfo?.minutes7d,
                openCount7d = usageInfo?.openCount7d,
                permissions = permissions,
                sensitivePermissions = sensitive,
                cacheBytes = storage?.cacheBytes,
                dataBytes = storage?.dataBytes,
                installer = installer,
                notificationsEnabled = null,
                snapshotAt = now
            )
        }

        val enriched = applyInsights(entries)
        appDao.replaceAll(enriched)
        enriched
    }

    suspend fun cached(): List<AppEntry> = withContext(Dispatchers.IO) {
        val list = appDao.all()
        if (list.isEmpty()) snapshot() else applyInsights(list)
    }

    suspend fun ensureLoaded(): List<AppEntry> = cached()

    suspend fun list(
        filter: AppQuickFilter = AppQuickFilter.ALL,
        sort: AppSortOption = AppSortOption.NAME,
        keyword: String = "",
        category: AppCategory? = null
    ): List<AppEntry> = withContext(Dispatchers.IO) {
        val all = cached()
        val filtered = all.asSequence()
            .filter { app ->
                val trimmed = keyword.trim()
                trimmed.isEmpty() ||
                    app.appName.contains(trimmed, ignoreCase = true) ||
                    app.packageName.contains(trimmed, ignoreCase = true)
            }
            .filter { category == null || it.category == category }
            .filter { app ->
                when (filter) {
                    AppQuickFilter.ALL -> true
                    AppQuickFilter.LARGE -> app.totalBytes >= 500L * 1024 * 1024 ||
                        app.info.apkSizeBytes >= 200L * 1024 * 1024
                    AppQuickFilter.RARELY_USED -> app.lastUsedAt?.let {
                        TimeUtils.daysBetween(it) >= 30
                    } ?: false
                    AppQuickFilter.PERMISSION_HEAVY -> app.riskLevel != RiskLevel.NORMAL
                    AppQuickFilter.RECENT_INSTALL -> TimeUtils.daysBetween(app.info.firstInstallTime) <= 14
                }
            }
            .toList()

        when (sort) {
            AppSortOption.NAME -> filtered.sortedBy { it.appName.lowercase() }
            AppSortOption.SIZE -> filtered.sortedByDescending { it.totalBytes }
            AppSortOption.LAST_USED -> filtered.sortedByDescending { it.lastUsedAt ?: 0L }
            AppSortOption.INSTALL_TIME -> filtered.sortedByDescending { it.info.firstInstallTime }
            AppSortOption.UPDATE_TIME -> filtered.sortedByDescending { it.info.lastUpdateTime }
        }
    }

    suspend fun byPackage(packageName: String): AppEntry? = withContext(Dispatchers.IO) {
        cached().firstOrNull { it.packageName == packageName }
    }

    suspend fun permissionGroups(): List<PermissionGroup> = withContext(Dispatchers.IO) {
        val apps = cached()
        SensitivePermission.entries.mapNotNull { permission ->
            val holders = apps.filter { app -> app.sensitivePermissions.contains(permission) }
                .sortedByDescending { it.riskLevel.ordinal }
            if (holders.isEmpty()) null else PermissionGroup(permission, holders)
        }.sortedByDescending { it.count }
    }

    suspend fun watchedCount(): Int = withContext(Dispatchers.IO) {
        cached().count { it.riskLevel != RiskLevel.NORMAL }
    }

    suspend fun totalStorageBytes(): Long = withContext(Dispatchers.IO) {
        cached().sumOf { it.totalBytes }
    }

    private fun applyInsights(entries: List<AppEntry>): List<AppEntry> {
        val categoryCounts = entries
            .filter { !it.info.isSystemApp && it.category != AppCategory.OTHER && it.category != AppCategory.SYSTEM }
            .groupingBy { it.category }
            .eachCount()

        return entries.map { app ->
            val explain = mutableListOf<ExplainItem>()
            val hints = mutableListOf<LifecycleHint>()

            val weight = app.sensitivePermissions.sumOf { it.weight }
            val risk = when {
                weight >= 7 -> RiskLevel.ATTENTION
                weight >= 3 -> RiskLevel.WATCH
                else -> RiskLevel.NORMAL
            }
            if (app.sensitivePermissions.isNotEmpty()) {
                explain.add(
                    ExplainItem(
                        ExplainCode.PERMISSION_SPREAD,
                        "${app.sensitivePermissions.size} 项（${app.sensitivePermissions.joinToString("、") { it.label }}）"
                    )
                )
            }

            app.lastUsedAt?.let { lastUsed ->
                val days = TimeUtils.daysBetween(lastUsed)
                if (days >= 90) {
                    hints.add(LifecycleHint.UNUSED_90_DAYS)
                    explain.add(ExplainItem(ExplainCode.LONG_UNUSED, "${days} 天"))
                }
            }

            app.cacheBytes?.let { cache ->
                if (cache >= 300L * 1024 * 1024) {
                    hints.add(LifecycleHint.CACHE_GROWTH)
                    explain.add(
                        ExplainItem(
                            ExplainCode.CACHE_GROWTH,
                            com.uoko.core.common.util.FormatUtils.formatFileSize(cache)
                        )
                    )
                }
            }

            if (app.installer.isNullOrBlank() && !app.info.isSystemApp) {
                hints.add(LifecycleHint.UNKNOWN_SOURCE)
                explain.add(ExplainItem(ExplainCode.UNKNOWN_SOURCE))
            }

            val sameCategory = categoryCounts[app.category] ?: 0
            if (!app.info.isSystemApp && sameCategory >= 3) {
                hints.add(LifecycleHint.DUPLICATE_FUNCTION)
                explain.add(ExplainItem(ExplainCode.DUPLICATE_FUNCTION))
            }

            app.copy(
                riskLevel = risk,
                explain = explain,
                lifecycleHints = hints.distinct()
            )
        }
    }
}
