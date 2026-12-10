package com.uoko.feature.home.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.ScanStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var lastCompletedAt: Long = -1L

    init {
        observeScanState()
        refresh()
    }

    private fun observeScanState() {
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
            val groups = runCatching { container.duplicates.activeGroupCountBlocking() }.getOrDefault(0)
            val apps = runCatching { container.privacy.appCount() }.getOrDefault(0)

            _state.update {
                it.copy(
                    loading = false,
                    hasMediaPermission = hasPermission,
                    mediaCount = stats.mediaCount,
                    duplicateGroupCount = groups,
                    appCount = apps,
                    lastIndexedAt = container.settings.current.lastScanAt
                )
            }
        }
    }

    fun startScan(force: Boolean = true) = container.scanner.start(force)

    fun pauseScan() = container.scanner.pause()

    fun resumeScan() = container.scanner.resume()

    fun setMediaPermissionGranted(granted: Boolean) {
        _state.update { it.copy(hasMediaPermission = granted) }
        if (granted) refresh()
    }
}
