package com.uoko.feature.privacy.ui

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.uoko.core.common.capability.Capability
import com.uoko.core.common.capability.CapabilityDetector
import com.uoko.core.common.route.AppActions
import com.uoko.core.common.route.SystemPages
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.repository.IndexSourceKey
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.dialog.CapabilityConfirmDialog
import com.uoko.core.ui.dialog.CapabilityInputDialog
import com.uoko.core.ui.dialog.LingmouResponseSheet
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.util.dp
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.feature.privacy.R
import com.uoko.feature.privacy.databinding.ActivityCapabilityCenterBinding
import com.uoko.feature.privacy.databinding.CapabilitySectionBinding

class CapabilityCenterActivity : BaseActivity<ActivityCapabilityCenterBinding>() {

    private val viewModel: CapabilityCenterViewModel by viewModels {
        VmFactory { CapabilityCenterViewModel(ServiceLocator.require()) }
    }

    override fun createBinding(): ActivityCapabilityCenterBinding =
        ActivityCapabilityCenterBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { finish() }
        setupSections()
        observeState(viewModel.state) { render(it) }
        collectEvents(viewModel.events) { resId -> AppToast.show(this, resId) }
        scrollToTargetSection()
    }


    private fun setupSections() {
        bindSection(binding.sectionF08, R.string.cc_f08_title, R.string.cc_f08_desc, Capability.NOTIFICATION_ACCESS)
        bindSection(binding.sectionF09, R.string.cc_f09_title, R.string.cc_f09_desc, Capability.INTERFERENCE_FILTER)
        bindSection(binding.sectionF10, R.string.cc_f10_title, R.string.cc_f10_desc, Capability.AUTOMATION_RULE)
        bindSection(binding.sectionF11, R.string.cc_f11_title, R.string.cc_f11_desc, Capability.MULTI_SOURCE_INDEX)
        bindSection(binding.sectionF12, R.string.cc_f12_title, R.string.cc_f12_desc, Capability.SHARE_CHECK)
    }

    private fun bindSection(
        section: CapabilitySectionBinding,
        titleRes: Int,
        descRes: Int,
        capability: Capability
    ) {
        section.tvSectionTitle.setText(titleRes)
        section.tvSectionDesc.setText(descRes)
        section.badgeStatus.bind(CapabilityDetector.detect(this, capability).status)
    }


    private fun render(state: CapabilityCenterUiState) {
        renderF08(state, binding.sectionF08)
        renderF09(state, binding.sectionF09)
        renderF10(state, binding.sectionF10)
        renderF11(state, binding.sectionF11)
        renderF12(binding.sectionF12)
    }

    private fun renderF08(state: CapabilityCenterUiState, section: CapabilitySectionBinding) {
        section.layoutActions.removeAllViews()
        section.layoutItems.removeAllViews()

        section.layoutActions.addView(actionButton(R.string.cc_f08_authorize, "cc.f08.authorize") {
            if (!SystemPages.notificationListener(this)) {
                AppToast.show(this, R.string.cc_system_page_unavailable)
            }
        })
        section.layoutActions.addView(actionButton(R.string.cc_f08_channels, "cc.f08.channels") {
            if (!SystemPages.permissionsAndNotifications(this, packageName)) {
                AppToast.show(this, R.string.cc_system_page_unavailable)
            }
        })
        section.layoutActions.addView(actionButton(
            if (state.notifPaused) R.string.cc_f08_resume else R.string.cc_f08_pause,
            "cc.f08.pause"
        ) { viewModel.setNotifPaused(!state.notifPaused) })
        section.layoutActions.addView(actionButton(R.string.cc_f08_add_app, "cc.f08.add_app") {
            showSingleInput(R.string.cc_f08_add_app, R.string.cc_f08_add_app_hint) { pkg ->
                if (pkg.isBlank()) AppToast.show(this, R.string.cc_input_empty)
                else viewModel.addExcludedApp(pkg)
            }
        })

        val authorized = CapabilityDetector.detect(this, Capability.NOTIFICATION_ACCESS).available
        section.layoutItems.addView(bodyText(getString(
            if (authorized) R.string.cc_f08_status_on else R.string.cc_f08_status_off
        )))
        section.layoutItems.addView(bodyText(getString(
            if (state.notifPaused) R.string.cc_f08_paused else R.string.cc_f08_running
        )))

        if (state.excludedApps.isEmpty()) {
            section.layoutItems.addView(bodyText(getString(R.string.cc_f08_excluded_empty)))
        } else {
            state.excludedApps.forEach { pkg ->
                section.layoutItems.addView(
                    ruleRow(pkg, listOf(R.string.cc_f08_excluded_remove to {
                        viewModel.removeExcludedApp(pkg)
                    }))
                )
            }
        }
    }

    private fun renderF09(state: CapabilityCenterUiState, section: CapabilitySectionBinding) {
        section.layoutActions.removeAllViews()
        section.layoutItems.removeAllViews()

        section.layoutActions.addView(actionButton(R.string.cc_f09_add_block, "cc.f09.add_block") {
            showSingleInput(R.string.cc_f09_add_block, R.string.cc_f09_hint) { domain ->
                viewModel.addDomainRule(domain, false)
            }
        })
        section.layoutActions.addView(actionButton(R.string.cc_f09_add_allow, "cc.f09.add_allow") {
            showSingleInput(R.string.cc_f09_add_allow, R.string.cc_f09_hint) { domain ->
                viewModel.addDomainRule(domain, true)
            }
        })
        section.layoutActions.addView(actionButton(R.string.cc_f09_dns, "cc.f09.dns") {
            showCapabilityInfo(Capability.INTERFERENCE_FILTER)
        })
        if (state.domainRules.isNotEmpty()) {
            section.layoutActions.addView(actionButton(R.string.cc_f09_clear_all, "cc.f09.clear_all") {
                CapabilityConfirmDialog.show(
                    context = this,
                    action = getString(R.string.cc_f09_clear_all),
                    detail = getString(R.string.cc_f09_clear_confirm),
                    danger = true
                ) { viewModel.clearDomainRules() }
            })
        }

        if (state.domainRules.isEmpty()) {
            section.layoutItems.addView(bodyText(getString(R.string.cc_f09_empty)))
            return
        }
        state.domainRules.forEach { rule ->
            val label = getString(
                if (rule.allow) R.string.cc_f09_allow_label else R.string.cc_f09_block_label
            )
            val stateLabel = getString(
                if (rule.enabled) R.string.cc_rule_enabled else R.string.cc_rule_disabled
            )
            val text = "$label · ${rule.domain}\n$stateLabel · ${TimeUtils.formatDateTime(rule.createdAt)}"
            val buttons = mutableListOf<Pair<Int, () -> Unit>>()
            buttons += (if (rule.enabled) R.string.cc_f09_disable else R.string.cc_f09_enable) to {
                viewModel.toggleDomainRule(rule.id)
            }
            buttons += R.string.cc_f09_remove to { viewModel.removeDomainRule(rule.id) }
            section.layoutItems.addView(ruleRow(text, buttons))
        }
    }

    private fun renderF10(state: CapabilityCenterUiState, section: CapabilitySectionBinding) {
        section.layoutActions.removeAllViews()
        section.layoutItems.removeAllViews()

        section.layoutActions.addView(actionButton(R.string.cc_f10_add, "cc.f10.add") {
            showAutomationInput()
        })
        section.layoutActions.addView(actionButton(R.string.cc_f10_battery, "cc.f10.battery") {
            showCapabilityInfo(Capability.AUTOMATION_RULE)
        })

        if (state.automationRules.isEmpty()) {
            section.layoutItems.addView(bodyText(getString(R.string.cc_f10_empty)))
            return
        }
        state.automationRules.forEach { rule ->
            val and = if (rule.condition.isBlank()) ""
            else getString(R.string.cc_f10_rule_and, rule.condition) + " "
            val text = getString(R.string.cc_f10_rule_format, rule.trigger, and, rule.action) +
                "\n" + getString(
                    if (rule.enabled) R.string.cc_rule_enabled else R.string.cc_rule_disabled
                ) + " · " + TimeUtils.formatDateTime(rule.createdAt)
            val buttons = mutableListOf<Pair<Int, () -> Unit>>()
            buttons += (if (rule.enabled) R.string.cc_f09_disable else R.string.cc_f09_enable) to {
                viewModel.toggleAutomationRule(rule.id)
            }
            buttons += R.string.cc_f09_remove to { viewModel.removeAutomationRule(rule.id) }
            section.layoutItems.addView(ruleRow(text, buttons))
        }
    }

    private fun renderF11(state: CapabilityCenterUiState, section: CapabilitySectionBinding) {
        section.layoutItems.removeAllViews()
        IndexSourceKey.entries.forEach { key ->
            val enabled = state.indexSources[key] ?: false
            val real = getString(
                if (key == IndexSourceKey.MEDIA) R.string.cc_f11_media_real
                else R.string.cc_f11_unavailable
            )
            val text = "${key.labelRes}\n$real · " + getString(
                if (enabled) R.string.cc_rule_enabled else R.string.cc_rule_disabled
            )
            val buttons = mutableListOf<Pair<Int, () -> Unit>>()
            buttons += (if (enabled) R.string.cc_f11_disable else R.string.cc_f11_enable) to {
                viewModel.setIndexSource(key, !enabled)
            }
            buttons += R.string.cc_f11_delete to { confirmClearSource(key) }
            section.layoutItems.addView(ruleRow(text, buttons))
        }
    }

    private fun confirmClearSource(key: IndexSourceKey) {
        CapabilityConfirmDialog.show(
            context = this,
            action = getString(R.string.cc_f11_delete),
            detail = getString(R.string.cc_f11_delete_confirm, key.labelRes),
            danger = true
        ) {
            viewModel.clearIndexSource(key)
            AppToast.show(this, getString(R.string.cc_f11_cleared, key.labelRes))
        }
    }

    private fun renderF12(section: CapabilitySectionBinding) {
        section.layoutActions.removeAllViews()
        section.layoutItems.removeAllViews()
        section.layoutActions.addView(actionButton(R.string.cc_f12_go_media, "cc.f12.go_media") {
            AppActions.openTab(this, AppActions.Tabs.MEDIA)
            finish()
        })
        section.layoutActions.addView(actionButton(R.string.cc_f12_info, "cc.f12.info") {
            showCapabilityInfo(Capability.SHARE_CHECK)
        })
        section.layoutItems.addView(bodyText(getString(R.string.cc_f12_check_note)))
    }


    private fun showSingleInput(titleRes: Int, hintRes: Int, onOk: (String) -> Unit) {
        CapabilityInputDialog.show(
            context = this,
            title = getString(titleRes),
            fields = listOf(CapabilityInputDialog.Field(hint = getString(hintRes)))
        ) { values -> onOk(values.firstOrNull().orEmpty()) }
    }

    private fun showAutomationInput() {
        CapabilityInputDialog.show(
            context = this,
            title = getString(R.string.cc_f10_add),
            message = getString(R.string.cc_f10_dialog_message),
            fields = listOf(
                CapabilityInputDialog.Field(
                    label = getString(R.string.cc_f10_label_trigger),
                    hint = getString(R.string.cc_f10_hint_trigger)
                ),
                CapabilityInputDialog.Field(
                    label = getString(R.string.cc_f10_label_condition),
                    hint = getString(R.string.cc_f10_hint_condition)
                ),
                CapabilityInputDialog.Field(
                    label = getString(R.string.cc_f10_label_action),
                    hint = getString(R.string.cc_f10_hint_action)
                )
            )
        ) { values ->
            val trigger = values.getOrNull(0).orEmpty()
            val condition = values.getOrNull(1).orEmpty()
            val action = values.getOrNull(2).orEmpty()
            if (trigger.isEmpty() || action.isEmpty()) {
                AppToast.show(this, R.string.cc_f10_invalid)
            } else {
                viewModel.addAutomationRule(trigger, condition, action)
            }
        }
    }

    private fun showCapabilityInfo(capability: Capability) {
        val result = CapabilityDetector.detect(this, capability)
        val actions = listOf(
            LingmouResponseSheet.Action(getString(com.uoko.core.ui.R.string.action_close)) { }
        )
        LingmouResponseSheet.show(this, result, actions, defaultFocusIndex = 0)
    }


    private fun actionButton(labelRes: Int, tag: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = getString(labelRes)
            this.tag = tag
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Body)
            setTextColor(ContextCompat.getColor(this@CapabilityCenterActivity, com.uoko.core.ui.R.color.brand))
            isClickable = true
            isFocusable = true
            minimumHeight = resources.getDimensionPixelSize(com.uoko.core.ui.R.dimen.touch_target)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), dp(16), dp(8))
            setOnClickListener { onClick() }
        }

    private fun bodyText(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Meta)
        setTextColor(ContextCompat.getColor(this@CapabilityCenterActivity, com.uoko.core.ui.R.color.ink_secondary))
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun ruleRow(text: CharSequence, buttons: List<Pair<Int, () -> Unit>>): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(TextView(this).apply {
            this.text = text
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Meta)
            setTextColor(ContextCompat.getColor(this@CapabilityCenterActivity, com.uoko.core.ui.R.color.ink))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        buttons.forEach { (labelRes, onClick) ->
            row.addView(TextView(this).apply {
                this.text = getString(labelRes)
                setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
                setTextColor(ContextCompat.getColor(this@CapabilityCenterActivity, com.uoko.core.ui.R.color.brand))
                isClickable = true
                isFocusable = true
                minimumHeight = dp(48)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setOnClickListener { onClick() }
            })
        }
        return row
    }

    private fun scrollToTargetSection() {
        val target = intent.getStringExtra(AppActions.EXTRA_CAPABILITY_SECTION).orEmpty()
        val view = when (target) {
            AppActions.Sections.F08_NOTIFICATIONS -> binding.sectionF08.root
            AppActions.Sections.F09_INTERFERENCE -> binding.sectionF09.root
            AppActions.Sections.F10_AUTOMATION -> binding.sectionF10.root
            AppActions.Sections.F11_INDEX -> binding.sectionF11.root
            AppActions.Sections.F12_SHARE_CHECK -> binding.sectionF12.root
            else -> null
        } ?: return
        binding.scrollCapabilityCenter.post {
            binding.scrollCapabilityCenter.smoothScrollTo(0, view.top)
        }
    }
}
