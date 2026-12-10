package com.uoko.feature.media.model

import android.net.Uri

enum class MediaType {
    IMAGE,
    VIDEO
}

data class MediaItem(
    val id: Long,
    val contentUri: Uri,
    val type: MediaType,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val dateAddedSeconds: Long,
    val dateModifiedSeconds: Long,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String
)

data class MediaAlbum(
    val bucketId: String,
    val bucketName: String,
    val coverUri: Uri,
    val itemCount: Int,
    val items: List<MediaItem>
)

data class MediaQueryOptions(
    val includeImages: Boolean = true,
    val includeVideos: Boolean = true,
    val bucketId: String? = null,
    val minSizeBytes: Long = 0L,
    val limit: Int? = null
)
