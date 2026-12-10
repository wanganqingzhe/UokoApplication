package com.uoko.core.data.model

import com.uoko.feature.applist.model.InstalledAppInfo

enum class AppCategory(val label: String, val keywords: List<String>) {
    SOCIAL("社交", listOf("wechat", "tencent.mm", "qq", "weibo", "douyin", "tiktok", "xiaohongshu", "instagram", "telegram", "whatsapp", "feishu", "dingtalk", "lark")),
    SHOPPING("购物", listOf("taobao", "tmall", "jd", "pinduoduo", "amazon", "shopee", "suning", "vipshop", "xiaohongshu.shop")),
    FINANCE("金融", listOf("alipay", "unionpay", "bank", "wallet", "pay", "stock", "zhaoshang", "cmb", "icbc", "ccb", "boc", "digital")),
    VIDEO("视频", listOf("video", "iqiyi", "youku", "tencent.qqlive", "bilibili", "youtube", "netflix", "douyin", "kuaishou", "player")),
    GAME("游戏", listOf("game", "unity", "cocos", "mihoyo", "tencent.tmgp", "supercell")),
    PHOTO("影像", listOf("camera", "photo", "gallery", "snapseed", "lightroom", "vsco", "meitu", "picsart")),
    TOOL("工具", listOf("tool", "file", "cleaner", "keyboard", "launcher", "browser", "settings", "calculator", "compass")),
    NEWS("资讯", listOf("news", "toutiao", "zhihu", "weibo.news", "reader", "flipboard")),
    TRAVEL("出行", listOf("map", "amap", "baidumap", "didi", "uber", "travel", "ctrip", "trip", "railway")),
    FOOD("餐饮", listOf("food", "meituan", "eleme", "dianping", "cook")),
    HEALTH("健康", listOf("health", "fitness", "sport", "keep", "medical", "hospital")),
    EDUCATION("教育", listOf("edu", "learn", "course", "study", "duolingo", "coursera")),
    SYSTEM("系统", emptyList()),
    OTHER("其他", emptyList());

    companion object {
        fun classify(packageName: String, appName: String, isSystem: Boolean): AppCategory {
            if (isSystem) return SYSTEM
            val haystack = (packageName + " " + appName).lowercase()
            return entries.firstOrNull { category ->
                category != SYSTEM && category.keywords.any { haystack.contains(it) }
            } ?: OTHER
        }
    }
}

enum class SensitivePermission(
    val label: String,
    val androidPermission: String,
    val weight: Int
) {
    CAMERA("摄像头", "android.permission.CAMERA", 3),
    MICROPHONE("麦克风", "android.permission.RECORD_AUDIO", 3),
    LOCATION("定位", "android.permission.ACCESS_FINE_LOCATION", 3),
    CONTACTS("通讯录", "android.permission.READ_CONTACTS", 2),
    SMS("短信", "android.permission.READ_SMS", 3),
    STORAGE("存储", "android.permission.READ_EXTERNAL_STORAGE", 1),
    PHONE("电话状态", "android.permission.READ_PHONE_STATE", 2),
    CALENDAR("日历", "android.permission.READ_CALENDAR", 1),
    NOTIFICATION_READ("通知读取", "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE", 2);

    companion object {
        fun of(permission: String): SensitivePermission? = entries.firstOrNull {
            it.androidPermission == permission
        }
    }
}

enum class RiskLevel(val label: String) {
    NORMAL("正常"),
    WATCH("建议关注"),
    ATTENTION("需要留意")
}

enum class LifecycleHint(val label: String) {
    UNUSED_90_DAYS("90 天未使用"),
    DUPLICATE_FUNCTION("功能重复"),
    CACHE_GROWTH("缓存增长异常"),
    HIGH_POWER_LOW_USAGE("高耗电低使用"),
    UNKNOWN_SOURCE("来源待确认")
}

data class AppEntry(
    val info: InstalledAppInfo,
    val category: AppCategory,
    val lastUsedAt: Long? = null,
    val usageMinutes7d: Long? = null,
    val openCount7d: Int? = null,
    val permissions: List<String> = emptyList(),
    val sensitivePermissions: List<SensitivePermission> = emptyList(),
    val cacheBytes: Long? = null,
    val dataBytes: Long? = null,
    val installer: String? = null,
    val notificationsEnabled: Boolean? = null,
    val riskLevel: RiskLevel = RiskLevel.NORMAL,
    val explain: List<ExplainItem> = emptyList(),
    val lifecycleHints: List<LifecycleHint> = emptyList(),
    val snapshotAt: Long = 0L
) {
    val packageName: String get() = info.packageName

    val appName: String get() = info.appName

    val totalBytes: Long get() = info.apkSizeBytes + (cacheBytes ?: 0L) + (dataBytes ?: 0L)
}

enum class AppQuickFilter(val label: String) {
    ALL("全部应用"),
    LARGE("占用较大"),
    RARELY_USED("很少使用"),
    PERMISSION_HEAVY("权限较多"),
    RECENT_INSTALL("最近安装")
}

enum class AppSortOption(val label: String) {
    NAME("名称"),
    SIZE("占用空间"),
    LAST_USED("最近使用"),
    INSTALL_TIME("安装时间"),
    UPDATE_TIME("更新时间")
}

data class PermissionGroup(
    val permission: SensitivePermission,
    val apps: List<AppEntry>
) {
    val count: Int get() = apps.size
}
