package com.uoko.core.data.model

import android.net.Uri
import com.uoko.feature.media.model.MediaType

enum class MediaTag(val label: String, val keywords: List<String>) {

    SCREENSHOT("截图", listOf("截图", "screenshot", "screencap")),
    SCREEN_RECORDING("录屏", listOf("录屏", "screenrecord", "screen record")),
    PHOTO("照片", emptyList()),
    VIDEO("视频", emptyList()),
    DOCUMENT("文档", listOf("扫描", "scan", "文档", "document", "pdf")),
    ID_CARD("证件", listOf("身份证", "idcard", "id_card", "护照", "passport", "驾驶证", "社保")),
    BANK_CARD("银行卡", listOf("银行卡", "bankcard", "bank_card", "信用卡")),
    CONTRACT("合同", listOf("合同", "contract", "协议", "agreement")),
    RECEIPT("票据", listOf("发票", "收据", "invoice", "receipt", "票据", "快递", "订单")),
    QR_CODE("二维码", listOf("二维码", "qrcode", "qr_code", "qr")),
    CHAT_IMAGE("聊天图片", listOf("wechat", "weixin", "mmexport", "qq_image", "timg", "聊天")),
    WALLPAPER("壁纸", listOf("wallpaper", "壁纸")),
    EDIT("编辑过", listOf("edit", "edited", "修图", "snapseed", "lightroom")),
    MEETING("会议", listOf("会议", "meeting", "白板", "whiteboard")),
    TRAVEL("旅行", listOf("旅行", "travel", "trip", "holiday")),
    DOWNLOAD("下载", listOf("download", "下载")),
    CAMERA("相机拍摄", listOf("camera", "dcim")),
    UNKNOWN("未能确定", emptyList());

    companion object {
        fun fromName(name: String): MediaTag? = entries.firstOrNull { it.name == name }
    }
}

enum class QualityFlag(val label: String) {
    BLURRY("可能模糊"),
    OVEREXPOSED("可能过曝"),
    LOW_RESOLUTION("分辨率偏低"),
    DUPLICATE("与其他文件内容重复"),
    SIMILAR_BURST("与同组连拍相似"),
    LONG_UNUSED("很久没有打开");

    companion object {
        fun fromName(name: String): QualityFlag? = entries.firstOrNull { it.name == name }
    }
}

data class IndexedMedia(
    val mediaId: Long,
    val uri: Uri,
    val type: MediaType,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val takenAt: Long,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String,
    val tags: Set<MediaTag> = emptySet(),
    val quality: Set<QualityFlag> = emptySet(),
    val isSensitive: Boolean = false,
    val ocrText: String? = null,
    val contentHash: String? = null,
    val indexedAt: Long = 0L
) {
    val isVideo: Boolean get() = type == MediaType.VIDEO

    val isLandscape: Boolean get() = width > height

    val pixelCount: Long get() = width.toLong() * height.toLong()

    val hasEdits: Boolean get() = tags.contains(MediaTag.EDIT)

    val isFavorite: Boolean get() = false
}

enum class DuplicateKind(val label: String) {
    EXACT("完全重复"),
    BURST("相似候选"),
    LOW_QUALITY("相似候选");

    val isExact: Boolean get() = this == EXACT
}

data class DuplicateGroup(
    val groupId: String,
    val kind: DuplicateKind,
    val members: List<IndexedMedia>,
    val keepMediaId: Long,
    val totalBytes: Long,
    val reclaimableBytes: Long,
    val explain: List<ExplainItem>,
    val dismissed: Boolean = false,
    val createdAt: Long = 0L
) {
    val keepMember: IndexedMedia? get() = members.firstOrNull { it.mediaId == keepMediaId }

    val candidates: List<IndexedMedia> get() = members.filter { it.mediaId != keepMediaId }

    val count: Int get() = members.size

    val hasKeep: Boolean get() = members.any { it.mediaId == keepMediaId }

    companion object {
        const val NO_KEEP_MEDIA_ID = -1L
    }
}

enum class ExplainCode {
    IDENTICAL_CONTENT,
    SAME_SIZE_AND_TIME,
    KEEP_HIGHEST_RESOLUTION,
    LOWER_RESOLUTION_VERSION,
    KEEP_MOST_METADATA,
    KEEP_NOT_FAVORITED,
    NOT_FAVORITED,
    LARGE_FILE,
    LONG_UNUSED,
    UNUSED_90_DAYS,
    DUPLICATE_FUNCTION,
    CACHE_GROWTH,
    HIGH_POWER_LOW_USAGE,
    UNKNOWN_SOURCE,
    PERMISSION_SPREAD,
    NOTIFICATION_VOLUME,
    STORAGE_LOW,
    DUPLICATE_STORAGE,
    NO_METADATA,
    OCR_UNAVAILABLE,
    CLOUD_DISABLED,
    LOW_QUALITY_VERSION,
    SCAN_LIMITED
}

data class ExplainItem(
    val code: ExplainCode,
    val value: String? = null
) {
    fun text(): String = when (code) {
        ExplainCode.IDENTICAL_CONTENT -> "与同组其他文件内容完全相同（按文件内容哈希比对，不只是文件名）"
        ExplainCode.SAME_SIZE_AND_TIME -> "文件大小接近、拍摄时间相差不到 3 秒，判断为同一场景的连拍"
        ExplainCode.KEEP_HIGHEST_RESOLUTION -> "建议保留分辨率最高、文件信息最完整的一份"
        ExplainCode.LOWER_RESOLUTION_VERSION -> "这一份分辨率或体积明显偏低"
        ExplainCode.KEEP_MOST_METADATA -> "这一份保留了更完整的拍摄信息"
        ExplainCode.KEEP_NOT_FAVORITED -> "被收藏或编辑过的文件不会被默认推荐清理"
        ExplainCode.NOT_FAVORITED -> "未被收藏，也没有编辑记录"
        ExplainCode.LARGE_FILE -> "体积较大：${value ?: "未知"}"
        ExplainCode.LONG_UNUSED -> "较长时间没有访问：${value ?: "未知"}"
        ExplainCode.UNUSED_90_DAYS -> "超过 90 天没有使用记录"
        ExplainCode.DUPLICATE_FUNCTION -> "与已安装的另一款应用功能重叠"
        ExplainCode.CACHE_GROWTH -> "缓存占用：${value ?: "未知"}"
        ExplainCode.HIGH_POWER_LOW_USAGE -> "耗电较高但使用频率很低"
        ExplainCode.UNKNOWN_SOURCE -> "安装来源无法确认，建议核查"
        ExplainCode.PERMISSION_SPREAD -> "申请了 ${value ?: "多项"} 项较高敏感度权限"
        ExplainCode.NOTIFICATION_VOLUME -> "通知开启且使用频率较高，可能产生打扰"
        ExplainCode.STORAGE_LOW -> "可用存储仅剩 ${value ?: "较少"}"
        ExplainCode.DUPLICATE_STORAGE -> "重复内容占用 ${value ?: "部分"} 空间"
        ExplainCode.NO_METADATA -> "缺少拍摄时间等元数据"
        ExplainCode.OCR_UNAVAILABLE -> "本机未安装文字识别模型，文字内容暂未识别"
        ExplainCode.CLOUD_DISABLED -> "云端增强未开启，全部在本机处理"
        ExplainCode.LOW_QUALITY_VERSION -> "同组中有文件可能模糊或过曝（基于图像采样分析，仅供参考）"
        ExplainCode.SCAN_LIMITED -> "受系统限制，部分信息无法读取"
    }
}
