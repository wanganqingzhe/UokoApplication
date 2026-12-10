package com.uoko.feature.gallery.ui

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

data class CleanupResultState(
    val batchId: String = "",
    val count: Int = 0,
    val freedBytes: Long = 0L,
    val days: Int = 30,
    val loading: Boolean = true,
    val undone: Boolean = false
)

class CleanupResultViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(CleanupResultState())
    val state: StateFlow<CleanupResultState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun load(batchId: String) {
        viewModelScope.launch {
            val entries = container.trash.entriesOfBatch(batchId)
            _state.update {
                it.copy(
                    batchId = batchId,
                    count = entries.size,
                    freedBytes = entries.sumOf { entry -> entry.sizeBytes },
                    days = container.settings.current.trashRetentionDays,
                    loading = false
                )
            }
        }
    }

    fun undo() {
        val batchId = _state.value.batchId
        if (batchId.isBlank()) return
        viewModelScope.launch {
            val restored = container.trash.restoreBatch(batchId)
            _state.update { it.copy(undone = true, count = (_state.value.count - restored).coerceAtLeast(0)) }
            _events.emit(if (restored > 0) "已恢复 $restored 项到原相册" else "没能恢复，可能已超过保留期")
        }
    }
}
