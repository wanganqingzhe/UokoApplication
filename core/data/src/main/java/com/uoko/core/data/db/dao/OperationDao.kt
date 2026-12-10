package com.uoko.core.data.db.dao

import android.content.ContentValues
import com.uoko.core.data.db.AppDatabase
import com.uoko.core.data.db.DatabaseContract.Operation
import com.uoko.core.data.db.bool
import com.uoko.core.data.db.int
import com.uoko.core.data.db.long
import com.uoko.core.data.db.str
import com.uoko.core.data.model.OperationRecord
import com.uoko.core.data.model.OperationType

class OperationDao(private val database: AppDatabase) {

    fun insert(record: OperationRecord): Long {
        val values = ContentValues().apply {
            put(Operation.OP_TYPE, record.type.name)
            put(Operation.SUMMARY, record.summary)
            put(Operation.DETAIL, record.detail)
            put(Operation.AFFECTED_COUNT, record.affectedCount)
            put(Operation.FREED_BYTES, record.freedBytes)
            put(Operation.CREATED_AT, record.createdAt)
            put(Operation.UNDOABLE, if (record.undoable) 1 else 0)
            put(Operation.UNDONE, if (record.undone) 1 else 0)
            put(Operation.BATCH_ID, record.batchId)
        }
        return database.writableDatabase.insert(Operation.TABLE, null, values)
    }

    fun recent(limit: Int = 50): List<OperationRecord> {
        val result = mutableListOf<OperationRecord>()
        database.readableDatabase.rawQuery(
            "SELECT * FROM ${Operation.TABLE} ORDER BY ${Operation.CREATED_AT} DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    OperationRecord(
                        id = c.long(Operation.ID),
                        type = runCatching { OperationType.valueOf(c.str(Operation.OP_TYPE)) }
                            .getOrDefault(OperationType.SCAN),
                        summary = c.str(Operation.SUMMARY),
                        detail = c.str(Operation.DETAIL).takeIf { it.isNotBlank() },
                        affectedCount = c.int(Operation.AFFECTED_COUNT),
                        freedBytes = c.long(Operation.FREED_BYTES),
                        createdAt = c.long(Operation.CREATED_AT),
                        undoable = c.bool(Operation.UNDOABLE),
                        undone = c.bool(Operation.UNDONE),
                        batchId = c.str(Operation.BATCH_ID).takeIf { it.isNotBlank() }
                    )
                )
            }
        }
        return result
    }

    fun markUndone(id: Long) {
        val values = ContentValues().apply { put(Operation.UNDONE, 1) }
        database.writableDatabase.update(Operation.TABLE, values, "${Operation.ID} = ?", arrayOf(id.toString()))
    }

    fun markUndoneByBatch(batchId: String) {
        val values = ContentValues().apply { put(Operation.UNDONE, 1) }
        database.writableDatabase.update(
            Operation.TABLE, values, "${Operation.BATCH_ID} = ?", arrayOf(batchId)
        )
    }

    fun clear() {
        database.writableDatabase.delete(Operation.TABLE, null, null)
    }

    fun count(): Int = database.readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM ${Operation.TABLE}", null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun totalFreedBytes(): Long = database.readableDatabase.rawQuery(
        "SELECT SUM(${Operation.FREED_BYTES}) FROM ${Operation.TABLE}", null
    ).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L }
}
