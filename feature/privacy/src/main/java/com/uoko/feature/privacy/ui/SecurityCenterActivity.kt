package com.uoko.feature.privacy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import com.uoko.core.common.capability.CapabilityStatus
import com.uoko.core.common.route.SystemPages
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.QuarantineEntry
import com.uoko.core.data.model.ScanReport
import com.uoko.core.data.model.ScanVerdict
import com.uoko.core.data.model.SecurityFinding
import com.uoko.core.data.model.SecurityScanState
import com.uoko.core.data.repository.ScanProgress
import com.uoko.core.data.repository.SecurityRepository
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.dialog.ConfirmSheet
import com.uoko.core.ui.dialog.LingmouResponseSheet
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.util.observeState
import com.uoko.core.ui.widget.AppToast
import com.uoko.feature.privacy.R
import com.uoko.feature.privacy.databinding.ActivitySecurityCenterBinding

class SecurityCenterActivity : BaseActivity<ActivitySecurityCenterBinding>() {

    private val viewModel: SecurityCenterViewModel by viewModels {
        VmFactory { SecurityCenterViewModel(ServiceLocator.require()) }
    }

    private var activeFinding: SecurityFinding? = null
    private var scannedScopeLabel: String = ""
    private var shaExpanded = false
    private val removedOriginalIds = mutableSetOf<String>()

    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) {
            AppToast.show(this, R.string.security_no_file)
            return@registerForActivityResult
        }
        val inputs = uris.map { it to displayName(it) }
        ConfirmSheet.show(
            context = this,
            title = R.string.security_scope_confirm,
            message = getString(R.string.security_scope_confirm_desc, inputs.size),
            confirmText = R.string.security_start_scan,
            eyebrow = com.uoko.core.ui.R.string.state_local_only
        ) {
            scannedScopeLabel = getString(
                R.string.security_v33_scope_selected,
                inputs.joinToString("、") { it.second }
            )
            viewModel.scanUris(inputs)
        }
    }

    override fun createBinding(): ActivitySecurityCenterBinding =
        ActivitySecurityCenterBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnQuickScan.setOnClickListener {
            ConfirmSheet.show(
                context = this,
                title = R.string.security_quick_scope_title,
                message = getString(R.string.security_quick_scope_desc),
                confirmText = R.string.security_start_scan
            ) {
                scannedScopeLabel = getString(R.string.security_v33_scope_quick)
                viewModel.quickScan()
            }
        }
        binding.btnPickApk.setOnClickListener { pickFiles.launch(arrayOf("*/*")) }
        binding.btnScanFolder.setOnClickListener {
            ConfirmSheet.show(
                context = this,
                title = R.string.security_folder_scope_title,
                message = getString(R.string.security_folder_scope_desc),
                confirmText = R.string.security_choose_files
            ) { pickFiles.launch(arrayOf("*/*")) }
        }
        binding.btnPlayProtect.tag = "security.open_play_protect"
        binding.btnPlayProtect.setOnClickListener {
            if (!SystemPages.playProtect(this)) {
                AppToast.show(this, R.string.security_system_page_unavailable)
            }
        }
        binding.btnPauseResume.tag = "security.scan.pause"
        binding.btnPauseResume.setOnClickListener {
            val paused = viewModel.progress.value.state == SecurityScanState.PAUSED
            if (paused) viewModel.resume() else viewModel.pause()
            binding.btnPauseResume.text = getString(
                if (paused) R.string.security_pause else R.string.security_resume
            )
        }
        binding.btnCancel.tag = "security.scan.cancel"
        binding.btnCancel.setOnClickListener {
            viewModel.cancel()
            AppToast.show(this, R.string.security_cancelled)
        }
        binding.btnOpenQuarantine.tag = "privacy.vault.open"
        binding.btnOpenQuarantine.setOnClickListener { showQuarantineZone() }

        binding.btnQcBack.setOnClickListener { showMain() }
        binding.btnQcCancel.setOnClickListener { showMain() }
        binding.btnQcConfirm.tag = "security.quarantine.confirm"
        binding.btnQcConfirm.setOnClickListener { commitQuarantine() }

        binding.btnQzBack.setOnClickListener { showMain() }

        binding.btnRoBack.setOnClickListener { showMain() }
        binding.btnRoSecondary.tag = "security.remove_original.cancel"
        binding.btnRoSecondary.setOnClickListener { showMain() }
        binding.btnRoPrimary.tag = "security.remove_original.system"
        binding.btnRoPrimary.setOnClickListener { confirmRemoveOriginal() }

        observeState(viewModel.progress) { renderProgress(it) }
        observeState(viewModel.report) { report ->
            if (report != null) renderFindings(report)
        }
        collectEvents(viewModel.events) { resId -> AppToast.show(this, resId) }
        renderStatus()
        renderLog()
    }


    private fun showScreen(screen: View) {
        binding.securityMainRoot.isVisible = screen === binding.securityMainRoot
        binding.screenQuarantineConfirm.isVisible = screen === binding.screenQuarantineConfirm
        binding.screenQuarantineZone.isVisible = screen === binding.screenQuarantineZone
        binding.screenRemoveOriginal.isVisible = screen === binding.screenRemoveOriginal
    }

    private fun showMain() = showScreen(binding.securityMainRoot)


    private fun renderProgress(p: ScanProgress) {
        val running = p.state == SecurityScanState.RUNNING || p.state == SecurityScanState.PAUSED
        binding.layoutProgress.isVisible = running
        binding.tvStatus.text = when (p.state) {
            SecurityScanState.RUNNING -> getString(R.string.security_state_running)
            SecurityScanState.PAUSED -> getString(R.string.security_state_paused)
            SecurityScanState.DONE -> getString(R.string.security_state_done)
            SecurityScanState.CANCELLED -> getString(R.string.security_state_cancelled)
            SecurityScanState.IDLE -> getString(R.string.security_state_idle)
        }
        if (!running) {
            renderStatus()
            renderLog()
            return
        }

        if (p.hasTotal) {
            val percent = ((p.current * 100L) / p.total).toInt().coerceIn(0, 100)
            binding.ringProgress.setProgress(percent)
            binding.tvProgressBig.text = p.current.toString()
            binding.tvProgressSub.text = getString(R.string.security_v33_progress_total, p.total)
            binding.tvProgress.text =
                getString(R.string.security_v33_progress_count, p.current, p.total)
            binding.progressScan.isIndeterminate = false
            binding.progressScan.max = p.total
            binding.progressScan.progress = p.current
        } else {
            binding.ringProgress.setProgress(0)
            binding.tvProgressBig.text = p.current.toString()
            binding.tvProgressSub.text =
                getString(R.string.security_v33_progress_unknown_sub, p.current)
            binding.tvProgress.text =
                getString(R.string.security_progress_unknown, p.current, p.stage)
            binding.progressScan.isIndeterminate = true
        }
        binding.tvStageValue.text = p.stage
        binding.tvScopeValue.text = scannedScopeLabel.ifBlank {
            getString(R.string.security_scope_none)
        }
        binding.btnPauseResume.text = getString(
            if (p.state == SecurityScanState.PAUSED) R.string.security_resume else R.string.security_pause
        )
    }

    private fun renderStatus() {
        val last = viewModel.lastReport
        binding.tvLastCheck.text = if (last == null) {
            getString(R.string.security_never_checked)
        } else {
            getString(
                R.string.security_last_check,
                TimeUtils.formatDateTime(last.finishedAt),
                last.checkedCount,
                last.skippedCount
            )
        }
        binding.tvRules.text = getString(
            R.string.security_rules,
            viewModel.ruleVersion,
            viewModel.ruleDate,
            if (viewModel.rulesVerified) getString(R.string.security_rules_verified, viewModel.rulesDigest)
            else getString(R.string.security_rules_unverified)
        )
        binding.tvScope.text = getString(
            R.string.security_scope_summary,
            last?.scope ?: getString(R.string.security_scope_none),
            SecurityRepository.NOT_SCANNED_SCOPE
        )
    }


    private fun renderFindings(report: ScanReport) {
        binding.layoutFindings.removeAllViews()
        if (report.findings.isEmpty()) {
            binding.layoutFindings.addView(bodyText(getString(R.string.security_no_findings)))
            return
        }
        report.findings.groupBy { it.verdict }.forEach { (verdict, items) ->
            binding.layoutFindings.addView(
                sectionText(
                    getString(R.string.security_v33_verdict_count, verdict.label, items.size),
                    verdictColor(verdict)
                )
            )
            items.forEach { binding.layoutFindings.addView(findingCard(it)) }
        }
        renderStatus()
        renderLog()
    }

    private fun findingCard(finding: SecurityFinding): View {
        val card = layoutInflater.inflate(R.layout.item_security_finding, binding.layoutFindings, false)
        val suspicious = finding.verdict != ScanVerdict.NO_RISK_FOUND &&
            finding.verdict != ScanVerdict.UNABLE_TO_SCAN

        val verdictView = card.findViewById<TextView>(R.id.tvFindingVerdict)
        verdictView.text = finding.verdict.label
        val color = verdictColor(finding.verdict)
        verdictView.setTextColor(color)
        val muted = Color.argb(
            70,
            Color.red(color), Color.green(color), Color.blue(color)
        )
        ViewCompat.setBackgroundTintList(verdictView, ColorStateList.valueOf(muted))

        card.findViewById<TextView>(R.id.tvFindingEyebrow).isVisible = suspicious
        card.findViewById<TextView>(R.id.tvFindingName).text = finding.target
        card.findViewById<TextView>(R.id.tvFindingMeta).text = buildString {
            append(
                getString(
                    R.string.security_v33_file_meta,
                    FormatUtils.formatFileSizeCompact(finding.sizeBytes),
                    TimeUtils.formatDateTime(finding.scannedAt)
                )
            )
            if (removedOriginalIds.contains(finding.id) || finding.originalRemoved) {
                append(" · ").append(getString(R.string.security_v33_removed_label))
            }
        }

        val riskValue = card.findViewById<TextView>(R.id.tvRiskValue)
        riskValue.text = when (finding.verdict) {
            ScanVerdict.KNOWN_MALICIOUS, ScanVerdict.HIGH_RISK, ScanVerdict.NEEDS_REVIEW ->
                getString(R.string.security_v33_risk_suspicious, finding.confidence.label)
            ScanVerdict.NO_RISK_FOUND -> getString(R.string.security_v33_risk_none)
            ScanVerdict.UNABLE_TO_SCAN -> getString(R.string.security_v33_risk_unable)
        }
        riskValue.setTextColor(
            when (finding.verdict) {
                ScanVerdict.KNOWN_MALICIOUS, ScanVerdict.HIGH_RISK, ScanVerdict.NEEDS_REVIEW -> color
                ScanVerdict.NO_RISK_FOUND -> ContextCompat.getColor(this, com.uoko.core.ui.R.color.aqua)
                else -> ContextCompat.getColor(this, com.uoko.core.ui.R.color.ink_secondary)
            }
        )
        card.findViewById<TextView>(R.id.tvEvidenceValue).text =
            finding.evidence.joinToString("、") { it.label }.ifBlank { "—" }
        card.findViewById<TextView>(R.id.tvRuleValue).text =
            getString(R.string.security_v33_rule_value, finding.ruleVersion)

        val shaView = card.findViewById<TextView>(R.id.tvShaValue)
        val shaToggle = card.findViewById<TextView>(R.id.btnShaToggle)
        fun renderSha() {
            shaView.text = if (finding.sha256.isBlank()) {
                getString(R.string.security_v33_sha_missing)
            } else if (shaExpanded || finding.sha256.length <= 24) {
                finding.sha256
            } else {
                "${finding.sha256.take(16)}…"
            }
            shaToggle.text = getString(
                if (shaExpanded) R.string.security_v33_sha_hide else R.string.security_v33_sha_view
            )
        }
        renderSha()
        shaToggle.setOnClickListener {
            shaExpanded = !shaExpanded
            renderSha()
        }
        card.findViewById<View>(R.id.btnShaCopy).setOnClickListener {
            if (finding.sha256.isBlank()) {
                AppToast.show(this, R.string.security_v33_sha_missing)
            } else {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("sha256", finding.sha256))
                AppToast.show(this, R.string.security_v33_sha_copied)
            }
        }

        card.findViewById<TextView>(R.id.tvCoverageChecked).text =
            getString(R.string.security_v33_coverage_checked, finding.scope)
        card.findViewById<TextView>(R.id.tvCoverageUnscanned).text =
            getString(R.string.security_v33_coverage_unscanned, finding.notScanned)
        card.findViewById<View>(R.id.btnCoverageDetail).setOnClickListener {
            showScopeDetail(finding)
        }

        val canOperateFile = suspicious && finding.sourceUri != null
        card.findViewById<View>(R.id.btnFindingQuarantine).isVisible = canOperateFile
        card.findViewById<View>(R.id.btnFindingQuarantine).setOnClickListener {
            confirmQuarantine(finding)
        }
        card.findViewById<View>(R.id.btnFindingOther).setOnClickListener { showEvidence(finding) }

        val hasCopy = viewModel.quarantineEntries.any { it.id == finding.id }
        card.findViewById<View>(R.id.btnFindingRemove).isVisible =
            canOperateFile && (finding.quarantined || hasCopy)
        card.findViewById<View>(R.id.btnFindingRemove).setOnClickListener {
            showRemoveOriginal(finding)
        }
        return card
    }

    private fun showScopeDetail(finding: SecurityFinding) {
        LingmouResponseSheet.show(
            this,
            LingmouResponseSheet.Content(
                code = "SECURITY_SCAN_SCOPE_LIMITED",
                title = getString(R.string.security_v33_coverage_title),
                fact = finding.scope,
                impact = finding.notScanned,
                status = CapabilityStatus.DEVICE_LIMITED,
                alternatives = getString(R.string.security_evidence_alternatives),
                actions = listOf(
                    LingmouResponseSheet.Action(
                        getString(com.uoko.core.ui.R.string.action_close)
                    ) { }
                ),
                defaultFocusIndex = 0
            )
        )
    }

    private fun showEvidence(finding: SecurityFinding) {
        val suspicious = finding.verdict != ScanVerdict.NO_RISK_FOUND &&
            finding.verdict != ScanVerdict.UNABLE_TO_SCAN
        val actions = buildList {
            if (finding.sourceUri != null && suspicious) {
                add(
                    LingmouResponseSheet.Action(getString(R.string.security_v33_primary_quarantine)) {
                        confirmQuarantine(finding)
                    }
                )
            }
            if (finding.sourceUri != null && suspicious &&
                (finding.quarantined || viewModel.quarantineEntries.any { it.id == finding.id })
            ) {
                add(
                    LingmouResponseSheet.Action(getString(R.string.security_v33_remove_original)) {
                        showRemoveOriginal(finding)
                    }
                )
            }
            if (finding.packageName != null) {
                add(
                    LingmouResponseSheet.Action(getString(R.string.security_app_info)) {
                        SystemPages.appInfo(this@SecurityCenterActivity, finding.packageName!!)
                    }
                )
            }
            add(
                LingmouResponseSheet.Action(getString(R.string.security_ignore)) {
                    viewModel.ignore(finding)
                    AppToast.show(this@SecurityCenterActivity, R.string.security_ignored)
                    renderLog()
                }
            )
            add(
                LingmouResponseSheet.Action(
                    getString(com.uoko.core.ui.R.string.action_close)
                ) { }
            )
        }
        LingmouResponseSheet.show(
            this,
            LingmouResponseSheet.Content(
                code = when {
                    finding.verdict == ScanVerdict.UNABLE_TO_SCAN ->
                        "SECURITY_REMEDIATION_SYSTEM_ONLY"
                    suspicious -> "SECURITY_SCAN_SUSPICIOUS"
                    else -> "SECURITY_SCAN_SCOPE_LIMITED"
                },
                title = if (suspicious) getString(R.string.security_evidence_title)
                else getString(R.string.security_no_verdict_title),
                fact = finding.detail,
                impact = getString(R.string.security_finding_scope, finding.scope, finding.notScanned),
                status = if (suspicious) CapabilityStatus.DEVICE_LIMITED else CapabilityStatus.UNAVAILABLE,
                systemDetail = getString(
                    R.string.security_evidence_system,
                    finding.ruleVersion,
                    finding.sha256.take(16).ifBlank { getString(R.string.security_v33_sha_missing) },
                    finding.confidence.label
                ),
                alternatives = getString(R.string.security_evidence_alternatives),
                actions = actions,
                defaultFocusIndex = actions.lastIndex
            )
        )
    }


    private fun confirmQuarantine(finding: SecurityFinding) {
        activeFinding = finding
        binding.tvQcFileName.text = finding.target
        binding.tvQcFileMeta.text = getString(
            R.string.security_v33_file_meta,
            FormatUtils.formatFileSizeCompact(finding.sizeBytes),
            getString(R.string.security_v33_rule_value, finding.ruleVersion)
        )
        showScreen(binding.screenQuarantineConfirm)
    }

    private fun commitQuarantine() {
        val finding = activeFinding ?: return
        val ok = viewModel.quarantine(finding)
        AppToast.show(
            this,
            if (ok) R.string.security_quarantine_ok else R.string.security_quarantine_failed
        )
        renderLog()
        showMain()
        if (ok) {
            viewModel.report.value?.let { renderFindings(it) }
            showQuarantineZone()
        }
    }


    private fun showQuarantineZone() {
        renderQuarantineZone()
        showScreen(binding.screenQuarantineZone)
    }

    private fun renderQuarantineZone() {
        val entries = viewModel.quarantineEntries
        binding.tvQzCount.text = getString(R.string.security_v33_qz_count, entries.size)
        binding.layoutQuarantineList.removeAllViews()
        if (entries.isEmpty()) {
            binding.layoutQuarantineList.addView(bodyText(getString(R.string.security_v33_qz_empty)))
        } else {
            val findings = viewModel.report.value?.findings.orEmpty()
            entries.forEach { entry ->
                binding.layoutQuarantineList.addView(quarantineEntryCard(entry, findings))
            }
        }
        renderLogInto(binding.layoutQuarantineLog)
    }

    private fun quarantineEntryCard(entry: QuarantineEntry, findings: List<SecurityFinding>): View {
        val card = layoutInflater.inflate(
            R.layout.item_quarantine_entry,
            binding.layoutQuarantineList,
            false
        )
        card.findViewById<TextView>(R.id.tvEntryName).text = entry.originalName
        card.findViewById<TextView>(R.id.tvEntryMeta).text = getString(
            R.string.security_v33_file_meta,
            FormatUtils.formatFileSizeCompact(entry.sizeBytes),
            TimeUtils.formatDateTime(entry.createdAt)
        )
        card.findViewById<TextView>(R.id.tvEntryStatus).text =
            getString(R.string.security_v33_qz_status)
        card.findViewById<TextView>(R.id.tvEntryCreated).text =
            getString(R.string.security_v33_qz_created, TimeUtils.formatDateTime(entry.createdAt))

        val finding = findings.firstOrNull { it.id == entry.id }
        val removed = finding?.originalRemoved == true || removedOriginalIds.contains(entry.id)
        val originalText = if (removed) {
            getString(R.string.security_v33_qz_original_removed)
        } else {
            getString(R.string.security_v33_qz_original_kept)
        }
        card.findViewById<TextView>(R.id.tvEntryOriginal).text =
            getString(R.string.security_v33_qz_original, originalText)
        card.findViewById<TextView>(R.id.tvEntryOriginalBadge).text = if (removed) {
            getString(R.string.security_v33_qz_badge_removed)
        } else {
            getString(R.string.security_v33_qz_badge_kept)
        }
        card.findViewById<View>(R.id.btnEntryRestore).setOnClickListener {
            confirmRestore(entry)
        }
        return card
    }

    private fun confirmRestore(entry: QuarantineEntry) {
        ConfirmSheet.show(
            context = this,
            title = R.string.security_v33_restore_warn_title,
            message = getString(R.string.security_v33_restore_warn_msg, entry.originalName),
            note = getString(R.string.security_v33_restore_warn_note),
            confirmText = R.string.security_v33_restore_warn_confirm,
            cancelText = com.uoko.core.ui.R.string.action_cancel,
            eyebrow = com.uoko.core.ui.R.string.sheet_eyebrow_recoverable
        ) {
            ConfirmSheet.show(
                context = this,
                title = R.string.security_v33_restore_final_title,
                message = getString(R.string.security_v33_restore_final_msg, entry.originalName),
                confirmText = R.string.security_v33_restore_final_confirm,
                cancelText = com.uoko.core.ui.R.string.action_cancel
            ) {
                val path = viewModel.restore(entry.id)
                AppToast.show(
                    this,
                    if (path != null) R.string.security_restore_ok else R.string.security_restore_failed
                )
                renderLog()
                renderQuarantineZone()
            }
        }
    }


    private fun showRemoveOriginal(finding: SecurityFinding) {
        activeFinding = finding
        binding.tvRoFileName.text = finding.target
        binding.tvRoPath.text = getString(R.string.security_v33_ro_path_value)
        binding.tvRoMeta.text = getString(
            R.string.security_v33_file_meta,
            FormatUtils.formatFileSizeCompact(finding.sizeBytes),
            TimeUtils.formatDateTime(finding.scannedAt)
        )
        binding.tvRoQuarantineBadge.text = getString(R.string.security_v33_ro_quarantine_kept)
        showScreen(binding.screenRemoveOriginal)
    }

    private fun confirmRemoveOriginal() {
        val finding = activeFinding ?: return
        ConfirmSheet.show(
            context = this,
            title = R.string.security_v33_delete_system_title,
            message = getString(R.string.security_v33_delete_system_msg, finding.target),
            note = getString(R.string.security_v33_delete_irreversible),
            confirmText = R.string.security_v33_ro_primary,
            cancelText = com.uoko.core.ui.R.string.action_cancel,
            danger = true
        ) {
            val ok = viewModel.removeOriginal(finding)
            if (ok) removedOriginalIds.add(finding.id)
            AppToast.show(
                this,
                if (ok) R.string.security_v33_delete_ok else R.string.security_v33_delete_failed
            )
            showMain()
            viewModel.report.value?.let { renderFindings(it) }
            renderLog()
        }
    }


    private fun renderLog() = renderLogInto(binding.layoutLog)

    private fun renderLogInto(container: LinearLayout) {
        container.removeAllViews()
        val log = viewModel.operationLog
        if (log.isEmpty()) {
            container.addView(bodyText(getString(R.string.security_log_empty)))
            return
        }
        log.take(10).forEach { line ->
            val parts = line.split("|", limit = 2)
            val at = parts.getOrNull(0)?.toLongOrNull()
            container.addView(
                bodyText(
                    "${if (at != null) TimeUtils.formatDateTime(at) else ""}  ${parts.getOrElse(1) { line }}"
                )
            )
        }
    }

    private fun actionButton(textRes: Int, tag: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = getString(textRes)
            this.tag = tag
            setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
            setTextColor(ContextCompat.getColor(this@SecurityCenterActivity, com.uoko.core.ui.R.color.brand))
            isClickable = true
            isFocusable = true
            minHeight = resources.getDimensionPixelSize(com.uoko.core.ui.R.dimen.touch_target)
            setPadding(0, 12, 32, 12)
            setOnClickListener { onClick() }
        }

    private fun sectionText(text: String, color: Int): TextView = TextView(this).apply {
        this.text = text
        setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Label)
        setTextColor(color)
        setPadding(0, 8, 0, 8)
    }

    private fun bodyText(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextAppearance(com.uoko.core.ui.R.style.TextAppearance_LingMou_Caption)
        setTextColor(
            ContextCompat.getColor(this@SecurityCenterActivity, com.uoko.core.ui.R.color.ink_secondary)
        )
        setPadding(0, 4, 0, 4)
    }

    private fun verdictColor(verdict: ScanVerdict): Int = ContextCompat.getColor(
        this,
        when (verdict) {
            ScanVerdict.KNOWN_MALICIOUS -> com.uoko.core.ui.R.color.danger
            ScanVerdict.HIGH_RISK -> com.uoko.core.ui.R.color.amber
            ScanVerdict.NEEDS_REVIEW -> com.uoko.core.ui.R.color.amber
            ScanVerdict.NO_RISK_FOUND -> com.uoko.core.ui.R.color.aqua
            ScanVerdict.UNABLE_TO_SCAN -> com.uoko.core.ui.R.color.ink_secondary
        }
    )

    private fun displayName(uri: Uri): String = runCatching {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && idx >= 0) cursor.getString(idx) else null
        }
    }.getOrNull() ?: getString(R.string.security_selected_file)
}
