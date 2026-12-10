package com.uoko.feature.appmanager.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.google.android.material.chip.Chip
import com.uoko.core.common.capability.CapabilityCode
import com.uoko.core.common.capability.CapabilityStatus
import com.uoko.core.common.capability.LaunchOutcome
import com.uoko.core.common.route.AppActions
import com.uoko.core.common.route.SystemPages
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.AppEntry
import com.uoko.core.data.model.RiskLevel
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.dialog.ConfirmSheet
import com.uoko.core.ui.dialog.LingmouResponseSheet
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.widget.AppToast
import com.uoko.core.ui.util.dp
import com.uoko.core.ui.util.observeState
import com.uoko.feature.appmanager.R
import com.uoko.feature.appmanager.databinding.ActivityAppDetailBinding

class AppDetailActivity : BaseActivity<ActivityAppDetailBinding>() {

    private val viewModel: AppDetailViewModel by viewModels {
        VmFactory { AppDetailViewModel(ServiceLocator.require()) }
    }

    private var packageName: String = ""

    override fun createBinding(): ActivityAppDetailBinding =
        ActivityAppDetailBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        packageName = intent.getStringExtra(AppActions.EXTRA_PACKAGE_NAME).orEmpty()

        binding.btnBack.setOnClickListener { finish() }
        binding.btnOpen.tag = "apps.detail.open"
        binding.btnOpen.setOnClickListener { viewModel.openApp() }
        binding.btnSystemSettings.setOnClickListener { viewModel.openSystemSettings() }
        binding.btnUninstall.setOnClickListener {
            AppToast.show(this, R.string.app_detail_uninstall_hint)
            viewModel.requestUninstall()
        }
        binding.btnPermissions.setOnClickListener {
            if (!SystemPages.permissionsAndNotifications(this, packageName)) {
                AppToast.show(this, R.string.launch_system_page_unavailable)
            }
        }
        binding.btnFavorite.setOnClickListener { toggleFavorite() }
        binding.btnFavoriteTop.setOnClickListener { toggleFavorite() }

        observeState(viewModel.state) { state ->
            state.app?.let { render(it) }
        }
        collectEvents(viewModel.events) { event ->
            when (event) {
                is AppDetailEvent.Message ->
                    AppToast.show(this, event.resId)

                is AppDetailEvent.StartIntent -> {
                    runCatching { startActivity(event.intent) }.onFailure {
                        AppToast.show(this, R.string.app_detail_launch_failed)
                    }
                }

                AppDetailEvent.UninstallBlocked -> {
                    ConfirmSheet.show(
                        context = this,
                        title = R.string.app_detail_uninstall,
                        message = getString(R.string.app_detail_uninstall_system),
                        eyebrow = com.uoko.core.ui.R.string.sheet_eyebrow_not_allowed
                    ) { viewModel.openSystemSettings() }
                }

                is AppDetailEvent.LaunchResultEvent -> {
                    if (!event.result.success) showLaunchFailure(event.result)
                }

                is AppDetailEvent.RiskConfirm -> showRiskConfirm(event.app)
            }
        }

