package com.uoko.core.data.source

import android.content.Context
import android.net.Uri
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.MediaTag
import com.uoko.core.data.model.QualityFlag
import com.uoko.feature.media.model.MediaItem
import com.uoko.feature.media.model.MediaQueryOptions
import com.uoko.feature.media.util.MediaStoreQueryHelper
import java.io.InputStream

class MediaSource(private val context: Context) {

    fun hasPermission(): Boolean = MediaStoreQueryHelper.hasPermission(context)

    fun requiredPermissions(): Array<String> = MediaStoreQueryHelper.getRequiredPermissions()

    fun queryAll(includeImages: Boolean = true, includeVideos: Boolean = true): List<MediaItem> =
        MediaStoreQueryHelper.queryAllMedia(
            context,
            MediaQueryOptions(includeImages = includeImages, includeVideos = includeVideos)
        )

    fun openStream(uri: Uri): InputStream? = runCatching {
        context.contentResolver.openInputStream(uri)
    }.getOrNull()

    fun exists(uri: Uri): Boolean = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    }.getOrDefault(false)

    fun toIndexed(
        item: MediaItem,
        tags: Set<MediaTag>,
        quality: Set<QualityFlag>,
        isSensitive: Boolean,
        ocrText: String? = null,
        contentHash: String? = null,
        indexedAt: Long = System.currentTimeMillis()
    ): IndexedMedia {
        val takenAt = when {
            item.dateModifiedSeconds > 0 -> item.dateModifiedSeconds * 1000L
            item.dateAddedSeconds > 0 -> item.dateAddedSeconds * 1000L
            else -> 0L
        }
        return IndexedMedia(
            mediaId = item.id,
            uri = item.contentUri,
            type = item.type,
            displayName = item.displayName,
            mimeType = item.mimeType,
            sizeBytes = item.sizeBytes,
            width = item.width,
            height = item.height,
            durationMs = item.durationMs,
            takenAt = takenAt,
            bucketId = item.bucketId,
            bucketName = item.bucketName,
            relativePath = item.relativePath,
            tags = tags,
            quality = quality,
            isSensitive = isSensitive,
            ocrText = ocrText,
            contentHash = contentHash,
            indexedAt = indexedAt
        )
    }
}
