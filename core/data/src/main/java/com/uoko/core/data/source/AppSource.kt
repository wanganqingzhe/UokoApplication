package com.uoko.core.data.source

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import com.uoko.core.common.capability.LaunchResult
import com.uoko.core.common.util.AppLogger
import com.uoko.feature.applist.model.AppFilterType
import com.uoko.feature.applist.model.AppSortType
import com.uoko.feature.applist.model.InstalledAppInfo
import com.uoko.feature.applist.util.AppQueryHelper

data class AppUsageInfo(
    val lastUsedAt: Long,
    val minutes7d: Long,
    val openCount7d: Int
)

data class AppStorageInfo(
    val apkBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long
)

class AppSource(private val context: Context) {

    private val packageManager: PackageManager get() = context.packageManager

    fun queryApps(): List<InstalledAppInfo> =
        AppQueryHelper.queryInstalledApps(context, AppFilterType.ALL, AppSortType.NAME_ASC)

    fun permissionsOf(packageName: String): List<String> = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
        }
        val requested = info.requestedPermissions?.toList().orEmpty()
        requested.filter { granted(packageName, it) }
    }.getOrDefault(emptyList())

    private fun granted(packageName: String, permission: String): Boolean =
        runCatching {
            packageManager.checkPermission(permission, packageName) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = runCatching {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccessSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun usageLast7Days(): Map<String, AppUsageInfo> {
        if (!hasUsageAccess()) return emptyMap()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()
        val end = System.currentTimeMillis()
        val begin = end - 7L * 24 * 60 * 60 * 1000

        val foregroundMinutes = mutableMapOf<String, Long>()
        val lastUsed = mutableMapOf<String, Long>()
        val openCount = mutableMapOf<String, Int>()

        runCatching {
            manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, begin, end)?.forEach { stats ->
                if (stats.totalTimeInForeground > 0) {
                    foregroundMinutes[stats.packageName] =
                        (foregroundMinutes[stats.packageName] ?: 0L) + stats.totalTimeInForeground / 60_000L
                }
                if (stats.lastTimeUsed > 0) {
                    lastUsed[stats.packageName] =
                        maxOf(lastUsed[stats.packageName] ?: 0L, stats.lastTimeUsed)
                }
            }
        }.onFailure { AppLogger.w(TAG, "queryUsageStats failed", it) }

        runCatching {
            val events = manager.queryEvents(begin, end)
            if (events != null) {
                val event = UsageEvents.Event()
                while (events.hasNextEvent()) {
                    events.getNextEvent(event)
                    if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                        openCount[event.packageName] = (openCount[event.packageName] ?: 0) + 1
                        lastUsed[event.packageName] =
                            maxOf(lastUsed[event.packageName] ?: 0L, event.timeStamp)
                    }
                }
            }
        }.onFailure { AppLogger.w(TAG, "queryEvents failed", it) }

        val packages = foregroundMinutes.keys + lastUsed.keys + openCount.keys
        return packages.associateWith { pkg ->
            AppUsageInfo(
                lastUsedAt = lastUsed[pkg] ?: 0L,
                minutes7d = foregroundMinutes[pkg] ?: 0L,
                openCount7d = openCount[pkg] ?: 0
            )
        }
    }

    fun storageOf(packageName: String): AppStorageInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        if (!hasUsageAccess()) return null
        return runCatching {
            val manager = context.getSystemService(StorageStatsManager::class.java) ?: return null
            val stats = manager.queryStatsForPackage(
                StorageManager.UUID_DEFAULT,
                packageName,
                Process.myUserHandle()
            )
            AppStorageInfo(
                apkBytes = stats.appBytes,
                dataBytes = stats.dataBytes,
                cacheBytes = stats.cacheBytes
            )
        }.onFailure { AppLogger.w(TAG, "storageOf($packageName) failed", it) }.getOrNull()
    }

    fun installerOf(packageName: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            packageManager.getInstallSourceInfo(packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstallerPackageName(packageName)
        }
    }.getOrNull()

    fun isSystem(packageName: String): Boolean = runCatching {
        val info = packageManager.getApplicationInfo(packageName, 0)
        (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    }.getOrDefault(false)

    fun uninstallIntent(packageName: String): Intent {
        val implicit = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
        val resolved = runCatching {
            packageManager.resolveActivity(implicit, 0)?.activityInfo?.let { info ->
                info.packageName to info.name
            }
        }.getOrNull()
        resolved?.let { (pkg, name) -> implicit.setClassName(pkg, name) }
        return implicit
    }

    fun openAppSettings(packageName: String) {
        AppQueryHelper.openAppDetails(context, packageName)
    }

    fun launch(packageName: String): Boolean = AppQueryHelper.launchApp(context, packageName)

    fun launchDetailed(packageName: String): LaunchResult =
        AppQueryHelper.launchAppDetailed(context, packageName)

    private companion object {
        const val TAG = "AppSource"
    }
}
