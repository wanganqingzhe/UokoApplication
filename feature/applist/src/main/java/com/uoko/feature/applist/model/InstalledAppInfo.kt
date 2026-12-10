package com.uoko.feature.applist.model

data class InstalledAppInfo(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val isLaunchable: Boolean,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val apkPath: String,
    val apkSizeBytes: Long
)

enum class AppFilterType {
    ALL,
    USER_ONLY,
    SYSTEM_ONLY
}

enum class AppSortType {
    NAME_ASC,
    LAST_UPDATE_DESC,
    INSTALL_TIME_DESC,
    SIZE_DESC
}
