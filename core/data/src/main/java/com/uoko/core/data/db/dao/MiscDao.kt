package com.uoko.core.data.db.dao

import android.content.ContentValues
import com.uoko.core.data.db.AppDatabase
import com.uoko.core.data.db.DatabaseContract.SearchHistory
import com.uoko.core.data.db.DatabaseContract.ScanState
import com.uoko.core.data.db.long
import com.uoko.core.data.db.str

class SearchHistoryDao(private val database: AppDatabase) {

    fun record(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        val values = ContentValues().apply {
            put(SearchHistory.KEYWORD, trimmed)
            put(SearchHistory.SEARCHED_AT, System.currentTimeMillis())
        }
        database.writableDatabase.insertWithOnConflict(
            SearchHistory.TABLE, null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun recent(limit: Int = 8): List<String> {
        val result = mutableListOf<String>()
        database.readableDatabase.query(
            SearchHistory.TABLE, null, null, null, null, null,
            "${SearchHistory.SEARCHED_AT} DESC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) result.add(c.str(SearchHistory.KEYWORD))
        }
        return result
    }

    fun clear() {
        database.writableDatabase.delete(SearchHistory.TABLE, null, null)
    }
}

class ScanStateDao(private val database: AppDatabase) {

    fun put(key: String, value: String) {
        val values = ContentValues().apply {
            put(ScanState.KEY, key)
            put(ScanState.VALUE, value)
        }
        database.writableDatabase.insertWithOnConflict(
            ScanState.TABLE, null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun get(key: String): String? =
        database.readableDatabase.query(
            ScanState.TABLE, null, "${ScanState.KEY} = ?", arrayOf(key), null, null, null
        ).use { if (it.moveToFirst()) it.str(ScanState.VALUE) else null }

    fun getLong(key: String): Long = get(key)?.toLongOrNull() ?: 0L
}
