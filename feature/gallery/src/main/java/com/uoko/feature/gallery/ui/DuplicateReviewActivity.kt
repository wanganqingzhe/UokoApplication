package com.uoko.feature.gallery.ui

import android.os.Bundle
import android.widget.TextView
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.uoko.core.common.route.AppActions
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.DuplicateKind
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.dialog.ConfirmSheet
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.widget.AppToast
import com.uoko.core.ui.util.dp
import com.uoko.core.ui.util.observeState
import com.uoko.feature.gallery.R
import com.uoko.feature.gallery.databinding.ActivityDuplicateReviewBinding
import com.uoko.feature.gallery.ui.adapter.DuplicateMemberAdapter
import com.uoko.feature.gallery.ui.adapter.DuplicateMemberRow
import com.uoko.core.ui.R as UiR

class DuplicateReviewActivity : BaseActivity<ActivityDuplicateReviewBinding>() {

    private val viewModel: DuplicateReviewViewModel by viewModels {
        VmFactory { DuplicateReviewViewModel(ServiceLocator.require()) }
    }

    private lateinit var adapter: DuplicateMemberAdapter
    private var pendingBatchId: String? = null

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result: ActivityResult ->
        val batchId = pendingBatchId
        pendingBatchId = null
        if (batchId != null) {
            viewModel.completeConsent(batchId, result.resultCode == RESULT_OK)
        }
    }

    override fun createBinding(): ActivityDuplicateReviewBinding =
        ActivityDuplicateReviewBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        val groupId = intent.getStringExtra(AppActions.EXTRA_GROUP_ID).orEmpty()

        adapter = DuplicateMemberAdapter { mediaId -> viewModel.toggle(mediaId) }
        binding.rvMembers.layoutManager = LinearLayoutManager(this)
        binding.rvMembers.adapter = adapter

        binding.btnBack.setOnClickListener { finish() }
        binding.btnDismiss.setOnClickListener { viewModel.dismissGroup() }
        binding.btnConfirm.setOnClickListener { confirm() }

        observeState(viewModel.state) { state ->
            val group = state.group
            if (group == null) {
                binding.tvSubtitle.text = getString(R.string.review_empty)
                binding.tvKindBadge.isVisible = false
                binding.cardReason.isVisible = false
                binding.tvSelectionSummary.setText(R.string.review_selection_none)
                binding.btnConfirm.isEnabled = false
                return@observeState
            }

            binding.cardReason.isVisible = true
            renderKind(group.kind)

            binding.tvSubtitle.text = getString(
                R.string.review_subtitle,
                group.count,
                FormatUtils.formatFileSize(group.reclaimableBytes)
            )

            binding.tvReasonTitle.setText(
                if (group.hasKeep) R.string.review_reason_title
                else R.string.review_reason_title_single
            )

            adapter.submitList(
                group.members.map { media ->
                    DuplicateMemberRow(
                        media = media,
                        isKeep = media.mediaId == group.keepMediaId,
                        selected = state.selected.contains(media.mediaId)
                    )
                }
            )

            renderExplain(group.explain.map { it.text() })

            val hasSelection = state.selectedCount > 0
            binding.tvSelectionSummary.text = if (hasSelection) {
                getString(
                    R.string.review_selection_summary,
                    state.selectedCount,
                    FormatUtils.formatFileSize(state.selectedBytes)
                )
            } else {
                getString(R.string.review_selection_none)
            }
            binding.btnConfirm.isEnabled = hasSelection && !state.busy
            binding.btnConfirm.setText(R.string.trash_confirm_positive)
        }

        collectEvents(viewModel.events) { event ->
            when (event) {
                is DuplicateReviewEvent.ConsentRequired -> {
                    pendingBatchId = event.batchId
                    runCatching {
                        consentLauncher.launch(
                            IntentSenderRequest.Builder(event.intentSender).build()
                        )
                    }.onFailure { viewModel.completeConsent(event.batchId, false) }
                }

                is DuplicateReviewEvent.Finished -> {
                    startActivity(
                        android.content.Intent(this, CleanupResultActivity::class.java)
                            .putExtra(GalleryExtras.EXTRA_BATCH_ID, event.batchId)
                    )
                    finish()
                }

                is DuplicateReviewEvent.Message ->
                    AppToast.show(this, getString(event.resId))

                DuplicateReviewEvent.Dismissed -> {
                    AppToast.show(this, getString(R.string.review_dismissed))
                    finish()
                }
            }
        }

        viewModel.load(groupId)
    }

    private fun renderKind(kind: DuplicateKind) {
        val exact = kind.isExact
        binding.tvKindBadge.isVisible = true
        binding.tvKindBadge.setText(if (exact) R.string.review_kind_exact else R.string.review_kind_similar)
        binding.tvKindBadge.setBackgroundResource(
            if (exact) UiR.drawable.core_ui_bg_badge_aqua else UiR.drawable.core_ui_bg_badge_amber
        )
        binding.tvKindBadge.setTextColor(
            ContextCompat.getColor(this, if (exact) UiR.color.aqua else UiR.color.amber)
        )
        binding.tvKindBadge.contentDescription = getString(
            if (exact) R.string.review_kind_exact_note else R.string.review_kind_similar_note
        )
    }

    private fun renderExplain(items: List<String>) {
        binding.layoutExplain.removeAllViews()
        items.forEach { line ->
            val view = TextView(this).apply {
                text = "· $line"
                setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
                setLineSpacing(dp(3).toFloat(), 1f)
                setPadding(0, 0, 0, dp(4))
            }
            binding.layoutExplain.addView(view)
        }
        binding.layoutExplain.isVisible = items.isNotEmpty()
    }

    private fun confirm() {
        val state = viewModel.state.value
        val days = ServiceLocator.require().settings.current.trashRetentionDays
        ConfirmSheet.show(
            context = this,
            title = R.string.trash_confirm_title,
            message = getString(
                R.string.trash_confirm_message,
                state.selectedCount,
                FormatUtils.formatFileSize(state.selectedBytes),
                days
            ) + "\n" + getString(R.string.trash_system_hint),
            confirmText = R.string.trash_confirm_positive,
            eyebrow = com.uoko.core.ui.R.string.sheet_eyebrow_recoverable,
            danger = true
        ) { viewModel.confirm() }
    }
}
