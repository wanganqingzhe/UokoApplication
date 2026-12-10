package com.uoko.feature.privacy.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.uoko.core.common.capability.Capability
import com.uoko.core.common.capability.CapabilityDetector
import com.uoko.core.common.capability.CapabilityStatus
import com.uoko.core.common.route.SystemPages
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.repository.VaultEntry
import com.uoko.core.data.repository.VaultLog
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.dialog.ConfirmSheet
import com.uoko.core.ui.dialog.LingmouResponseSheet
import com.uoko.core.ui.security.DeviceAuth
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.feature.privacy.R
import com.uoko.feature.privacy.databinding.ActivityVaultBinding

class VaultActivity : BaseActivity<ActivityVaultBinding>() {

    private val viewModel: VaultViewModel by viewModels {
        VmFactory { VaultViewModel(ServiceLocator.require()) }
    }

    private var pendingMoveOutId: String? = null
    private var limitedSheetShown = false

    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) {
            AppToast.show(this, R.string.vault_import_no_file)
            return@registerForActivityResult
        }
        val inputs = uris.map { it to displayName(it) }
        ConfirmSheet.show(
            context = this,
            title = R.string.vault_import_title,
            message = getString(R.string.vault_import_desc, inputs.size),
            confirmText = R.string.vault_import_confirm,
            eyebrow = com.uoko.core.ui.R.string.state_local_only
        ) { viewModel.importFiles(inputs) }
    }

    private val pickPackage = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            AppToast.show(this, R.string.vault_import_package_no_file)
            return@registerForActivityResult
        }
        viewModel.importPackage(uri) { result ->
            AppToast.show(
                this,
                when {
                    result > 0 -> getString(R.string.vault_import_package_ok, result)
                    result == 0 -> getString(R.string.vault_import_package_empty)
                    else -> getString(R.string.vault_import_package_failed)
                }
            )
        }
    }

    private val createExportDoc = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            viewModel.exportPackage(uri)
        }
    }

    private val createMoveOutDoc = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        val id = pendingMoveOutId
        pendingMoveOutId = null
        if (result.resultCode != Activity.RESULT_OK || uri == null || id == null) {
            return@registerForActivityResult
        }
        viewModel.writePlainCopy(id, uri) { ok ->
            if (!ok) {
                AppToast.show(this, R.string.vault_move_out_failed)
                return@writePlainCopy
            }
            AppToast.show(this, R.string.vault_move_out_ok)
            ConfirmSheet.show(
                context = this,
                title = R.string.vault_remove_copy_title,
                message = getString(R.string.vault_remove_copy_desc),
                confirmText = R.string.vault_remove_copy_confirm,
                cancelText = R.string.vault_remove_copy_keep,
                danger = true
            ) { viewModel.removeVaultCopy(id) }
        }
    }

    private val deviceCredential = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.setUnlocked(true)
        } else {
            AppToast.show(this, R.string.vault_unlock_failed)
        }
    }

    override fun createBinding(): ActivityVaultBinding =
        ActivityVaultBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnImport.tag = "vault.import"
        binding.btnImport.setOnClickListener { pickFiles.launch(arrayOf("*/*")) }
        binding.btnExport.tag = "privacy.export.local"
        binding.btnExport.setOnClickListener { confirmExport() }
        binding.btnImportPackage.tag = "vault.import_package"
        binding.btnImportPackage.setOnClickListener { confirmImportPackage() }
        binding.btnClear.tag = "vault.clear"
        binding.btnClear.setOnClickListener { confirmClear() }

        observeState(viewModel.state) { render(it) }
        collectEvents(viewModel.events) { resId -> AppToast.show(this, resId) }
    }


    private fun render(state: VaultUiState) {
        if (state.loading) return
        binding.tvStatus.setText(
            if (state.cryptoAvailable) R.string.vault_status_ready
            else R.string.vault_status_keystore_off
        )

        val auth = DeviceAuth.availability(this)
        when {
            !state.cryptoAvailable || auth == DeviceAuth.Availability.NO_LOCK -> {
                showGateLimited(state.cryptoAvailable, auth)
            }
            !state.introDone -> showGateIntro()
            !state.unlocked -> showGateLocked()
            else -> showContent(state)
        }
    }

    private fun showContent(state: VaultUiState) {
        binding.layoutGate.isVisible = false
        binding.layoutContent.isVisible = true
        renderEntries(state.entries)
        renderLog(state.logs)
    }

    private fun showGateLimited(cryptoOk: Boolean, auth: DeviceAuth.Availability) {
        binding.layoutContent.isVisible = false
        binding.layoutGate.isVisible = true
        binding.tvGateTitle.setText(R.string.vault_limited_title)
        binding.tvGateDesc.text = if (!cryptoOk) {
            getString(R.string.vault_limited_keystore)
        } else {
            getString(R.string.vault_gate_no_credential)
        }
        binding.btnGatePrimary.text = getString(R.string.vault_gate_recheck)
        binding.btnGatePrimary.tag = "vault.recheck"
        binding.btnGatePrimary.setOnClickListener { viewModel.refresh() }
        if (!limitedSheetShown) {
            limitedSheetShown = true
            showLimitedResponse(cryptoOk, auth)
        }
    }

    private fun showGateIntro() {
        binding.layoutContent.isVisible = false
        binding.layoutGate.isVisible = true
        binding.tvGateTitle.setText(R.string.vault_intro_title)
        binding.tvGateDesc.text = getString(
            R.string.vault_gate_intro_desc,
            getString(R.string.vault_intro_fact),
            getString(R.string.vault_intro_impact),
            getString(R.string.vault_intro_alt)
        )
        binding.btnGatePrimary.text = getString(R.string.vault_intro_agree)
        binding.btnGatePrimary.tag = "privacy.vault.open"
        binding.btnGatePrimary.setOnClickListener {
            viewModel.markIntroDone()
            requestUnlock()
        }
    }

    private fun showGateLocked() {
        binding.layoutContent.isVisible = false
        binding.layoutGate.isVisible = true
        binding.tvGateTitle.setText(R.string.vault_locked_title)
        binding.tvGateDesc.setText(R.string.vault_locked_desc)
        binding.btnGatePrimary.text = getString(R.string.vault_unlock)
        binding.btnGatePrimary.tag = "privacy.vault.open"
        binding.btnGatePrimary.setOnClickListener { requestUnlock() }
    }

    private fun showLimitedResponse(cryptoOk: Boolean, auth: DeviceAuth.Availability) {
        val biometric = CapabilityDetector.detect(this, Capability.BIOMETRIC)
        val fact = buildString {
            if (!cryptoOk) append(getString(R.string.vault_limited_keystore))
            else append(biometric.detail)
        }
        val actions = mutableListOf<LingmouResponseSheet.Action>()
        if (auth == DeviceAuth.Availability.NO_LOCK) {
            actions += LingmouResponseSheet.Action(getString(R.string.vault_gate_view_limit)) {
                if (!SystemPages.biometricEnroll(this)) {
                    AppToast.show(this, com.uoko.core.ui.R.string.action_settings)
                }
            }
        }
        actions += LingmouResponseSheet.Action(getString(R.string.vault_gate_recheck)) {
            viewModel.refresh()
        }
        actions += LingmouResponseSheet.Action(getString(com.uoko.core.ui.R.string.action_close)) { }
        LingmouResponseSheet.show(
            this,
            LingmouResponseSheet.Content(
                code = "CAPABILITY_RECOVERY_UNAVAILABLE",
                title = getString(R.string.vault_limited_title),
                fact = fact,
                impact = if (!cryptoOk) getString(R.string.vault_intro_impact)
                else biometric.impact,
                status = CapabilityStatus.DEVICE_LIMITED,
                systemDetail = "AndroidKeyStore / KeyguardManager.isDeviceSecure",
                alternatives = getString(R.string.vault_limited_alt),
                actions = actions,
                defaultFocusIndex = actions.lastIndex
            )
        )
    }


    private fun requestUnlock() {
        val title = getString(R.string.vault_legacy_title)
        val subtitle = getString(R.string.vault_legacy_subtitle)
        DeviceAuth.authenticate(
            activity = this,
            title = title,
            subtitle = subtitle,
            onSuccess = { viewModel.setUnlocked(true) },
            onFailure = { AppToast.show(this, R.string.vault_unlock_failed) },
            onUnavailable = {
                val legacy = DeviceAuth.legacyIntent(this, title, subtitle)
                if (legacy != null) {
                    deviceCredential.launch(legacy)
                } else {
                    AppToast.show(this, R.string.vault_unlock_no_entry)
                }
            }
        )
    }


    private fun confirmExport() {
        ConfirmSheet.show(
            context = this,
            title = R.string.vault_export_title,
            message = getString(R.string.vault_export_desc),
            confirmText = R.string.vault_export_confirm,
            note = getString(R.string.vault_export_note)
        ) {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_TITLE, "lingmou-vault-${System.currentTimeMillis()}.lmv")
            }
            createExportDoc.launch(intent)
        }
    }

    private fun confirmImportPackage() {
        ConfirmSheet.show(
            context = this,
            title = R.string.vault_import_package_title,
            message = getString(R.string.vault_import_package_desc),
            confirmText = R.string.vault_import_package_confirm
        ) { pickPackage.launch(arrayOf("*/*")) }
    }

    private fun confirmClear() {
        if (viewModel.state.value.entries.isEmpty()) {
            AppToast.show(this, R.string.vault_clear_empty)
            return
        }
        ConfirmSheet.show(
            context = this,
            title = R.string.vault_clear_title,
            message = getString(R.string.vault_clear_desc),
            confirmText = R.string.vault_clear_confirm,
            danger = true
        ) { viewModel.clearAll() }
    }


    private fun renderEntries(entries: List<VaultEntry>) {
        binding.layoutEntries.removeAllViews()
        if (entries.isEmpty()) {
            binding.tvEntriesCount.setText(R.string.vault_entries_empty)
            return
        }
        val total = entries.sumOf { it.sizeBytes }
        binding.tvEntriesCount.text = getString(
            R.string.vault_entries_count,
            entries.size,
            FormatUtils.formatFileSize(total)
        )
        entries.forEach { binding.layoutEntries.addView(entryCard(it)) }
    }

    private fun entryCard(entry: VaultEntry): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 12)
            background = ContextCompat.getDrawable(
                this@VaultActivity,
                com.uoko.core.ui.R.drawable.core_ui_bg_panel
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        card.addView(TextView(this).apply {
            text = entry.displayName
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_RowTitle)
            setTextColor(ContextCompat.getColor(this@VaultActivity, com.uoko.core.ui.R.color.ink))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            contentDescription = getString(R.string.vault_entry_desc)
        })
        card.addView(TextView(this).apply {
            text = getString(
                R.string.vault_entry_meta,
                TimeUtils.formatDateTime(entry.addedAt),
                FormatUtils.formatFileSize(entry.sizeBytes)
            )
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
            setTextColor(
                ContextCompat.getColor(this@VaultActivity, com.uoko.core.ui.R.color.ink_secondary)
            )
            setPadding(0, 4, 0, 4)
        })
        card.addView(actionButton(R.string.vault_move_out, "vault.move_out") {
            pendingMoveOutId = entry.id
            ConfirmSheet.show(
                context = this@VaultActivity,
                title = R.string.vault_move_out_title,
                message = getString(R.string.vault_move_out_desc, entry.displayName),
                confirmText = R.string.vault_move_out_confirm,
                eyebrow = com.uoko.core.ui.R.string.sheet_eyebrow_recoverable
            ) {
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = entry.mimeType.ifBlank { "application/octet-stream" }
                    putExtra(Intent.EXTRA_TITLE, entry.displayName)
                }
                createMoveOutDoc.launch(intent)
            }
        })
        return card
    }

    private fun renderLog(logs: List<VaultLog>) {
        binding.layoutLog.removeAllViews()
        if (logs.isEmpty()) {
            binding.layoutLog.addView(bodyText(getString(R.string.vault_log_empty)))
            return
        }
        logs.asReversed().take(10).forEach { log ->
            val label = when (log.action) {
                "ADD" -> getString(R.string.vault_log_add)
                "REMOVE" -> getString(R.string.vault_log_remove)
                "EXPORT" -> getString(R.string.vault_log_export)
                "IMPORT" -> getString(R.string.vault_log_import)
                "CLEAR" -> getString(R.string.vault_log_clear)
                else -> log.action
            }
            val suffix = if (log.count > 1) getString(R.string.vault_log_count, log.count) else ""
            binding.layoutLog.addView(
                bodyText("${TimeUtils.formatDateTime(log.at)}  $label$suffix")
            )
        }
    }

    private fun actionButton(textRes: Int, tag: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = getString(textRes)
            this.tag = tag
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
            setTextColor(ContextCompat.getColor(this@VaultActivity, com.uoko.core.ui.R.color.brand))
            isClickable = true
            isFocusable = true
            minHeight = resources.getDimensionPixelSize(com.uoko.core.ui.R.dimen.touch_target)
            setPadding(0, 12, 32, 12)
            setOnClickListener { onClick() }
        }

    private fun bodyText(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
        setTextColor(
            ContextCompat.getColor(this@VaultActivity, com.uoko.core.ui.R.color.ink_secondary)
        )
        setPadding(0, 4, 0, 4)
    }

    private fun displayName(uri: Uri): String = runCatching {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && idx >= 0) cursor.getString(idx) else null
        }
    }.getOrNull() ?: getString(R.string.vault_import_no_file)
}
