package com.uoko.feature.emergency.rule

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Process
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Display
import android.view.accessibility.AccessibilityManager
import com.uoko.core.data.repository.EmergencyConfig
import com.uoko.core.data.repository.EmergencyRuleBook
import java.util.Calendar

enum class RiskLevel(val label: String) {
    NONE("未命中风险规则"),
    MEDIUM("中风险"),
    HIGH("高风险")
}

data class RiskAssessment(
    val level: RiskLevel,
    val ruleId: String,
    val evidence: String,
    val detail: String,
    val ruleVersion: String = EmergencyRuleBook.VERSION,
    val silent: Boolean = false
) {
    val triggered: Boolean get() = level == RiskLevel.HIGH
}

object EmergencyRuleEngine {

    private const val RULE_REMOTE_CONTROL = "EMG-R1"
    private const val RULE_LONG_STAY = "EMG-R2"
    private const val RULE_ONGOING_CALL = "EMG-R3"
    private const val RULE_SCREEN_SHARE = "EMG-R4"
    private const val RULE_PROXY_NETWORK = "EMG-R5"
    private const val RULE_USB_DEBUG = "EMG-R6"

    private const val FOREGROUND_WINDOW_MS = 10 * 60 * 1000L

    private const val EVENT_ACTIVITY_STOPPED = 23
    private const val LONG_STAY_THRESHOLD_MS = 30 * 60 * 1000L

