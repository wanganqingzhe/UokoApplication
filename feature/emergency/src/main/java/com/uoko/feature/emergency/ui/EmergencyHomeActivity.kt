package com.uoko.feature.emergency.ui

import android.os.Bundle
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.uoko.core.common.route.AppActions
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.repository.EmergencyConfig
import com.uoko.core.data.repository.EmergencyEvent
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.core.ui.R as CoreR
import com.uoko.feature.emergency.R
import com.uoko.feature.emergency.databinding.ActivityEmergencyHomeBinding
import com.uoko.feature.emergency.watch.EmergencyWatchdog

class EmergencyHomeActivity : BaseActivity<ActivityEmergencyHomeBinding>() {

    private val viewModel: EmergencyViewModel by viewModels {
        VmFactory { EmergencyViewModel(ServiceLocator.require(), applicationContext) }
    }

    override fun createBinding(): ActivityEmergencyHomeBinding =
        ActivityEmergencyHomeBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { finish() }

        binding.rowScope.setOnClickListener { openScope() }

        binding.rowDuration.setOnClickListener {
            EmgNoteDialog.show(
                context = this,
                title = getString(R.string.emg_duration_fixed_title, viewModel.config.value.lockSeconds),
                message = getString(R.string.emg_duration_fixed_msg)
            )
        }

        binding.btnPrimary.setOnClickListener { onPrimaryAction() }
        binding.btnHistory.setOnClickListener { openLog() }
        binding.tvPreviewLock.setOnClickListener { previewLock() }

        observeState(viewModel.config) { render(it) }
        observeState(viewModel.events) { events -> renderRecent(events.firstOrNull()) }

        viewModel.refreshAuthorization()
        viewModel.refreshEvents()
    }

    override fun onResume() {
        super.onResume()
        runCatching {
            viewModel.refreshAuthorization()
            viewModel.refreshEvents()
            EmergencyWatchdog.sync(this)
            if (viewModel.config.value.active) {
                EmergencyWatchdog.requestNotificationPermission(this)
            }
        }
    }


    private fun render(config: EmergencyConfig) {
        val (stateRes, textColor, bgRes) = when {
            !config.enabled -> Triple(
                R.string.emg_state_not_started, CoreR.color.on_amber_container, CoreR.drawable.core_ui_bg_badge_amber
            )
            !config.authorized -> Triple(
                R.string.emg_state_unauthorized, CoreR.color.on_amber_container, CoreR.drawable.core_ui_bg_badge_amber
            )
            config.paused -> Triple(
                R.string.emg_state_paused, CoreR.color.on_amber_container, CoreR.drawable.core_ui_bg_badge_amber
            )
            else -> Triple(
                R.string.emg_state_active, CoreR.color.on_aqua_container, R.drawable.emg_bg_pill_aqua
            )
        }
        binding.tvStatePill.text =
            getString(R.string.emg_state_prefix) + getString(stateRes)
        binding.tvStatePill.setTextColor(ContextCompat.getColor(this, textColor))
        binding.tvStatePill.setBackgroundResource(bgRes)

        binding.tvScopeValue.text = if (config.protectedPackages.isEmpty()) {
            getString(R.string.emg_row_scope_empty)
        } else {
            getString(R.string.emg_row_scope_value, config.protectedPackages.size)
        }
        binding.tvDurationValue.text = getString(R.string.emg_row_duration_value, config.lockSeconds)

        binding.btnPrimary.setText(
            when {
                !config.enabled -> R.string.emg_action_enable
                config.paused -> R.string.emg_action_resume
                else -> R.string.emg_action_pause
            }
        )
    }

    private fun renderRecent(event: EmergencyEvent?) {
        if (event == null) {
            binding.groupRecent.visibility = android.view.View.GONE
            return
        }
        binding.groupRecent.visibility = android.view.View.VISIBLE
        binding.tvRecentEvidence.text = event.evidence
        binding.tvRecentMeta.text = getString(
            R.string.emg_log_rule_line,
            EmergencyFormat.time(event.triggeredAt) + " · " + event.appLabel,
            event.ruleVersion
        )
        val released = event.ended
        binding.tvRecentState.setText(
            when {
                event.demo -> R.string.emg_recent_demo
                released -> R.string.emg_recent_released
                else -> R.string.emg_recent_running
            }
        )
        binding.tvRecentState.setBackgroundResource(
            if (released) R.drawable.emg_bg_pill_aqua else R.drawable.emg_bg_pill_danger
        )
        binding.tvRecentState.setTextColor(
            ContextCompat.getColor(
                this,
                if (released) CoreR.color.on_aqua_container else CoreR.color.danger
            )
        )
    }


    private fun onPrimaryAction() {
        val config = viewModel.config.value
        when {
            !config.enabled -> openScope()

            config.paused -> {
                viewModel.setPaused(false)
                EmergencyWatchdog.sync(this)
                EmergencyWatchdog.requestNotificationPermission(this)
                AppToast.show(
                    this,
                    getString(R.string.emg_resumed_toast) + " · " +
                        getString(R.string.emg_saved_on, config.protectedPackages.size)
                )
            }

            !config.authorized -> openScope()

            else -> {
                viewModel.setPaused(true)
                EmergencyWatchdog.sync(this)
                AppToast.show(this, R.string.emg_paused_toast)
            }
        }
    }

    private fun openScope() {
        if (!AppActions.open(this, AppActions.OPEN_EMERGENCY_SCOPE)) {
            AppToast.show(this, R.string.emg_no_system_page)
        }
    }

    private fun openLog() {
        if (!AppActions.open(this, AppActions.OPEN_EMERGENCY_LOG)) {
            AppToast.show(this, R.string.emg_no_system_page)
        }
    }

    private fun previewLock() {
        val config = viewModel.config.value
        val label = config.protectedPackages.firstOrNull()?.let(viewModel::appLabel) ?: "支付应用"
        AppActions.open(this, AppActions.OPEN_EMERGENCY_LOCK) {
            putExtra(AppActions.EXTRA_EMERGENCY_APP, label)
            putExtra(
                AppActions.EXTRA_EMERGENCY_EVIDENCE,
                "高风险链接特征匹配"
            )
            putExtra(AppActions.EXTRA_EMERGENCY_DEMO, true)
        }
    }
}