        if (packageName.isBlank()) {
            finish()
        } else {
            viewModel.load(packageName)
            updateFavoriteButton(ServiceLocator.require().appLaunch.isFavorite(packageName))
        }
    }

    private fun toggleFavorite() {
        val added = ServiceLocator.require().appLaunch.toggleFavorite(packageName)
        updateFavoriteButton(added)
        AppToast.show(
            this,
            if (added) R.string.app_detail_favorite_added else R.string.app_detail_favorite_removed
        )
    }

    private fun updateFavoriteButton(isFavorite: Boolean) {
        val label = getString(
            if (isFavorite) R.string.app_detail_unfavorite else R.string.app_detail_favorite
        )
        binding.btnFavorite.text = label
        binding.btnFavorite.tag = "apps.favorite.toggle"
        binding.btnFavorite.contentDescription = label
        binding.btnFavoriteTop.tag = "apps.favorite.toggle"
        binding.btnFavoriteTop.contentDescription = label
        binding.btnFavoriteTop.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(
                this,
                if (isFavorite) com.uoko.core.ui.R.color.amber else com.uoko.core.ui.R.color.ink_secondary
            )
        )
    }

    private fun showRiskConfirm(app: AppEntry) {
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
            this,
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
                        binding.scrollRoot.smoothScrollTo(0, binding.layoutExplain.top)
                    },
                    LingmouResponseSheet.Action(getString(R.string.launch_risk_cancel)) { }
                ),
                defaultFocusIndex = 2
            )
        )
    }

    private fun showLaunchFailure(result: com.uoko.core.common.capability.LaunchResult) {
        val (code, title) = when (result.outcome) {
            LaunchOutcome.NO_LAUNCH_ENTRY -> CapabilityCode.APP_NO_LAUNCH_ENTRY to
                getString(R.string.launch_failure_no_entry)
            LaunchOutcome.START_BLOCKED, LaunchOutcome.APP_DISABLED -> CapabilityCode.APP_START_BLOCKED to
                getString(R.string.launch_failure_blocked)
            else -> CapabilityCode.APP_START_FAILED to
                getString(R.string.launch_failure_failed)
        }
        val appInfo = LingmouResponseSheet.Action(getString(R.string.launch_action_app_info)) {
            if (!SystemPages.appInfo(this, packageName)) {
                AppToast.show(this, R.string.launch_system_page_unavailable)
            }
        }
        val recheck = LingmouResponseSheet.Action(getString(R.string.launch_action_refresh)) {
            viewModel.openApp()
        }
        val retry = LingmouResponseSheet.Action(getString(R.string.launch_action_retry)) {
            viewModel.openApp()
        }
        val back = LingmouResponseSheet.Action(getString(R.string.launch_action_back)) { }

        val actions = when (result.outcome) {
            LaunchOutcome.NO_LAUNCH_ENTRY -> listOf(appInfo, recheck, back)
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
            this,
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

    private fun render(app: AppEntry) {
        binding.tvName.text = app.appName
        binding.tvPackage.text = getString(
            R.string.app_detail_category_line,
            app.category.label,
            if (app.info.isSystemApp) {
                getString(R.string.app_detail_system_visible)
            } else {
                getString(R.string.app_detail_user_installed)
            }
        )

        val icon = runCatching {
            packageManager.getApplicationIcon(app.packageName)
        }.getOrNull()
        if (icon != null) {
            binding.ivIcon.setImageDrawable(icon)
            binding.ivIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        }

        renderBasic(app)
        renderPermissions(app)
        renderHints(app)
        renderExplain(app)
    }

    private fun renderBasic(app: AppEntry) {
        binding.layoutBasic.removeAllViews()
        val notProvided = getString(com.uoko.core.ui.R.string.state_not_provided)

        addRow(getString(R.string.app_detail_category), app.category.label)
        addRow(
            getString(R.string.app_detail_version),
            app.info.versionName.ifBlank { notProvided }
        )
        addRow(
            getString(R.string.app_detail_install_time),
            app.info.firstInstallTime.takeIf { it > 0 }?.let(TimeUtils::formatDateTime) ?: notProvided
        )
        val sizeText = if (app.totalBytes > 0L) {
            getString(
                R.string.app_detail_size_value,
                FormatUtils.formatFileSize(app.totalBytes),
                FormatUtils.formatFileSize(app.info.apkSizeBytes)
            )
        } else {
            notProvided
        }
        addRow(getString(R.string.app_detail_size), sizeText)
        addRow(
            getString(R.string.app_detail_cache),
            app.cacheBytes?.let(FormatUtils::formatFileSize) ?: notProvided
        )
        addRow(
            getString(R.string.app_detail_last_used),
            app.lastUsedAt?.let { "${TimeUtils.relativeTimeLabel(it)} · ${TimeUtils.formatDateTime(it)}" }
                ?: getString(R.string.app_detail_no_local_record)
        )
        addRow(
            getString(R.string.app_detail_usage_7d),
            app.usageMinutes7d?.let { minutes ->
                getString(R.string.app_detail_usage_value, minutes, app.openCount7d ?: 0)
            } ?: notProvided
        )
        addRow(
            getString(R.string.app_detail_installer),
            app.installer?.takeIf { it.isNotBlank() } ?: notProvided
        )
    }

    private fun renderPermissions(app: AppEntry) {
        binding.chipGroupPermissions.removeAllViews()
        val permissions = app.sensitivePermissions
        binding.tvNoPermission.isVisible = permissions.isEmpty()
        permissions.forEach { permission ->
            val chip = Chip(this).apply {
                text = permission.label
                isClickable = false
                isCheckable = false
                setEnsureMinTouchTargetSize(false)
            }
            binding.chipGroupPermissions.addView(chip)
        }

    }

    private fun renderHints(app: AppEntry) {
        binding.layoutHints.removeAllViews()

        val usageGranted = ServiceLocator.require().settings.current.usageStatsEnabled
        if (!usageGranted) {
            addHint(getString(R.string.app_detail_usage_missing), highlight = false)
        }

        val hints = buildList {
            if (app.riskLevel != com.uoko.core.data.model.RiskLevel.NORMAL) add(app.riskLevel.label)
            app.lifecycleHints.forEach { add(it.label) }
        }.distinct()

        if (hints.isEmpty()) {
            addHint(getString(R.string.app_detail_no_hint), highlight = false)
        } else {
            hints.forEach { addHint(it, highlight = true) }
        }
    }

    private fun renderExplain(app: AppEntry) {
        binding.layoutExplain.removeAllViews()
        if (app.explain.isEmpty()) {
            addLine(binding.layoutExplain, getString(R.string.app_detail_no_hint))
            return
        }
        app.explain.forEach { item -> addLine(binding.layoutExplain, "· " + item.text()) }
    }

    private fun addRow(label: String, value: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val labelView = TextView(this).apply {
            text = label
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueView = TextView(this).apply {
            text = value
            gravity = Gravity.END
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Label)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.6f)
        }
        row.addView(labelView)
        row.addView(valueView)
        binding.layoutBasic.addView(row)
    }

    private fun addHint(text: String, highlight: Boolean) {
        val view = TextView(this).apply {
            this.text = "· $text"
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
            setLineSpacing(dp(3).toFloat(), 1f)
            if (highlight) {
                setTextColor(androidx.core.content.ContextCompat.getColor(context, com.uoko.core.ui.R.color.amber))
            }
            setPadding(0, 0, 0, dp(4))
        }
        binding.layoutHints.addView(view)
    }

    private fun addLine(container: LinearLayout, text: String) {
        val view = TextView(this).apply {
            this.text = text
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(0, 0, 0, dp(4))
        }
        container.addView(view)
    }
}
