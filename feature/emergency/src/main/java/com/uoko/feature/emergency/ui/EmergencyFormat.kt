package com.uoko.feature.emergency.ui

import java.util.Calendar

internal object EmergencyFormat {

    fun time(timestamp: Long): String {
        if (timestamp <= 0L) return "—"
        val target = Calendar.getInstance().apply { timeInMillis = timestamp }
        val now = Calendar.getInstance()
        val sameDay = target.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        val hourMinute = "%02d:%02d".format(
            target.get(Calendar.HOUR_OF_DAY),
            target.get(Calendar.MINUTE)
        )
        if (sameDay) return "今天 $hourMinute"
        val monthDay = "%02d-%02d".format(
            target.get(Calendar.MONTH) + 1,
            target.get(Calendar.DAY_OF_MONTH)
        )
        return "$monthDay $hourMinute"
    }

    fun countdown(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        return "%02d:%02d".format(safe / 60, safe % 60)
    }
}
