package com.uoko.core.data.repository

import android.content.Context
import android.util.Base64
import java.util.UUID

data class DomainRule(
    val id: String,
    val domain: String,
    val allow: Boolean,
    val enabled: Boolean,
    val createdAt: Long
)

data class AutomationRule(
    val id: String,
    val trigger: String,
    val condition: String,
    val action: String,
    val enabled: Boolean,
    val createdAt: Long
)

enum class IndexSourceKey(val id: String, val labelRes: String) {
    MEDIA("media", "媒体照片与视频"),
    SAF_FILES("saf_files", "本机文件（系统选择器）"),
    RECORDINGS("recordings", "录音文件"),
    CALENDAR("calendar", "日历"),
    CONTACTS("contacts", "联系人");

    companion object {
        fun of(id: String): IndexSourceKey? = entries.firstOrNull { it.id == id }
    }
}

class CapabilityRulesRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)


    fun excludedApps(): List<String> =
        prefs.getStringSet(KEY_EXCLUDED_APPS, emptySet()).orEmpty().toList().sorted()

    fun addExcludedApp(pkg: String) {
        val trimmed = pkg.trim()
        if (trimmed.isEmpty()) return
        val next = (prefs.getStringSet(KEY_EXCLUDED_APPS, emptySet()).orEmpty() + trimmed)
        prefs.edit().putStringSet(KEY_EXCLUDED_APPS, next).apply()
    }

    fun removeExcludedApp(pkg: String) {
        val next = prefs.getStringSet(KEY_EXCLUDED_APPS, emptySet()).orEmpty() - pkg
        prefs.edit().putStringSet(KEY_EXCLUDED_APPS, next).apply()
    }

    fun notificationsPaused(): Boolean = prefs.getBoolean(KEY_NOTIF_PAUSED, false)

    fun setNotificationsPaused(value: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIF_PAUSED, value).apply()
    }


    fun domainRules(): List<DomainRule> = readRecords(KEY_DOMAIN_RULES).mapNotNull { row ->
        if (row.size < 5) return@mapNotNull null
        DomainRule(
            id = row[0],
            domain = row[1],
            allow = row[2].toBooleanStrictOrNull() ?: return@mapNotNull null,
            enabled = row[3].toBooleanStrictOrNull() ?: return@mapNotNull null,
            createdAt = row[4].toLongOrNull() ?: return@mapNotNull null
        )
    }.sortedByDescending { it.createdAt }

    fun addDomainRule(domain: String, allow: Boolean): DomainRule? {
        val clean = domain.trim().lowercase()
            .removePrefix("http://").removePrefix("https://")
            .substringBefore("/").trim()
        if (clean.isEmpty() || !clean.contains('.') || clean.length > 253) return null
        val existing = domainRules()
        if (existing.any { it.domain == clean }) return null
        val rule = DomainRule(UUID.randomUUID().toString(), clean, allow, true, System.currentTimeMillis())
        writeRecords(KEY_DOMAIN_RULES, (existing + rule).map { it.toRow() })
        return rule
    }

    fun toggleDomainRule(id: String) {
        writeRecords(KEY_DOMAIN_RULES, domainRules().map {
            if (it.id == id) it.copy(enabled = !it.enabled) else it
        }.map { it.toRow() })
    }

    fun removeDomainRule(id: String) {
        writeRecords(KEY_DOMAIN_RULES, domainRules().filterNot { it.id == id }.map { it.toRow() })
    }

    fun clearDomainRules() = writeRecords(KEY_DOMAIN_RULES, emptyList())

    private fun DomainRule.toRow() = listOf(
        id, domain, allow.toString(), enabled.toString(), createdAt.toString()
    )


    fun automationRules(): List<AutomationRule> = readRecords(KEY_AUTOMATION).mapNotNull { row ->
        if (row.size < 6) return@mapNotNull null
        AutomationRule(
            id = row[0],
            trigger = row[1],
            condition = row[2],
            action = row[3],
            enabled = row[4].toBooleanStrictOrNull() ?: return@mapNotNull null,
            createdAt = row[5].toLongOrNull() ?: return@mapNotNull null
        )
    }.sortedByDescending { it.createdAt }

    fun addAutomationRule(trigger: String, condition: String, action: String): AutomationRule? {
        val t = trigger.trim()
        val a = action.trim()
        if (t.isEmpty() || a.isEmpty()) return null
        val rule = AutomationRule(
            id = UUID.randomUUID().toString(),
            trigger = t,
            condition = condition.trim(),
            action = a,
            enabled = true,
            createdAt = System.currentTimeMillis()
        )
        writeRecords(KEY_AUTOMATION, (automationRules() + rule).map { it.toRow() })
        return rule
    }

    fun toggleAutomationRule(id: String) {
        writeRecords(KEY_AUTOMATION, automationRules().map {
            if (it.id == id) it.copy(enabled = !it.enabled) else it
        }.map { it.toRow() })
    }

    fun removeAutomationRule(id: String) {
        writeRecords(KEY_AUTOMATION, automationRules().filterNot { it.id == id }.map { it.toRow() })
    }

    private fun AutomationRule.toRow() = listOf(
        id, trigger, condition, action, enabled.toString(), createdAt.toString()
    )


    fun indexSourceEnabled(key: IndexSourceKey): Boolean =
        prefs.getBoolean(KEY_INDEX_SOURCE_PREFIX + key.id, key == IndexSourceKey.MEDIA)

    fun setIndexSourceEnabled(key: IndexSourceKey, value: Boolean) {
        prefs.edit().putBoolean(KEY_INDEX_SOURCE_PREFIX + key.id, value).apply()
    }

    fun clearIndexSource(key: IndexSourceKey) {
        prefs.edit()
            .putBoolean(KEY_INDEX_SOURCE_PREFIX + key.id, false)
            .putLong(KEY_INDEX_CLEARED_PREFIX + key.id, System.currentTimeMillis())
            .apply()
    }

    fun indexSourceClearedAt(key: IndexSourceKey): Long =
        prefs.getLong(KEY_INDEX_CLEARED_PREFIX + key.id, 0L)

    fun clearAll() {
        prefs.edit().clear().apply()
    }


    private fun readRecords(key: String): List<List<String>> =
        prefs.getString(key, null).orEmpty()
            .split(RECORD_SEP)
            .filter { it.isNotBlank() }
            .map { line -> line.split(FIELD_SEP).map { decode(it) } }

    private fun writeRecords(key: String, rows: List<List<String>>) {
        prefs.edit().putString(key, rows.joinToString(RECORD_SEP) { row ->
            row.joinToString(FIELD_SEP) { encode(it) }
        }).apply()
    }

    private fun encode(value: String): String = Base64.encodeToString(
        value.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP
    )

    private fun decode(value: String): String = runCatching {
        String(Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
    }.getOrDefault(value)

    private companion object {
        const val PREF_NAME = "lingmou_capability_rules"
        const val KEY_EXCLUDED_APPS = "f08_excluded_apps"
        const val KEY_NOTIF_PAUSED = "f08_paused"
        const val KEY_DOMAIN_RULES = "f09_domain_rules"
        const val KEY_AUTOMATION = "f10_automation_rules"
        const val KEY_INDEX_SOURCE_PREFIX = "f11_source_"
        const val KEY_INDEX_CLEARED_PREFIX = "f11_cleared_"
        const val FIELD_SEP = "|"
        const val RECORD_SEP = "\n"
    }
}
