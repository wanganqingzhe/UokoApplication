package com.uoko.core.data.repository

import com.uoko.core.data.db.dao.DuplicateDao
import com.uoko.core.data.db.dao.MediaIndexDao
import com.uoko.core.data.model.DuplicateGroup
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.MediaFilter
import com.uoko.core.data.scan.DuplicateDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DuplicateRepository(
    private val mediaDao: MediaIndexDao,
    private val duplicateDao: DuplicateDao
) {

    suspend fun rebuild(): Int = withContext(Dispatchers.IO) {
        val all = mediaDao.query(MediaFilter())
        val groups = DuplicateDetector.detect(all)
        duplicateDao.replaceAll(groups)
        groups.size
    }

    suspend fun groups(includeDismissed: Boolean = false): List<DuplicateGroup> =
        withContext(Dispatchers.IO) {
            val rows = duplicateDao.allRows()
            if (rows.isEmpty()) return@withContext emptyList()
            val allIds = rows.flatMap { it.memberIds }.toSet()
            val mediaMap = mediaDao.findByIds(allIds).associateBy { it.mediaId }
            rows.mapNotNull { row -> assemble(row, mediaMap) }
                .filter { includeDismissed || !it.dismissed }
                .sortedByDescending { it.reclaimableBytes }
        }

    suspend fun group(groupId: String): DuplicateGroup? = withContext(Dispatchers.IO) {
        val row = duplicateDao.allRows().firstOrNull { it.groupId == groupId } ?: return@withContext null
        val mediaMap = mediaDao.findByIds(row.memberIds).associateBy { it.mediaId }
        assemble(row, mediaMap)
    }

    suspend fun dismiss(groupId: String) = withContext(Dispatchers.IO) {
        duplicateDao.dismiss(groupId)
    }

    suspend fun restore(groupId: String) = withContext(Dispatchers.IO) {
        duplicateDao.restoreDismissed(groupId)
    }

    suspend fun reclaimableBytes(): Long = withContext(Dispatchers.IO) {
        duplicateDao.totalReclaimableBytes()
    }

    suspend fun activeGroupCount(): Int = withContext(Dispatchers.IO) {
        duplicateDao.activeCount()
    }

    fun activeGroupCountBlocking(): Int = duplicateDao.activeCount()

    suspend fun dropMedia(mediaIds: Collection<Long>) = withContext(Dispatchers.IO) {
        if (mediaIds.isEmpty()) return@withContext
        val rows = duplicateDao.allRows()
        rows.forEach { row ->
            if (row.memberIds.any { it in mediaIds }) {
                duplicateDao.remove(row.groupId)
            }
        }
    }

    private fun assemble(
        row: com.uoko.core.data.db.dao.DuplicateRow,
        mediaMap: Map<Long, IndexedMedia>
    ): DuplicateGroup? {
        val members = row.memberIds.mapNotNull { mediaMap[it] }
        if (members.size < 2) return null

        val keepId = if (members.any { it.mediaId == row.keepMediaId }) {
            row.keepMediaId
        } else {
            members.maxByOrNull { it.pixelCount }?.mediaId ?: members.first().mediaId
        }
        val total = members.sumOf { it.sizeBytes }
        val keepSize = members.firstOrNull { it.mediaId == keepId }?.sizeBytes ?: 0L
        return DuplicateGroup(
            groupId = row.groupId,
            kind = row.kind,
            members = members.sortedByDescending { it.pixelCount },
            keepMediaId = keepId,
            totalBytes = total,
            reclaimableBytes = (total - keepSize).coerceAtLeast(0L),
            explain = row.explain,
            dismissed = row.dismissed,
            createdAt = row.createdAt
        )
    }
}
