package com.uoko.core.data.scan

import com.uoko.core.common.util.FormatUtils
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.model.DuplicateGroup
import com.uoko.core.data.model.DuplicateKind
import com.uoko.core.data.model.ExplainCode
import com.uoko.core.data.model.ExplainItem
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.QualityFlag

object DuplicateDetector {

    private const val BURST_WINDOW_MS = 3_000L
    private const val BURST_MAX_SPREAD_MS = 6_000L
    private const val SIZE_TOLERANCE = 0.25


    fun detect(all: List<IndexedMedia>): List<DuplicateGroup> {
        if (all.size < 2) return emptyList()

        val exactGroups = all
            .filter { !it.contentHash.isNullOrBlank() }
            .groupBy { it.contentHash!! }
            .filter { it.value.size > 1 }
            .map { (hash, members) -> buildExactGroup(hash, members) }

        val usedIds = exactGroups.flatMap { group -> group.members.map { it.mediaId } }.toSet()

        val burstGroups = all
            .asSequence()
            .filter { it.mediaId !in usedIds }
            .filter { it.takenAt > 0L }
            .groupBy { burstKey(it) }
            .filter { it.value.size > 1 }
            .mapNotNull { (key, members) -> buildBurstGroup(key, members) }

        return (exactGroups + burstGroups)
            .filter { it.reclaimableBytes > 0 && it.members.isNotEmpty() }
    }

    private fun buildExactGroup(hash: String, members: List<IndexedMedia>): DuplicateGroup {
        val keep = pickKeep(members)
        val total = members.sumOf { it.sizeBytes }
        val explain = buildList {
            add(ExplainItem(ExplainCode.IDENTICAL_CONTENT))
            add(ExplainItem(ExplainCode.KEEP_HIGHEST_RESOLUTION))
            if (keep.hasEdits) add(ExplainItem(ExplainCode.KEEP_NOT_FAVORITED))
            else add(ExplainItem(ExplainCode.NOT_FAVORITED))
        }
        return DuplicateGroup(
            groupId = "exact:$hash",
            kind = DuplicateKind.EXACT,
            members = members.sortedByDescending { it.pixelCount },
            keepMediaId = keep.mediaId,
            totalBytes = total,
            reclaimableBytes = (total - keep.sizeBytes).coerceAtLeast(0L),
            explain = explain,
            createdAt = System.currentTimeMillis()
        )
    }

    private fun buildBurstGroup(key: String, members: List<IndexedMedia>): DuplicateGroup? {
        val timestamps = members.map { it.takenAt }
        if (timestamps.max() - timestamps.min() > BURST_MAX_SPREAD_MS) return null

        val sizes = members.map { it.sizeBytes }.filter { it > 0 }
        if (sizes.size > 1) {
            val maxSize = sizes.max()
            val minSize = sizes.min()
            if (minSize == 0L || (maxSize - minSize).toDouble() / maxSize > SIZE_TOLERANCE) return null
        }

        val keep = pickKeep(members)
        val total = members.sumOf { it.sizeBytes }
        val reclaimable = (total - keep.sizeBytes).coerceAtLeast(0L)
        if (reclaimable <= 0L) return null

        val lowQuality = members.filter { it.mediaId != keep.mediaId }.any { candidate ->
            candidate.quality.contains(QualityFlag.BLURRY) ||
                candidate.quality.contains(QualityFlag.OVEREXPOSED)
        }

        return DuplicateGroup(
            groupId = "burst:$key",
            kind = if (lowQuality) DuplicateKind.LOW_QUALITY else DuplicateKind.BURST,
            members = members.sortedByDescending { it.pixelCount },
            keepMediaId = keep.mediaId,
            totalBytes = total,
            reclaimableBytes = reclaimable,
            explain = buildList {
                add(ExplainItem(ExplainCode.SAME_SIZE_AND_TIME))
                add(ExplainItem(ExplainCode.LOWER_RESOLUTION_VERSION))
                if (lowQuality) add(ExplainItem(ExplainCode.LOW_QUALITY_VERSION))
                add(ExplainItem(ExplainCode.KEEP_HIGHEST_RESOLUTION))
            },
            createdAt = System.currentTimeMillis()
        )
    }

    private fun burstKey(media: IndexedMedia): String {
        val timeBucket = media.takenAt / BURST_WINDOW_MS
        val aspect = if (media.height > 0) ((media.width.toFloat() / media.height) * 20).toInt() else 0
        return "${media.bucketId}|$timeBucket|$aspect"
    }

    private fun pickKeep(members: List<IndexedMedia>): IndexedMedia =
        members.maxWithOrNull(
            compareBy<IndexedMedia> { if (it.hasEdits) 1 else 0 }
                .thenBy { it.pixelCount }
                .thenBy { it.sizeBytes }
                .thenBy { -it.takenAt }
        ) ?: members.first()
}
