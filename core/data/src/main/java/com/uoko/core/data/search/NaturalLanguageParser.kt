package com.uoko.core.data.search

import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.model.AppCategory
import com.uoko.core.data.model.MediaTag
import com.uoko.core.data.model.SearchQuery
import com.uoko.core.data.model.SensitivePermission
import com.uoko.feature.media.model.MediaType
import java.util.Calendar

class NaturalLanguageParser {

    fun parse(raw: String): SearchQuery {
        val text = StringBuilder(raw.trim())
        var timeRange: LongRange? = null
        var timeLabel: String? = null
        var place: String? = null
        var mediaType: MediaType? = null
        var landscapeOnly = false
        var portraitOnly = false
        var minSizeBytes: Long? = null
        var onlySensitive: Boolean? = null
        var appCategory: AppCategory? = null
        var permission: SensitivePermission? = null
        var wantsApps = false

        val tags = linkedSetOf<MediaTag>()
        val excludeTags = linkedSetOf<MediaTag>()

        fun consume(regex: Regex, action: (MatchResult) -> Unit) {
            val match = regex.find(text) ?: return
            action(match)
            text.deleteRange(match.range.first, match.range.last + 1)
        }

        fun setTime(range: LongRange, label: String) {
            if (timeRange == null) {
                timeRange = range
                timeLabel = label
            }
        }

        consume(Regex("最近\\s*(\\d+)\\s*天")) { m ->
            val days = m.groupValues[1].toIntOrNull() ?: 7
            setTime(TimeUtils.lastDaysRange(days), "最近 $days 天")
        }
        consume(Regex("(去年|前年|今年)")) { m ->
            val label = m.groupValues[1]
            val year = TimeUtils.yearOf(System.currentTimeMillis()) -
                when (label) {
                    "去年" -> 1
                    "前年" -> 2
                    else -> 0
                }
            setTime(TimeUtils.yearRange(year), label)
        }
        consume(Regex("(\\d{4})\\s*年")) { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return@consume
            setTime(TimeUtils.yearRange(year), "${year}年")
        }
        consume(Regex("(上个月|上月)")) { setTime(TimeUtils.monthRange(-1), "上个月") }
        consume(Regex("(这个月|本月)")) { setTime(TimeUtils.monthRange(0), "本月") }
        consume(Regex("(上周|上个星期)")) { setTime(TimeUtils.lastWeekRange(), "上周") }
        consume(Regex("(今天|今日)")) { setTime(TimeUtils.todayRange(), "今天") }
        consume(Regex("(昨天|昨日)")) { setTime(TimeUtils.yesterdayRange(), "昨天") }
        consume(Regex("(夏天|夏季|暑期)")) {
            val now = TimeUtils.calendarOf()
            val month = now.get(Calendar.MONTH) + 1
            val year = now.get(Calendar.YEAR)
            val targetYear = if (month in 6..8) year else year - 1
            setTime(TimeUtils.summerRange(targetYear), "${targetYear}年夏天")
        }
        consume(Regex("(\\d{1,2})\\s*月")) { m ->
            val month = m.groupValues[1].toIntOrNull() ?: return@consume
            if (month in 1..12) {
                val now = TimeUtils.calendarOf()
                val currentMonth = now.get(Calendar.MONTH) + 1
                val year = if (month > currentMonth) now.get(Calendar.YEAR) - 1 else now.get(Calendar.YEAR)
                setTime(TimeUtils.monthOfYear(year, month), "${year}年${month}月")
            }
        }

        consume(Regex("(?:超过|大于|大于等于|>=|>|高于)\\s*(\\d+(?:\\.\\d+)?)\\s*(GB|G|MB|M|KB|K)")) { m ->
            val value = m.groupValues[1].toDoubleOrNull() ?: return@consume
            val unit = m.groupValues[2].uppercase()
            val factor = when {
                unit.startsWith("G") -> 1024L * 1024 * 1024
                unit.startsWith("M") -> 1024L * 1024
                else -> 1024L
            }
            minSizeBytes = (value * factor).toLong()
        }

        consume(Regex("(?:不要|排除|去掉|除了|不含)\\s*(截图|录屏|视频|照片)")) { m ->
            when (m.groupValues[1]) {
                "截图" -> excludeTags.add(MediaTag.SCREENSHOT)
                "录屏" -> excludeTags.add(MediaTag.SCREEN_RECORDING)
                "视频" -> excludeTags.add(MediaTag.VIDEO)
                else -> excludeTags.add(MediaTag.PHOTO)
            }
        }

        consume(Regex("(横屏|横向|横版)")) { landscapeOnly = true }
        consume(Regex("(竖屏|竖向|竖版)")) { portraitOnly = true }

        consume(Regex("录屏")) {
            mediaType = MediaType.VIDEO
            tags.add(MediaTag.SCREEN_RECORDING)
        }
        consume(Regex("截图")) {
            mediaType = MediaType.IMAGE
            tags.add(MediaTag.SCREENSHOT)
        }
        consume(Regex("(视频)")) { mediaType = MediaType.VIDEO }
        consume(Regex("(照片|图片|相片)")) { mediaType = MediaType.IMAGE }

        consume(Regex("(身份证|证件|护照|驾驶证)")) { tags.add(MediaTag.ID_CARD) }
        consume(Regex("(银行卡|信用卡)")) { tags.add(MediaTag.BANK_CARD) }
        consume(Regex("(合同|协议)")) { tags.add(MediaTag.CONTRACT) }
        consume(Regex("(发票|收据|票据|快递单|订单)")) { tags.add(MediaTag.RECEIPT) }
        consume(Regex("(二维码|条形码)")) { tags.add(MediaTag.QR_CODE) }
        consume(Regex("(会议|白板)")) { tags.add(MediaTag.MEETING) }
        consume(Regex("(壁纸|表情包)")) { tags.add(MediaTag.WALLPAPER) }
        consume(Regex("(敏感内容|隐私内容)")) { onlySensitive = true }

        consume(Regex("在\\s*([\\u4e00-\\u9fa5]{2,6})\\s*(?:拍的|拍摄的|照的)")) { m ->
            place = m.groupValues[1]
        }
        if (place == null) {
            consume(Regex("([\\u4e00-\\u9fa5]{2,6})\\s*(?:拍的|拍摄的)")) { m ->
                val candidate = m.groupValues[1]
                if (candidate !in NON_PLACE_WORDS) place = candidate
            }
        }

        consume(Regex("(支付|购物|社交|游戏|视频|金融|工具|影像|出行|餐饮|资讯|教育|健康)\\s*(?:类|类型的)?\\s*(?:app|应用|软件)")) { m ->
            wantsApps = true
            appCategory = when (m.groupValues[1]) {
                "支付", "金融" -> AppCategory.FINANCE
                "购物" -> AppCategory.SHOPPING
                "社交" -> AppCategory.SOCIAL
                "游戏" -> AppCategory.GAME
                "视频" -> AppCategory.VIDEO
                "工具" -> AppCategory.TOOL
                "影像" -> AppCategory.PHOTO
                "出行" -> AppCategory.TRAVEL
                "餐饮" -> AppCategory.FOOD
                "资讯" -> AppCategory.NEWS
                "教育" -> AppCategory.EDUCATION
                else -> AppCategory.HEALTH
            }
        }
        consume(Regex("(定位|摄像头|相机|麦克风|录音|通讯录|短信|存储|通知)\\s*权限")) { m ->
            wantsApps = true
            permission = when (m.groupValues[1]) {
                "定位" -> SensitivePermission.LOCATION
                "摄像头", "相机" -> SensitivePermission.CAMERA
                "麦克风", "录音" -> SensitivePermission.MICROPHONE
                "通讯录" -> SensitivePermission.CONTACTS
                "短信" -> SensitivePermission.SMS
                "存储" -> SensitivePermission.STORAGE
                else -> SensitivePermission.NOTIFICATION_READ
            }
        }
        consume(Regex("(?:哪些|哪个|几个|多少|查一下|列出)\\s*(?:app|应用|软件)")) { wantsApps = true }
        if (Regex("(app|应用|软件)", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            wantsApps = true
            val cleaned = text.replace(Regex("(app|应用|软件)", RegexOption.IGNORE_CASE), "")
            text.clear()
            text.append(cleaned)
        }

        val leftovers = text.toString()
            .split(Regex("[\\s,，。、;；:：!！?？\"'()（）\\[\\]]+"))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in STOP_WORDS && it !in SINGLE_STOP_WORDS }

        val hasMediaFilter = mediaType != null || tags.isNotEmpty() || timeRange != null ||
            place != null || minSizeBytes != null || landscapeOnly || portraitOnly ||
            onlySensitive != null || excludeTags.isNotEmpty()

        val wantsMedia = hasMediaFilter || !wantsApps

        return SearchQuery(
            raw = raw,
            keywords = leftovers,
            timeRange = timeRange,
            timeLabel = timeLabel,
            place = place,
            mediaType = mediaType,
            tags = tags,
            excludeTags = excludeTags,
            onlySensitive = onlySensitive,
            minSizeBytes = minSizeBytes,
            landscapeOnly = landscapeOnly,
            portraitOnly = portraitOnly,
            appCategory = appCategory,
            permission = permission,
            wantsApps = wantsApps || appCategory != null || permission != null,
            wantsMedia = wantsMedia,
            unparsed = leftovers
        )
    }

    private fun StringBuilder.deleteRange(start: Int, end: Int) {
        if (start in 0..length && end <= length && start < end) delete(start, end)
    }

    private companion object {
        val STOP_WORDS = setOf(
            "找出", "找到", "查找", "搜索", "所有", "全部", "包含", "含有", "我的", "手机", "里面",
            "哪些", "什么", "帮我", "一下", "看看", "给我", "列出", "显示", "整理", "筛选",
            "只要", "只看", "以及", "还有", "并且", "而且", "时候", "时间", "可以", "能够"
        )

        val SINGLE_STOP_WORDS = setOf("的", "了", "我", "你", "吗", "呢", "把", "和", "与", "在", "有", "是", "就", "都", "也")

        val NON_PLACE_WORDS = setOf("以前", "之前", "家里", "公司", "外面", "手机", "相册", "今天", "昨天", "旅行")
    }
}
