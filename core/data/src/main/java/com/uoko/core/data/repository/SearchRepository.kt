package com.uoko.core.data.repository

import com.uoko.core.data.db.dao.SearchHistoryDao
import com.uoko.core.data.model.AppEntry
import com.uoko.core.data.model.AppQuickFilter
import com.uoko.core.data.model.AppSortOption
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.MediaFilter
import com.uoko.core.data.model.MediaOrder
import com.uoko.core.data.model.QuickAction
import com.uoko.core.data.model.RelaxSuggestion
import com.uoko.core.data.model.SearchGroup
import com.uoko.core.data.model.SearchGroupType
import com.uoko.core.data.model.SearchQuery
import com.uoko.core.data.search.NaturalLanguageParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SearchRepository(
    private val parser: NaturalLanguageParser,
    private val mediaRepository: MediaIndexRepository,
    private val appRepository: AppRepository,
    private val historyDao: SearchHistoryDao
) {

    fun parse(raw: String): SearchQuery = parser.parse(raw)

    suspend fun search(query: SearchQuery): List<SearchGroup> = withContext(Dispatchers.IO) {
        val groups = mutableListOf<SearchGroup>()

        val media = if (query.wantsMedia) searchMedia(query) else emptyList()
        val apps = if (query.wantsApps) searchApps(query) else emptyList()

        if (media.isNotEmpty()) {
            groups.add(
                SearchGroup(
                    type = SearchGroupType.TOP,
                    title = "最相关",
                    subtitle = "按拍摄时间排序",
                    media = media.take(3)
                )
            )
            groups.add(
                SearchGroup(
                    type = SearchGroupType.MEDIA,
                    title = "图片与视频",
                    subtitle = "来源：本机相册索引 · ${media.size} 项",
                    media = media
                )
            )
        }

        if (apps.isNotEmpty()) {
            groups.add(
                SearchGroup(
                    type = SearchGroupType.APPS,
                    title = "应用",
                    subtitle = "来源：应用管家 · ${apps.size} 个",
                    apps = apps
                )
            )
        }

        val actions = buildActions(query)
        if (actions.isNotEmpty()) {
            groups.add(
                SearchGroup(
                    type = SearchGroupType.ACTIONS,
                    title = "可以继续做的事",
                    actions = actions
                )
            )
        }

        groups.add(
            SearchGroup(
                type = SearchGroupType.NOTE,
                title = "暂未覆盖的来源",
                notes = listOf(
                    "下载目录、录音转写与日历内容需要单独授权，首版暂未开通，不会用模糊结果冒充搜索命中。",
                    "人物、地点、物体的语义识别需要端侧模型，当前版本仅使用文件名与目录信息，识别不到时显示“无法确定”。"
                )
            )
        )

        groups
    }

    private suspend fun searchMedia(query: SearchQuery): List<IndexedMedia> {
        val albumIds = query.place?.let { place ->
            mediaRepository.albums()
                .filter { it.bucketName.contains(place, ignoreCase = true) }
                .map { it.bucketId }
        }.orEmpty()

        val keyword = query.keywords.firstOrNull() ?: query.place
        val filter = MediaFilter(
            mediaType = query.mediaType,
            fromTs = query.timeRange?.first,
            toTs = query.timeRange?.last,
            minSizeBytes = query.minSizeBytes,
            tags = query.tags,
            excludeTags = query.excludeTags,
            onlySensitive = query.onlySensitive,
            landscapeOnly = query.landscapeOnly,
            portraitOnly = query.portraitOnly,
            keyword = keyword,
            buckets = albumIds,
            limit = 400,
            order = MediaOrder.TAKEN_DESC
        )
        return mediaRepository.query(filter)
    }

    private suspend fun searchApps(query: SearchQuery): List<AppEntry> {
        val all = appRepository.list(AppQuickFilter.ALL, AppSortOption.NAME)
        val keywords = query.keywords
        return all.filter { app ->
            val matchesKeyword = keywords.isEmpty() || keywords.any { keyword ->
                app.appName.contains(keyword, ignoreCase = true) ||
                    app.packageName.contains(keyword, ignoreCase = true)
            }
            val matchesCategory = query.appCategory == null || app.category == query.appCategory
            val matchesPermission = query.permission == null ||
                app.sensitivePermissions.contains(query.permission)
            matchesKeyword && matchesCategory && matchesPermission
        }.take(50)
    }

    private fun buildActions(query: SearchQuery): List<QuickAction> = buildList {
        if (query.wantsApps) add(QuickAction.VIEW_APPS)
        add(QuickAction.OPEN_DUPLICATES)
        add(QuickAction.RECYCLE_BIN)
    }

    fun relaxations(query: SearchQuery): List<RelaxSuggestion> = buildList {
        query.timeRange?.let {
            add(RelaxSuggestion("不限时间", query.copy(timeRange = null, timeLabel = null)))
        }
        query.place?.let {
            add(RelaxSuggestion("不限地点", query.copy(place = null)))
        }
        if (query.tags.isNotEmpty()) {
            add(RelaxSuggestion("不限内容类型", query.copy(tags = emptySet())))
        }
        if (query.minSizeBytes != null) {
            add(RelaxSuggestion("不限文件大小", query.copy(minSizeBytes = null)))
        }
        if (query.excludeTags.isNotEmpty()) {
            add(RelaxSuggestion("包含截图", query.copy(excludeTags = emptySet())))
        }
        if (query.mediaType != null) {
            add(RelaxSuggestion("同时搜索视频与照片", query.copy(mediaType = null)))
        }
    }

    suspend fun recentSearches(): List<String> = withContext(Dispatchers.IO) { historyDao.recent() }

    suspend fun recordSearch(raw: String) = withContext(Dispatchers.IO) { historyDao.record(raw) }

    suspend fun clearHistory() = withContext(Dispatchers.IO) { historyDao.clear() }
}
