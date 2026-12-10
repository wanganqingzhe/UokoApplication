package com.uoko.feature.privacy.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.ScanReport
import com.uoko.core.data.model.SecurityFinding
import com.uoko.core.data.repository.ScanProgress
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SecurityCenterViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.security

    val progress: StateFlow<ScanProgress> = repo.progress

    private val _report = MutableStateFlow<ScanReport?>(null)
    val report: StateFlow<ScanReport?> = _report.asStateFlow()

    private val _events = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val events: SharedFlow<Int> = _events.asSharedFlow()

    private var scanJob: Job? = null

    val ruleVersion: String get() = repo.ruleVersion
    val ruleDate: String get() = repo.ruleDate
    val rulesVerified: Boolean get() = repo.rulesSignatureVerified
    val rulesDigest: String get() = repo.rulesDigestShort
    val lastReport get() = repo.lastReport()
    val quarantineEntries get() = repo.quarantineEntries()
    val operationLog get() = repo.operationLog()

    fun quickScan() = scan { repo.quickScan() }

    fun scanUris(inputs: List<Pair<Uri, String>>) = scan { repo.scanUris(inputs) }

    private fun scan(block: suspend () -> ScanReport) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val result = try {
                block()
            } catch (error: Exception) {
                null
            }
            if (result != null) _report.value = result
        }
    }

    fun pause() = repo.setPaused(true)

    fun resume() = repo.setPaused(false)

    fun cancel() {
        scanJob?.cancel()
        repo.cancel()
    }

    fun quarantine(finding: SecurityFinding): Boolean = repo.quarantine(finding)

    fun restore(id: String): String? = repo.restore(id)

    fun removeOriginal(finding: SecurityFinding): Boolean = repo.removeOriginal(finding)

    fun isIgnored(id: String): Boolean = repo.isIgnored(id)

    fun ignore(finding: SecurityFinding) = repo.ignore(finding.id)

    fun unignore(finding: SecurityFinding) = repo.unignore(finding.id)

    fun toast(resId: Int) {
        _events.tryEmit(resId)
    }
}
