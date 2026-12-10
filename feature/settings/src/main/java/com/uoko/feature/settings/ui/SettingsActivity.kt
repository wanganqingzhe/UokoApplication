package com.uoko.feature.settings.ui

import android.os.Bundle
import androidx.activity.viewModels
import com.uoko.core.common.route.AppActions
import com.uoko.core.data.ServiceLocator
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.dialog.ConfirmSheet
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.feature.settings.R
import com.uoko.feature.settings.databinding.ActivitySettingsBinding

class SettingsActivity : BaseActivity<ActivitySettingsBinding>() {

    private val viewModel: SettingsViewModel by viewModels {
        VmFactory { SettingsViewModel(applicationContext, ServiceLocator.require()) }
    }

    override fun createBinding(): ActivitySettingsBinding =
        ActivitySettingsBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        setupHeaders()
        setupActions()
        observeState(viewModel.state) { render(it) }
        collectEvents(viewModel.events) { AppToast.show(this, it) }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    private fun setupHeaders() {
        binding.sectionAppearance.tvSectionTitle.setText(R.string.settings_section_appearance)
        binding.sectionScan.tvSectionTitle.setText(R.string.settings_section_scan)
        binding.sectionHistory.tvSectionTitle.setText(R.string.settings_section_history)
        binding.sectionAbout.tvSectionTitle.setText(R.string.settings_section_about)

        listOf(
            binding.sectionAppearance,
            binding.sectionScan,
            binding.sectionHistory,
            binding.sectionAbout
        ).forEach {
            it.tvSectionEyebrow.visibility = android.view.View.GONE
            it.tvSectionAction.visibility = android.view.View.GONE
        }
    }

    private fun setupActions() {
        binding.btnBack.setOnClickListener { finish() }

        binding.rowIntro.setOnClickListener {
            AppActions.open(this, AppActions.OPEN_INTRO) {
                putExtra(AppActions.EXTRA_INTRO_PREVIEW, true)
            }
        }

        binding.swCharging.setOnCheckedChangeListener { _, checked ->
            viewModel.setScanOnChargingOnly(checked)
        }
        binding.swWifi.setOnCheckedChangeListener { _, checked ->
            viewModel.setScanOnWifiOnly(checked)
        }

        binding.rowClearSearch.setOnClickListener {
            if (viewModel.state.value.searchHistoryCount == 0) {
                AppToast.show(this, R.string.settings_history_empty)
                return@setOnClickListener
            }
            ConfirmSheet.show(
                context = this,
                title = R.string.settings_history_search,
                message = getString(R.string.settings_history_search_confirm),
                confirmText = R.string.settings_history_search,
                danger = true
            ) { viewModel.clearSearchHistory() }
        }

        binding.rowClearLog.setOnClickListener {
            if (viewModel.state.value.logCount == 0) {
                AppToast.show(this, R.string.settings_history_empty)
                return@setOnClickListener
            }
            ConfirmSheet.show(
                context = this,
                title = R.string.settings_history_log,
                message = getString(R.string.settings_history_log_confirm),
                confirmText = R.string.settings_history_log,
                danger = true
            ) { viewModel.clearOperationLog() }
        }
    }

    private fun render(state: SettingsUiState) {
        if (binding.swCharging.isChecked != state.scanOnChargingOnly) {
            binding.swCharging.isChecked = state.scanOnChargingOnly
        }
        if (binding.swWifi.isChecked != state.scanOnWifiOnly) {
            binding.swWifi.isChecked = state.scanOnWifiOnly
        }

        binding.tvSearchHistoryValue.text = historyLabel(state.searchHistoryCount)
        binding.tvLogValue.text = historyLabel(state.logCount)
        binding.tvVersion.text = state.versionLabel

        binding.rowClearSearch.isEnabled = state.searchHistoryCount > 0
        binding.rowClearSearch.alpha = if (state.searchHistoryCount > 0) 1f else DISABLED_ALPHA
        binding.rowClearLog.isEnabled = state.logCount > 0
        binding.rowClearLog.alpha = if (state.logCount > 0) 1f else DISABLED_ALPHA
    }

    private fun historyLabel(count: Int): String =
        if (count > 0) getString(R.string.settings_history_search_value, count)
        else getString(R.string.settings_history_empty)

    private companion object {
        const val DISABLED_ALPHA = 0.45f
    }
}
