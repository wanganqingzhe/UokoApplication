package com.uoko.core.data.repository

import com.uoko.core.data.db.dao.OperationDao
import com.uoko.core.data.model.OperationRecord
import com.uoko.core.data.model.OperationType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OperationLogRepository(private val dao: OperationDao) {

    suspend fun record(
        type: OperationType,
        summary: String,
        detail: String? = null,
        affectedCount: Int = 0,
        freedBytes: Long = 0L,
        undoable: Boolean = false,
        batchId: String? = null
    ): Long = withContext(Dispatchers.IO) {
        dao.insert(
            OperationRecord(
                id = 0L,
                type = type,
                summary = summary,
                detail = detail,
                affectedCount = affectedCount,
                freedBytes = freedBytes,
                createdAt = System.currentTimeMillis(),
                undoable = undoable,
                undone = false,
                batchId = batchId
            )
        )
    }

    suspend fun recent(limit: Int = 60): List<OperationRecord> = withContext(Dispatchers.IO) {
        dao.recent(limit)
    }

    suspend fun markUndone(id: Long) = withContext(Dispatchers.IO) { dao.markUndone(id) }

    suspend fun markUndoneByBatch(batchId: String) = withContext(Dispatchers.IO) {
        dao.markUndoneByBatch(batchId)
    }

    suspend fun clear() = withContext(Dispatchers.IO) { dao.clear() }

    suspend fun count(): Int = withContext(Dispatchers.IO) { dao.count() }

    suspend fun totalFreedBytes(): Long = withContext(Dispatchers.IO) { dao.totalFreedBytes() }
}
