package com.uoko.core.common.capability

import android.Manifest
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File

object CapabilityDetector {

    fun detect(context: Context, capability: Capability): CapabilityResult = when (capability) {
        Capability.MEDIA_READ -> mediaRead(context)
        Capability.MICROPHONE -> permission(
            context,
            Manifest.permission.RECORD_AUDIO,
            "使用麦克风",
            "语音输入与本机语音转写",
            listOf("改用文字输入", "去授权", "稍后再说")
        )
        Capability.NOTIFICATION_ACCESS -> notificationAccess(context)
        Capability.USAGE_ACCESS -> usageAccess(context)
        Capability.BIOMETRIC -> biometric(context)
        Capability.PLAY_PROTECT -> playProtect(context)
        Capability.SAF_PICKER -> safPicker(context)
        Capability.LOCAL_MODEL -> localModel(context)
        Capability.DEVICE_RESOURCES -> deviceResources(context)
        Capability.MEDIA_CONTENT -> mediaContent(context)
        Capability.CLOUD_ANALYSIS -> cloudAnalysis()
        Capability.SECURITY_SCAN -> securityScan(context)
        Capability.INTERFERENCE_FILTER -> interferenceFilter(context)
        Capability.AUTOMATION_RULE -> automationRule(context)
        Capability.MULTI_SOURCE_INDEX -> multiSourceIndex(context)
        Capability.SHARE_CHECK -> shareCheck(context)
    }

    fun all(context: Context): Map<Capability, CapabilityResult> =
        Capability.entries.associateWith { detect(context, it) }


    private fun permission(
        context: Context,
        manifestPermission: String,
        what: String,
        impact: String,
        alternatives: List<String>
    ): CapabilityResult {
        val granted = ContextCompat.checkSelfPermission(context, manifestPermission) ==
            PackageManager.PERMISSION_GRANTED
        return CapabilityResult(
            code = CapabilityCode.PERMISSION,
            status = if (granted) CapabilityStatus.AVAILABLE else CapabilityStatus.NEEDS_PERMISSION,
            title = if (granted) "这项能力可以正常使用" else "这项功能需要你的允许",
            detail = if (granted) {
                "系统已授予 $what 所需权限（$manifestPermission）。"
            } else {
                "系统尚未授予 $manifestPermission，灵眸不会在后台静默读取。"
            },
            impact = if (granted) "全部功能可用" else "$impact 暂时不可用；不影响其他本机功能。",
            alternatives = if (granted) emptyList() else alternatives,
            systemDetail = "Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）· $manifestPermission"
        )
    }

    private fun mediaRead(context: Context): CapabilityResult {
        val p = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        return permission(
            context, p, "读取本机照片", "媒体索引、OCR、重复项整理与视觉搜索",
            listOf("先用基础模式", "去授权", "选一张图片")
        )
    }


    private fun notificationAccess(context: Context): CapabilityResult {
        val flat = runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        val enabled = flat.split(":").any {
            it.equals(context.packageName, ignoreCase = true) || it.startsWith(context.packageName + "/")
        }
        return CapabilityResult(
            code = CapabilityCode.PERMISSION,
            status = if (enabled) CapabilityStatus.AVAILABLE else CapabilityStatus.NEEDS_PERMISSION,
            title = if (enabled) "通知整理已启用" else "这项功能需要你的允许",
            detail = if (enabled) {
                "系统「通知使用权」列表中已包含灵眸。"
            } else {
                "系统「通知使用权」列表中还没有灵眸，灵眸不会读取通知内容。"
            },
            impact = if (enabled) "可显示实际通知分类" else "通知分类、静音建议暂时不可用；不会显示假数据。",
            alternatives = if (enabled) emptyList() else listOf("去授权", "看看通知设置说明", "稍后再说"),
            systemDetail = "Settings.Secure.enabled_notification_listeners"
        )
    }

