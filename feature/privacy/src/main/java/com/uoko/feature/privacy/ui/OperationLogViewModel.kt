package com.uoko.feature.privacy.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.OperationRecord
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OperationLogState(
    val records: List<OperationRecord> = emptyList(),
    val loading: Boolean = true
) {
    val isEmpty: Boolean get() = !loading && records.isEmpty()
}

class OperationLogViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(OperationLogState())
    val state: StateFlow<OperationLogState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val records = runCatching { container.operationLog.recent(200) }.getOrDefault(emptyList())
            _state.update { it.copy(records = records, loading = false) }
        }
    }

    fun clear() {
        viewModelScope.launch {
            runCatching { container.operationLog.clear() }
            _state.update { it.copy(records = emptyList()) }
            _events.emit("已清空操作记录")
        }
    }
}
