package com.uoko.feature.appmanager.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.common.capability.LaunchResult
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.AppEntry
import com.uoko.core.data.repository.RecentOpen
import com.uoko.core.data.model.AppQuickFilter
import com.uoko.core.data.model.AppSortOption
import com.uoko.core.data.model.RiskLevel
import com.uoko.feature.appmanager.R
import com.uoko.core.data.model.StorageOverview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppSourceFilter(val label: String) {
    ALL("全部来源"),
    USER("用户安装"),
    SYSTEM("系统预装")
}

sealed interface AppLaunchEvent {
    data class RiskConfirm(val app: AppEntry) : AppLaunchEvent

    data class Result(val app: AppEntry, val result: LaunchResult) : AppLaunchEvent
}

data class AppManagerUiState(
    val apps: List<AppEntry> = emptyList(),
    val filter: AppQuickFilter = AppQuickFilter.ALL,
    val source: AppSourceFilter = AppSourceFilter.ALL,
    val sort: AppSortOption = AppSortOption.NAME,
    val keyword: String = "",
    val loading: Boolean = false,
    val totalCount: Int = 0,
    val userCount: Int = 0,
    val systemCount: Int = 0,
    val watchCount: Int = 0,
    val storage: StorageOverview = StorageOverview(),
    val failed: Boolean = false,
    val favorites: Set<String> = emptySet(),
    val recent: List<RecentOpen> = emptyList(),
    val favoritesExpanded: Boolean = true,
    val favoriteApps: List<AppEntry> = emptyList(),
    val recentApps: List<AppEntry> = emptyList()
) {
    val isEmpty: Boolean get() = !loading && !failed && apps.isEmpty()
}

class AppManagerViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(AppManagerUiState(loading = true))
    val state: StateFlow<AppManagerUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val events: SharedFlow<Int> = _events.asSharedFlow()

    private val _launchEvents = MutableSharedFlow<AppLaunchEvent>(extraBufferCapacity = 4)
    val launchEvents: SharedFlow<AppLaunchEvent> = _launchEvents.asSharedFlow()

    private var loadJob: Job? = null
    private var allApps: List<AppEntry> = emptyList()

    init {
        refreshLaunchState()
        reload(recollect = false)
    }

    fun refresh() {
        reload(recollect = true)
    }


    fun requestOpen(app: AppEntry) {
        viewModelScope.launch {
            if (app.riskLevel != RiskLevel.NORMAL) {
                _launchEvents.emit(AppLaunchEvent.RiskConfirm(app))
                return@launch
            }
            performLaunch(app)
        }
    }

    fun confirmLaunch(app: AppEntry) {
        viewModelScope.launch { performLaunch(app) }
    }

    fun retryOpen(app: AppEntry) {
        viewModelScope.launch {
            reload(recollect = true)
            performLaunch(app)
        }
    }

    private fun performLaunch(app: AppEntry) {
        val result = container.appSource.launchDetailed(app.packageName)
        if (result.success) {
            container.appLaunch.recordOpen(app.packageName)
            refreshLaunchState()
        }
        _launchEvents.tryEmit(AppLaunchEvent.Result(app, result))
    }

    fun toggleFavorite(packageName: String) {
        container.appLaunch.toggleFavorite(packageName)
        refreshLaunchState()
    }

    fun clearRecent() {
        container.appLaunch.clearRecent()
        refreshLaunchState()
    }

    fun toggleFavoritesExpanded() {
        _state.update { it.copy(favoritesExpanded = !it.favoritesExpanded) }
    }

    fun refreshLaunchState() {
        val fav = container.appLaunch.favorites()
        val rec = container.appLaunch.recent()
        _state.update {
            it.copy(
                favorites = fav,
                recent = rec,
                favoriteApps = allApps.filter { app -> app.packageName in fav },
                recentApps = rec.mapNotNull { r -> allApps.firstOrNull { it.packageName == r.packageName } }
            )
        }
    }

    fun setFilter(filter: AppQuickFilter) {
        if (_state.value.filter == filter) return
        _state.update { it.copy(filter = filter) }
        reload(recollect = false)
    }

    fun setSort(sort: AppSortOption) {
        if (_state.value.sort == sort) return
        _state.update { it.copy(sort = sort) }
        reload(recollect = false)
    }

    fun setSource(source: AppSourceFilter) {
        if (_state.value.source == source) return
        _state.update { it.copy(source = source) }
        reload(recollect = false)
    }

    fun setKeyword(keyword: String) {
        if (_state.value.keyword == keyword) return
        _state.update { it.copy(keyword = keyword) }
        reload(recollect = false)
    }

    private fun reload(recollect: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val result = runCatching {
                if (recollect) container.apps.snapshot() else container.apps.cached()
            }
            result.exceptionOrNull()?.let {
                _state.update { current -> current.copy(loading = false, failed = true) }
                _events.emit(R.string.appmanager_load_failed)
                return@launch
            }

            val all = result.getOrDefault(emptyList())
            allApps = all
            val current = _state.value
            val visible = runCatching {
                container.apps.list(
                    filter = current.filter,
                    sort = current.sort,
                    keyword = current.keyword
                )
            }.getOrDefault(all).filter { app ->
                when (current.source) {
                    AppSourceFilter.ALL -> true
                    AppSourceFilter.USER -> !app.info.isSystemApp
                    AppSourceFilter.SYSTEM -> app.info.isSystemApp
                }
            }

            val storage = runCatching { container.storage.overview() }
                .getOrDefault(current.storage)

            _state.update {
                it.copy(
                    apps = visible,
                    loading = false,
                    totalCount = all.size,
                    userCount = all.count { app -> !app.info.isSystemApp },
                    systemCount = all.count { app -> app.info.isSystemApp },
                    watchCount = all.count { app -> app.riskLevel != RiskLevel.NORMAL },
                    storage = storage,
                    failed = false
                )
            }
            refreshLaunchState()
        }
    }
}
