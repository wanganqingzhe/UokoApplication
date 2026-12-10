package com.uoko.core.common.util

import java.util.Calendar
import java.util.Locale

object TimeUtils {

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun calendarOf(timeMillis: Long = System.currentTimeMillis()): Calendar =
        Calendar.getInstance().apply { this.timeInMillis = timeMillis }

    fun startOfDay(timeMillis: Long): Long = calendarOf(timeMillis).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun endOfDay(timeMillis: Long): Long = startOfDay(timeMillis) + DAY_MS - 1

    fun yearRange(year: Int): LongRange {
        val start = calendarOf().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val end = calendarOf(start).apply {
            add(Calendar.YEAR, 1)
            add(Calendar.MILLISECOND, -1)
        }.timeInMillis
        return start..end
    }

    fun currentYearRange(): LongRange = yearRange(calendarOf().get(Calendar.YEAR))

    fun lastYearRange(): LongRange = yearRange(calendarOf().get(Calendar.YEAR) - 1)

    fun summerRange(year: Int): LongRange {
        val start = calendarOf().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, Calendar.JUNE)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val end = calendarOf().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, Calendar.AUGUST)
            set(Calendar.DAY_OF_MONTH, 31)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
        return start..end
    }

    fun monthRange(offset: Int): LongRange {
        val cal = calendarOf().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, offset)
        }
        val start = cal.timeInMillis
        val end = calendarOf(start).apply { add(Calendar.MONTH, 1); add(Calendar.MILLISECOND, -1) }.timeInMillis
        return start..end
    }

    fun lastDaysRange(days: Int): LongRange {
        val end = System.currentTimeMillis()
        val start = startOfDay(end) - (days - 1).coerceAtLeast(0) * DAY_MS
        return start..end
    }

    fun todayRange(): LongRange {
        val start = startOfDay(System.currentTimeMillis())
        return start..(start + DAY_MS - 1)
    }

    fun yesterdayRange(): LongRange {
        val start = startOfDay(System.currentTimeMillis()) - DAY_MS
        return start..(start + DAY_MS - 1)
    }

    fun lastWeekRange(): LongRange {
        val cal = calendarOf().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            firstDayOfWeek = Calendar.MONDAY
            val dayOfWeek = get(Calendar.DAY_OF_WEEK)
            val offset = if (dayOfWeek == Calendar.SUNDAY) 6 else dayOfWeek - Calendar.MONDAY
            add(Calendar.DAY_OF_MONTH, -offset - 7)
        }
        val start = cal.timeInMillis
        return start..(start + 7 * DAY_MS - 1)
    }

    fun monthOfYear(year: Int, month: Int): LongRange {
        val start = calendarOf().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, (month - 1).coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val end = calendarOf(start).apply { add(Calendar.MONTH, 1); add(Calendar.MILLISECOND, -1) }.timeInMillis
        return start..end
    }

    fun daysBetween(fromMillis: Long, toMillis: Long = System.currentTimeMillis()): Long {
        if (fromMillis <= 0L) return Long.MAX_VALUE
        return (toMillis - fromMillis) / DAY_MS
    }

    fun daysUntil(targetMillis: Long, nowMillis: Long = System.currentTimeMillis()): Long {
        if (targetMillis <= nowMillis) return 0
        return ((targetMillis - nowMillis) + DAY_MS - 1) / DAY_MS
    }

    fun relativeTimeLabel(timeMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (timeMillis <= 0L) return "时间未知"
        val diff = nowMillis - timeMillis
        return when {
            diff < 60_000L -> "刚刚"
            diff < 3_600_000L -> "${diff / 60_000L} 分钟前"
            diff < DAY_MS && startOfDay(timeMillis) == startOfDay(nowMillis) -> "${diff / 3_600_000L} 小时前"
            startOfDay(timeMillis) == startOfDay(nowMillis) - DAY_MS -> "昨天"
            diff < DAY_MS * 30 -> "${(diff / DAY_MS) + 1} 天前"
            else -> formatDate(timeMillis)
        }
    }

    fun formatDate(timeMillis: Long, pattern: String = "yyyy-MM-dd"): String {
        if (timeMillis <= 0L) return "时间未知"
        return java.text.SimpleDateFormat(pattern, Locale.getDefault()).format(timeMillis)
    }

    fun formatDateTime(timeMillis: Long): String =
        formatDate(timeMillis, "yyyy-MM-dd HH:mm")

    fun formatMonthDay(timeMillis: Long): String = formatDate(timeMillis, "MM-dd HH:mm")

    fun monthKey(timeMillis: Long): String = formatDate(timeMillis, "yyyy年M月")

    fun yearOf(timeMillis: Long): Int = calendarOf(timeMillis).get(Calendar.YEAR)
}
