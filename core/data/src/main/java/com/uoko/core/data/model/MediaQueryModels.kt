package com.uoko.core.data.model

import android.net.Uri
import com.uoko.feature.media.model.MediaType

data class MediaFilter(
    val mediaType: MediaType? = null,
    val bucketId: String? = null,
    val fromTs: Long? = null,
    val toTs: Long? = null,
    val minSizeBytes: Long? = null,
    val tags: Set<MediaTag> = emptySet(),
    val excludeTags: Set<MediaTag> = emptySet(),
    val onlySensitive: Boolean? = null,
    val landscapeOnly: Boolean = false,
    val portraitOnly: Boolean = false,
    val keyword: String? = null,
    val buckets: List<String> = emptyList(),
    val ids: List<Long> = emptyList(),
    val limit: Int? = null,
    val order: MediaOrder = MediaOrder.TAKEN_DESC
)

enum class MediaOrder {
    TAKEN_DESC,
    SIZE_DESC,
    DURATION_DESC,
    NAME_ASC
}

data class AlbumSummary(
    val bucketId: String,
    val bucketName: String,
    val coverUri: Uri?,
    val count: Int,
    val latestAt: Long,
    val isSensitiveHeavy: Boolean = false
)
