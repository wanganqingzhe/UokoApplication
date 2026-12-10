package com.uoko.feature.emergency.ui

import android.app.Dialog
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.repository.EmergencyConfig
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.util.isVisible
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.feature.emergency.R
import com.uoko.feature.emergency.databinding.ActivityEmergencyScopeBinding
import com.uoko.feature.emergency.databinding.EmgDialogAccessBinding
import com.uoko.feature.emergency.databinding.EmgDialogAuthBinding
import com.uoko.feature.emergency.databinding.EmgItemAppBinding
import com.uoko.feature.emergency.watch.EmergencyWatchdog

class EmergencyScopeActivity : BaseActivity<ActivityEmergencyScopeBinding>() {

    private val viewModel: EmergencyViewModel by viewModels {
        VmFactory { EmergencyViewModel(ServiceLocator.require(), applicationContext) }
    }

    private val selected = linkedSetOf<String>()
    private var renderedApps: List<EmergencyAppOption> = emptyList()
    private var overlayGranted = false
    private var accessEnabled = false
    private var showAll = false

    private var awaitingAccess = false

    override fun createBinding(): ActivityEmergencyScopeBinding =
        ActivityEmergencyScopeBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        selected.clear()
        selected.addAll(viewModel.config.value.protectedPackages)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnBackHome.setOnClickListener { finish() }
        binding.btnAuthorize.setOnClickListener { showAuthExplain() }
        binding.btnOverlay.setOnClickListener {
            if (!openOverlaySettings()) AppToast.show(this, R.string.emg_no_system_page)
        }
        binding.btnAccess.setOnClickListener { showAccessExplain() }

        binding.rowRevokeAuth.setOnClickListener {
            if (!openUsageAccessSettings()) AppToast.show(this, R.string.emg_no_system_page)
        }
        binding.rowRevokeOverlay.setOnClickListener {
            if (!openOverlaySettings()) AppToast.show(this, R.string.emg_no_system_page)
        }
        binding.rowRevokeAccess.setOnClickListener {
            if (!EmergencyWatchdog.openAccessibilitySettings(this)) {
                AppToast.show(this, R.string.emg_no_system_page)
            }
        }
        binding.btnSave.setOnClickListener { save() }
        binding.tvToggleAll.setOnClickListener {
            showAll = !showAll
            binding.tvToggleAll.setText(
                if (showAll) R.string.emg_scope_show_pay else R.string.emg_scope_show_all
            )
            viewModel.loadApps(showAll)
        }

        observeState(viewModel.apps) { renderApps(it) }
        observeState(viewModel.config) { renderAuth(it) }

