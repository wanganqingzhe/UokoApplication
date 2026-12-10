package com.uoko.feature.appmanager.ui

import android.os.Bundle
import android.os.Parcelable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.uoko.core.common.capability.CapabilityCode
import com.uoko.core.common.capability.CapabilityStatus
import com.uoko.core.common.capability.LaunchOutcome
import com.uoko.core.common.capability.LaunchResult
import com.uoko.core.common.route.AppActions
import com.uoko.core.common.route.SystemPages
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.AppEntry
import com.uoko.core.data.model.AppQuickFilter
import com.uoko.core.data.model.AppSortOption
import com.uoko.core.data.model.RiskLevel
import com.uoko.core.ui.base.BaseFragment
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.dialog.LingmouResponseSheet
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.util.dp
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.feature.appmanager.R
import com.uoko.feature.appmanager.databinding.FragmentAppManagerBinding
import com.uoko.feature.appmanager.ui.adapter.AppListAdapter
import com.uoko.feature.appmanager.ui.adapter.AppRowAction

class AppManagerFragment : BaseFragment<FragmentAppManagerBinding>() {

    private val viewModel: AppManagerViewModel by viewModels {
        VmFactory { AppManagerViewModel(ServiceLocator.require()) }
    }

    private lateinit var adapter: AppListAdapter

    private enum class AppChip { ALL, FAVORITES, SYSTEM }

    private var selectedChip: AppChip = AppChip.ALL
    private val chips = mutableListOf<Pair<Chip, AppChip>>()

    override fun createBinding(inflater: LayoutInflater, container: ViewGroup?): FragmentAppManagerBinding =
        FragmentAppManagerBinding.inflate(inflater, container, false)

