package com.uoko.core.data.model

import com.uoko.feature.media.model.MediaType

enum class QuickAction(val title: String, val subtitle: String) {
    OPEN_DUPLICATES("整理重复内容", "只保留最完整的一份"),
    VIEW_APPS("查看全部应用", "按名称、分类与占用排序"),
    SCAN_MEDIA("建立媒体索引", "仅在本机扫描照片与视频"),
    RECYCLE_BIN("回收站", "清理后的内容仍可恢复")
}

enum class FilterKind {
    TIME,
    PLACE,
    MEDIA_TYPE,
    TAG,
    SIZE,
    ORIENTATION,
    EXCLUDE,
    APP_CATEGORY,
    PERMISSION
}

data class SearchChip(
    val kind: FilterKind,
    val label: String,
    val value: String? = null
)

data class SearchQuery(
    val raw: String = "",
    val keywords: List<String> = emptyList(),
    val timeRange: LongRange? = null,
    val timeLabel: String? = null,
    val place: String? = null,
    val mediaType: MediaType? = null,
    val tags: Set<MediaTag> = emptySet(),
    val excludeTags: Set<MediaTag> = emptySet(),
    val onlySensitive: Boolean? = null,
    val minSizeBytes: Long? = null,
    val landscapeOnly: Boolean = false,
    val portraitOnly: Boolean = false,
    val appCategory: AppCategory? = null,
    val permission: SensitivePermission? = null,
    val wantsApps: Boolean = false,
    val wantsMedia: Boolean = false,
    val unparsed: List<String> = emptyList()
) {
    val isEmpty: Boolean
        get() = raw.isBlank()

    val hasStructuredFilter: Boolean
        get() = timeRange != null || place != null || mediaType != null || tags.isNotEmpty() ||
            onlySensitive != null || minSizeBytes != null || landscapeOnly || portraitOnly ||
            appCategory != null || permission != null

    val chips: List<SearchChip>
        get() = buildList {
            timeLabel?.let { add(SearchChip(FilterKind.TIME, it)) }
            place?.let { add(SearchChip(FilterKind.PLACE, it)) }
            mediaType?.let {
                add(SearchChip(FilterKind.MEDIA_TYPE, if (it == MediaType.VIDEO) "视频" else "照片"))
            }
            tags.forEach { add(SearchChip(FilterKind.TAG, it.label, it.name)) }
            excludeTags.forEach { add(SearchChip(FilterKind.EXCLUDE, "排除${it.label}", it.name)) }
            minSizeBytes?.let {
                add(SearchChip(FilterKind.SIZE, "大于 ${com.uoko.core.common.util.FormatUtils.formatFileSize(it)}"))
            }
            if (landscapeOnly) add(SearchChip(FilterKind.ORIENTATION, "横屏"))
            if (portraitOnly) add(SearchChip(FilterKind.ORIENTATION, "竖屏"))
            onlySensitive?.let { add(SearchChip(FilterKind.TAG, "含敏感内容")) }
            appCategory?.let { add(SearchChip(FilterKind.APP_CATEGORY, it.label, it.name)) }
            permission?.let { add(SearchChip(FilterKind.PERMISSION, "${it.label}权限", it.name)) }
        }

    fun without(chip: SearchChip): SearchQuery = when (chip.kind) {
        FilterKind.TIME -> copy(timeRange = null, timeLabel = null)
        FilterKind.PLACE -> copy(place = null)
        FilterKind.MEDIA_TYPE -> copy(mediaType = null)
        FilterKind.TAG -> if (chip.value == null) {
            copy(onlySensitive = null)
        } else {
            copy(tags = tags - (MediaTag.fromName(chip.value) ?: MediaTag.UNKNOWN))
        }
        FilterKind.EXCLUDE -> copy(
            excludeTags = excludeTags - (chip.value?.let { MediaTag.fromName(it) } ?: MediaTag.UNKNOWN)
        )
        FilterKind.SIZE -> copy(minSizeBytes = null)
        FilterKind.ORIENTATION -> copy(landscapeOnly = false, portraitOnly = false)
        FilterKind.APP_CATEGORY -> copy(appCategory = null)
        FilterKind.PERMISSION -> copy(permission = null)
    }
}

enum class SearchGroupType {
    TOP,
    MEDIA,
    APPS,
    ACTIONS,
    NOTE
}

data class SearchGroup(
    val type: SearchGroupType,
    val title: String,
    val subtitle: String? = null,
    val media: List<IndexedMedia> = emptyList(),
    val apps: List<AppEntry> = emptyList(),
    val actions: List<QuickAction> = emptyList(),
    val notes: List<String> = emptyList()
) {
    val isEmpty: Boolean
        get() = media.isEmpty() && apps.isEmpty() && actions.isEmpty() && notes.isEmpty()
}

data class RelaxSuggestion(
    val label: String,
    val query: SearchQuery
)
