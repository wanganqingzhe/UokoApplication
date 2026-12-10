package com.uoko.core.data.scan

import com.uoko.core.data.model.MediaTag
import com.uoko.core.data.model.QualityFlag
import com.uoko.feature.media.model.MediaItem
import com.uoko.feature.media.model.MediaType

data class Classification(
    val tags: Set<MediaTag>,
    val isSensitive: Boolean
)

object MediaClassifier {

    private val sensitiveTags = setOf(
        MediaTag.ID_CARD,
        MediaTag.BANK_CARD,
        MediaTag.CONTRACT,
        MediaTag.RECEIPT,
        MediaTag.DOCUMENT
    )

    private val sensitiveKeywords = listOf(
        "身份证", "证件", "护照", "驾驶证", "社保卡",
        "银行卡", "信用卡", "bankcard", "idcard", "id_card", "passport",
        "合同", "contract", "协议", "agreement",
        "发票", "收据", "invoice", "receipt", "快递单", "订单", "运单",
        "病历", "诊断", "处方", "medical", "报告单",
        "密码", "password", "验证码", "verification"
    )

    private val highRiskHints = listOf("身份证", "银行卡", "护照", "社保")

    fun classify(item: MediaItem): Classification =
        classify(item.displayName, item.bucketName, item.relativePath, item.type)

    fun classify(
        displayName: String,
        bucketName: String,
        relativePath: String,
        type: MediaType
    ): Classification {
        val haystack = buildString {
            append(displayName.lowercase())
            append(' ')
            append(bucketName.lowercase())
            append(' ')
            append(relativePath.lowercase())
        }

        val tags = linkedSetOf<MediaTag>()
        tags.add(if (type == MediaType.VIDEO) MediaTag.VIDEO else MediaTag.PHOTO)

        if (haystack.contains("screenshot") || haystack.contains("截图") ||
            bucketName.contains("Screenshots", ignoreCase = true)
        ) {
            tags.add(MediaTag.SCREENSHOT)
        }
        if (haystack.contains("screenrecord") || haystack.contains("录屏")) tags.add(MediaTag.SCREEN_RECORDING)
        if (haystack.contains("camera") || haystack.contains("dcim")) tags.add(MediaTag.CAMERA)
        if (haystack.contains("download") || haystack.contains("下载")) tags.add(MediaTag.DOWNLOAD)
        if (haystack.contains("wechat") || haystack.contains("weixin") ||
            haystack.contains("micromsg") || haystack.contains("mmexport") ||
            haystack.contains("qq_image") || haystack.contains("timg")
        ) {
            tags.add(MediaTag.CHAT_IMAGE)
        }
        if (haystack.contains("wallpaper") || haystack.contains("壁纸")) tags.add(MediaTag.WALLPAPER)
        if (haystack.contains("edit") || haystack.contains("修图") ||
            haystack.contains("snapseed") || haystack.contains("lightroom")
        ) {
            tags.add(MediaTag.EDIT)
        }
        if (haystack.contains("meeting") || haystack.contains("会议") ||
            haystack.contains("whiteboard") || haystack.contains("白板")
        ) {
            tags.add(MediaTag.MEETING)
        }
        if (haystack.contains("travel") || haystack.contains("旅行") ||
            haystack.contains("trip") || haystack.contains("holiday")
        ) {
            tags.add(MediaTag.TRAVEL)
        }

        if (matches(haystack, MediaTag.ID_CARD)) tags.add(MediaTag.ID_CARD)
        if (matches(haystack, MediaTag.BANK_CARD)) tags.add(MediaTag.BANK_CARD)
        if (matches(haystack, MediaTag.CONTRACT)) tags.add(MediaTag.CONTRACT)
        if (matches(haystack, MediaTag.RECEIPT)) tags.add(MediaTag.RECEIPT)
        if (matches(haystack, MediaTag.DOCUMENT)) tags.add(MediaTag.DOCUMENT)
        if (matches(haystack, MediaTag.QR_CODE)) tags.add(MediaTag.QR_CODE)

        val sensitive = tags.any { it in sensitiveTags } ||
            sensitiveKeywords.any { haystack.contains(it) } ||
            highRiskHints.any { haystack.contains(it) }

        return Classification(tags = tags, isSensitive = sensitive)
    }

    fun qualityOf(item: MediaItem, analysis: ImageQuality?): Set<QualityFlag> =
        qualityOf(item.width, item.height, analysis)

    fun qualityOf(width: Int, height: Int, analysis: ImageQuality?): Set<QualityFlag> {
        val flags = linkedSetOf<QualityFlag>()
        if (width > 0 && height > 0 && width.toLong() * height < 640L * 480L) {
            flags.add(QualityFlag.LOW_RESOLUTION)
        }
        analysis?.let {
            if (it.isProbablyBlurry) flags.add(QualityFlag.BLURRY)
            if (it.isProbablyOverexposed) flags.add(QualityFlag.OVEREXPOSED)
        }
        return flags
    }

    private fun matches(haystack: String, tag: MediaTag): Boolean =
        tag.keywords.any { haystack.contains(it) }
}
