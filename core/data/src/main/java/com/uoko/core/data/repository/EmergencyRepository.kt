package com.uoko.core.data.repository

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object EmergencyRuleBook {
    const val VERSION = "2026.11"
    const val DEFAULT_LOCK_SECONDS = 60
    const val MIN_LOCK_SECONDS = 30
    const val MAX_LOCK_SECONDS = 120
}

object EmergencyApps {
    const val ALIPAY = "com.eg.android.AlipayGphone"
    const val WECHAT = "com.tencent.mm"

    val PINNED: List<String> = listOf(ALIPAY, WECHAT)

    val DEFAULT_PROTECTED: List<String> = PINNED
}

data class EmergencyConfig(
    val enabled: Boolean = false,
    val paused: Boolean = false,
    val authorized: Boolean = false,
    val protectedPackages: Set<String> = emptySet(),
    val lockSeconds: Int = EmergencyRuleBook.DEFAULT_LOCK_SECONDS
) {
    val active: Boolean
        get() = enabled && !paused && authorized && protectedPackages.isNotEmpty()
}

data class EmergencyEvent(
    val id: Long,
    val triggeredAt: Long,
    val packageName: String,
    val appLabel: String,
    val riskLevel: String,
    val evidence: String,
    val ruleVersion: String,
    val lockSeconds: Int,
    val released: Boolean,
    val releasedAt: Long,
    val demo: Boolean = false
) {
    val ended: Boolean
        get() = released || System.currentTimeMillis() >= triggeredAt + lockSeconds * 1000L
}

class EmergencyRepository(context: Context) {

    private val appContext = context.applicationContext

    private val prefs = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(read())

    val config: StateFlow<EmergencyConfig> = _config.asStateFlow()

    private fun read(): EmergencyConfig = EmergencyConfig(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        paused = prefs.getBoolean(KEY_PAUSED, false),
        authorized = prefs.getBoolean(KEY_AUTHORIZED, false),
        protectedPackages = readProtectedPackages(),
        lockSeconds = prefs.getInt(KEY_LOCK_SECONDS, EmergencyRuleBook.DEFAULT_LOCK_SECONDS)
            .coerceIn(EmergencyRuleBook.MIN_LOCK_SECONDS, EmergencyRuleBook.MAX_LOCK_SECONDS)
    )

    private fun readProtectedPackages(): Set<String> {
        if (!prefs.getBoolean(KEY_PACKAGES_READY, false)) {
            return EmergencyApps.DEFAULT_PROTECTED.filter(::isInstalled).toSet()
        }
        return prefs.getStringSet(KEY_PACKAGES, emptySet()).orEmpty().toSet()
    }

    private fun isInstalled(packageName: String): Boolean =
        runCatching { appContext.packageManager.getApplicationInfo(packageName, 0) }.isSuccess

    fun current(): EmergencyConfig = _config.value

    private fun update(block: (EmergencyConfig) -> EmergencyConfig) {
        val next = block(_config.value)
        prefs.edit()
            .putBoolean(KEY_ENABLED, next.enabled)
            .putBoolean(KEY_PAUSED, next.paused)
            .putBoolean(KEY_AUTHORIZED, next.authorized)
            .putStringSet(KEY_PACKAGES, next.protectedPackages)
            .putInt(KEY_LOCK_SECONDS, next.lockSeconds)
            .apply()
        _config.value = next
    }

    fun setProtectedPackages(packages: Set<String>) {
        val cleaned = packages.map(String::trim).filter(String::isNotEmpty).toSet()
        prefs.edit()
            .putStringSet(KEY_PACKAGES, cleaned)
            .putBoolean(KEY_PACKAGES_READY, true)
            .apply()
        _config.value = _config.value.copy(protectedPackages = cleaned)
    }

    fun setAuthorized(value: Boolean) = update { it.copy(authorized = value) }

    fun setEnabled(value: Boolean) = update {
        it.copy(enabled = value, paused = if (value) false else it.paused)
    }

    fun setPaused(value: Boolean) = update {
        if (!it.enabled && value) it else it.copy(paused = value)
    }

    fun setLockSeconds(seconds: Int) = update {
        it.copy(
            lockSeconds = seconds.coerceIn(
                EmergencyRuleBook.MIN_LOCK_SECONDS,
                EmergencyRuleBook.MAX_LOCK_SECONDS
            )
        )
    }


    fun events(): List<EmergencyEvent> {
        val raw = prefs.getString(KEY_EVENTS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(item.toEvent())
                }
            }
        }.getOrDefault(emptyList())
    }

    fun lastEvent(): EmergencyEvent? = events().firstOrNull()

    fun appendEvent(event: EmergencyEvent) {
        val next = (listOf(event) + events()).take(MAX_EVENTS)
        prefs.edit().putString(KEY_EVENTS, next.toJson().toString()).apply()
    }

    fun markReleased(id: Long, releasedAt: Long) {
        val next = events().map {
            if (it.id == id) it.copy(released = true, releasedAt = releasedAt) else it
        }
        prefs.edit().putString(KEY_EVENTS, next.toJson().toString()).apply()
    }

    fun clearEvents() {
        prefs.edit().remove(KEY_EVENTS).apply()
    }

    private fun List<EmergencyEvent>.toJson(): JSONArray = JSONArray().also { array ->
        forEach { event ->
            array.put(JSONObject().apply {
                put("id", event.id)
                put("triggeredAt", event.triggeredAt)
                put("packageName", event.packageName)
                put("appLabel", event.appLabel)
                put("riskLevel", event.riskLevel)
                put("evidence", event.evidence)
                put("ruleVersion", event.ruleVersion)
                put("lockSeconds", event.lockSeconds)
                put("released", event.released)
                put("releasedAt", event.releasedAt)
                put("demo", event.demo)
            })
        }
    }

    private fun JSONObject.toEvent(): EmergencyEvent = EmergencyEvent(
        id = optLong("id"),
        triggeredAt = optLong("triggeredAt"),
        packageName = optString("packageName"),
        appLabel = optString("appLabel"),
        riskLevel = optString("riskLevel", "HIGH"),
        evidence = optString("evidence"),
        ruleVersion = optString("ruleVersion", EmergencyRuleBook.VERSION),
        lockSeconds = optInt("lockSeconds", EmergencyRuleBook.DEFAULT_LOCK_SECONDS),
        released = optBoolean("released", false),
        releasedAt = optLong("releasedAt"),
        demo = optBoolean("demo", false)
    )

    private companion object {
        const val PREF_NAME = "lingmou_emergency"
        const val KEY_ENABLED = "enabled"
        const val KEY_PAUSED = "paused"
        const val KEY_AUTHORIZED = "authorized"
        const val KEY_PACKAGES = "protected_packages"
        const val KEY_PACKAGES_READY = "protected_packages_ready"
        const val KEY_LOCK_SECONDS = "lock_seconds"
        const val KEY_EVENTS = "events"
        const val MAX_EVENTS = 50
    }
}
