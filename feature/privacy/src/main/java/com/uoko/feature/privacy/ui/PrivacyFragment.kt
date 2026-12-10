package com.uoko.feature.privacy.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.viewModels
import com.uoko.core.common.route.AppActions
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.CapabilityState
import com.uoko.core.data.model.ScanStatus
import com.uoko.core.ui.base.BaseFragment
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.dialog.ConfirmSheet
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.util.dp
import com.uoko.core.ui.util.isVisible
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.feature.privacy.R
import com.uoko.feature.privacy.databinding.FragmentPrivacyBinding
import java.text.NumberFormat

class PrivacyFragment : BaseFragment<FragmentPrivacyBinding>() {

    private val viewModel: PrivacyViewModel by viewModels {
        VmFactory { PrivacyViewModel(ServiceLocator.require()) }
    }

    override fun createBinding(inflater: LayoutInflater, container: ViewGroup?): FragmentPrivacyBinding =
        FragmentPrivacyBinding.inflate(inflater, container, false)

    override fun onViewReady(savedInstanceState: Bundle?) {
        setupHeaders()
        setupActions()
        observeState(viewModel.state) { render(it) }
        collectEvents(viewModel.events) { resId ->
            AppToast.show(requireContext(), getString(resId))
        }
        renderSecurityEntry()
    }

    override fun onResume() {
        super.onResume()
        runCatching { renderSecurityEntry() }
        viewModel.refresh()
    }

