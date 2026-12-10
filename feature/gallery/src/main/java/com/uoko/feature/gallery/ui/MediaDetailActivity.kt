package com.uoko.feature.gallery.ui

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import com.uoko.core.common.route.AppActions
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.MediaTag
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.dialog.ConfirmSheet
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.media.ThumbnailLoader
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.widget.AppToast
import com.uoko.core.ui.util.dp
import com.uoko.core.ui.util.observeState
import com.uoko.feature.gallery.R
import com.uoko.feature.gallery.databinding.ActivityMediaDetailBinding

class MediaDetailActivity : BaseActivity<ActivityMediaDetailBinding>() {

    private val viewModel: MediaDetailViewModel by viewModels {
        VmFactory { MediaDetailViewModel(ServiceLocator.require()) }
    }

    private var mediaId: Long = -1L
    private var pendingBatchId: String? = null

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result: ActivityResult ->
        val batchId = pendingBatchId
        pendingBatchId = null
        if (batchId == null) return@registerForActivityResult
        val confirmed = result.resultCode == RESULT_OK
        viewModel.completeConsent(batchId, confirmed)
    }

    override fun createBinding(): ActivityMediaDetailBinding =
        ActivityMediaDetailBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        mediaId = intent.getLongExtra(AppActions.EXTRA_MEDIA_ID, -1L)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnReveal.setOnClickListener { viewModel.toggleReveal() }
        binding.btnShare.setOnClickListener { share() }
        binding.btnTrash.setOnClickListener { confirmTrash() }

        observeState(viewModel.state) { render(it) }
        collectEvents(viewModel.events) { handleEvent(it) }

        binding.ivPreview.setOnClickListener {
            val media = viewModel.state.value.media ?: return@setOnClickListener
            if (media.isVideo) playVideo(media)
        }

        if (mediaId > 0) {
            viewModel.load(mediaId)
        } else {
            finish()
        }
    }

    private fun render(state: MediaDetailState) {
        val media = state.media ?: return

        val masked = media.isSensitive && !state.revealed
        if (media.isVideo) {
            ThumbnailLoader.load(binding.ivPreview, media.uri, sensitive = false)
            binding.ivPlay.isVisible = true
        } else if (masked) {
            ThumbnailLoader.load(binding.ivPreview, media.uri, sensitive = true)
            binding.ivPlay.isVisible = false
        } else {
            ThumbnailLoader.loadPreview(binding.ivPreview, media.uri)
            binding.ivPlay.isVisible = false
        }

        binding.ivPreview.contentDescription = getString(
            when {
                media.isVideo -> R.string.detail_a11y_preview_video
                masked -> R.string.detail_a11y_preview_masked
                else -> R.string.detail_a11y_preview_photo
            }
        )
        binding.ivPreview.isClickable = media.isVideo

        binding.cardSensitive.isVisible = media.isSensitive
        binding.btnReveal.text = getString(
            if (state.revealed) R.string.detail_mask else R.string.detail_reveal
        )

        binding.tvTime.text = FormatUtils.formatTimestamp(media.takenAt)
            .ifBlank { getString(com.uoko.core.ui.R.string.state_not_provided) }
        binding.tvSize.text = FormatUtils.formatFileSize(media.sizeBytes)
        binding.tvResolution.text = if (media.width > 0 && media.height > 0) {
            "${media.width} × ${media.height}"
        } else {
            getString(com.uoko.core.ui.R.string.state_not_provided)
        }

        binding.rowDuration.isVisible = media.isVideo && media.durationMs > 0
        binding.tvDuration.text = FormatUtils.formatDuration(media.durationMs)

        binding.tvPath.text = media.relativePath.ifBlank { media.bucketName }
            .ifBlank { getString(com.uoko.core.ui.R.string.state_not_provided) }
        binding.tvHash.text = media.contentHash ?: getString(R.string.detail_hash_pending)

        renderTags(media)
        renderExplain(state.explain)

        binding.btnTrash.isEnabled = !state.busy
        binding.btnShare.isEnabled = !state.busy
    }

    private fun renderTags(media: IndexedMedia) {
        binding.chipGroupTags.removeAllViews()
        val tags: List<MediaTag> = media.tags.toList()
        binding.tvTagsEmpty.isVisible = tags.isEmpty()
        tags.forEach { tag ->
            val chip = Chip(this).apply {
                text = tag.label
                isClickable = false
                isCheckable = false
                setEnsureMinTouchTargetSize(false)
            }
            binding.chipGroupTags.addView(chip)
        }
    }

    private fun renderExplain(items: List<String>) {
        binding.layoutExplain.removeAllViews()
        items.forEach { line ->
            val view = TextView(this).apply {
                text = "· $line"
                setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
                setLineSpacing(dp(3).toFloat(), 1f)
                setPadding(0, 0, 0, dp(6))
            }
            binding.layoutExplain.addView(view)
        }
    }

    private fun confirmTrash() {
        val media = viewModel.state.value.media ?: return
        val days = ServiceLocator.require().settings.current.trashRetentionDays
        ConfirmSheet.show(
            context = this,
            title = R.string.trash_confirm_title,
            message = getString(
                R.string.trash_confirm_message,
                1,
                FormatUtils.formatFileSize(media.sizeBytes),
                days
            ) + "\n" + getString(R.string.trash_system_hint),
            confirmText = R.string.trash_confirm_positive,
            eyebrow = com.uoko.core.ui.R.string.sheet_eyebrow_recoverable,
            danger = true
        ) { viewModel.moveToTrash() }
    }

    private fun share() {
        val media = viewModel.state.value.media ?: return
        if (!media.isSensitive) {
            doShare(media)
            return
        }
        val message = buildString {
            appendLine(getString(R.string.share_warning_desc))
            appendLine("· " + getString(R.string.share_warning_item_id))
            appendLine("· " + getString(R.string.share_warning_item_bank))
            appendLine("· " + getString(R.string.share_warning_item_qr))
            appendLine("· " + getString(R.string.share_warning_item_contact))
            appendLine("· " + getString(R.string.share_warning_item_minor))
            appendLine()
            appendLine(getString(R.string.share_warning_impact))
            appendLine()
            append(getString(R.string.share_copy_note))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.share_warning_title)
            .setMessage(message)
            .setNegativeButton(R.string.share_warning_edit) { _, _ ->
                AppToast.show(this, R.string.share_warning_edit_done)
            }
            .setNeutralButton(R.string.share_warning_copy) { _, _ -> doShareCopy(media) }
            .setPositiveButton(R.string.share_warning_continue) { _, _ -> doShare(media) }
            .show()
    }

    private fun playVideo(media: IndexedMedia) {
        val play = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(media.uri, media.mimeType.ifBlank { "video/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(play) }.onFailure {
            AppToast.show(this, com.uoko.core.ui.R.string.state_not_supported)
        }
    }

    private fun doShare(media: IndexedMedia) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = media.mimeType.ifBlank { "image/*" }
            putExtra(Intent.EXTRA_STREAM, media.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(send, getString(R.string.detail_share_chooser)))
        }.onFailure {
            AppToast.show(this, com.uoko.core.ui.R.string.state_unknown)
        }
    }

    private fun doShareCopy(media: IndexedMedia) {
        if (media.sizeBytes > MAX_COPY_BYTES) {
            AppToast.show(this, R.string.share_copy_too_large)
            return
        }
        val bytes = runCatching {
            contentResolver.openInputStream(media.uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            AppToast.show(this, R.string.share_copy_failed)
            return
        }
        val dir = File(cacheDir, "share_copies").apply { mkdirs() }
        runCatching { dir.listFiles()?.forEach { it.delete() } }
        val ext = when {
            media.mimeType.startsWith("video") -> "mp4"
            media.mimeType.contains("png", ignoreCase = true) -> "png"
            else -> "jpg"
        }
        val copy = File(dir, "lingmou_share_copy.$ext")
        val uri = runCatching {
            copy.writeBytes(bytes)
            FileProvider.getUriForFile(this, "$packageName.fileprovider", copy)
        }.getOrNull()
        if (uri == null) {
            AppToast.show(this, R.string.share_copy_failed)
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = media.mimeType.ifBlank { "image/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(send, getString(R.string.detail_share_chooser)))
        }.onFailure {
            AppToast.show(this, R.string.share_copy_failed)
        }
    }

    private companion object {
        const val MAX_COPY_BYTES = 20L * 1024 * 1024
    }

    private fun handleEvent(event: MediaDetailEvent) {
        when (event) {
            is MediaDetailEvent.ConsentRequired -> {
                pendingBatchId = event.batchId
                runCatching {
                    consentLauncher.launch(
                        IntentSenderRequest.Builder(event.intentSender).build()
                    )
                }.onFailure {
                    viewModel.completeConsent(event.batchId, false)
                }
            }

            is MediaDetailEvent.TrashFinished -> {
                startActivity(
                    Intent(this, CleanupResultActivity::class.java)
                        .putExtra(GalleryExtras.EXTRA_BATCH_ID, event.result.batchId)
                )
                finish()
            }

            is MediaDetailEvent.Message -> {
                AppToast.show(this, getString(event.resId))
            }
        }
    }

    override fun onDestroy() {
        ThumbnailLoader.clear(binding.ivPreview)
        super.onDestroy()
    }
}
