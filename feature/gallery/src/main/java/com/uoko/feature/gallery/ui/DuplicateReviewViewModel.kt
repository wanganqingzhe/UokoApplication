package com.uoko.feature.gallery.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.DuplicateGroup
import com.uoko.feature.gallery.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DuplicateReviewState(
    val group: DuplicateGroup? = null,
    val selected: Set<Long> = emptySet(),
    val busy: Boolean = false
) {
    val selectedCount: Int get() = selected.size

    val selectedBytes: Long
        get() = group?.members.orEmpty().filter { selected.contains(it.mediaId) }.sumOf { it.sizeBytes }

    fun removable(mediaId: Long): Boolean = group?.keepMediaId != mediaId
}

sealed interface DuplicateReviewEvent {
    data class ConsentRequired(
        val intentSender: android.content.IntentSender,
        val batchId: String
    ) : DuplicateReviewEvent

    data class Finished(val batchId: String) : DuplicateReviewEvent

    data class Message(@StringRes val resId: Int) : DuplicateReviewEvent

    data object Dismissed : DuplicateReviewEvent
}

class DuplicateReviewViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(DuplicateReviewState())
    val state: StateFlow<DuplicateReviewState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<DuplicateReviewEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<DuplicateReviewEvent> = _events.asSharedFlow()

    fun load(groupId: String) {
        viewModelScope.launch {
            val targetId = groupId.ifBlank {
                container.duplicates.groups().firstOrNull()?.groupId.orEmpty()
            }
            val group = if (targetId.isBlank()) null else container.duplicates.group(targetId)
            _state.update {
                it.copy(
                    group = group,
                    selected = group?.candidates?.map { media -> media.mediaId }?.toSet().orEmpty()
                )
            }
        }
    }

    fun toggle(mediaId: Long) {
        val group = _state.value.group ?: return
        if (mediaId == group.keepMediaId) return
        _state.update { current ->
            val next = if (current.selected.contains(mediaId)) {
                current.selected - mediaId
            } else {
                current.selected + mediaId
            }
            current.copy(selected = next)
        }
    }

    fun dismissGroup() {
        val group = _state.value.group ?: return
        viewModelScope.launch {
            container.duplicates.dismiss(group.groupId)
            _events.emit(DuplicateReviewEvent.Dismissed)
        }
    }

    fun confirm() {
        val selected = _state.value.selected
        if (selected.isEmpty()) {
            viewModelScope.launch {
                _events.emit(DuplicateReviewEvent.Message(R.string.review_no_selection))
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = container.trash.moveToTrash(selected)
            _state.update { it.copy(busy = false) }
            val consent = result.consentIntent
            when {
                result.requiresConsent && consent != null ->
                    _events.emit(
                        DuplicateReviewEvent.ConsentRequired(consent, result.batchId)
                    )

                result.trashedCount == 0 ->
                    _events.emit(DuplicateReviewEvent.Message(R.string.trash_nothing_safe))

                else -> _events.emit(DuplicateReviewEvent.Finished(result.batchId))
            }
        }
    }

    fun completeConsent(batchId: String, confirmed: Boolean) {
        viewModelScope.launch {
            if (confirmed) {
                container.trash.finalizeDelete(batchId)
                _events.emit(DuplicateReviewEvent.Finished(batchId))
            } else {
                container.trash.abortPending(batchId)
                _events.emit(DuplicateReviewEvent.Message(R.string.trash_cancelled))
            }
        }
    }
}
