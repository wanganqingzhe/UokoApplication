package com.uoko.feature.gallery.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.TrashEntry
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RecycleBinState(
    val entries: List<TrashEntry> = emptyList(),
    val totalBytes: Long = 0L,
    val loading: Boolean = true
) {
    val isEmpty: Boolean get() = !loading && entries.isEmpty()
}

class RecycleBinViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(RecycleBinState())
    val state: StateFlow<RecycleBinState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun load() {
        viewModelScope.launch {
            val entries = container.trash.entries()
            _state.update {
                it.copy(
                    entries = entries,
                    totalBytes = entries.sumOf { entry -> entry.sizeBytes },
                    loading = false
                )
            }
        }
    }

    fun restore(trashId: Long) {
        viewModelScope.launch {
            val restored = container.trash.restore(trashId)
            _events.emit(if (restored) "已恢复到原相册" else "恢复失败，原文件可能已不在")
            load()
        }
    }

    fun purge(trashId: Long) {
        viewModelScope.launch {
            val purged = container.trash.purge(trashId)
            _events.emit(if (purged) "已永久删除" else "删除失败，请稍后重试")
            load()
        }
    }
}