        viewModel.loadApps(false)
        renderAuth(viewModel.config.value)
        renderOverlayPermission()
        renderAccessibility()
    }

    override fun onResume() {
        super.onResume()
        runCatching { viewModel.refreshAuthorization() }
        val wasMissing = !overlayGranted
        renderOverlayPermission()
        if (wasMissing && overlayGranted) {
            AppToast.show(this, R.string.emg_overlay_toast)
        }
        val accessWasOff = !accessEnabled
        renderAccessibility()
        when {
            accessWasOff && accessEnabled ->
                AppToast.show(this, R.string.emg_access_toast)

            accessWasOff && !accessEnabled && awaitingAccess ->
                AppToast.show(this, R.string.emg_access_back_toast)
        }
        awaitingAccess = false
    }

    private fun renderAccessibility() {
        accessEnabled = EmergencyWatchdog.isAccessibilityEnabled(this)
        binding.tvAccessState.setText(
            if (accessEnabled) R.string.emg_access_on else R.string.emg_access_off
        )
        binding.tvAccessState.setTextColor(
            ContextCompat.getColor(
                this,
                if (accessEnabled) com.uoko.core.ui.R.color.aqua else com.uoko.core.ui.R.color.amber
            )
        )
        binding.tvAccessNote.setText(
            if (accessEnabled) R.string.emg_access_note_on else R.string.emg_access_note_off
        )
        binding.btnAccess.isVisible(!accessEnabled)
        binding.tvRevokeAccessAction.setText(
            if (accessEnabled) R.string.emg_revoke_open else R.string.emg_revoke_open_perm
        )
    }

    private fun showAccessExplain() {
        val dialog = Dialog(this, com.uoko.core.ui.R.style.ThemeOverlay_LingMou_CenteredDialog)
        val binding = EmgDialogAccessBinding.inflate(dialog.layoutInflater)
        dialog.setContentView(binding.root)
        sizeDialog(dialog, heightRatio = 0.84f)

        binding.btnAccessClose.setOnClickListener { dialog.dismiss() }
        binding.btnAccessLater.setOnClickListener { dialog.dismiss() }
        binding.btnAccessGo.setOnClickListener {
            dialog.dismiss()
            openAccessibilitySettings()
        }
        dialog.show()
    }

    private fun openAccessibilitySettings() {
        awaitingAccess = true
        if (!EmergencyWatchdog.openAccessibilitySettings(this)) {
            awaitingAccess = false
            AppToast.show(this, R.string.emg_no_system_page)
        }
    }

    private fun sizeDialog(dialog: Dialog, heightRatio: Float? = null) {
        val metrics = resources.displayMetrics
        val side = resources.getDimensionPixelSize(com.uoko.core.ui.R.dimen.space_page) * 2
        val maxWindow = (480f * metrics.density).toInt() + side
        val height = heightRatio?.let { (metrics.heightPixels * it).toInt() }
            ?: WindowManager.LayoutParams.WRAP_CONTENT
        dialog.window?.setLayout(minOf(metrics.widthPixels, maxWindow), height)
    }

    private fun renderOverlayPermission() {
        overlayGranted = Settings.canDrawOverlays(this)
        binding.tvOverlayState.setText(
            if (overlayGranted) R.string.emg_overlay_granted else R.string.emg_overlay_missing
        )
        binding.tvOverlayState.setTextColor(
            ContextCompat.getColor(
                this,
                if (overlayGranted) com.uoko.core.ui.R.color.aqua else com.uoko.core.ui.R.color.amber
            )
        )
        binding.btnOverlay.isVisible(!overlayGranted)
        binding.tvRevokeOverlayAction.setText(
            if (overlayGranted) R.string.emg_revoke_open else R.string.emg_revoke_open_perm
        )
    }

    private fun openOverlaySettings(): Boolean {
        val uri = Uri.parse("package:$packageName")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val single = Intent("android.settings.MANAGE_APP_OVERLAY_PERMISSION", uri)
            if (runCatching { startActivity(single) }.isSuccess) return true
        }
        return runCatching {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, uri))
        }.isSuccess
    }

    private fun renderAuth(config: EmergencyConfig) {
        val granted = config.authorized
        binding.tvAuthState.setText(if (granted) R.string.emg_auth_granted else R.string.emg_auth_missing)
        binding.tvAuthState.setTextColor(
            ContextCompat.getColor(this, if (granted) com.uoko.core.ui.R.color.aqua else com.uoko.core.ui.R.color.amber)
        )
        binding.btnAuthorize.isVisible(!granted)
        binding.tvRevokeAuthAction.setText(
            if (granted) R.string.emg_revoke_open else R.string.emg_revoke_open_perm
        )
    }

    private fun renderApps(apps: List<EmergencyAppOption>) {
        renderedApps = apps
        binding.layoutApps.removeAllViews()
        binding.tvAppsEmpty.isVisible(apps.isEmpty())

        apps.forEach { app ->
            val row = EmgItemAppBinding.inflate(layoutInflater, binding.layoutApps, false)
            row.ivAppIcon.setImageDrawable(app.icon)
            row.tvAppName.text = app.label
            row.swApp.isChecked = app.packageName in selected
            applyAppState(row, app.packageName in selected, app.pinned)
            row.swApp.setOnCheckedChangeListener { _, checked ->
                if (checked) selected.add(app.packageName) else selected.remove(app.packageName)
                applyAppState(row, checked, app.pinned)
                updateAppsNote()
            }
            row.root.setOnClickListener { row.swApp.toggle() }
            binding.layoutApps.addView(row.root)
        }

        updateAppsNote()
    }

    private fun updateAppsNote() {
        val pinned = renderedApps.filter { it.pinned }
        val allPinnedOn = pinned.isNotEmpty() && pinned.all { it.packageName in selected }
        binding.tvAppsNote.text = if (allPinnedOn) {
            getString(R.string.emg_scope_apps_note_in, pinned.joinToString("、") { it.label })
        } else {
            getString(R.string.emg_scope_apps_note)
        }
    }

    private fun applyAppState(row: EmgItemAppBinding, checked: Boolean, pinned: Boolean = false) {
        row.tvAppState.setText(
            when {
                checked && pinned -> R.string.emg_app_selected_default
                checked -> R.string.emg_app_selected
                else -> R.string.emg_app_unselected
            }
        )
        row.tvAppState.setTextColor(
            ContextCompat.getColor(
                this,
                if (checked) com.uoko.core.ui.R.color.aqua else com.uoko.core.ui.R.color.ink_tertiary
            )
        )
    }

    private fun save() {
        when (val result = viewModel.saveAndEnable(selected)) {
            is EmergencySaveResult.Started -> {
                EmergencyWatchdog.sync(this)
                EmergencyWatchdog.requestNotificationPermission(this)
                AppToast.show(this, getString(R.string.emg_saved_on, result.count))
                finish()
            }

            EmergencySaveResult.SavedOnly -> AppToast.show(this, R.string.emg_saved_off)

            EmergencySaveResult.NeedScope -> AppToast.show(this, R.string.emg_need_scope)

            EmergencySaveResult.NeedAuth -> {
                AppToast.show(this, R.string.emg_need_auth)
                showAuthExplain()
            }
        }
    }

    private fun showAuthExplain() {
        val dialog = Dialog(this, com.uoko.core.ui.R.style.ThemeOverlay_LingMou_CenteredDialog)
        val binding = EmgDialogAuthBinding.inflate(dialog.layoutInflater)
        dialog.setContentView(binding.root)
        sizeDialog(dialog)

        binding.btnAuthClose.setOnClickListener { dialog.dismiss() }
        binding.btnAuthLater.setOnClickListener { dialog.dismiss() }
        binding.btnAuthGo.setOnClickListener {
            dialog.dismiss()
            if (!openUsageAccessSettings()) AppToast.show(this, R.string.emg_no_system_page)
        }
        dialog.show()
    }

    private fun openUsageAccessSettings(): Boolean {
        val byAction = runCatching {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }.isSuccess
        if (byAction) return true
        val component = ComponentName(
            "com.android.settings",
            "com.android.settings.Settings\$UsageAccessSettingsActivity"
        )
        return runCatching { startActivity(Intent().setComponent(component)) }.isSuccess
    }
}
