package com.uoko.core.data.db.dao

import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import com.uoko.core.data.db.AppDatabase
import com.uoko.core.data.db.DatabaseContract.Media
import com.uoko.core.data.db.bool
import com.uoko.core.data.db.enumNames
import com.uoko.core.data.db.int
import com.uoko.core.data.db.long
import com.uoko.core.data.db.str
import com.uoko.core.data.db.strOrNull
import com.uoko.core.data.model.AlbumSummary
import com.uoko.core.data.model.IndexStats
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.MediaFilter
import com.uoko.core.data.model.MediaOrder
import com.uoko.core.data.model.MediaTag
import com.uoko.core.data.model.QualityFlag
import com.uoko.feature.media.model.MediaType

class MediaIndexDao(private val database: AppDatabase) {

    fun count(): Int =
        database.readableDatabase.rawQuery("SELECT COUNT(*) FROM ${Media.TABLE}", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }

    fun allIds(): Set<Long> = buildSet {
        database.readableDatabase.rawQuery("SELECT ${Media.MEDIA_ID} FROM ${Media.TABLE}", null).use { c ->
            while (c.moveToNext()) add(c.getLong(0))
        }
    }

    fun upsertBatch(items: List<IndexedMedia>) {
        if (items.isEmpty()) return
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            items.forEach { db.insertWithOnConflict(Media.TABLE, null, toValues(it), android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteByIds(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val db = database.writableDatabase
        ids.chunked(400).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            db.delete(Media.TABLE, "${Media.MEDIA_ID} IN ($placeholders)", chunk.map { it.toString() }.toTypedArray())
        }
    }

    fun clear() {
        database.writableDatabase.delete(Media.TABLE, null, null)
    }

    fun findById(mediaId: Long): IndexedMedia? =
        database.readableDatabase.rawQuery(
            "SELECT * FROM ${Media.TABLE} WHERE ${Media.MEDIA_ID} = ? LIMIT 1",
            arrayOf(mediaId.toString())
        ).use { if (it.moveToFirst()) it.toMedia() else null }

    fun findByIds(ids: Collection<Long>): List<IndexedMedia> {
        if (ids.isEmpty()) return emptyList()
        val placeholders = ids.joinToString(",") { "?" }
        return database.readableDatabase.rawQuery(
            "SELECT * FROM ${Media.TABLE} WHERE ${Media.MEDIA_ID} IN ($placeholders)",
            ids.map { it.toString() }.toTypedArray()
        ).use { it.readAll() }
    }

    fun query(filter: MediaFilter): List<IndexedMedia> {
        val (where, args) = buildWhere(filter)
        val order = when (filter.order) {
            MediaOrder.TAKEN_DESC -> "${Media.TAKEN_AT} DESC"
            MediaOrder.SIZE_DESC -> "${Media.SIZE_BYTES} DESC"
            MediaOrder.DURATION_DESC -> "${Media.DURATION_MS} DESC"
            MediaOrder.NAME_ASC -> "${Media.DISPLAY_NAME} ASC"
        }
        val limitClause = filter.limit?.let { " LIMIT $it" } ?: ""
        val sql = "SELECT * FROM ${Media.TABLE} $where ORDER BY $order$limitClause"
        return database.readableDatabase.rawQuery(sql, args).use { it.readAll() }
    }

    fun countByTag(tag: MediaTag): Int =
        database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM ${Media.TABLE} WHERE ${Media.TAGS} LIKE ?",
            arrayOf("%${tag.name}%")
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun pendingHashCandidates(maxSizeBytes: Long, limit: Int): List<IndexedMedia> {
        val sql = """
            SELECT * FROM ${Media.TABLE}
            WHERE ${Media.CONTENT_HASH} IS NULL AND ${Media.HASH_SKIPPED} = 0
              AND ${Media.SIZE_BYTES} > 0 AND ${Media.SIZE_BYTES} <= ?
              AND ${Media.SIZE_BYTES} IN (
                  SELECT ${Media.SIZE_BYTES} FROM ${Media.TABLE}
                  GROUP BY ${Media.SIZE_BYTES} HAVING COUNT(*) > 1
              )
            LIMIT ?
        """.trimIndent()
        return database.readableDatabase.rawQuery(sql, arrayOf(maxSizeBytes.toString(), limit.toString()))
            .use { it.readAll() }
    }

    fun countPendingHashCandidates(maxSizeBytes: Long): Int {
        val sql = """
            SELECT COUNT(*) FROM ${Media.TABLE}
            WHERE ${Media.CONTENT_HASH} IS NULL AND ${Media.HASH_SKIPPED} = 0
              AND ${Media.SIZE_BYTES} > 0 AND ${Media.SIZE_BYTES} <= ?
              AND ${Media.SIZE_BYTES} IN (
                  SELECT ${Media.SIZE_BYTES} FROM ${Media.TABLE}
                  GROUP BY ${Media.SIZE_BYTES} HAVING COUNT(*) > 1
              )
        """.trimIndent()
        return database.readableDatabase.rawQuery(sql, arrayOf(maxSizeBytes.toString()))
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    fun countPendingClassify(): Int =
        database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM ${Media.TABLE} WHERE ${Media.TAGS} IS NULL OR ${Media.TAGS} = ''",
            null
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun existingMeta(): Map<Long, LongArray> {
        val result = HashMap<Long, LongArray>()
        database.readableDatabase.rawQuery(
            "SELECT ${Media.MEDIA_ID}, ${Media.SIZE_BYTES}, ${Media.TAKEN_AT} FROM ${Media.TABLE}",
            null
        ).use { c ->
            while (c.moveToNext()) {
                result[c.getLong(0)] = longArrayOf(c.getLong(1), c.getLong(2))
            }
        }
        return result
    }

    fun pendingClassify(limit: Int): List<IndexedMedia> =
        database.readableDatabase.rawQuery(
            "SELECT * FROM ${Media.TABLE} WHERE ${Media.TAGS} IS NULL OR ${Media.TAGS} = '' LIMIT ?",
            arrayOf(limit.toString())
        ).use { it.readAll() }

    fun updateHash(mediaId: Long, hash: String) {
        val values = ContentValues().apply {
            put(Media.CONTENT_HASH, hash)
            put(Media.HASH_SKIPPED, 0)
        }
        database.writableDatabase.update(Media.TABLE, values, "${Media.MEDIA_ID} = ?", arrayOf(mediaId.toString()))
    }

    fun markHashSkipped(mediaId: Long) {
        val values = ContentValues().apply { put(Media.HASH_SKIPPED, 1) }
        database.writableDatabase.update(Media.TABLE, values, "${Media.MEDIA_ID} = ?", arrayOf(mediaId.toString()))
    }

    fun updateClassification(
        mediaId: Long,
        tags: Set<MediaTag>,
        quality: Set<QualityFlag>,
        isSensitive: Boolean,
        ocrText: String? = null
    ) {
        val values = ContentValues().apply {
            put(Media.TAGS, tags.joinToString(",") { it.name })
            put(Media.QUALITY, quality.joinToString(",") { it.name })
            put(Media.IS_SENSITIVE, if (isSensitive) 1 else 0)
            if (ocrText != null) put(Media.OCR_TEXT, ocrText)
        }
        database.writableDatabase.update(Media.TABLE, values, "${Media.MEDIA_ID} = ?", arrayOf(mediaId.toString()))
    }

    fun statSummary(): IndexStats {
        val db = database.readableDatabase
        var imageCount = 0
        var videoCount = 0
        var sensitive = 0
        var totalBytes = 0L
        var unhashed = 0
        db.rawQuery(
            "SELECT ${Media.MEDIA_TYPE}, COUNT(*) AS c FROM ${Media.TABLE} GROUP BY ${Media.MEDIA_TYPE}",
            null
        ).use { c ->
            while (c.moveToNext()) {
                when (c.str(Media.MEDIA_TYPE)) {
                    MediaType.VIDEO.name -> videoCount = c.int("c")
                    else -> imageCount = c.int("c")
                }
            }
        }
        db.rawQuery(
            "SELECT SUM(${Media.SIZE_BYTES}) AS total, SUM(${Media.IS_SENSITIVE}) AS sens," +
                " SUM(CASE WHEN ${Media.CONTENT_HASH} IS NULL THEN 1 ELSE 0 END) AS unh FROM ${Media.TABLE}",
            null
        ).use { c ->
            if (c.moveToFirst()) {
                totalBytes = c.long("total")
                sensitive = c.int("sens")
                unhashed = c.int("unh")
            }
        }
        return IndexStats(
            mediaCount = imageCount + videoCount,
            imageCount = imageCount,
            videoCount = videoCount,
            screenshotCount = countByTag(MediaTag.SCREENSHOT),
            sensitiveCount = sensitive,
            totalMediaBytes = totalBytes,
            unhashedCount = unhashed
        )
    }

    fun takenBetween(startMs: Long, endMs: Long): Int =
        database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM ${Media.TABLE} WHERE ${Media.TAKEN_AT} BETWEEN ? AND ?",
            arrayOf(startMs.toString(), endMs.toString())
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun albums(): List<AlbumSummary> {
        val sql = """
            SELECT ${Media.BUCKET_ID} AS bid, ${Media.BUCKET_NAME} AS bname,
                   COUNT(*) AS cnt, MAX(${Media.TAKEN_AT}) AS latest,
                   SUM(${Media.IS_SENSITIVE}) AS sens
            FROM ${Media.TABLE}
            GROUP BY ${Media.BUCKET_ID}
            ORDER BY latest DESC
        """.trimIndent()
        val result = mutableListOf<AlbumSummary>()
        database.readableDatabase.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val bucketId = c.str("bid")
                val cover = recentInBucket(bucketId)?.uri
                result.add(
                    AlbumSummary(
                        bucketId = bucketId,
                        bucketName = c.str("bname").ifBlank { "未命名相册" },
                        coverUri = cover,
                        count = c.int("cnt"),
                        latestAt = c.long("latest"),
                        isSensitiveHeavy = c.int("sens") > 0
                    )
                )
            }
        }
        return result
    }

    private fun recentInBucket(bucketId: String): IndexedMedia? =
        database.readableDatabase.rawQuery(
            "SELECT * FROM ${Media.TABLE} WHERE ${Media.BUCKET_ID} = ? ORDER BY ${Media.TAKEN_AT} DESC LIMIT 1",
            arrayOf(bucketId)
        ).use { if (it.moveToFirst()) it.toMedia() else null }

    private fun buildWhere(filter: MediaFilter): Pair<String, Array<String>> {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        filter.mediaType?.let {
            clauses.add("${Media.MEDIA_TYPE} = ?")
            args.add(it.name)
        }
        filter.bucketId?.let {
            clauses.add("${Media.BUCKET_ID} = ?")
            args.add(it)
        }
        if (filter.buckets.isNotEmpty()) {
            clauses.add("${Media.BUCKET_ID} IN (${filter.buckets.joinToString(",") { "?" }})")
            args.addAll(filter.buckets)
        }
        if (filter.ids.isNotEmpty()) {
            clauses.add("${Media.MEDIA_ID} IN (${filter.ids.joinToString(",") { "?" }})")
            args.addAll(filter.ids.map { it.toString() })
        }
        filter.fromTs?.let {
            clauses.add("${Media.TAKEN_AT} >= ?")
            args.add(it.toString())
        }
        filter.toTs?.let {
            clauses.add("${Media.TAKEN_AT} <= ?")
            args.add(it.toString())
        }
        filter.minSizeBytes?.let {
            clauses.add("${Media.SIZE_BYTES} >= ?")
            args.add(it.toString())
        }
        filter.tags.forEach {
            clauses.add("${Media.TAGS} LIKE ?")
            args.add("%${it.name}%")
        }
        filter.excludeTags.forEach {
            clauses.add("(${Media.TAGS} IS NULL OR ${Media.TAGS} NOT LIKE ?)")
            args.add("%${it.name}%")
        }
        filter.onlySensitive?.let {
            clauses.add("${Media.IS_SENSITIVE} = ?")
            args.add(if (it) "1" else "0")
        }
        if (filter.landscapeOnly) clauses.add("${Media.WIDTH} > ${Media.HEIGHT}")
        if (filter.portraitOnly) clauses.add("${Media.WIDTH} < ${Media.HEIGHT}")

        filter.keyword?.trim()?.takeIf { it.isNotEmpty() }?.let { kw ->
            clauses.add(
                "(${Media.DISPLAY_NAME} LIKE ? OR ${Media.BUCKET_NAME} LIKE ? OR ${Media.OCR_TEXT} LIKE ?)"
            )
            val like = "%$kw%"
            args.add(like); args.add(like); args.add(like)
        }

        val where = if (clauses.isEmpty()) "" else "WHERE " + clauses.joinToString(" AND ")
        return where to args.toTypedArray()
    }

    private fun toValues(item: IndexedMedia): ContentValues = ContentValues().apply {
        put(Media.MEDIA_ID, item.mediaId)
        put(Media.MEDIA_TYPE, item.type.name)
        put(Media.URI, item.uri.toString())
        put(Media.DISPLAY_NAME, item.displayName)
        put(Media.MIME_TYPE, item.mimeType)
        put(Media.SIZE_BYTES, item.sizeBytes)
        put(Media.WIDTH, item.width)
        put(Media.HEIGHT, item.height)
        put(Media.DURATION_MS, item.durationMs)
        put(Media.TAKEN_AT, item.takenAt)
        put(Media.BUCKET_ID, item.bucketId)
        put(Media.BUCKET_NAME, item.bucketName)
        put(Media.RELATIVE_PATH, item.relativePath)
        put(Media.TAGS, item.tags.joinToString(",") { it.name })
        put(Media.QUALITY, item.quality.joinToString(",") { it.name })
        put(Media.IS_SENSITIVE, if (item.isSensitive) 1 else 0)
        put(Media.OCR_TEXT, item.ocrText)
        put(Media.CONTENT_HASH, item.contentHash)
        put(Media.INDEXED_AT, item.indexedAt)
    }

    private fun Cursor.readAll(): List<IndexedMedia> {
        val list = ArrayList<IndexedMedia>(count)
        while (moveToNext()) list.add(toMedia())
        return list
    }

    private fun Cursor.toMedia(): IndexedMedia = IndexedMedia(
        mediaId = long(Media.MEDIA_ID),
        uri = Uri.parse(str(Media.URI)),
        type = if (str(Media.MEDIA_TYPE) == MediaType.VIDEO.name) MediaType.VIDEO else MediaType.IMAGE,
        displayName = str(Media.DISPLAY_NAME),
        mimeType = str(Media.MIME_TYPE),
        sizeBytes = long(Media.SIZE_BYTES),
        width = int(Media.WIDTH),
        height = int(Media.HEIGHT),
        durationMs = long(Media.DURATION_MS),
        takenAt = long(Media.TAKEN_AT),
        bucketId = str(Media.BUCKET_ID),
        bucketName = str(Media.BUCKET_NAME),
        relativePath = str(Media.RELATIVE_PATH),
        tags = enumNames(Media.TAGS).mapNotNull { MediaTag.fromName(it) }.toSet(),
        quality = enumNames(Media.QUALITY).mapNotNull { QualityFlag.fromName(it) }.toSet(),
        isSensitive = bool(Media.IS_SENSITIVE),
        ocrText = strOrNull(Media.OCR_TEXT),
        contentHash = strOrNull(Media.CONTENT_HASH),
        indexedAt = long(Media.INDEXED_AT)
    )
}
