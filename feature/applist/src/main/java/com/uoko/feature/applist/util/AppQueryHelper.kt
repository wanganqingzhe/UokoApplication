package com.uoko.feature.applist.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.pm.PackageInfoCompat
import com.uoko.core.common.capability.LaunchOutcome
import com.uoko.core.common.capability.LaunchResult
import com.uoko.core.common.util.AppLogger
import com.uoko.core.common.util.AsyncExecutor
import com.uoko.feature.applist.model.AppFilterType
import com.uoko.feature.applist.model.AppSortType
import com.uoko.feature.applist.model.InstalledAppInfo
import java.io.File

object AppQueryHelper {

    private const val TAG = "AppQueryHelper"

    fun queryInstalledApps(
        context: Context,
        filterType: AppFilterType = AppFilterType.ALL,
        sortType: AppSortType = AppSortType.NAME_ASC,
        keyword: String? = null
    ): List<InstalledAppInfo> {
        val pm = context.packageManager
        val packages = getInstalledPackagesCompat(pm)
        val trimmedKeyword = keyword?.trim().orEmpty()

        val result = packages.mapNotNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

            when (filterType) {
                AppFilterType.USER_ONLY -> if (isSystem) return@mapNotNull null
                AppFilterType.SYSTEM_ONLY -> if (!isSystem) return@mapNotNull null
                AppFilterType.ALL -> Unit
            }

            val appName = runCatching {
                pm.getApplicationLabel(appInfo).toString()
            }.getOrDefault(pkgInfo.packageName)

            if (trimmedKeyword.isNotEmpty() &&
                !appName.contains(trimmedKeyword, ignoreCase = true) &&
                !pkgInfo.packageName.contains(trimmedKeyword, ignoreCase = true)
            ) {
                return@mapNotNull null
            }

            val apkPath = appInfo.sourceDir.orEmpty()
            val apkSize = if (apkPath.isNotEmpty()) {
                runCatching { File(apkPath).length() }.getOrDefault(0L)
            } else {
                0L
            }

            InstalledAppInfo(
                appName = appName,
                packageName = pkgInfo.packageName,
                versionName = pkgInfo.versionName.orEmpty(),
                versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
                isSystemApp = isSystem,
                isLaunchable = pm.getLaunchIntentForPackage(pkgInfo.packageName) != null,
                firstInstallTime = pkgInfo.firstInstallTime,
                lastUpdateTime = pkgInfo.lastUpdateTime,
                apkPath = apkPath,
                apkSizeBytes = apkSize
            )
        }

        return when (sortType) {
            AppSortType.NAME_ASC -> result.sortedBy { it.appName.lowercase() }
            AppSortType.LAST_UPDATE_DESC -> result.sortedByDescending { it.lastUpdateTime }
            AppSortType.INSTALL_TIME_DESC -> result.sortedByDescending { it.firstInstallTime }
            AppSortType.SIZE_DESC -> result.sortedByDescending { it.apkSizeBytes }
        }
    }

    fun queryInstalledAppsAsync(
        context: Context,
        filterType: AppFilterType = AppFilterType.ALL,
        sortType: AppSortType = AppSortType.NAME_ASC,
        keyword: String? = null,
        onSuccess: (List<InstalledAppInfo>) -> Unit,
        onError: ((Throwable) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        AsyncExecutor.execute(
            backgroundTask = { queryInstalledApps(appContext, filterType, sortType, keyword) },
            onSuccess = onSuccess,
            onError = onError
        )
    }

    fun getAppInfoByPackage(context: Context, packageName: String): InstalledAppInfo? {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        }.getOrNull() ?: return null

        val appInfo = pkgInfo.applicationInfo ?: return null
        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val apkPath = appInfo.sourceDir.orEmpty()
        val apkSize = if (apkPath.isNotEmpty()) {
            runCatching { File(apkPath).length() }.getOrDefault(0L)
        } else {
            0L
        }

        return InstalledAppInfo(
            appName = pm.getApplicationLabel(appInfo).toString(),
            packageName = pkgInfo.packageName,
            versionName = pkgInfo.versionName.orEmpty(),
            versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
            isSystemApp = isSystem,
            isLaunchable = pm.getLaunchIntentForPackage(pkgInfo.packageName) != null,
            firstInstallTime = pkgInfo.firstInstallTime,
            lastUpdateTime = pkgInfo.lastUpdateTime,
            apkPath = apkPath,
            apkSizeBytes = apkSize
        )
    }

    fun loadAppIcon(context: Context, packageName: String): Drawable? {
        return runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.onFailure {
            AppLogger.w(TAG, "Failed to load icon for $packageName", it)
        }.getOrNull()
    }

    fun launchApp(context: Context, packageName: String): Boolean =
        launchAppDetailed(context, packageName).success

    fun launchAppDetailed(context: Context, packageName: String): LaunchResult {
        val pm = context.packageManager
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull()

        if (appInfo == null) {
            return LaunchResult(
                LaunchOutcome.START_FAILED,
                "系统已找不到这个应用。它可能已被卸载、被停用，或属于当前用户不可见的工作资料空间。",
                "PackageManager.getApplicationInfo == null"
            )
        }
        if (!appInfo.enabled) {
            return LaunchResult(
                LaunchOutcome.APP_DISABLED,
                "系统在应用信息里把这个应用标记为「已停用」。灵眸不会尝试启用它，启用需由你在系统页面完成。",
                "ApplicationInfo.enabled = false"
            )
        }

        val intent = runCatching { pm.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: return LaunchResult(
                LaunchOutcome.NO_LAUNCH_ENTRY,
                "PackageManager 没有返回可启动的前门 Activity（CATEGORY_INFO 与 CATEGORY_LAUNCHER 均未命中）。" +
                    "应用本身安装正常，只是当前没有可由灵眸调用的启动入口；这不代表它是系统应用或有故障。",
                "getLaunchIntentForPackage == null"
            )

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            LaunchResult(
                LaunchOutcome.SUCCESS,
                "系统已接受启动请求，正在打开这个应用。",
                "startActivity 成功"
            )
        }.getOrElse { error ->
            val message = when (error) {
                is SecurityException -> LaunchResult(
                    LaunchOutcome.START_BLOCKED,
                    "系统或设备策略拒绝了这次启动请求：${error.message ?: "系统未给出更多说明"}。" +
                        "常见于工作资料空间限制、设备管理器策略或系统安全拦截。",
                    error.javaClass.simpleName
                )
                is ActivityNotFoundException -> LaunchResult(
                    LaunchOutcome.START_FAILED,
                    "系统找不到可响应的 Activity。目标可能在启动瞬间被卸载、停用，或被系统隐藏。",
                    error.javaClass.simpleName
                )
                else -> LaunchResult(
                    LaunchOutcome.START_FAILED,
                    "启动过程抛出异常：${error.javaClass.simpleName}。${error.message.orEmpty()}",
                    error.javaClass.simpleName
                )
            }
            AppLogger.w(TAG, "Launch failed for $packageName", error)
            message
        }
    }

    fun openAppDetails(context: Context, packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun getInstalledPackagesCompat(pm: PackageManager): List<PackageInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.onFailure {
            AppLogger.e(TAG, "Failed to query installed packages", it)
        }.getOrDefault(emptyList())
    }
}
