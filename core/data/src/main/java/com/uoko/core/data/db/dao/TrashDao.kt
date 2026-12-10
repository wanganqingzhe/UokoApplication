package com.uoko.core.data.db.dao

import android.content.ContentValues
import com.uoko.core.data.db.AppDatabase
import com.uoko.core.data.db.DatabaseContract.Trash
import com.uoko.core.data.db.bool
import com.uoko.core.data.db.long
import com.uoko.core.data.db.str
import com.uoko.core.data.model.TrashEntry

class TrashDao(private val database: AppDatabase) {

    fun insert(entry: TrashEntry): Long {
        val values = ContentValues().apply {
            put(Trash.DISPLAY_NAME, entry.displayName)
            put(Trash.TYPE_LABEL, entry.typeLabel)
            put(Trash.SIZE_BYTES, entry.sizeBytes)
            put(Trash.TRASH_PATH, entry.trashPath)
            put(Trash.ORIGINAL_URI, entry.originalUri)
            put(Trash.ORIGINAL_MEDIA_ID, entry.originalMediaId)
            put(Trash.RELATIVE_PATH, entry.relativePath)
            put(Trash.BUCKET_NAME, entry.bucketName)
            put(Trash.MIME_TYPE, entry.mimeType)
            put(Trash.DELETED_AT, entry.deletedAt)
            put(Trash.EXPIRE_AT, entry.expireAt)
            put(Trash.BATCH_ID, entry.batchId)
            put(Trash.RESTORED, if (entry.restored) 1 else 0)
        }
        return database.writableDatabase.insert(Trash.TABLE, null, values)
    }

    fun all(includeRestored: Boolean = false): List<TrashEntry> {
        val selection = if (includeRestored) null else "${Trash.RESTORED} = 0"
        val result = mutableListOf<TrashEntry>()
        database.readableDatabase.query(
            Trash.TABLE, null, selection, null, null, null, "${Trash.DELETED_AT} DESC"
        ).use { c ->
            while (c.moveToNext()) result.add(c.toEntry())
        }
        return result
    }

    fun byBatch(batchId: String): List<TrashEntry> {
        val result = mutableListOf<TrashEntry>()
        database.readableDatabase.query(
            Trash.TABLE, null, "${Trash.BATCH_ID} = ?", arrayOf(batchId), null, null, null
        ).use { c ->
            while (c.moveToNext()) result.add(c.toEntry())
        }
        return result
    }

    fun findById(id: Long): TrashEntry? {
        database.readableDatabase.query(
            Trash.TABLE, null, "${Trash.ID} = ?", arrayOf(id.toString()), null, null, null
        ).use { c ->
            if (c.moveToFirst()) return c.toEntry()
        }
        return null
    }

    fun markRestored(id: Long) {
        val values = ContentValues().apply { put(Trash.RESTORED, 1) }
        database.writableDatabase.update(Trash.TABLE, values, "${Trash.ID} = ?", arrayOf(id.toString()))
    }

    fun delete(id: Long) {
        database.writableDatabase.delete(Trash.TABLE, "${Trash.ID} = ?", arrayOf(id.toString()))
    }

    fun expired(nowMillis: Long): List<TrashEntry> {
        val result = mutableListOf<TrashEntry>()
        database.readableDatabase.query(
            Trash.TABLE, null,
            "${Trash.RESTORED} = 0 AND ${Trash.EXPIRE_AT} <= ?",
            arrayOf(nowMillis.toString()), null, null, null
        ).use { c -> while (c.moveToNext()) result.add(c.toEntry()) }
        return result
    }

    fun totalBytes(): Long = database.readableDatabase.rawQuery(
        "SELECT SUM(${Trash.SIZE_BYTES}) FROM ${Trash.TABLE} WHERE ${Trash.RESTORED} = 0", null
    ).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L }

    fun count(): Int = database.readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM ${Trash.TABLE} WHERE ${Trash.RESTORED} = 0", null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun android.database.Cursor.toEntry(): TrashEntry = TrashEntry(
        id = long(Trash.ID),
        displayName = str(Trash.DISPLAY_NAME),
        typeLabel = str(Trash.TYPE_LABEL),
        sizeBytes = long(Trash.SIZE_BYTES),
        trashPath = str(Trash.TRASH_PATH),
        originalUri = str(Trash.ORIGINAL_URI),
        originalMediaId = long(Trash.ORIGINAL_MEDIA_ID),
        relativePath = str(Trash.RELATIVE_PATH),
        bucketName = str(Trash.BUCKET_NAME),
        mimeType = str(Trash.MIME_TYPE),
        deletedAt = long(Trash.DELETED_AT),
        expireAt = long(Trash.EXPIRE_AT),
        batchId = str(Trash.BATCH_ID),
        restored = bool(Trash.RESTORED)
    )
}
