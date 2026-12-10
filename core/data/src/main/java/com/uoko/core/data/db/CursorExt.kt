package com.uoko.core.data.db

import android.database.Cursor

internal fun Cursor.str(column: String, default: String = ""): String {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return default
    return getString(index) ?: default
}

internal fun Cursor.strOrNull(column: String): String? {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return null
    return getString(index)
}

internal fun Cursor.long(column: String, default: Long = 0L): Long {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return default
    return getLong(index)
}

internal fun Cursor.longOrNull(column: String): Long? {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return null
    return getLong(index)
}

internal fun Cursor.int(column: String, default: Int = 0): Int {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return default
    return getInt(index)
}

internal fun Cursor.intOrNull(column: String): Int? {
    val index = getColumnIndex(column)
    if (index < 0 || isNull(index)) return null
    return getInt(index)
}

internal fun Cursor.bool(column: String, default: Boolean = false): Boolean = int(column, if (default) 1 else 0) != 0

internal fun Cursor.enumNames(column: String): Set<String> {
    val raw = str(column)
    if (raw.isBlank()) return emptySet()
    return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}
