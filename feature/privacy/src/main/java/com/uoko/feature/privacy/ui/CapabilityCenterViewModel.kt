package com.uoko.feature.privacy.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.repository.AutomationRule
import com.uoko.core.data.repository.DomainRule
import com.uoko.core.data.repository.IndexSourceKey
import com.uoko.feature.privacy.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CapabilityCenterUiState(
    val loading: Boolean = true,
    val excludedApps: List<String> = emptyList(),
    val notifPaused: Boolean = false,
    val domainRules: List<DomainRule> = emptyList(),
    val automationRules: List<AutomationRule> = emptyList(),
    val indexSources: Map<IndexSourceKey, Boolean> = emptyMap()
)

class CapabilityCenterViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.capabilityRules

    private val _state = MutableStateFlow(CapabilityCenterUiState())
    val state: StateFlow<CapabilityCenterUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val events: SharedFlow<Int> = _events.asSharedFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                CapabilityCenterUiState(
                    loading = false,
                    excludedApps = repo.excludedApps(),
                    notifPaused = repo.notificationsPaused(),
                    domainRules = repo.domainRules(),
                    automationRules = repo.automationRules(),
                    indexSources = IndexSourceKey.entries.associateWith { repo.indexSourceEnabled(it) }
                )
            }
            _state.value = snapshot
        }
    }

    private fun mutate(block: () -> Int) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) { runCatching { block() }.getOrDefault(0) }
            refresh()
            if (message != 0) _events.tryEmit(message)
        }
    }

    fun addExcludedApp(pkg: String) = mutate {
        val before = repo.excludedApps().size
        repo.addExcludedApp(pkg)
        if (repo.excludedApps().size > before) R.string.cc_rule_saved else R.string.cc_f09_invalid
    }

    fun removeExcludedApp(pkg: String) = mutate {
        repo.removeExcludedApp(pkg)
        R.string.cc_rule_removed
    }

    fun setNotifPaused(value: Boolean) = mutate {
        repo.setNotificationsPaused(value)
        R.string.cc_rule_saved
    }

    fun addDomainRule(domain: String, allow: Boolean) = mutate {
        if (repo.addDomainRule(domain, allow) != null) R.string.cc_rule_saved
        else R.string.cc_f09_invalid
    }

    fun toggleDomainRule(id: String) = mutate {
        repo.toggleDomainRule(id)
        R.string.cc_rule_saved
    }

    fun removeDomainRule(id: String) = mutate {
        repo.removeDomainRule(id)
        R.string.cc_rule_removed
    }

    fun clearDomainRules() = mutate {
        repo.clearDomainRules()
        R.string.cc_rule_cleared
    }

    fun addAutomationRule(trigger: String, condition: String, action: String) = mutate {
        if (repo.addAutomationRule(trigger, condition, action) != null) R.string.cc_rule_saved
        else R.string.cc_f10_invalid
    }

    fun toggleAutomationRule(id: String) = mutate {
        repo.toggleAutomationRule(id)
        R.string.cc_rule_saved
    }

    fun removeAutomationRule(id: String) = mutate {
        repo.removeAutomationRule(id)
        R.string.cc_rule_removed
    }

    fun setIndexSource(key: IndexSourceKey, enabled: Boolean) = mutate {
        repo.setIndexSourceEnabled(key, enabled)
        R.string.cc_rule_saved
    }

    fun clearIndexSource(key: IndexSourceKey) = mutate {
        repo.clearIndexSource(key)
        0
    }
}