    @Suppress("DEPRECATION")
    private fun usageAccess(context: Context): CapabilityResult {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
        val mode = runCatching {
            appOps?.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName
            )
        }.getOrDefault(null)
        val granted = mode == AppOpsManager.MODE_ALLOWED
        return CapabilityResult(
            code = if (granted) CapabilityCode.OS_LIMIT else CapabilityCode.PERMISSION,
            status = if (granted) CapabilityStatus.AVAILABLE else CapabilityStatus.NEEDS_PERMISSION,
            title = if (granted) "使用统计已启用" else "这项功能需要你的允许",
            detail = if (granted) {
                "AppOps 返回 MODE_ALLOWED，系统提供了使用情况访问权限。"
            } else {
                "AppOps 未授予 GET_USAGE_STATS，灵眸不会用估算值冒充系统使用统计。"
            },
            impact = if (granted) "可显示系统使用时长" else "使用时长按系统数据不可得，界面显示「系统未提供」。",
            alternatives = if (granted) emptyList() else listOf("去授权", "按本机启动记录排序", "稍后再说"),
            systemDetail = "AppOpsManager.OPSTR_GET_USAGE_STATS"
        )
    }

    private fun biometric(context: Context): CapabilityResult {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val deviceSecure = km?.isDeviceSecure == true
        val hasFingerprint = context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val status = when {
            hasFingerprint -> CapabilityStatus.AVAILABLE
            deviceSecure -> CapabilityStatus.AVAILABLE
            else -> CapabilityStatus.DEVICE_LIMITED
        }
        return CapabilityResult(
            code = CapabilityCode.OS_LIMIT,
            status = status,
            title = when (status) {
                CapabilityStatus.AVAILABLE -> "解锁方式可用"
                else -> "这台手机还没有可用的解锁凭据"
            },
            detail = buildString {
                append("生物识别硬件：${if (hasFingerprint) "可用" else "未提供"}；")
                append("设备凭据（PIN/图案/密码）：${if (deviceSecure) "已设置" else "未设置"}。")
            },
            impact = when (status) {
                CapabilityStatus.AVAILABLE -> "保险箱可用生物识别或设备凭据解锁"
                else -> "保险箱无法初始化；设置设备凭据后可重新检测，灵眸不承诺绕过解锁。"
            },
            alternatives = if (status == CapabilityStatus.AVAILABLE) emptyList()
            else listOf("打开系统安全设置", "重新检测", "稍后再说"),
            systemDetail = "KeyguardManager.isDeviceSecure / FEATURE_FINGERPRINT"
        )
    }


    private fun playProtect(context: Context): CapabilityResult {
        val candidates = listOf(
            Intent("com.google.android.gms.security.settings.VERIFY_APPS_SETTINGS"),
            Intent(Settings.ACTION_SECURITY_SETTINGS),
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.gms"))
        )
        val found = candidates.firstOrNull {
            runCatching { it.resolveActivity(context.packageManager) != null }.getOrDefault(false)
        }
        return CapabilityResult(
            code = CapabilityCode.OS_LIMIT,
            status = if (found != null) CapabilityStatus.AVAILABLE else CapabilityStatus.DEVICE_LIMITED,
            title = if (found != null) "可以打开系统保护页面" else "这台手机没有找到系统保护入口",
            detail = if (found != null) {
                "PackageManager 在本机找到了可响应的系统安全页面。灵眸不会读取或冒充其内部扫描结果。"
            } else {
                "PackageManager 未解析到 Play Protect 或系统安全设置页；这不代表设备不安全，只说明没有可跳转的入口。"
            },
            impact = "灵眸只提供跳转，所有判定与处置仍由 Android / Play Protect 完成。",
            alternatives = if (found != null) listOf("打开系统保护页面") else listOf("看看应用信息", "返回"),
            systemDetail = "PackageManager.resolveActivity"
        )
    }

    private fun safPicker(context: Context): CapabilityResult {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        val ok = runCatching { intent.resolveActivity(context.packageManager) != null }.getOrDefault(false)
        return CapabilityResult(
            code = CapabilityCode.OS_LIMIT,
            status = if (ok) CapabilityStatus.AVAILABLE else CapabilityStatus.DEVICE_LIMITED,
            title = if (ok) "可以选择本机文件" else "这台手机暂时打不开文件选择器",
            detail = if (ok) {
                "系统提供了 ACTION_OPEN_DOCUMENT，灵眸只会读取你亲自选中的文件。"
            } else {
                "系统没有可响应 ACTION_OPEN_DOCUMENT 的组件；灵眸不申请全盘存储权限。"
            },
            impact = "自选 APK / 文件扫描依赖此入口。",
            alternatives = if (ok) listOf("选择文件") else listOf("返回"),
            systemDetail = "Intent.ACTION_OPEN_DOCUMENT"
        )
    }


    private fun localModel(context: Context): CapabilityResult {
        val dir = File(context.filesDir, "models")
        val models = runCatching {
            dir.listFiles()?.filter { it.isFile && it.length() > 0 }.orEmpty()
        }.getOrDefault(emptyList())
        val ok = models.isNotEmpty()
        return CapabilityResult(
            code = CapabilityCode.MODEL_MISSING,
            status = if (ok) CapabilityStatus.AVAILABLE else CapabilityStatus.UNAVAILABLE,
            title = if (ok) "本机识别模型已就绪" else "这台手机还没有所需模型",
            detail = if (ok) {
                "本机模型目录有 ${models.size} 个模型文件，识别全部在本机完成。"
            } else {
                "未在本机找到可用的端侧模型文件（${dir.path}）。灵眸不会为此偷偷联网下载或上传内容。"
            },
            impact = if (ok) "OCR、视觉语义、语音转写可用"
            else "OCR / 视觉语义 / 语音转写暂不可用；按名称、时间、大小、类型的基础搜索仍然可用。",
            alternatives = if (ok) emptyList() else listOf("用基础搜索", "重新检测", "了解模型说明"),
            systemDetail = "filesDir/models"
        )
    }

    private fun deviceResources(context: Context): CapabilityResult {
        val battery = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val tempTenth = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val freeBytes = runCatching { StatFs(Environment.getDataDirectory().path).availableBytes }.getOrDefault(-1L)
        val lowBattery = percent in 0..14
        val hot = tempTenth >= 420
        val lowStorage = freeBytes in 0..(500L * 1024 * 1024)
        val constrained = lowBattery || hot || lowStorage
        return CapabilityResult(
            code = CapabilityCode.DEVICE_RESOURCE,
            status = if (constrained) CapabilityStatus.DEVICE_LIMITED else CapabilityStatus.AVAILABLE,
            title = if (constrained) "先让手机喘口气" else "设备状态正常",
            detail = buildString {
                append("电量：${if (percent >= 0) "$percent%" else "系统未提供"}；")
                append("电池温度：${if (tempTenth > 0) "%.1f℃".format(tempTenth / 10f) else "系统未提供"}；")
                append("可用空间：${if (freeBytes >= 0) "${freeBytes / 1024 / 1024} MB" else "系统未提供"}。")
            },
            impact = if (constrained) "重任务（索引、扫描）建议暂停，避免发热与耗电；已保存检查点。"
            else "可以正常运行索引与扫描任务。",
            alternatives = if (constrained) listOf("暂停任务", "稍后继续", "了解省电设置")
            else emptyList(),
            systemDetail = "BatteryManager / StatFs"
        )
    }

    private fun mediaContent(context: Context): CapabilityResult {
        val count = runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID),
                null, null, null
            )?.use { it.count } ?: 0
        }.getOrDefault(0)
        val ok = count > 0
        return CapabilityResult(
            code = CapabilityCode.NO_MEDIA,
            status = if (ok) CapabilityStatus.AVAILABLE else CapabilityStatus.UNAVAILABLE,
            title = if (ok) "已找到可处理的内容" else "还没找到可以整理的内容",
            detail = if (ok) {
                "MediaStore 当前可见 $count 张图片；是否还有更多取决于已授权范围。"
            } else {
                "MediaStore 在已授权范围内没有返回图片。可能是尚未授权、筛选过窄，或本机确实没有图片。"
            },
            impact = if (ok) "媒体页可正常展示与筛选" else "媒体页显示空状态，不会虚构示例内容。",
            alternatives = if (ok) emptyList()
            else listOf("扫描已授权项目", "选择文件", "检查筛选条件"),
            systemDetail = "MediaStore.Images.Media.EXTERNAL_CONTENT_URI"
        )
    }

    private fun securityScan(context: Context): CapabilityResult {
        val hasAllPackages = runCatching {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions?.contains(Manifest.permission.QUERY_ALL_PACKAGES) == true
        }.getOrDefault(false)
        return CapabilityResult(
            code = CapabilityCode.SECURITY_SCOPE_LIMITED,
            status = if (hasAllPackages) CapabilityStatus.AVAILABLE else CapabilityStatus.DEVICE_LIMITED,
            title = if (hasAllPackages) "可以检查可见应用清单" else "这次检查有看不到的区域",
            detail = if (hasAllPackages) {
                "本机声明了 QUERY_ALL_PACKAGES，可查询完整可见应用清单。"
            } else {
                "Android ${Build.VERSION.SDK_INT} 起默认过滤应用可见性，灵眸未声明 QUERY_ALL_PACKAGES，" +
                    "只能检查系统可见的应用；其他应用私有沙箱、运行时内存本来就不在扫描范围内。"
            },
            impact = "扫描结论只覆盖已检查范围，不代表设备绝对安全。",
            alternatives = listOf("选择文件扫描", "打开系统保护页面", "了解为什么无法全盘扫描"),
            systemDetail = "Package visibility / QUERY_ALL_PACKAGES"
        )
    }

    private fun cloudAnalysis(): CapabilityResult = CapabilityResult(
        code = CapabilityCode.CLOUD_DISABLED,
        status = CapabilityStatus.UNAVAILABLE,
        title = "灵眸不上传你的内容",
        detail = "本产品不提供云端内容分析、云端备份或云端索引同步，也没有可开启的开关。",
        impact = "照片、视频、录音、文本与它们的特征全部只在本机处理；这不是临时故障，也不会稍后开放。",
        alternatives = listOf("本机处理", "了解隐私说明"),
        dataRead = false,
        dataUploaded = false,
        systemDetail = "本地优先产品边界"
    )


    private fun interferenceFilter(context: Context): CapabilityResult {
        val hasVpnService = runCatching {
            val info = context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_SERVICES
            )
            info.services?.any { it.permission == "android.permission.BIND_VPN_SERVICE" } == true
        }.getOrDefault(false)
        return CapabilityResult(
            code = CapabilityCode.LOCAL_RULE_ONLY,
            status = if (hasVpnService) CapabilityStatus.AVAILABLE else CapabilityStatus.DEVICE_LIMITED,
            title = if (hasVpnService) "本机网络规则引擎可用" else "这一步，手机暂时不支持",
            detail = if (hasVpnService) {
                "PackageManager 查到本机声明了 VPN 服务组件，可按用户自有规则过滤。"
            } else {
                "PackageManager 未在本应用查到 BIND_VPN_SERVICE 组件。本版不启动 VPN、不与其他 VPN 冲突，" +
                    "只保存你自己写下的域名规则与白名单，供预览、关闭与恢复。"
            },
            impact = "灵眸不控制第三方 App 界面、不自动点击广告、不绕过付费或计费；规则不会实时拦截网络请求。",
            alternatives = listOf("管理自有规则", "看系统 DNS 指引", "关闭"),
            systemDetail = "PackageManager.GET_SERVICES / BIND_VPN_SERVICE"
        )
    }

    private fun automationRule(context: Context): CapabilityResult {
        val hasReceiver = runCatching {
            context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_RECEIVERS
            ).receivers?.isNotEmpty() == true
        }.getOrDefault(false)
        val exactAlarmDeclared = runCatching {
            context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_PERMISSIONS
            ).requestedPermissions?.contains("android.permission.SCHEDULE_EXACT_ALARM") == true
        }.getOrDefault(false)
        val scheduler = hasReceiver && exactAlarmDeclared
        return CapabilityResult(
            code = CapabilityCode.LOCAL_RULE_ONLY,
            status = if (scheduler) CapabilityStatus.AVAILABLE else CapabilityStatus.DEVICE_LIMITED,
            title = if (scheduler) "后台调度组件可用" else "这一步，手机暂时不支持",
            detail = if (scheduler) {
                "本机声明了广播接收器与精确闹钟权限，可按系统调度触发规则。"
            } else {
                "PackageManager 未查到后台广播接收器或精确闹钟权限声明，本版不会创建后台任务或闹钟。" +
                    "你写下的规则只保存在本机；即便未来启用系统调度，触发也可能被系统延迟。"
            },
            impact = "规则只本地保存、可随时删除；灵眸不强迫你关闭省电策略，也不在后台偷偷执行动作。",
            alternatives = listOf("写一条本地规则", "查看电池优化说明", "关闭"),
            systemDetail = "PackageManager.GET_RECEIVERS / SCHEDULE_EXACT_ALARM"
        )
    }

    private fun multiSourceIndex(context: Context): CapabilityResult {
        val granted = { p: String ->
            ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        }
        val calendar = granted(Manifest.permission.READ_CALENDAR)
        val contacts = granted(Manifest.permission.READ_CONTACTS)
        val recording = granted(Manifest.permission.RECORD_AUDIO)
        return CapabilityResult(
            code = CapabilityCode.LOCAL_RULE_ONLY,
            status = CapabilityStatus.DEVICE_LIMITED,
            title = "这一步，手机暂时不支持",
            detail = buildString {
                append("系统授权状态：日历 ${if (calendar) "已授权" else "未授权"}、")
                append("联系人 ${if (contacts) "已授权" else "未授权"}、")
                append("录音 ${if (recording) "已授权" else "未授权"}。")
                append("本版真实的本机索引仍只建立在系统授权的媒体内容上，未提供日历/联系人/录音索引引擎。")
            },
            impact = "灵眸不索引短信与通知全文，也不读取其他 App 私有沙箱；每类来源的开关与删除都单独管理。",
            alternatives = listOf("逐项查看来源", "看当前索引", "关闭"),
            systemDetail = "READ_CALENDAR / READ_CONTACTS / RECORD_AUDIO · MediaStore"
        )
    }

    private fun shareCheck(context: Context): CapabilityResult {
        val send = Intent(Intent.ACTION_SEND).setType("image/*")
        val chooserAvailable = runCatching {
            send.resolveActivity(context.packageManager) != null
        }.getOrDefault(false)
        return CapabilityResult(
            code = CapabilityCode.OS_LIMIT,
            status = if (chooserAvailable) CapabilityStatus.AVAILABLE else CapabilityStatus.DEVICE_LIMITED,
            title = if (chooserAvailable) "可以调用系统分享面板" else "这台手机暂时打不开分享面板",
            detail = if (chooserAvailable) {
                "PackageManager 找到了可响应 ACTION_SEND 的应用。敏感检测只在本机做内容特征提示，" +
                    "结果表述为「可能包含」，不承诺百分百准确；分享始终由你确认后交给系统面板。"
            } else {
                "PackageManager 未解析到可响应 ACTION_SEND 的应用；灵眸不会伪造分享目标。"
            },
            impact = "检测非绝对可靠；你可以返回编辑、继续分享，或只分享一份副本。",
            alternatives = listOf("去媒体页体验", "了解检测说明", "关闭"),
            systemDetail = "Intent.ACTION_SEND / createChooser"
        )
    }
}
