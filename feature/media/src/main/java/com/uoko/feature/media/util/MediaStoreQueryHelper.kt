package com.uoko.feature.media.util

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.uoko.core.common.util.AppLogger
import com.uoko.core.common.util.AsyncExecutor
import com.uoko.core.common.util.PermissionUtils
import com.uoko.feature.media.R
import com.uoko.feature.media.model.MediaAlbum
import com.uoko.feature.media.model.MediaItem
import com.uoko.feature.media.model.MediaQueryOptions
import com.uoko.feature.media.model.MediaType

object MediaStoreQueryHelper {

    private const val TAG = "MediaStoreQueryHelper"

    fun hasPermission(
        context: Context,
        includeImages: Boolean = true,
        includeVideos: Boolean = true
    ): Boolean {
        return PermissionUtils.hasMediaReadPermission(context, includeImages, includeVideos)
    }

    fun getRequiredPermissions(
        includeImages: Boolean = true,
        includeVideos: Boolean = true
    ): Array<String> {
        return PermissionUtils.getMediaReadPermissions(includeImages, includeVideos)
    }

    fun queryAllImages(
        context: Context,
        bucketId: String? = null,
        minSizeBytes: Long = 0L
    ): List<MediaItem> {
        return queryMediaByType(
            context = context,
            type = MediaType.IMAGE,
            bucketId = bucketId,
            minSizeBytes = minSizeBytes
        )
    }

    fun queryAllVideos(
        context: Context,
        bucketId: String? = null,
        minSizeBytes: Long = 0L
    ): List<MediaItem> {
        return queryMediaByType(
            context = context,
            type = MediaType.VIDEO,
            bucketId = bucketId,
            minSizeBytes = minSizeBytes
        )
    }

    fun queryAllMedia(
        context: Context,
        options: MediaQueryOptions = MediaQueryOptions()
    ): List<MediaItem> {
        val list = mutableListOf<MediaItem>()
        if (options.includeImages) {
            list.addAll(
                queryAllImages(
                    context = context,
                    bucketId = options.bucketId,
                    minSizeBytes = options.minSizeBytes
                )
            )
        }
        if (options.includeVideos) {
            list.addAll(
                queryAllVideos(
                    context = context,
                    bucketId = options.bucketId,
                    minSizeBytes = options.minSizeBytes
                )
            )
        }
        val sorted = list.sortedByDescending { it.dateModifiedSeconds }
        return if (options.limit != null && options.limit > 0) {
            sorted.take(options.limit)
        } else {
            sorted
        }
    }

    fun queryAllMediaAsync(
        context: Context,
        options: MediaQueryOptions = MediaQueryOptions(),
        onSuccess: (List<MediaItem>) -> Unit,
        onError: ((Throwable) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        AsyncExecutor.execute(
            backgroundTask = { queryAllMedia(appContext, options) },
            onSuccess = onSuccess,
            onError = onError
        )
    }

    fun queryAlbums(
        context: Context,
        options: MediaQueryOptions = MediaQueryOptions()
    ): List<MediaAlbum> {
        val allItems = queryAllMedia(context, options)
        return allItems
            .groupBy { it.bucketId }
            .mapNotNull { (bucketId, items) ->
                val first = items.firstOrNull() ?: return@mapNotNull null
                MediaAlbum(
                    bucketId = bucketId,
                    bucketName = first.bucketName.ifBlank {
                        context.getString(R.string.media_album_uncategorized)
                    },
                    coverUri = first.contentUri,
                    itemCount = items.size,
                    items = items
                )
            }
            .sortedByDescending { it.itemCount }
    }

    fun queryAlbumsAsync(
        context: Context,
        options: MediaQueryOptions = MediaQueryOptions(),
        onSuccess: (List<MediaAlbum>) -> Unit,
        onError: ((Throwable) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        AsyncExecutor.execute(
            backgroundTask = { queryAlbums(appContext, options) },
            onSuccess = onSuccess,
            onError = onError
        )
    }

    private fun queryMediaByType(
        context: Context,
        type: MediaType,
        bucketId: String?,
        minSizeBytes: Long
    ): List<MediaItem> {
        val collectionUri: Uri = when (type) {
            MediaType.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            MediaType.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.BUCKET_ID)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            if (type == MediaType.VIDEO) {
                add(MediaStore.Video.Media.DURATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.MediaColumns.DATA)
            }
        }.toTypedArray()

        val selectionClauses = mutableListOf<String>()
        val selectionArgs = mutableListOf<String>()

        if (minSizeBytes > 0L) {
            selectionClauses.add("${MediaStore.MediaColumns.SIZE} >= ?")
            selectionArgs.add(minSizeBytes.toString())
        }
        if (!bucketId.isNullOrBlank()) {
            selectionClauses.add("${MediaStore.MediaColumns.BUCKET_ID} = ?")
            selectionArgs.add(bucketId)
        }

        val selection = selectionClauses.takeIf { it.isNotEmpty() }?.joinToString(" AND ")
        val args = selectionArgs.takeIf { it.isNotEmpty() }?.toTypedArray()
        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"

        val results = mutableListOf<MediaItem>()
        runCatching {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                args,
                sortOrder
            )?.use { cursor ->
                parseCursor(cursor, collectionUri, type, results)
            }
        }.onFailure {
            AppLogger.e(TAG, "Failed to query $type from MediaStore", it)
        }
        return results
    }

    private fun parseCursor(
        cursor: Cursor,
        collectionUri: Uri,
        type: MediaType,
        outList: MutableList<MediaItem>
    ) {
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
        val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
        val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
        val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
        val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
        val addedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
        val modifiedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
        val bucketIdCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_ID)
        val bucketNameCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        val durationCol = if (type == MediaType.VIDEO) {
            cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
        } else {
            -1
        }
        val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
        }

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val contentUri = ContentUris.withAppendedId(collectionUri, id)
            outList.add(
                MediaItem(
                    id = id,
                    contentUri = contentUri,
                    type = type,
                    displayName = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else "",
                    mimeType = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else "",
                    sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                    width = if (widthCol >= 0) cursor.getInt(widthCol) else 0,
                    height = if (heightCol >= 0) cursor.getInt(heightCol) else 0,
                    durationMs = if (durationCol >= 0) cursor.getLong(durationCol) else 0L,
                    dateAddedSeconds = if (addedCol >= 0) cursor.getLong(addedCol) else 0L,
                    dateModifiedSeconds = if (modifiedCol >= 0) cursor.getLong(modifiedCol) else 0L,
                    bucketId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol).orEmpty() else "",
                    bucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol).orEmpty() else "",
                    relativePath = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else ""
                )
            )
        }
    }
}
