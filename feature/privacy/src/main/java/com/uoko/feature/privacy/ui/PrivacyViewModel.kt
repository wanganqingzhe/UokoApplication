package com.uoko.feature.privacy.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.Capability
import com.uoko.core.data.model.CapabilityState
import com.uoko.core.data.model.IndexStats
import com.uoko.core.data.model.ScanStatus
import com.uoko.feature.privacy.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PrivacyUiState(
    val capabilities: List<CapabilityState> = emptyList(),
    val indexStats: IndexStats = IndexStats(),
    val trashCount: Int = 0,
    val trashBytes: Long = 0L,
    val logCount: Int = 0,
    val vaultCount: Int = 0,
    val maskSensitive: Boolean = true,
    val scanStatus: ScanStatus = ScanStatus.IDLE,
    val loading: Boolean = true
) {
    val hasIndex: Boolean get() = indexStats.hasIndex

    val canToggleScan: Boolean
        get() = scanStatus == ScanStatus.SCANNING || scanStatus == ScanStatus.PAUSED

    val isScanRunning: Boolean get() = scanStatus == ScanStatus.SCANNING
}

class PrivacyViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(PrivacyUiState())
    val state: StateFlow<PrivacyUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val events: SharedFlow<Int> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            container.privacy.settingsState.collect { snapshot ->
                _state.update { it.copy(maskSensitive = snapshot.sensitiveMaskEnabled) }
            }
        }
        viewModelScope.launch {
            container.scanner.state.collect { scan ->
                _state.update { it.copy(scanStatus = scan.status) }
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val privacy = container.privacy
            val capabilities = runCatching { privacy.capabilities() }.getOrDefault(emptyList())
            val stats = runCatching { privacy.indexStats() }.getOrDefault(IndexStats())
            val trashCount = runCatching { privacy.trashCount() }.getOrDefault(0)
            val trashBytes = runCatching { privacy.trashBytes() }.getOrDefault(0L)
            val logCount = runCatching { privacy.operationCount() }.getOrDefault(0)
            val vaultCount = withContext(Dispatchers.IO) {
                runCatching { container.vault.entries().size }.getOrDefault(0)
            }

            _state.update {
                it.copy(
                    capabilities = capabilities,
                    indexStats = stats,
                    trashCount = trashCount,
                    trashBytes = trashBytes,
                    logCount = logCount,
                    vaultCount = vaultCount,
                    loading = false
                )
            }
        }
    }

    fun clearVault() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching { container.vault.clearAll() }.getOrDefault(0)
            }
            _events.emit(if (count > 0) R.string.vault_clear_ok else R.string.vault_clear_empty)
            refresh()
        }
    }

    fun deleteIndex() {
        viewModelScope.launch {
            runCatching { container.privacy.deleteIndex() }
                .onFailure { _events.emit(R.string.privacy_index_delete_failed) }
            _events.emit(R.string.privacy_index_deleted)
            refresh()
        }
    }

    fun clearOperationLog() {
        viewModelScope.launch {
            runCatching { container.privacy.clearOperationLog() }
            _events.emit(R.string.privacy_log_cleared)
            refresh()
        }
    }

    fun toggleScan() {
        if (_state.value.isScanRunning) container.scanner.pause() else container.scanner.resume()
    }

    fun setSensitiveMask(enabled: Boolean) = container.privacy.setSensitiveMaskEnabled(enabled)

    fun manage(capability: Capability) {
        when (capability) {
            Capability.USAGE_ACCESS -> container.privacy.openUsageAccessSettings()
            Capability.MEDIA -> container.privacy.openMediaPermissionSettings()
            Capability.APP_LIST -> container.privacy.openAppSettings()
        }
    }
}
