package com.uoko.core.data.repository

import com.uoko.core.data.db.AppDatabase
import com.uoko.core.data.db.dao.DuplicateDao
import com.uoko.core.data.db.dao.MediaIndexDao
import com.uoko.core.data.model.AlbumSummary
import com.uoko.core.data.model.IndexStats
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.MediaFilter
import com.uoko.core.data.model.MediaOrder
import com.uoko.core.data.model.MediaTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaIndexRepository(
    private val mediaDao: MediaIndexDao,
    private val duplicateDao: DuplicateDao,
    private val database: AppDatabase
) {

    suspend fun stats(): IndexStats = withContext(Dispatchers.IO) {
        val base = mediaDao.statSummary()
        base.copy(
            duplicateGroupCount = duplicateDao.activeCount(),
            reclaimableBytes = duplicateDao.totalReclaimableBytes(),
            indexSizeBytes = database.databaseSizeBytes()
        )
    }

    suspend fun query(filter: MediaFilter): List<IndexedMedia> = withContext(Dispatchers.IO) {
        mediaDao.query(filter)
    }

    suspend fun byId(mediaId: Long): IndexedMedia? = withContext(Dispatchers.IO) {
        mediaDao.findById(mediaId)
    }

    suspend fun byIds(ids: Collection<Long>): List<IndexedMedia> = withContext(Dispatchers.IO) {
        mediaDao.findByIds(ids)
    }

    suspend fun latest(limit: Int = 60): List<IndexedMedia> = withContext(Dispatchers.IO) {
        mediaDao.query(MediaFilter(limit = limit, order = MediaOrder.TAKEN_DESC))
    }

    suspend fun screenshots(limit: Int = 200): List<IndexedMedia> = withContext(Dispatchers.IO) {
        mediaDao.query(
            MediaFilter(tags = setOf(MediaTag.SCREENSHOT), limit = limit, order = MediaOrder.TAKEN_DESC)
        )
    }

    suspend fun sensitive(limit: Int = 200): List<IndexedMedia> = withContext(Dispatchers.IO) {
        mediaDao.query(MediaFilter(onlySensitive = true, limit = limit))
    }

    suspend fun videos(limit: Int = 200): List<IndexedMedia> = withContext(Dispatchers.IO) {
        mediaDao.query(
            MediaFilter(
                mediaType = com.uoko.feature.media.model.MediaType.VIDEO,
                limit = limit,
                order = MediaOrder.SIZE_DESC
            )
        )
    }

    suspend fun albums(): List<AlbumSummary> = withContext(Dispatchers.IO) {
        mediaDao.albums()
    }

    suspend fun takenToday(): Int = withContext(Dispatchers.IO) {
        val start = com.uoko.core.common.util.TimeUtils.startOfDay(System.currentTimeMillis())
        mediaDao.takenBetween(start, start + 24L * 60 * 60 * 1000 - 1)
    }

    suspend fun screenshotCountSince(days: Int): Int = withContext(Dispatchers.IO) {
        val range = com.uoko.core.common.util.TimeUtils.lastDaysRange(days)
        mediaDao.query(
            MediaFilter(
                tags = setOf(MediaTag.SCREENSHOT),
                fromTs = range.first,
                toTs = range.last
            )
        ).size
    }

    suspend fun mediaCount(): Int = withContext(Dispatchers.IO) { mediaDao.count() }

    suspend fun clearIndex() = withContext(Dispatchers.IO) {
        mediaDao.clear()
        duplicateDao.clear()
    }
}
