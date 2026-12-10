package com.uoko.feature.gallery.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.CleanupResult
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.MediaTag
import com.uoko.feature.gallery.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MediaDetailState(
    val media: IndexedMedia? = null,
    val revealed: Boolean = false,
    val busy: Boolean = false,
    val explain: List<String> = emptyList()
)

sealed interface MediaDetailEvent {
    data class ConsentRequired(
        val intentSender: android.content.IntentSender,
        val batchId: String
    ) : MediaDetailEvent

    data class TrashFinished(val result: CleanupResult) : MediaDetailEvent

    data class Message(@StringRes val resId: Int) : MediaDetailEvent
}

class MediaDetailViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(MediaDetailState())
    val state: StateFlow<MediaDetailState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<MediaDetailEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<MediaDetailEvent> = _events.asSharedFlow()

    fun load(mediaId: Long) {
        viewModelScope.launch {
            val media = container.mediaIndex.byId(mediaId)
            _state.update {
                it.copy(
                    media = media,
                    revealed = false,
                    explain = buildExplain(media)
                )
            }
        }
    }

    fun toggleReveal() {
        _state.update { it.copy(revealed = !it.revealed) }
    }

    fun moveToTrash() {
        val media = _state.value.media ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = container.trash.moveToTrash(listOf(media.mediaId))
            _state.update { it.copy(busy = false) }
            val consent = result.consentIntent
            when {
                result.requiresConsent && consent != null ->
                    _events.emit(MediaDetailEvent.ConsentRequired(consent, result.batchId))

                result.trashedCount == 0 ->
                    _events.emit(MediaDetailEvent.Message(R.string.trash_nothing_safe))

                else -> _events.emit(MediaDetailEvent.TrashFinished(result))
            }
        }
    }

    fun completeConsent(batchId: String, confirmed: Boolean) {
        viewModelScope.launch {
            if (confirmed) {
                val result = container.trash.finalizeDelete(batchId)
                _events.emit(MediaDetailEvent.TrashFinished(result))
            } else {
                container.trash.abortPending(batchId)
                _events.emit(MediaDetailEvent.Message(R.string.trash_cancelled))
            }
        }
    }

    private fun buildExplain(media: IndexedMedia?): List<String> {
        if (media == null) return emptyList()
        return buildList {
            if (media.tags.isNotEmpty()) {
                add("内容类型依据文件名与目录关键词判断：${media.tags.joinToString("、") { it.label }}")
            } else {
                add("没有命中明确的内容类型关键词，因此标记为“无法确定”")
            }
            if (media.isSensitive) {
                add("命中证件、票据或合同类关键词，默认打码显示，并在分享前提示风险")
            }
            val docTags = setOf(
                MediaTag.ID_CARD,
                MediaTag.BANK_CARD,
                MediaTag.RECEIPT,
                MediaTag.CONTRACT,
                MediaTag.DOCUMENT
            )
            if (media.tags.any { it in docTags } && media.ocrText.isNullOrBlank()) {
                add("文字内容未识别：当前版本未内置文字识别模型，因此不会声称已读出票据上的文字")
            }
            media.quality.forEach { add("质量判断：${it.label}（基于分辨率与图像采样分析，仅供参考）") }
            if (media.contentHash != null) {
                add("已计算内容指纹（MD5），可与其它文件做内容级比对")
            } else {
                add("尚未计算内容指纹，重复识别将在下一次扫描时补全")
            }
            add("索引体积 ${FormatUtils.formatFileSize(media.sizeBytes)}，删除索引不会影响原始文件")
        }
    }
}
