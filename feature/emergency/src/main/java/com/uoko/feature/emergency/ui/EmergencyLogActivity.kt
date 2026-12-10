package com.uoko.feature.emergency.ui

import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.uoko.core.common.route.AppActions
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.repository.EmergencyEvent
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.dialog.CapabilityConfirmDialog
import com.uoko.core.ui.util.isVisible
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.feature.emergency.R
import com.uoko.feature.emergency.databinding.ActivityEmergencyLogBinding
import com.uoko.feature.emergency.databinding.EmgItemEventBinding
import com.uoko.feature.emergency.rule.RiskLevel

class EmergencyLogActivity : BaseActivity<ActivityEmergencyLogBinding>() {

    private val viewModel: EmergencyViewModel by viewModels {
        VmFactory { EmergencyViewModel(ServiceLocator.require(), applicationContext) }
    }

    override fun createBinding(): ActivityEmergencyLogBinding =
        ActivityEmergencyLogBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { finish() }
        binding.tvClear.setOnClickListener { confirmClear() }
        binding.btnClearAll.setOnClickListener { confirmClear() }
        binding.btnEmptyAction.setOnClickListener {
            AppActions.open(this, AppActions.OPEN_EMERGENCY_SCOPE)
        }

        observeState(viewModel.events) { renderEvents(it) }
        viewModel.refreshEvents()
    }

    override fun onResume() {
        super.onResume()
        runCatching { viewModel.refreshEvents() }
    }

    private fun renderEvents(events: List<EmergencyEvent>) {
        binding.layoutEvents.removeAllViews()
        val hasEvents = events.isNotEmpty()
        binding.groupEmpty.isVisible(!hasEvents)
        binding.tvClear.isVisible(hasEvents)
        binding.btnClearAll.isVisible(hasEvents)

        events.forEachIndexed { index, event ->
            val row = EmgItemEventBinding.inflate(layoutInflater, binding.layoutEvents, false)
            bind(row, event, index == 0)
            binding.layoutEvents.addView(row.root)
        }
    }

    private fun bind(row: EmgItemEventBinding, event: EmergencyEvent, latest: Boolean) {
        val notice = event.riskLevel == RiskLevel.MEDIUM.name

        row.tvEventTitle.setText(
            when {
                notice -> R.string.emg_log_item_notice
                latest -> R.string.emg_log_latest
                else -> R.string.emg_log_item_title
            }
        )

        val released = event.ended
        row.tvEventState.setText(
            when {
                event.demo -> R.string.emg_recent_demo
                notice -> R.string.emg_log_state_notice
                released -> R.string.emg_recent_released
                else -> R.string.emg_recent_running
            }
        )
        row.tvEventState.setBackgroundResource(
            if (released) R.drawable.emg_bg_pill_aqua else R.drawable.emg_bg_pill_danger
        )
        row.tvEventState.setTextColor(
            ContextCompat.getColor(
                this,
                if (released) com.uoko.core.ui.R.color.on_aqua_container
                else com.uoko.core.ui.R.color.danger
            )
        )

        row.tvEventEvidence.text = event.evidence
        row.tvEventMeta.text = getString(
            R.string.emg_log_rule_line,
            EmergencyFormat.time(event.triggeredAt) + " · " + event.appLabel,
            event.ruleVersion
        )
        row.tvEventSummary.text = when {
            event.demo -> getString(R.string.emg_preview_lock_note)
            notice -> getString(R.string.emg_log_summary_notice, event.evidence)
            else -> getString(R.string.emg_log_summary, event.evidence, event.lockSeconds)
        }

        row.tvDuration.text = if (notice) {
            getString(R.string.emg_log_duration_none)
        } else {
            getString(R.string.emg_log_duration_value, event.lockSeconds)
        }
        row.tvReleased.setText(
            when {
                notice -> R.string.emg_log_release_none
                released -> R.string.emg_log_release_done
                else -> R.string.emg_log_release_running
            }
        )

        row.tvTradeDesc.setText(
            if (notice) R.string.emg_log_trade_desc_notice else R.string.emg_log_trade_desc
        )

        row.tvEvidenceLine.text = event.evidence
        row.tvEvidenceDetail.text = getString(R.string.emg_log_detail_note, event.ruleVersion)
        row.tvEvidenceDetail.visibility = View.GONE

        row.rowEvidence.setOnClickListener {
            row.tvEvidenceDetail.visibility =
                if (row.tvEvidenceDetail.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
    }

    private fun confirmClear() {
        val count = viewModel.events.value.size
        CapabilityConfirmDialog.show(
            context = this,
            action = getString(R.string.emg_log_clear),
            detail = getString(R.string.emg_log_cleared_confirm_detail, count),
            danger = true,
            eyebrow = getString(R.string.emg_log_confirm_eyebrow),
            title = getString(R.string.emg_log_cleared_confirm_title),
            message = getString(R.string.emg_log_cleared_confirm_message),
            confirmLabel = getString(R.string.emg_log_cleared_confirm_action)
        ) {
            viewModel.clearEvents()
            AppToast.show(this, R.string.emg_log_cleared)
        }
    }
}
