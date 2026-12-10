package com.uoko.feature.appmanager.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.feature.appmanager.R
import com.uoko.core.data.AppContainer
import com.uoko.core.common.capability.LaunchResult
import com.uoko.core.data.model.AppEntry
import com.uoko.core.data.model.RiskLevel
import com.uoko.core.data.model.SensitivePermission
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppDetailState(
    val app: AppEntry? = null,
    val sensitivePermissions: List<SensitivePermission> = emptyList(),
    val loading: Boolean = true
)

sealed interface AppDetailEvent {
    data class Message(@StringRes val resId: Int) : AppDetailEvent

    data class StartIntent(val intent: android.content.Intent) : AppDetailEvent

    data object UninstallBlocked : AppDetailEvent

    data class LaunchResultEvent(val result: LaunchResult) : AppDetailEvent

    data class RiskConfirm(val app: AppEntry) : AppDetailEvent
}

class AppDetailViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(AppDetailState())
    val state: StateFlow<AppDetailState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<AppDetailEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<AppDetailEvent> = _events.asSharedFlow()

    fun load(packageName: String) {
        viewModelScope.launch {
            val app = container.apps.byPackage(packageName)
            _state.update {
                it.copy(app = app, sensitivePermissions = app?.sensitivePermissions.orEmpty(), loading = false)
            }
        }
    }

    fun openApp() {
        val app = _state.value.app ?: return
        if (app.riskLevel != RiskLevel.NORMAL) {
            _events.tryEmit(AppDetailEvent.RiskConfirm(app))
            return
        }
        performLaunch(app)
    }

    fun confirmLaunch(app: AppEntry) = performLaunch(app)

    private fun performLaunch(app: AppEntry) {
        val result = container.appSource.launchDetailed(app.packageName)
        if (result.success) container.appLaunch.recordOpen(app.packageName)
        _events.tryEmit(AppDetailEvent.LaunchResultEvent(result))
    }

    fun openSystemSettings() {
        val app = _state.value.app ?: return
        viewModelScope.launch { container.appSource.openAppSettings(app.packageName) }
    }

    fun requestUninstall() {
        val app = _state.value.app ?: return
        if (app.info.isSystemApp) {
            _events.tryEmit(AppDetailEvent.UninstallBlocked)
            return
        }
        _events.tryEmit(AppDetailEvent.StartIntent(container.appSource.uninstallIntent(app.packageName)))
    }
}
