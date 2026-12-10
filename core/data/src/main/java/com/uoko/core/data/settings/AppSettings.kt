package com.uoko.core.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SettingsSnapshot(
    val introDone: Boolean = false,
    val onboardingDone: Boolean = false,
    val scanOnChargingOnly: Boolean = true,
    val scanOnWifiOnly: Boolean = true,
    val deepRecognition: Boolean = true,
    val usageStatsEnabled: Boolean = true,
    val sensitiveMaskEnabled: Boolean = true,
    val trashRetentionDays: Int = 30,
    val scanPausedByUser: Boolean = false,
    val lastScanAt: Long = 0L,
    val lastScanDurationMs: Long = 0L
)

class AppSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsSnapshot> = _state.asStateFlow()

    val current: SettingsSnapshot get() = _state.value

    private fun read(): SettingsSnapshot = SettingsSnapshot(
        introDone = prefs.getBoolean(KEY_INTRO, false),
        onboardingDone = prefs.getBoolean(KEY_ONBOARDING, false),
        scanOnChargingOnly = prefs.getBoolean(KEY_CHARGING, true),
        scanOnWifiOnly = prefs.getBoolean(KEY_WIFI, true),
        deepRecognition = prefs.getBoolean(KEY_DEEP, true),
        usageStatsEnabled = prefs.getBoolean(KEY_USAGE, true),
        sensitiveMaskEnabled = prefs.getBoolean(KEY_SENSITIVE_MASK, true),
        trashRetentionDays = prefs.getInt(KEY_RETENTION, 30),
        scanPausedByUser = prefs.getBoolean(KEY_SCAN_PAUSED, false),
        lastScanAt = prefs.getLong(KEY_LAST_SCAN, 0L),
        lastScanDurationMs = prefs.getLong(KEY_LAST_DURATION, 0L)
    )

    private inline fun mutate(crossinline block: (android.content.SharedPreferences.Editor) -> Unit) {
        val editor = prefs.edit()
        block(editor)
        editor.apply()
        _state.value = read()
    }

    fun setIntroDone(done: Boolean = true) = mutate { it.putBoolean(KEY_INTRO, done) }

    fun setOnboardingDone(done: Boolean = true) = mutate { it.putBoolean(KEY_ONBOARDING, done) }

    fun setScanOnChargingOnly(enabled: Boolean) = mutate { it.putBoolean(KEY_CHARGING, enabled) }

    fun setScanOnWifiOnly(enabled: Boolean) = mutate { it.putBoolean(KEY_WIFI, enabled) }

    fun setDeepRecognition(enabled: Boolean) = mutate { it.putBoolean(KEY_DEEP, enabled) }

    fun setUsageStatsEnabled(enabled: Boolean) = mutate { it.putBoolean(KEY_USAGE, enabled) }

    fun setSensitiveMaskEnabled(enabled: Boolean) = mutate { it.putBoolean(KEY_SENSITIVE_MASK, enabled) }

    fun setTrashRetentionDays(days: Int) = mutate { it.putInt(KEY_RETENTION, days.coerceIn(1, 90)) }

    fun setScanPausedByUser(paused: Boolean) = mutate { it.putBoolean(KEY_SCAN_PAUSED, paused) }

    fun recordScanFinished(startedAt: Long, finishedAt: Long) = mutate {
        it.putLong(KEY_LAST_SCAN, finishedAt)
        it.putLong(KEY_LAST_DURATION, (finishedAt - startedAt).coerceAtLeast(0L))
    }

    fun clearAll() {
        prefs.edit().clear().apply()
        _state.value = read()
    }

    private companion object {
        const val PREF_NAME = "lingmou_settings"
        const val KEY_INTRO = "intro_done"
        const val KEY_ONBOARDING = "onboarding_done"
        const val KEY_CHARGING = "scan_charging_only"
        const val KEY_WIFI = "scan_wifi_only"
        const val KEY_DEEP = "deep_recognition"
        const val KEY_USAGE = "usage_stats"
        const val KEY_SENSITIVE_MASK = "sensitive_mask"
        const val KEY_RETENTION = "trash_retention_days"
        const val KEY_SCAN_PAUSED = "scan_paused"
        const val KEY_LAST_SCAN = "last_scan_at"
        const val KEY_LAST_DURATION = "last_scan_duration"
    }
}
