package com.uoko.core.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class AppDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DatabaseContract.DB_NAME,
    null,
    DatabaseContract.DB_VERSION
) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        DatabaseContract.ALL_TABLES.forEach(db::execSQL)
        DatabaseContract.ALL_INDEXES.forEach(db::execSQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        DatabaseContract.ALL_TABLES.forEach { ddl ->
            val tableName = ddl.substringAfter("CREATE TABLE ").substringBefore(" (")
            db.execSQL("DROP TABLE IF EXISTS $tableName")
        }
        onCreate(db)
    }

    fun wipeIndex() {
        writableDatabase.apply {
            beginTransaction()
            try {
                DatabaseContract.ALL_TABLES.forEach { ddl ->
                    val tableName = ddl.substringAfter("CREATE TABLE ").substringBefore(" (")
                    delete(tableName, null, null)
                }
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
        }
    }

    fun databaseSizeBytes(): Long {
        val dbFile = readableDatabase.path ?: return 0L
        return listOf(dbFile, "$dbFile-wal", "$dbFile-shm")
            .mapNotNull { path -> runCatching { java.io.File(path).length() }.getOrNull() }
            .sum()
    }
}
