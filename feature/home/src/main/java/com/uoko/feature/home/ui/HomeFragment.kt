package com.uoko.feature.home.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.viewModels
import com.uoko.core.common.capability.Capability
import com.uoko.core.common.capability.CapabilityDetector
import com.uoko.core.common.capability.CapabilityStatus
import com.uoko.core.common.route.AppActions
import com.uoko.core.common.route.SystemPages
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.ScanError
import com.uoko.core.data.model.ScanGate
import com.uoko.core.data.model.ScanStatus
import com.uoko.core.ui.base.BaseFragment
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.dialog.LingmouResponseSheet
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.core.ui.widget.CapabilityBadge
import com.uoko.feature.home.R
import com.uoko.feature.home.databinding.FragmentHomeBinding
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class HomeFragment : BaseFragment<FragmentHomeBinding>() {

    private val viewModel: HomeViewModel by viewModels {
        VmFactory { HomeViewModel(ServiceLocator.require()) }
    }

    private var suggestionAction: () -> Unit = {}

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val granted = ServiceLocator.require().mediaSource.hasPermission()
        viewModel.setMediaPermissionGranted(granted)
        if (granted) {
            viewModel.startScan(force = true)
        } else {
            AppToast.show(requireContext(), R.string.home_permission_denied)
        }
    }

    override fun createBinding(inflater: LayoutInflater, container: ViewGroup?): FragmentHomeBinding =
        FragmentHomeBinding.inflate(inflater, container, false)

    override fun onViewReady(savedInstanceState: Bundle?) {
        setupHeaders()
        adaptQuickCardsForNarrowScreen()
        setupActions()
        setupCapabilities()
        observeState(viewModel.state) { render(it) }
    }

    override fun onResume() {
        super.onResume()
        runCatching { renderSecurity() }
        runCatching { renderEmergencyEntry() }
        runCatching { viewModel.refresh() }
    }


    private fun setupHeaders() {
        binding.sectionStatus.tvSectionTitle.setText(R.string.home_section_status)
        binding.sectionStatus.tvSectionEyebrow.visibility = View.GONE
        binding.sectionStatus.tvSectionAction.visibility = View.GONE

        binding.sectionQuick.tvSectionTitle.setText(R.string.home_section_entries_v33)
        binding.sectionQuick.tvSectionEyebrow.visibility = View.GONE
        binding.sectionQuick.tvSectionAction.setText(R.string.home_section_action_all)
        binding.sectionQuick.tvSectionAction.visibility = View.VISIBLE
        binding.sectionQuick.tvSectionAction.setOnClickListener {
            runCatching { binding.scrollHome.smoothScrollTo(0, binding.layoutCapabilities.top) }
        }

        binding.tvGreeting.setText(greetingRes())
        binding.tvGreetingSub.setText(R.string.home_greeting_sub_v33)
        binding.tvDateLabel.text = SimpleDateFormat("EEEE · dd MMM", Locale.ENGLISH)
            .format(Date()).uppercase(Locale.ENGLISH)
    }

    private fun adaptQuickCardsForNarrowScreen() {
        if (resources.configuration.screenWidthDp >= 360) return
        listOf(binding.layoutQuickRow1, binding.layoutQuickRow2).forEach { row ->
            row.orientation = LinearLayout.VERTICAL
            for (i in 0 until row.childCount) {
                val child = row.getChildAt(i)
                val lp = child.layoutParams as LinearLayout.LayoutParams
                lp.width = LinearLayout.LayoutParams.MATCH_PARENT
                lp.height = resources.getDimensionPixelSize(
                    com.uoko.core.ui.R.dimen.grid_card_height
                )
                lp.weight = 0f
                lp.marginStart = 0
                lp.topMargin = if (i == 0) 0 else resources.getDimensionPixelSize(
                    com.uoko.core.ui.R.dimen.space_grid
                )
                child.layoutParams = lp
            }
        }
    }

    private fun renderEmergencyEntry() {
        val config = com.uoko.core.data.ServiceLocator.require().emergency.current()
        val active = config.enabled && config.authorized && !config.paused
        val textRes = when {
            !config.enabled -> R.string.home_emergency_state_off
            config.paused -> R.string.home_emergency_state_paused
            !config.authorized -> R.string.home_emergency_state_auth
            else -> R.string.home_emergency_state_active
        }
        binding.tvEmergencyState.setText(textRes)
        binding.tvEmergencyState.setTextColor(
            androidx.core.content.ContextCompat.getColor(
                requireContext(),
                if (active) com.uoko.core.ui.R.color.on_aqua_container
                else com.uoko.core.ui.R.color.on_amber_container
            )
        )
        binding.tvEmergencyState.setBackgroundResource(
            if (active) com.uoko.core.ui.R.drawable.core_ui_bg_badge_aqua
            else com.uoko.core.ui.R.drawable.core_ui_bg_badge_amber
        )
    }

    private fun setupActions() {
        binding.topBar.btnTopAction.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_SETTINGS)
        }
        binding.cardSearch.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_SEARCH)
        }

        binding.cardDuplicates.setOnClickListener {
            if (!AppActions.open(requireContext(), AppActions.OPEN_DUPLICATE_REVIEW)) {
                switchTab(AppActions.Tabs.MEDIA)
            }
        }
        binding.cardMedia.setOnClickListener { switchTab(AppActions.Tabs.MEDIA) }
        binding.cardApps.setOnClickListener { switchTab(AppActions.Tabs.APPS) }
        binding.cardPrivacy.setOnClickListener { switchTab(AppActions.Tabs.PRIVACY) }

        binding.cardEmergency.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_EMERGENCY_HOME)
        }
        binding.healthTile.setOnClickListener {
            AppToast.show(requireContext(), R.string.home_health_explain)
        }
        binding.rowSuggestion.setOnClickListener { suggestionAction() }
        binding.cardSecurity.tag = "security.open"
        binding.cardSecurity.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_SECURITY)
        }

        binding.btnScanPrimary.setOnClickListener { performPrimaryAction(viewModel.state.value) }
    }


    private data class CapabilityEntry(
        val label: String,
        val capability: Capability? = null,
        val limitedReason: String? = null,
        val action: () -> Unit
    )

    private fun capabilityEntries(): List<CapabilityEntry> = listOf(
        CapabilityEntry(getString(R.string.home_cap_media), null) { switchTab(AppActions.Tabs.MEDIA) },
        CapabilityEntry(getString(R.string.home_cap_vision), Capability.LOCAL_MODEL) {
            switchTab(AppActions.Tabs.MEDIA)
        },
        CapabilityEntry(getString(R.string.home_cap_duplicates), null) {
            if (!AppActions.open(requireContext(), AppActions.OPEN_DUPLICATE_REVIEW)) {
                switchTab(AppActions.Tabs.MEDIA)
            }
        },
        CapabilityEntry(getString(R.string.home_cap_video), Capability.LOCAL_MODEL) {
            switchTab(AppActions.Tabs.MEDIA)
        },
        CapabilityEntry(getString(R.string.home_cap_apps), null) { switchTab(AppActions.Tabs.APPS) },
        CapabilityEntry(getString(R.string.home_cap_privacy), null) { switchTab(AppActions.Tabs.PRIVACY) },
        CapabilityEntry(getString(R.string.home_cap_vault), Capability.BIOMETRIC) {
            AppActions.open(requireContext(), AppActions.OPEN_VAULT)
        },
        CapabilityEntry(getString(R.string.home_cap_security), null) {
            AppActions.open(requireContext(), AppActions.OPEN_SECURITY)
        },
        CapabilityEntry(getString(R.string.home_cap_notifications), Capability.NOTIFICATION_ACCESS) {
            openCapabilityCenter(AppActions.Sections.F08_NOTIFICATIONS)
        },
        CapabilityEntry(getString(R.string.home_cap_interference), Capability.INTERFERENCE_FILTER) {
            openCapabilityCenter(AppActions.Sections.F09_INTERFERENCE)
        },
        CapabilityEntry(getString(R.string.home_cap_automation), Capability.AUTOMATION_RULE) {
            openCapabilityCenter(AppActions.Sections.F10_AUTOMATION)
        },
        CapabilityEntry(getString(R.string.home_cap_index), Capability.MULTI_SOURCE_INDEX) {
            openCapabilityCenter(AppActions.Sections.F11_INDEX)
        },
        CapabilityEntry(getString(R.string.home_cap_share_check), Capability.SHARE_CHECK) {
            openCapabilityCenter(AppActions.Sections.F12_SHARE_CHECK)
        }
    )

    private fun openCapabilityCenter(section: String) {
        AppActions.open(requireContext(), AppActions.OPEN_CAPABILITY_CENTER) {
            putExtra(AppActions.EXTRA_CAPABILITY_SECTION, section)
        }
    }

    private fun setupCapabilities() {
        val ctx = requireContext()
        binding.layoutCapabilities.removeAllViews()
        capabilityEntries().forEach { entry ->
            val status = when {
                entry.limitedReason != null -> CapabilityStatus.DEVICE_LIMITED
                entry.capability == null -> CapabilityStatus.AVAILABLE
                else -> CapabilityDetector.detect(ctx, entry.capability).status
            }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                minimumHeight = resources.getDimensionPixelSize(com.uoko.core.ui.R.dimen.touch_target)
                tag = "home.capability"
            }
            val name = TextView(ctx).apply {
                text = entry.label
                setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Body)
                setTextColor(ContextCompat.getColor(ctx, com.uoko.core.ui.R.color.ink))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val badge = CapabilityBadge(ctx).apply { bind(status) }
            row.addView(name)
            row.addView(badge)
            row.contentDescription = getString(R.string.home_capability_desc, entry.label)
            row.setOnClickListener {
                if (entry.limitedReason != null) {
                    showLimitedResponse(entry)
                } else if (status == CapabilityStatus.AVAILABLE) {
                    entry.action()
                } else {
                    showCapabilityResponse(entry.capability!!, entry.label, entry.action)
                }
            }
            binding.layoutCapabilities.addView(row)
            binding.layoutCapabilities.addView(
                View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1
                    )
                    setBackgroundColor(
                        ContextCompat.getColor(ctx, com.uoko.core.ui.R.color.divider_soft)
                    )
                }
            )
        }
    }

    private fun showCapabilityResponse(
        capability: Capability,
        label: String,
        fallback: () -> Unit
    ) {
        val ctx = requireContext()
        val result = CapabilityDetector.detect(ctx, capability)
        val actions = mutableListOf<LingmouResponseSheet.Action>()
        if (result.status == CapabilityStatus.NEEDS_PERMISSION) {
            actions += LingmouResponseSheet.Action(getString(R.string.home_capability_authorize)) {
                openSystemPage(capability)
            }
        }
        actions += LingmouResponseSheet.Action(getString(R.string.home_capability_fallback)) {
            fallback()
        }
        actions += LingmouResponseSheet.Action(getString(R.string.home_capability_recheck)) {
            val again = CapabilityDetector.detect(ctx, capability)
            if (again.status == result.status) {
                AppToast.show(ctx, getString(R.string.home_capability_unchanged, label))
            } else {
                showCapabilityResponse(capability, label, fallback)
            }
        }
        actions += LingmouResponseSheet.Action(
            getString(com.uoko.core.ui.R.string.action_close)
        ) { }
        LingmouResponseSheet.show(ctx, result, actions, defaultFocusIndex = actions.lastIndex)
    }

    private fun showLimitedResponse(entry: CapabilityEntry) {
        LingmouResponseSheet.show(
            requireContext(),
            LingmouResponseSheet.Content(
                code = "CAPABILITY_OS_LIMIT",
                title = getString(R.string.home_capability_limited_title),
                fact = entry.limitedReason.orEmpty(),
                impact = getString(R.string.home_capability_limited_impact),
                status = CapabilityStatus.DEVICE_LIMITED,
                systemDetail = getString(R.string.home_capability_limited_source),
                alternatives = getString(R.string.home_capability_limited_alt),
                actions = listOf(
                    LingmouResponseSheet.Action(getString(R.string.home_capability_fallback)) {
                        entry.action()
                    },
                    LingmouResponseSheet.Action(
                        getString(com.uoko.core.ui.R.string.action_close)
                    ) { }
                ),
                defaultFocusIndex = 1
            )
        )
    }

    private fun openSystemPage(capability: Capability) {
        val ctx = requireContext()
        val ok = when (capability) {
            Capability.NOTIFICATION_ACCESS -> SystemPages.notificationListener(ctx)
            Capability.USAGE_ACCESS -> SystemPages.usageAccess(ctx)
            Capability.BIOMETRIC -> SystemPages.biometricEnroll(ctx)
            Capability.MEDIA_READ, Capability.MICROPHONE -> SystemPages.appInfo(ctx, ctx.packageName)
            else -> false
        }
        if (!ok) AppToast.show(ctx, R.string.home_capability_no_page)
    }

    private fun renderSecurity() {
        val last = ServiceLocator.require().security.lastReport()
        binding.tvSecurityStatus.text = if (last == null) {
            getString(R.string.home_security_never)
        } else {
            getString(
                R.string.home_security_last,
                TimeUtils.formatDateTime(last.finishedAt),
                last.checkedCount
            )
        }
    }


    private fun render(state: HomeUiState) {
        renderEntries(state)
        renderStatus(state)
        renderSecurity()
        renderV33(state)
    }

    private fun renderV33(state: HomeUiState) {
        val score = state.healthScore
        binding.healthProgress.setProgress(score, true)
        binding.tvHealthValue.text = if (state.loading) "--" else score.toString()

        when {
            !state.hasMediaPermission -> {
                binding.tvSuggestionBadge.setText(R.string.home_suggest_badge_permission)
                binding.tvSuggestionText.setText(R.string.home_suggest_permission)
                binding.tvSuggestionAction.setText(R.string.home_suggest_permission_action)
                suggestionAction = ::requestMediaPermission
            }

            state.duplicateGroupCount > 0 -> {
                binding.tvSuggestionBadge.setText(R.string.home_suggest_badge_tidy)
                binding.tvSuggestionText.text = getString(
                    R.string.home_suggest_duplicates, state.duplicateGroupCount
                )
                binding.tvSuggestionAction.setText(R.string.home_suggest_duplicates_action)
                suggestionAction = {
                    if (!AppActions.open(requireContext(), AppActions.OPEN_DUPLICATE_REVIEW)) {
                        switchTab(AppActions.Tabs.MEDIA)
                    }
                }
            }

            else -> {
                binding.tvSuggestionBadge.setText(R.string.home_suggest_badge_local)
                binding.tvSuggestionText.setText(R.string.home_suggest_indexed)
                binding.tvSuggestionAction.setText(R.string.home_suggest_indexed_action)
                suggestionAction = { switchTab(AppActions.Tabs.MEDIA) }
            }
        }
    }

    private fun renderEntries(state: HomeUiState) {
        if (state.loading) {
            listOf(binding.tvMediaMeta, binding.tvDuplicatesMeta, binding.tvAppsMeta)
                .forEach { it.setText(R.string.home_meta_loading) }
            return
        }
        binding.tvMediaMeta.text = if (state.hasIndex) {
            getString(R.string.home_meta_indexed, count(state.mediaCount))
        } else {
            getString(R.string.home_meta_no_index)
        }

        binding.tvDuplicatesMeta.text = when {
            !state.hasIndex -> getString(R.string.home_meta_no_index)
            state.duplicateGroupCount > 0 -> getString(R.string.home_meta_dup_groups, state.duplicateGroupCount)
            else -> getString(R.string.home_meta_no_dup)
        }

        binding.tvAppsMeta.text = if (state.appCount > 0) {
            getString(R.string.home_meta_apps, state.appCount)
        } else {
            getString(R.string.home_meta_unknown)
        }
    }

    private fun renderStatus(state: HomeUiState) {
        val scan = state.scan
        binding.groupProgress.visibility = if (state.showProgress) View.VISIBLE else View.GONE

        when {
            state.loading -> {
                bindStatus(
                    icon = com.uoko.core.ui.R.drawable.ic_scan,
                    tint = com.uoko.core.ui.R.color.brand,
                    title = getString(R.string.home_status_loading_title),
                    desc = getString(R.string.home_status_loading_desc),
                    action = R.string.home_action_start
                )
            }

            !state.hasMediaPermission -> {
                bindStatus(
                    icon = com.uoko.core.ui.R.drawable.ic_lock,
                    tint = com.uoko.core.ui.R.color.amber,
                    title = getString(R.string.home_status_no_permission_title),
                    desc = getString(R.string.home_status_no_permission_desc),
                    action = R.string.home_action_grant
                )
            }

            scan.status == ScanStatus.SCANNING -> {
                bindStatus(
                    icon = com.uoko.core.ui.R.drawable.ic_scan,
                    tint = com.uoko.core.ui.R.color.brand,
                    title = getString(R.string.home_status_scanning_title),
                    desc = scan.phase.label,
                    action = R.string.home_action_pause
                )
                bindProgress(state)
            }

            scan.status == ScanStatus.PAUSED -> {
                bindStatus(
                    icon = com.uoko.core.ui.R.drawable.ic_pause,
                    tint = com.uoko.core.ui.R.color.amber,
                    title = getString(R.string.home_status_paused_title),
                    desc = gateOrPhase(state),
                    action = if (state.gated) R.string.home_action_force else R.string.home_action_resume
                )
                bindProgress(state)
            }

            scan.status == ScanStatus.FAILED -> {
                bindStatus(
                    icon = com.uoko.core.ui.R.drawable.ic_info,
                    tint = com.uoko.core.ui.R.color.danger,
                    title = getString(R.string.home_status_failed_title),
                    desc = getString(R.string.home_status_failed_desc, errorLabel(scan.error)),
                    action = R.string.home_action_retry
                )
            }

            state.hasIndex -> {
                bindStatus(
                    icon = com.uoko.core.ui.R.drawable.ic_check,
                    tint = com.uoko.core.ui.R.color.aqua,
                    title = getString(R.string.home_status_done_title),
                    desc = getString(R.string.home_status_done_desc, lastUpdateLabel(state.lastIndexedAt)),
                    action = R.string.home_action_rescan
                )
            }

            else -> {
                bindStatus(
                    icon = com.uoko.core.ui.R.drawable.ic_scan,
                    tint = com.uoko.core.ui.R.color.brand,
                    title = getString(R.string.home_status_idle_title),
                    desc = if (state.gated) gateLabel(scan.gate) else getString(R.string.home_status_idle_desc),
                    action = if (state.gated) R.string.home_action_force else R.string.home_action_start
                )
            }
        }
        binding.btnScanPrimary.isEnabled = !state.loading
    }

    private fun bindStatus(
        icon: Int,
        @androidx.annotation.ColorRes tint: Int,
        title: String,
        desc: String,
        @androidx.annotation.StringRes action: Int
    ) {
        binding.ivStatusIcon.setImageResource(icon)
        val color = ContextCompat.getColor(requireContext(), tint)
        binding.ivStatusIcon.imageTintList = ColorStateList.valueOf(color)
        binding.statusIconTile.backgroundTintList =
            ColorStateList.valueOf(withAlpha(color, 0.14f))
        binding.tvStatusTitle.text = title
        binding.tvStatusDesc.text = desc
        binding.btnScanPrimary.setText(action)
    }

    private fun bindProgress(state: HomeUiState) {
        val scan = state.scan
        binding.tvScanCount.text = if (scan.total > 0) {
            getString(R.string.home_scan_count_total, count(scan.processed), count(scan.total), scan.phase.label)
        } else {
            getString(R.string.home_scan_count, count(scan.processed), scan.phase.label)
        }
        if (scan.total > 0) {
            binding.progressScan.setProgressCompat(scan.progressPercent, true)
        } else {
            binding.progressScan.isIndeterminate = true
        }
    }


    private fun performPrimaryAction(state: HomeUiState) {
        val scan = state.scan
        when {
            !state.hasMediaPermission -> requestMediaPermission()
            scan.status == ScanStatus.SCANNING -> viewModel.pauseScan()
            scan.status == ScanStatus.PAUSED ->
                if (state.gated) viewModel.startScan(force = true) else viewModel.resumeScan()
            else -> viewModel.startScan(force = true)
        }
    }

    private fun requestMediaPermission() {
        val permissions = ServiceLocator.require().mediaSource.requiredPermissions()
        if (permissions.isEmpty()) {
            AppToast.show(requireContext(), R.string.home_status_no_permission_title)
            return
        }
        mediaPermissionLauncher.launch(permissions)
    }

    private fun switchTab(tab: Int) {
        (activity as? HomeHost)?.switchTab(tab)
    }


    private fun count(value: Int): String = NumberFormat.getIntegerInstance().format(value)

    private fun lastUpdateLabel(timestamp: Long): String =
        if (timestamp > 0L) TimeUtils.relativeTimeLabel(timestamp) else getString(R.string.home_meta_never)

    private fun gateOrPhase(state: HomeUiState): String =
        if (state.gated) gateLabel(state.scan.gate) else state.scan.phase.label

    private fun gateLabel(gate: ScanGate): String = when (gate) {
        ScanGate.NEEDS_CHARGING -> getString(R.string.home_status_gate_charging)
        ScanGate.NEEDS_WIFI -> getString(R.string.home_status_gate_wifi)
        ScanGate.LOW_STORAGE -> getString(R.string.home_status_gate_storage)
        ScanGate.DEVICE_HOT -> getString(R.string.home_status_gate_hot)
        else -> getString(R.string.home_status_idle_desc)
    }

    private fun errorLabel(error: ScanError?): String = when (error) {
        ScanError.PERMISSION_DENIED -> getString(R.string.home_error_permission)
        ScanError.MEDIA_QUERY_FAILED -> getString(R.string.home_error_media)
        ScanError.DATABASE_FAILED -> getString(R.string.home_error_database)
        ScanError.STORAGE_FULL -> getString(R.string.home_error_storage)
        else -> getString(R.string.home_error_unknown)
    }

    private fun greetingRes(): Int {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            hour in 5..10 -> R.string.home_greeting_morning
            hour in 11..13 -> R.string.home_greeting_noon
            hour in 14..17 -> R.string.home_greeting_afternoon
            hour in 18..22 -> R.string.home_greeting_evening
            else -> R.string.home_greeting_night
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha * 255).toInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }
}
