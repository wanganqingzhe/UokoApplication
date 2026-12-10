package com.uoko.core.data.repository

import android.content.Context

data class RecentOpen(val packageName: String, val at: Long)

class AppLaunchRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun favorites(): Set<String> =
        (prefs.getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet()).toSet()

    fun isFavorite(packageName: String): Boolean = favorites().contains(packageName)

    fun toggleFavorite(packageName: String): Boolean {
        val next = favorites().toMutableSet()
        val added = if (!next.add(packageName)) {
            next.remove(packageName)
            false
        } else {
            true
        }
        prefs.edit().putStringSet(KEY_FAVORITES, next).apply()
        return added
    }

    fun recent(): List<RecentOpen> {
        val raw = prefs.getString(KEY_RECENT, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(RECORD_SEPARATOR)
            .mapNotNull { entry ->
                val parts = entry.split(FIELD_SEPARATOR)
                val pkg = parts.getOrNull(0).orEmpty()
                val at = parts.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
                if (pkg.isBlank()) null else RecentOpen(pkg, at)
            }
            .sortedByDescending { it.at }
    }

    fun recordOpen(packageName: String) {
        val next = recent().filterNot { it.packageName == packageName }
            .toMutableList()
            .apply { add(0, RecentOpen(packageName, System.currentTimeMillis())) }
            .take(MAX_RECENT)
        save(next)
    }

    fun clearRecent() = save(emptyList())

    private fun save(list: List<RecentOpen>) {
        val raw = list.joinToString(RECORD_SEPARATOR) { "${it.packageName}$FIELD_SEPARATOR${it.at}" }
        prefs.edit().putString(KEY_RECENT, raw).apply()
    }

    private companion object {
        const val PREF_NAME = "lingmou_app_launch"
        const val KEY_FAVORITES = "favorites"
        const val KEY_RECENT = "recent_opens"
        const val RECORD_SEPARATOR = ";"
        const val FIELD_SEPARATOR = "|"
        const val MAX_RECENT = 20
    }
}