    override fun onViewReady(savedInstanceState: Bundle?) {
        adapter = AppListAdapter { app, action ->
            when (action) {
                AppRowAction.OPEN -> viewModel.requestOpen(app)
                AppRowAction.MORE -> openDetail(app.packageName)
            }
        }
        binding.rvApps.layoutManager = LinearLayoutManager(requireContext())
        binding.rvApps.adapter = adapter
        @Suppress("DEPRECATION")
        savedInstanceState?.getParcelable<Parcelable>(KEY_SCROLL_STATE)?.let { saved ->
            binding.rvApps.layoutManager?.onRestoreInstanceState(saved)
        }

        setupTabs()

        binding.topBar.btnTopAction.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_SETTINGS)
        }
        binding.btnSearch.tag = "apps.search.toggle"
        binding.etSearch.tag = "apps.search"
        binding.tvSort.tag = "apps.sort"
        binding.tvSource.tag = "apps.category"
        binding.btnSearch.setOnClickListener { binding.etSearch.requestFocus() }
        binding.tvSort.setOnClickListener { showSortDialog() }
        binding.tvSource.setOnClickListener { showSourceDialog() }
        binding.btnFavoritesToggle.setOnClickListener { viewModel.toggleFavoritesExpanded() }
        binding.btnRecentClear.setOnClickListener {
            viewModel.clearRecent()
            AppToast.show(requireContext(), R.string.appmanager_recent_cleared)
        }
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                viewModel.setKeyword(s?.toString().orEmpty())
            }
        })

        observeState(viewModel.state) { render(it) }
        collectEvents(viewModel.events) { resId ->
            AppToast.show(requireContext(), getString(resId))
        }
        collectEvents(viewModel.launchEvents) { event ->
            when (event) {
                is AppLaunchEvent.RiskConfirm -> showRiskConfirm(event.app)
                is AppLaunchEvent.Result -> if (!event.result.success) {
                    showLaunchFailure(event.app, event.result)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshLaunchState()
    }

    private fun setupTabs() {
        binding.layoutTabs.removeAllViews()
        chips.clear()
        listOf(AppChip.ALL, AppChip.SYSTEM).forEach { kind ->
            val chip = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_app_chip, binding.layoutTabs, false) as Chip
            chip.tag = when (kind) {
                AppChip.ALL -> "apps.chip.all"
                AppChip.FAVORITES -> "apps.chip.favorites"
                AppChip.SYSTEM -> "apps.chip.system"
            }
            chip.setOnClickListener { selectChip(kind) }
            binding.layoutTabs.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = resources.getDimensionPixelSize(com.uoko.core.ui.R.dimen.space_2) }
            )
            chips.add(chip to kind)
        }
        renderTabs(viewModel.state.value)
    }

    private fun selectChip(kind: AppChip) {
        when (kind) {
            AppChip.ALL -> {
                viewModel.setFilter(AppQuickFilter.ALL)
                viewModel.setSource(AppSourceFilter.ALL)
                binding.rvApps.scrollToPosition(0)
            }
            AppChip.FAVORITES -> {
                viewModel.setFilter(AppQuickFilter.ALL)
                viewModel.setSource(AppSourceFilter.ALL)
                binding.rvApps.scrollToPosition(0)
            }
            AppChip.SYSTEM -> {
                viewModel.setFilter(AppQuickFilter.ALL)
                viewModel.setSource(AppSourceFilter.SYSTEM)
                binding.rvApps.scrollToPosition(0)
            }
        }
        selectedChip = kind
        renderTabs(viewModel.state.value)
    }

    private fun showSortDialog() {
        val options = AppSortOption.entries
        val labels = options.map { it.label }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.appmanager_sort_title)
            .setItems(labels) { _, which -> viewModel.setSort(options[which]) }
            .show()
    }

    private fun showSourceDialog() {
        val options = AppSourceFilter.entries
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.appmanager_source_title)
            .setItems(options.map { it.label }.toTypedArray()) { _, which ->
                viewModel.setSource(options[which])
            }
            .show()
    }

    private fun render(state: AppManagerUiState) {
        binding.tvSubtitle.text = getString(R.string.appmanager_subtitle)
        binding.tvSearchCount.text = getString(R.string.appmanager_search_count, state.totalCount)
        binding.tvSort.text = getString(R.string.appmanager_sort, state.sort.label)
        binding.tvSource.text = if (state.source == AppSourceFilter.ALL) {
            getString(R.string.appmanager_all_apps)
        } else {
            getString(R.string.appmanager_source, state.source.label)
        }
        binding.progress.isVisible = state.loading
        val visibleApps = state.apps
        binding.rvApps.isVisible = visibleApps.isNotEmpty()

        renderTabs(state)
        renderStorage(state)
        renderShortcuts(state)

        adapter.submitList(visibleApps)

        val showState = state.failed || (!state.loading && visibleApps.isEmpty())
        binding.emptyState.isVisible = showState
        if (showState) {
            val searching = state.keyword.isNotBlank()
            binding.emptyState.render(
                icon = com.uoko.core.ui.R.drawable.ic_apps,
                title = getString(
                    when {
                        state.failed -> R.string.appmanager_error
                        searching -> R.string.appmanager_search_empty
                        else -> R.string.appmanager_empty
                    }
                ),
                description = if (state.failed) getString(R.string.appmanager_error_desc) else null,
                actionText = if (searching) null else getString(R.string.appmanager_recollect),
                onAction = { viewModel.refresh() }
            )
        }
    }

    private fun renderShortcuts(@Suppress("UNUSED_PARAMETER") state: AppManagerUiState) {
        binding.sectionFavorites.isVisible = false
        binding.sectionRecent.isVisible = false
    }

    private fun addShortcut(container: LinearLayout, app: AppEntry, tag: String) {
        val ctx = container.context
        val item = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            isFocusable = true
            this.tag = tag
            minimumHeight = dp(64)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            layoutParams = LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { marginEnd = container.dp(8) }
        }
        val icon = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
            contentDescription = null
            setImageDrawable(
                runCatching { ctx.packageManager.getApplicationIcon(app.packageName) }.getOrNull()
                    ?: ContextCompat.getDrawable(ctx, com.uoko.core.ui.R.drawable.core_ui_thumb_placeholder)
            )
        }
        val label = TextView(ctx).apply {
            text = app.appName
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = container.dp(4) }
        }
        item.addView(icon)
        item.addView(label)
        item.contentDescription = ctx.getString(R.string.appmanager_item_open_desc, app.appName)
        item.setOnClickListener { viewModel.requestOpen(app) }
        container.addView(item)
    }

    private fun addRecentRow(container: LinearLayout, app: AppEntry, at: Long) {
        val ctx = container.context
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            tag = "apps.recent.open"
            minimumHeight = dp(64)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = container.dp(4) }
        }
        val icon = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            contentDescription = null
            setImageDrawable(
                runCatching { ctx.packageManager.getApplicationIcon(app.packageName) }.getOrNull()
                    ?: ContextCompat.getDrawable(ctx, com.uoko.core.ui.R.drawable.core_ui_thumb_placeholder)
            )
        }
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { marginStart = container.dp(3) }
        }
        val name = TextView(ctx).apply {
            text = app.appName
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_RowTitle)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val meta = TextView(ctx).apply {
            text = getString(R.string.appmanager_recent_item_meta, TimeUtils.relativeTimeLabel(at))
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Meta)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(name)
        texts.addView(meta)
        val open = TextView(ctx).apply {
            text = getString(R.string.appmanager_open)
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Label)
            setTextColor(ContextCompat.getColor(ctx, com.uoko.core.ui.R.color.brand))
            gravity = Gravity.CENTER
            minimumHeight = dp(44)
            minimumWidth = dp(56)
            tag = "apps.recent.open"
        }
        row.addView(icon)
        row.addView(texts)
        row.addView(open)
        row.contentDescription = ctx.getString(R.string.appmanager_item_open_desc, app.appName)
        row.setOnClickListener { viewModel.requestOpen(app) }
        open.setOnClickListener { viewModel.requestOpen(app) }
        container.addView(row)
    }

    private fun renderTabs(state: AppManagerUiState) {
        chips.forEach { (chip, kind) ->
            chip.text = when (kind) {
                AppChip.ALL -> getString(R.string.appmanager_chip_all, state.totalCount)
                AppChip.FAVORITES -> getString(R.string.appmanager_chip_favorites, state.favorites.size)
                AppChip.SYSTEM -> getString(R.string.appmanager_chip_system, state.systemCount)
            }
            chip.isChecked = kind == selectedChip
        }
    }

    private fun renderStorage(state: AppManagerUiState) {
        val storage = state.storage
        if (storage.totalBytes <= 0L) {
            binding.tvStoragePercent.text = "--"
            binding.tvStorageUsed.text = getString(com.uoko.core.ui.R.string.state_not_provided)
            binding.tvStorageTotal.text = ""
            binding.tvStorageFree.text = getString(R.string.appmanager_storage_unknown)
            binding.progressStorage.isVisible = false
            binding.ringStorage.setProgress(0)
            return
        }

        binding.progressStorage.isVisible = true
        val usedBytes = (storage.totalBytes - storage.freeBytes).coerceAtLeast(0L)
        binding.ringStorage.setProgress(storage.usedPercent)
        binding.tvStoragePercent.text = "${storage.usedPercent}%"
        binding.tvStorageUsed.text = FormatUtils.formatFileSize(usedBytes)
        binding.tvStorageTotal.text =
            getString(R.string.appmanager_storage_total, FormatUtils.formatFileSize(storage.totalBytes))
        binding.tvStorageFree.text =
            getString(R.string.appmanager_storage_free, FormatUtils.formatFileSize(storage.freeBytes))
        binding.progressStorage.setProgressCompat(storage.usedPercent, false)
    }

    private fun openDetail(packageName: String) {
        AppActions.open(requireContext(), AppActions.OPEN_APP_DETAIL) {
            putExtra(AppActions.EXTRA_PACKAGE_NAME, packageName)
        }
    }


    private fun showRiskConfirm(app: AppEntry) {
        val ctx = context ?: return
        val evidence = app.sensitivePermissions.takeIf { it.isNotEmpty() }
            ?.joinToString("、") { it.label }
            ?: getString(R.string.launch_risk_no_evidence)
        val confidence = when (app.riskLevel) {
            RiskLevel.WATCH -> getString(R.string.launch_risk_confidence_watch)
            RiskLevel.ATTENTION -> getString(R.string.launch_risk_confidence_attention)
            RiskLevel.NORMAL -> getString(R.string.launch_risk_confidence_none)
        }
        val scannedAt = app.snapshotAt.takeIf { it > 0 }?.let(TimeUtils::formatDateTime)
            ?: getString(com.uoko.core.ui.R.string.state_not_provided)
        LingmouResponseSheet.show(
            ctx,
            LingmouResponseSheet.Content(
                code = getString(R.string.launch_result_label, CapabilityCode.APP_HIGH_RISK_CONFIRM.id),
                title = getString(R.string.launch_risk_title),
                fact = getString(R.string.launch_risk_fact, evidence, confidence, scannedAt),
                impact = getString(R.string.launch_risk_impact, app.appName, app.riskLevel.label),
                status = CapabilityStatus.DEVICE_LIMITED,
                systemDetail = getString(R.string.launch_risk_source),
                alternatives = null,
                actions = listOf(
                    LingmouResponseSheet.Action(getString(R.string.launch_risk_continue)) {
                        viewModel.confirmLaunch(app)
                    },
                    LingmouResponseSheet.Action(getString(R.string.launch_risk_details)) {
                        openDetail(app.packageName)
                    },
                    LingmouResponseSheet.Action(getString(R.string.launch_risk_cancel)) {
                    }
                ),
                defaultFocusIndex = 2
            )
        )
    }

    private fun showLaunchFailure(app: AppEntry, result: LaunchResult) {
        val ctx = context ?: return
        val (code, title) = when (result.outcome) {
            LaunchOutcome.NO_LAUNCH_ENTRY -> CapabilityCode.APP_NO_LAUNCH_ENTRY to
                getString(R.string.launch_failure_no_entry)
            LaunchOutcome.START_BLOCKED, LaunchOutcome.APP_DISABLED -> CapabilityCode.APP_START_BLOCKED to
                getString(R.string.launch_failure_blocked)
            else -> CapabilityCode.APP_START_FAILED to
                getString(R.string.launch_failure_failed)
        }

        val appInfo = LingmouResponseSheet.Action(getString(R.string.launch_action_app_info)) {
            openSystemAppInfo(app)
        }
        val refresh = LingmouResponseSheet.Action(getString(R.string.launch_action_refresh)) {
            viewModel.refresh()
            AppToast.show(ctx, R.string.launch_refreshed)
        }
        val back = LingmouResponseSheet.Action(getString(R.string.launch_action_back)) { }
        val retry = LingmouResponseSheet.Action(getString(R.string.launch_action_retry)) {
            viewModel.retryOpen(app)
        }

        val actions = when (result.outcome) {
            LaunchOutcome.NO_LAUNCH_ENTRY -> listOf(appInfo, refresh, back)
            LaunchOutcome.START_BLOCKED, LaunchOutcome.APP_DISABLED -> listOf(appInfo, back)
            else -> listOf(retry, appInfo, back)
        }
        val impact = when (result.outcome) {
            LaunchOutcome.NO_LAUNCH_ENTRY -> getString(R.string.launch_no_entry_impact)
            LaunchOutcome.START_BLOCKED, LaunchOutcome.APP_DISABLED -> getString(R.string.launch_blocked_impact)
            else -> getString(R.string.launch_failed_impact)
        }
        val alternatives = if (result.outcome == LaunchOutcome.NO_LAUNCH_ENTRY) {
            getString(R.string.launch_no_entry_alternatives)
        } else {
            null
        }

        LingmouResponseSheet.show(
            ctx,
            LingmouResponseSheet.Content(
                code = getString(R.string.launch_result_label, code.id),
                title = title,
                fact = result.detail,
                impact = impact,
                status = CapabilityStatus.UNAVAILABLE,
                systemDetail = result.systemDetail,
                alternatives = alternatives,
                actions = actions,
                defaultFocusIndex = actions.lastIndex
            )
        )
    }

    private fun openSystemAppInfo(app: AppEntry) {
        val ctx = context ?: return
        if (!SystemPages.appInfo(ctx, app.packageName)) {
            AppToast.show(ctx, R.string.launch_system_page_unavailable)
        }
    }


    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        view?.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvApps)
            ?.layoutManager?.let { outState.putParcelable(KEY_SCROLL_STATE, it.onSaveInstanceState()) }
    }

    private companion object {
        const val KEY_SCROLL_STATE = "appmanager_scroll_state"
    }
}
