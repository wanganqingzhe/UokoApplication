package com.uoko.feature.emergency.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.repository.EmergencyApps
import com.uoko.core.data.repository.EmergencyConfig
import com.uoko.core.data.repository.EmergencyEvent
import com.uoko.core.data.repository.EmergencyRuleBook
import com.uoko.feature.emergency.rule.EmergencyRuleEngine
import com.uoko.feature.emergency.rule.RiskAssessment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EmergencyAppOption(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val paymentLike: Boolean,
    val pinned: Boolean = false
)

sealed interface EmergencySaveResult {
    data class Started(val count: Int) : EmergencySaveResult
    data object SavedOnly : EmergencySaveResult
    data object NeedScope : EmergencySaveResult
    data object NeedAuth : EmergencySaveResult
}

class EmergencyViewModel(
    private val container: AppContainer,
    private val appContext: Context
) : ViewModel() {

    private val repository = container.emergency

    val config: StateFlow<EmergencyConfig> = repository.config

    private val _apps = MutableStateFlow<List<EmergencyAppOption>>(emptyList())
    val apps: StateFlow<List<EmergencyAppOption>> = _apps.asStateFlow()

    private val _events = MutableStateFlow<List<EmergencyEvent>>(emptyList())
    val events: StateFlow<List<EmergencyEvent>> = _events.asStateFlow()

    private val _loadingApps = MutableStateFlow(false)
    val loadingApps: StateFlow<Boolean> = _loadingApps.asStateFlow()

    private var allLoaded = false
    private var allApps: List<EmergencyAppOption> = emptyList()

    fun hasUsageAccess(): Boolean = EmergencyRuleEngine.hasUsageAccess(appContext)

    fun refreshAuthorization() {
        val granted = hasUsageAccess()
        if (repository.current().authorized != granted) {
            repository.setAuthorized(granted)
        }
    }

    fun loadApps(showAll: Boolean) {
        if (allLoaded && !showAll) {
            _apps.value = allApps.filter { it.paymentLike || it.pinned }
            return
        }
        viewModelScope.launch {
            _loadingApps.value = true
            val loaded = withContext(Dispatchers.IO) { queryLaunchableApps() }
            allApps = loaded
            allLoaded = true
            _apps.value = if (showAll) loaded else loaded.filter { it.paymentLike || it.pinned }
            _loadingApps.value = false
        }
    }

    private fun queryLaunchableApps(): List<EmergencyAppOption> {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())

        val packages = resolved.map { it.activityInfo.packageName }.distinct().toMutableList()
        EmergencyApps.PINNED.forEach { pkg ->
            if (pkg !in packages && isInstalled(pkg)) packages.add(pkg)
        }

        return packages
            .filter { it != appContext.packageName }
            .mapNotNull { pkg ->
                runCatching {
                    val info = pm.getApplicationInfo(pkg, 0)
                    val label = pm.getApplicationLabel(info).toString()
                    EmergencyAppOption(
                        packageName = pkg,
                        label = label,
                        icon = runCatching { pm.getApplicationIcon(info) }.getOrNull(),
                        paymentLike = looksLikePayment(pkg, label),
                        pinned = pkg in EmergencyApps.PINNED
                    )
                }.getOrNull()
            }
            .sortedWith(
                compareByDescending<EmergencyAppOption> { it.pinned }
                    .thenBy { app ->
                        if (app.pinned) EmergencyApps.PINNED.indexOf(app.packageName)
                        else Int.MAX_VALUE
                    }
                    .thenByDescending { it.paymentLike }
                    .thenBy { it.label }
            )
            .take(MAX_APPS)
    }

    private fun isInstalled(packageName: String): Boolean =
        runCatching { appContext.packageManager.getApplicationInfo(packageName, 0) }.isSuccess

    private fun looksLikePayment(packageName: String, label: String): Boolean {
        val text = (packageName + " " + label).lowercase()
        return PAY_KEYWORDS.any { text.contains(it) }
    }

    fun saveAndEnable(selected: Set<String>): EmergencySaveResult {
        repository.setProtectedPackages(selected)
        val granted = hasUsageAccess()
        repository.setAuthorized(granted)
        return when {
            selected.isEmpty() -> EmergencySaveResult.NeedScope
            !granted -> EmergencySaveResult.NeedAuth
            else -> {
                repository.setEnabled(true)
                EmergencySaveResult.Started(selected.size)
            }
        }
    }

    fun setEnabled(enabled: Boolean) = repository.setEnabled(enabled)

    fun setPaused(paused: Boolean) = repository.setPaused(paused)

    fun evaluate(): RiskAssessment = EmergencyRuleEngine.evaluate(appContext, repository.current())

    fun refreshEvents() {
        _events.value = repository.events()
    }

    fun lastEvent(): EmergencyEvent? = repository.lastEvent()

    fun recordEvent(event: EmergencyEvent) = repository.appendEvent(event)

    fun markReleased(id: Long) = repository.markReleased(id, System.currentTimeMillis())

    fun clearEvents() {
        repository.clearEvents()
        _events.value = emptyList()
    }

    fun nextEventId(): Long = System.currentTimeMillis()

    fun appLabel(packageName: String?): String {
        if (packageName.isNullOrBlank()) return "支付应用"
        return allApps.firstOrNull { it.packageName == packageName }?.label
            ?: runCatching {
                val pm = appContext.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            }.getOrDefault(packageName)
    }

    val ruleVersion: String get() = EmergencyRuleBook.VERSION

    private companion object {
        const val MAX_APPS = 80

        val PAY_KEYWORDS = listOf(
            "pay", "alipay", "wallet", "bank", "unionpay", "uppay", "wechat", "tencent.mm",
            "icbc", "ccb", "abchina", "boc", "cmb", "spdb", "cebbank", "psbc", "citic",
            "支付宝", "微信", "银行", "钱包", "支付", "银联", "云闪付", "信用卡", "掌上"
        )
    }
}