    fun evaluate(
        context: Context,
        config: EmergencyConfig,
        foreground: String? = foregroundPackage(context)
    ): RiskAssessment {
        if (config.protectedPackages.isEmpty()) {
            return RiskAssessment(
                level = RiskLevel.NONE,
                ruleId = "",
                evidence = "尚未选择受保护应用",
                detail = "先在保护范围里选择需要保护的支付应用，灵眸紧急才会开始判断。"
            )
        }
        if (!config.enabled) {
            return RiskAssessment(
                level = RiskLevel.NONE,
                ruleId = "",
                evidence = "保护未开启",
                detail = "灵眸紧急当前未开启，不会对支付场景做任何判断。"
            )
        }
        if (config.paused) {
            return RiskAssessment(
                level = RiskLevel.NONE,
                ruleId = "",
                evidence = "保护已暂停",
                detail = "保护处于暂停状态，暂停期间不会触发紧急锁定。"
            )
        }

        val inScope = foreground != null && foreground in config.protectedPackages
        val scopeLabel = foreground?.let { packageLabel(context, it) } ?: "受保护应用"

        if (inScope) {
            val thirdParty = enabledThirdPartyAccessibilityServices(context)
            if (thirdParty.isNotEmpty()) {
                val names = thirdParty.take(2).joinToString("、")
                return RiskAssessment(
                    level = RiskLevel.HIGH,
                    ruleId = RULE_REMOTE_CONTROL,
                    evidence = "高风险链接特征匹配 · 第三方无障碍服务运行中",
                    detail = "「$scopeLabel」正在前台，同时本机有第三方无障碍服务在运行（$names）。" +
                        "该权限可读取屏幕内容并模拟点击，与远程控制类风险的特征一致。" +
                        "请在确认前先核实是谁要求你开启的这项权限。"
                )
            }
        }

        if (inScope && isInCall(context)) {
            return RiskAssessment(
                level = RiskLevel.HIGH,
                ruleId = RULE_ONGOING_CALL,
                evidence = "支付场景通话进行中",
                detail = "「$scopeLabel」正在前台，同时本机处于通话状态。" +
                    "冒充客服引导转账是当前最常见的形态之一：对方能实时指挥你操作，" +
                    "而你看到的每一步都是自己点的。请先挂断电话，再决定是否继续。"
            )
        }

        if (inScope && hasExternalDisplay(context)) {
            return RiskAssessment(
                level = RiskLevel.HIGH,
                ruleId = RULE_SCREEN_SHARE,
                evidence = "支付场景画面外投",
                detail = "「$scopeLabel」正在前台，同时画面正在输出到外部屏幕。" +
                    "如果你并不在自己投屏，说明屏幕内容可能正被别人看到。"
            )
        }

        if (inScope && hasVpn(context)) {
            return RiskAssessment(
                level = RiskLevel.MEDIUM,
                ruleId = RULE_PROXY_NETWORK,
                evidence = "支付场景网络经过代理",
                detail = "「$scopeLabel」正在前台，当前网络经过 VPN 或代理。" +
                    "如果你没有主动开启，先关掉再操作；如果你本来就在用，忽略这条即可。"
            )
        }

        if (inScope && isUsbDebuggingEnabled(context)) {
            return RiskAssessment(
                level = RiskLevel.MEDIUM,
                ruleId = RULE_USB_DEBUG,
                evidence = "支付场景调试开关开启",
                detail = "「$scopeLabel」正在前台，同时 USB 调试处于开启状态。" +
                    "连接过陌生电脑后建议关闭；开发调试用途可以忽略。"
            )
        }

        if (inScope) {
            val todayMs = todayForegroundMs(context, foreground)
            if (todayMs >= LONG_STAY_THRESHOLD_MS) {
                return RiskAssessment(
                    level = RiskLevel.MEDIUM,
                    ruleId = RULE_LONG_STAY,
                    evidence = "支付场景长时间停留",
                    detail = "「$scopeLabel」今日前台累计 ${todayMs / 60_000} 分钟，超过 30 分钟阈值。" +
                        "长时间停留在支付场景本身不等于风险，仅作为可回溯线索记录，不触发锁定。",
                    silent = true
                )
            }
        }

        return RiskAssessment(
            level = RiskLevel.NONE,
            ruleId = "",
            evidence = if (inScope) "受保护应用在前台，未命中风险规则" else "当前不在受保护支付场景",
            detail = if (inScope) {
                "「$scopeLabel」在前台，本机规则未发现高风险特征，保护保持静默。"
            } else {
                "前台不是已选择的支付应用，灵眸紧急不做判断，也不记录。"
            }
        )
    }

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = runCatching {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun foregroundPackage(context: Context, windowMs: Long = FOREGROUND_WINDOW_MS): String? =
        activePackages(context, windowMs).lastOrNull()

    fun activePackages(context: Context, windowMs: Long): List<String> {
        if (!hasUsageAccess(context)) return emptyList()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()
        val now = System.currentTimeMillis()
        val events = runCatching {
            manager.queryEvents(now - windowMs, now)
        }.getOrNull() ?: return emptyList()

        val active = LinkedHashSet<String>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    active.remove(pkg)
                    active.add(pkg)
                }

                UsageEvents.Event.MOVE_TO_BACKGROUND, EVENT_ACTIVITY_STOPPED -> active.remove(pkg)
            }
        }
        return active.toList()
    }
    private fun todayForegroundMs(context: Context, packageName: String?): Long {
        if (packageName == null || !hasUsageAccess(context)) return 0L
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return 0L
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val now = System.currentTimeMillis()
        return runCatching {
            manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now)
                ?.filter { it.packageName == packageName }
                ?.sumOf { it.totalTimeInForeground }
                ?: 0L
        }.getOrDefault(0L)
    }

    private fun isInCall(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(TelephonyManager::class.java)
            ?: return@runCatching false
        manager.callState != TelephonyManager.CALL_STATE_IDLE
    }.getOrDefault(false)

    private fun hasExternalDisplay(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(DisplayManager::class.java)
            ?: return@runCatching false
        manager.displays.any { display ->
            display.displayId != Display.DEFAULT_DISPLAY &&
                (display.flags and Display.FLAG_PRESENTATION) != 0
        }
    }.getOrDefault(false)

    private fun hasVpn(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
            ?: return@runCatching false
        val network = manager.activeNetwork ?: return@runCatching false
        val capabilities = manager.getNetworkCapabilities(network) ?: return@runCatching false
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }.getOrDefault(false)

    private fun isUsbDebuggingEnabled(context: Context): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
    }.getOrDefault(false)

    private fun enabledThirdPartyAccessibilityServices(context: Context): List<String> {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return emptyList()
        val services = runCatching {
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        }.getOrNull().orEmpty()

        return services.mapNotNull { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo ?: return@mapNotNull null
            val pkg = serviceInfo.packageName ?: return@mapNotNull null
            if (pkg == context.packageName || pkg == "com.android.systemui") return@mapNotNull null
            val label = runCatching {
                serviceInfo.loadLabel(context.packageManager)?.toString()
            }.getOrNull()
            label?.takeIf { it.isNotBlank() } ?: pkg
        }.distinct()
    }

    fun packageLabel(context: Context, packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)
}