    private fun setupHeaders() {
        binding.sectionSecurity.tvSectionTitle.setText(R.string.privacy_section_security)
        binding.sectionVault.tvSectionTitle.setText(R.string.privacy_section_vault)
        binding.sectionCapability.tvSectionTitle.setText(R.string.privacy_section_capability)
        binding.sectionInterference.tvSectionTitle.setText(R.string.privacy_section_interference)
        binding.sectionScan.tvSectionTitle.setText(R.string.privacy_section_scan)
        binding.sectionIndex.tvSectionTitle.setText(R.string.privacy_section_index)
        binding.sectionProtection.tvSectionTitle.setText(R.string.privacy_section_protection)
        binding.sectionLog.tvSectionTitle.setText(R.string.privacy_section_log)

        listOf(
            binding.sectionSecurity,
            binding.sectionVault,
            binding.sectionCapability,
            binding.sectionInterference,
            binding.sectionScan,
            binding.sectionIndex,
            binding.sectionProtection,
            binding.sectionLog
        ).forEach {
            it.tvSectionEyebrow.visibility = View.GONE
            it.tvSectionAction.visibility = View.GONE
        }

        binding.sectionSecurity.tvSectionAction.setText(R.string.privacy_action_scope_records)
        binding.sectionSecurity.tvSectionAction.visibility = View.VISIBLE
        binding.sectionSecurity.tvSectionAction.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_SECURITY)
        }
        binding.sectionCapability.tvSectionAction.setText(R.string.privacy_action_view_all)
        binding.sectionCapability.tvSectionAction.visibility = View.VISIBLE
        binding.sectionCapability.tvSectionAction.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_CAPABILITY_CENTER) {
                putExtra(AppActions.EXTRA_CAPABILITY_SECTION, AppActions.Sections.F08_NOTIFICATIONS)
            }
        }
    }

    private fun setupActions() {
        binding.topBar.btnTopAction.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_SETTINGS)
        }

        binding.btnToggleScan.setOnClickListener { viewModel.toggleScan() }

        binding.rowInterference.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_CAPABILITY_CENTER) {
                putExtra(AppActions.EXTRA_CAPABILITY_SECTION, AppActions.Sections.F09_INTERFERENCE)
            }
        }

        binding.rowSecurity.tag = "security.open"
        binding.rowSecurity.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_SECURITY)
        }

        binding.rowVault.tag = "privacy.vault.open"
        binding.rowVault.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_VAULT)
        }

        binding.rowClearVault.setOnClickListener {
            if (viewModel.state.value.vaultCount == 0) {
                AppToast.show(requireContext(), R.string.vault_clear_empty)
                return@setOnClickListener
            }
            ConfirmSheet.show(
                context = requireContext(),
                title = R.string.vault_clear_title,
                message = getString(R.string.privacy_clear_vault_confirm),
                confirmText = R.string.vault_clear_confirm,
                danger = true
            ) { viewModel.clearVault() }
        }

        binding.rowTrash.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_RECYCLE_BIN)
        }

        binding.rowDeleteIndex.setOnClickListener {
            ConfirmSheet.show(
                context = requireContext(),
                title = R.string.privacy_delete_index,
                message = getString(R.string.privacy_delete_index_confirm),
                confirmText = R.string.privacy_delete_index,
                danger = true
            ) { viewModel.deleteIndex() }
        }

        binding.swSensitive.setOnCheckedChangeListener { _, checked ->
            viewModel.setSensitiveMask(checked)
        }

        binding.rowLog.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_OPERATION_LOG)
        }

        binding.rowClearLog.setOnClickListener {
            if (viewModel.state.value.logCount == 0) {
                AppToast.show(requireContext(), R.string.privacy_log_empty)
                return@setOnClickListener
            }
            ConfirmSheet.show(
                context = requireContext(),
                title = R.string.privacy_clear_log,
                message = getString(R.string.privacy_clear_log_confirm),
                confirmText = R.string.privacy_clear_log,
                danger = true
            ) { viewModel.clearOperationLog() }
        }
    }


    private fun render(state: PrivacyUiState) {
        binding.progressLoading.visibility = if (state.loading) View.VISIBLE else View.GONE
        renderCapabilities(state.capabilities)
        renderScan(state)
        renderIndex(state)
        renderLog(state)
        renderVault(state)
        renderSecurityEntry()
        if (binding.swSensitive.isChecked != state.maskSensitive) {
            binding.swSensitive.isChecked = state.maskSensitive
        }
    }

    private fun renderVault(state: PrivacyUiState) {
        binding.tvVaultValue.text = if (state.vaultCount > 0) {
            getString(R.string.privacy_vault_count, state.vaultCount)
        } else {
            getString(R.string.privacy_vault_entry_desc)
        }
        binding.rowClearVault.isEnabled = state.vaultCount > 0
        binding.rowClearVault.alpha = if (state.vaultCount > 0) 1f else DISABLED_ALPHA
    }

    private fun renderSecurityEntry() {
        val last = ServiceLocator.require().security.lastReport()
        binding.tvSecurityEntryValue.text = if (last == null) {
            getString(R.string.privacy_security_entry_never)
        } else {
            getString(
                R.string.privacy_security_entry_last,
                TimeUtils.formatDateTime(last.finishedAt),
                last.checkedCount
            )
        }
    }

    private fun renderCapabilities(capabilities: List<CapabilityState>) {
        binding.layoutCapabilities.removeAllViews()
        if (capabilities.isEmpty()) {
            binding.layoutCapabilities.addView(hintText(getString(R.string.privacy_capability_empty)))
            return
        }
        capabilities.forEachIndexed { index, state ->
            if (index > 0) binding.layoutCapabilities.addView(divider())
            binding.layoutCapabilities.addView(capabilityRow(state))
        }
    }

    private fun capabilityRow(state: CapabilityState): View {
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            isClickable = true
            isFocusable = true
            setBackgroundResource(com.uoko.core.ui.R.drawable.core_ui_no_feedback)
        }

        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(ctx).apply {
            text = state.capability.label
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_RowTitle)
        })
        val detail = state.detail?.takeIf { it.isNotBlank() }
        if (detail != null) {
            texts.addView(TextView(ctx).apply {
                text = detail
                setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Meta)
                setPadding(0, dp(2), 0, 0)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }

        val status = TextView(ctx).apply {
            text = getString(
                if (state.granted) R.string.privacy_capability_granted else R.string.privacy_capability_denied
            )
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Meta)
            setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (state.granted) com.uoko.core.ui.R.color.aqua else com.uoko.core.ui.R.color.ink_tertiary
                )
            )
            contentDescription = getString(R.string.privacy_capability_manage)
            setPadding(dp(8), 0, 0, 0)
            maxLines = 1
        }

        row.addView(texts)
        row.addView(status)
        row.setOnClickListener { viewModel.manage(state.capability) }
        return row
    }

    private fun renderScan(state: PrivacyUiState) {
        binding.tvScanStatus.setText(
            when (state.scanStatus) {
                ScanStatus.SCANNING -> R.string.privacy_scan_running
                ScanStatus.PAUSED -> R.string.privacy_scan_paused
                ScanStatus.COMPLETED -> R.string.privacy_scan_done
                else -> R.string.privacy_scan_idle
            }
        )
        binding.btnToggleScan.isVisible(state.canToggleScan)
        if (state.canToggleScan) {
            binding.btnToggleScan.setText(
                if (state.isScanRunning) R.string.privacy_scan_action_pause
                else R.string.privacy_scan_action_resume
            )
        }
    }

    private fun renderIndex(state: PrivacyUiState) {
        binding.tvIndexCount.text = if (state.hasIndex) {
            getString(R.string.privacy_index_value, count(state.indexStats.mediaCount)) +
                " · " + getString(
                    R.string.privacy_index_size,
                    FormatUtils.formatFileSize(state.indexStats.indexSizeBytes)
                )
        } else {
            getString(R.string.privacy_index_empty)
        }

        binding.tvTrashValue.text = if (state.trashCount > 0) {
            getString(
                R.string.privacy_trash_value,
                state.trashCount,
                FormatUtils.formatFileSize(state.trashBytes)
            )
        } else {
            getString(R.string.privacy_trash_empty)
        }

        binding.rowDeleteIndex.isEnabled = state.hasIndex
        binding.rowDeleteIndex.alpha = if (state.hasIndex) 1f else DISABLED_ALPHA
    }

    private fun renderLog(state: PrivacyUiState) {
        binding.tvLogValue.text = if (state.logCount > 0) {
            getString(R.string.privacy_log_value, state.logCount)
        } else {
            getString(R.string.privacy_log_empty)
        }
        binding.rowClearLog.isEnabled = state.logCount > 0
        binding.rowClearLog.alpha = if (state.logCount > 0) 1f else DISABLED_ALPHA
    }


    private fun hintText(text: String): TextView = TextView(requireContext()).apply {
        this.text = text
        setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Meta)
    }

    private fun divider(): View = View(requireContext()).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            resources.displayMetrics.density.toInt().coerceAtLeast(1)
        )
        setBackgroundColor(ContextCompat.getColor(requireContext(), com.uoko.core.ui.R.color.divider_soft))
    }

    private fun count(value: Int): String = NumberFormat.getIntegerInstance().format(value)

    private companion object {
        const val DISABLED_ALPHA = 0.45f
    }
}
