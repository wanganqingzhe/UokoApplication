package com.uoko.core.data.db.dao

import android.content.ContentValues
import com.uoko.core.data.db.AppDatabase
import com.uoko.core.data.db.DatabaseContract.App
import com.uoko.core.data.db.bool
import com.uoko.core.data.db.intOrNull
import com.uoko.core.data.db.long
import com.uoko.core.data.db.longOrNull
import com.uoko.core.data.db.str
import com.uoko.core.data.model.AppCategory
import com.uoko.core.data.model.AppEntry
import com.uoko.core.data.model.LifecycleHint
import com.uoko.core.data.model.RiskLevel
import com.uoko.core.data.model.SensitivePermission
import com.uoko.feature.applist.model.InstalledAppInfo

class AppSnapshotDao(private val database: AppDatabase) {

    fun replaceAll(apps: List<AppEntry>) {
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            db.delete(App.TABLE, null, null)
            apps.forEach { db.insertWithOnConflict(App.TABLE, null, toValues(it), android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun all(): List<AppEntry> {
        val result = mutableListOf<AppEntry>()
        database.readableDatabase.rawQuery("SELECT * FROM ${App.TABLE} ORDER BY ${App.APP_NAME}", null).use { c ->
            while (c.moveToNext()) {
                val packageName = c.str(App.PACKAGE_NAME)
                val info = InstalledAppInfo(
                    appName = c.str(App.APP_NAME),
                    packageName = packageName,
                    versionName = c.str(App.VERSION_NAME),
                    versionCode = c.long(App.VERSION_CODE),
                    isSystemApp = c.bool(App.IS_SYSTEM),
                    isLaunchable = c.bool(App.IS_LAUNCHABLE),
                    firstInstallTime = c.long(App.FIRST_INSTALL_TIME),
                    lastUpdateTime = c.long(App.LAST_UPDATE_TIME),
                    apkPath = "",
                    apkSizeBytes = c.long(App.APK_SIZE)
                )
                result.add(
                    AppEntry(
                        info = info,
                        category = runCatching { AppCategory.valueOf(c.str(App.CATEGORY)) }.getOrDefault(AppCategory.OTHER),
                        lastUsedAt = c.longOrNull(App.LAST_USED_AT),
                        usageMinutes7d = c.longOrNull(App.USAGE_MINUTES_7D),
                        openCount7d = c.intOrNull(App.OPEN_COUNT_7D),
                        permissions = c.str(App.PERMISSIONS).split(',').filter { it.isNotBlank() },
                        sensitivePermissions = c.str(App.SENSITIVE_PERMISSIONS)
                            .split(',')
                            .filter { it.isNotBlank() }
                            .mapNotNull { name -> runCatching { SensitivePermission.valueOf(name) }.getOrNull() },
                        cacheBytes = c.longOrNull(App.CACHE_BYTES),
                        dataBytes = c.longOrNull(App.DATA_BYTES),
                        installer = c.str(App.INSTALLER).takeIf { it.isNotBlank() },
                        riskLevel = runCatching { RiskLevel.valueOf(c.str(App.RISK_LEVEL)) }.getOrDefault(RiskLevel.NORMAL),
                        lifecycleHints = c.str(App.LIFECYCLE_HINTS)
                            .split(',')
                            .filter { it.isNotBlank() }
                            .mapNotNull { name -> runCatching { LifecycleHint.valueOf(name) }.getOrNull() },
                        snapshotAt = c.long(App.SNAPSHOT_AT)
                    )
                )
            }
        }
        return result
    }

    fun count(): Int =
        database.readableDatabase.rawQuery("SELECT COUNT(*) FROM ${App.TABLE}", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }

    fun clear() {
        database.writableDatabase.delete(App.TABLE, null, null)
    }

    private fun toValues(app: AppEntry): ContentValues = ContentValues().apply {
        put(App.PACKAGE_NAME, app.packageName)
        put(App.APP_NAME, app.appName)
        put(App.VERSION_NAME, app.info.versionName)
        put(App.VERSION_CODE, app.info.versionCode)
        put(App.IS_SYSTEM, if (app.info.isSystemApp) 1 else 0)
        put(App.IS_LAUNCHABLE, if (app.info.isLaunchable) 1 else 0)
        put(App.FIRST_INSTALL_TIME, app.info.firstInstallTime)
        put(App.LAST_UPDATE_TIME, app.info.lastUpdateTime)
        put(App.APK_SIZE, app.info.apkSizeBytes)
        put(App.CATEGORY, app.category.name)
        app.lastUsedAt?.let { put(App.LAST_USED_AT, it) }
        app.usageMinutes7d?.let { put(App.USAGE_MINUTES_7D, it) }
        app.openCount7d?.let { put(App.OPEN_COUNT_7D, it) }
        app.cacheBytes?.let { put(App.CACHE_BYTES, it) }
        app.dataBytes?.let { put(App.DATA_BYTES, it) }
        put(App.PERMISSIONS, app.permissions.joinToString(","))
        put(App.SENSITIVE_PERMISSIONS, app.sensitivePermissions.joinToString(",") { it.name })
        put(App.INSTALLER, app.installer)
        put(App.RISK_LEVEL, app.riskLevel.name)
        put(App.LIFECYCLE_HINTS, app.lifecycleHints.joinToString(",") { it.name })
        put(App.SNAPSHOT_AT, app.snapshotAt)
    }
}
