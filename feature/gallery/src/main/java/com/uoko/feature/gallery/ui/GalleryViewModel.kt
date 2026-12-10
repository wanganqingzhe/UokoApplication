package com.uoko.feature.gallery.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.AlbumSummary
import com.uoko.core.data.model.DuplicateGroup
import com.uoko.core.data.model.IndexStats
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.MediaFilter
import com.uoko.core.data.model.MediaOrder
import com.uoko.core.data.model.MediaTag
import com.uoko.core.data.model.ScanState
import com.uoko.core.data.model.ScanStatus
import com.uoko.feature.media.model.MediaType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class GalleryTab(val labelRes: Int) {
    ALL(com.uoko.feature.gallery.R.string.gallery_tab_all),
    DUPLICATES(com.uoko.feature.gallery.R.string.gallery_tab_duplicates),
    SCREENSHOTS(com.uoko.feature.gallery.R.string.gallery_tab_screenshots),
    SENSITIVE(com.uoko.feature.gallery.R.string.gallery_tab_sensitive),
    VIDEOS(com.uoko.feature.gallery.R.string.gallery_tab_videos),
    ALBUMS(com.uoko.feature.gallery.R.string.gallery_tab_albums)
}

data class GalleryUiState(
    val tab: GalleryTab = GalleryTab.ALL,
    val loading: Boolean = false,
    val hasPermission: Boolean = false,
    val stats: IndexStats = IndexStats(),
    val scan: ScanState = ScanState(),
    val media: List<IndexedMedia> = emptyList(),
    val duplicates: List<DuplicateGroup> = emptyList(),
    val albums: List<AlbumSummary> = emptyList(),
    val lastIndexedLabel: String = ""
) {
    val hasIndex: Boolean get() = stats.mediaCount > 0

    val isScanning: Boolean get() = scan.status == ScanStatus.SCANNING

    val showPermissionCard: Boolean get() = !hasPermission

    val showScanError: Boolean get() = scan.status == ScanStatus.FAILED

    val showEmpty: Boolean
        get() = hasPermission && !loading && !showScanError && when (tab) {
            GalleryTab.DUPLICATES -> duplicates.isEmpty()
            GalleryTab.ALBUMS -> albums.isEmpty()
            else -> media.isEmpty()
        }
}

class GalleryViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(GalleryUiState())
    val state: StateFlow<GalleryUiState> = _state.asStateFlow()

    private var lastCompletedAt: Long = -1L

    init {
        observeScan()
        refresh()
    }

    private fun observeScan() {
        viewModelScope.launch {
            container.scanner.state.collect { scan ->
                _state.update { it.copy(scan = scan) }
                if (scan.status == ScanStatus.COMPLETED && scan.finishedAt != lastCompletedAt) {
                    lastCompletedAt = scan.finishedAt
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val hasPermission = container.mediaSource.hasPermission()
            val stats = container.mediaIndex.stats()
            val lastScan = container.settings.current.lastScanAt
            _state.update {
                it.copy(
                    hasPermission = hasPermission,
                    stats = stats,
                    lastIndexedLabel = lastScan.takeIf { value -> value > 0 }
                        ?.let { value -> TimeUtils.relativeTimeLabel(value) }
                        .orEmpty()
                )
            }
            loadTab(_state.value.tab)
        }
    }

    fun selectTab(tab: GalleryTab) {
        if (_state.value.tab == tab) return
        _state.update { it.copy(tab = tab, media = emptyList(), duplicates = emptyList(), albums = emptyList()) }
        loadTab(tab)
    }

    private fun loadTab(tab: GalleryTab) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            when (tab) {
                GalleryTab.DUPLICATES -> {
                    val groups = container.duplicates.groups()
                    _state.update { it.copy(duplicates = groups, loading = false) }
                }
                GalleryTab.ALBUMS -> {
                    val albums = container.mediaIndex.albums()
                    _state.update { it.copy(albums = albums, loading = false) }
                }
                else -> {
                    val filter = when (tab) {
                        GalleryTab.ALL -> MediaFilter(limit = 600, order = MediaOrder.TAKEN_DESC)
                        GalleryTab.SCREENSHOTS -> MediaFilter(
                            tags = setOf(MediaTag.SCREENSHOT),
                            limit = 400,
                            order = MediaOrder.TAKEN_DESC
                        )
                        GalleryTab.SENSITIVE -> MediaFilter(
                            onlySensitive = true,
                            limit = 400,
                            order = MediaOrder.TAKEN_DESC
                        )
                        GalleryTab.VIDEOS -> MediaFilter(
                            mediaType = MediaType.VIDEO,
                            limit = 400,
                            order = MediaOrder.SIZE_DESC
                        )
                        else -> MediaFilter(limit = 600)
                    }
                    val media = container.mediaIndex.query(filter)
                    _state.update { it.copy(media = media, loading = false) }
                }
            }
        }
    }

    fun startScan() = container.scanner.start(force = true)

    fun pauseScan() = container.scanner.pause()

    fun dismissGroup(groupId: String) {
        viewModelScope.launch {
            container.duplicates.dismiss(groupId)
            loadTab(GalleryTab.DUPLICATES)
        }
    }

    fun setPermissionState(granted: Boolean) {
        _state.update { it.copy(hasPermission = granted) }
        if (granted) refresh()
    }
}
