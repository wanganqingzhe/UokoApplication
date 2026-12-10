package com.uoko.feature.settings.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val loading: Boolean = true,
    val scanOnChargingOnly: Boolean = true,
    val scanOnWifiOnly: Boolean = true,
    val logCount: Int = 0,
    val searchHistoryCount: Int = 0,
    val versionLabel: String = ""
)

class SettingsViewModel(
    private val context: Context,
    private val container: AppContainer
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            container.settings.state.collect { snapshot ->
                _state.update {
                    it.copy(
                        scanOnChargingOnly = snapshot.scanOnChargingOnly,
                        scanOnWifiOnly = snapshot.scanOnWifiOnly
                    )
                }
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val logCount = runCatching { container.operationLog.count() }.getOrDefault(0)
            val historyCount = runCatching { container.search.recentSearches().size }.getOrDefault(0)
            _state.update {
                it.copy(
                    loading = false,
                    logCount = logCount,
                    searchHistoryCount = historyCount,
                    versionLabel = appVersion()
                )
            }
        }
    }

    fun setScanOnChargingOnly(enabled: Boolean) = container.settings.setScanOnChargingOnly(enabled)

    fun setScanOnWifiOnly(enabled: Boolean) = container.settings.setScanOnWifiOnly(enabled)

    fun clearSearchHistory() {
        viewModelScope.launch {
            runCatching { container.search.clearHistory() }
                .onFailure { _events.emit("清空搜索历史失败，请稍后重试") }
            _events.emit("已清空本地搜索历史")
            refresh()
        }
    }

    fun clearOperationLog() {
        viewModelScope.launch {
            runCatching { container.operationLog.clear() }
                .onFailure { _events.emit("清空操作记录失败，请稍后重试") }
            _events.emit("已清空本地操作记录")
            refresh()
        }
    }

    private fun appVersion(): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "v${info.versionName}"
    }.getOrDefault("版本未知")
}
