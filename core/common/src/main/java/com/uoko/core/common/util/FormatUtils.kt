package com.uoko.core.common.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FormatUtils {

    private val sizeUnits = arrayOf("B", "KB", "MB", "GB", "TB")

    fun formatFileSize(sizeBytes: Long): String {
        if (sizeBytes <= 0L) return "0 B"
        val digitGroups = (log10(sizeBytes.toDouble()) / log10(1024.0)).toInt()
            .coerceIn(0, sizeUnits.lastIndex)
        val value = sizeBytes / 1024.0.pow(digitGroups.toDouble())
        return String.format(Locale.getDefault(), "%.2f %s", value, sizeUnits[digitGroups])
    }

    fun formatFileSizeCompact(sizeBytes: Long): String {
        if (sizeBytes <= 0L) return "0 B"
        val digitGroups = (log10(sizeBytes.toDouble()) / log10(1024.0)).toInt()
            .coerceIn(0, sizeUnits.lastIndex)
        val value = sizeBytes / 1024.0.pow(digitGroups.toDouble())
        val pattern = if (value >= 10 || digitGroups == 0) "%.0f %s" else "%.1f %s"
        return String.format(Locale.getDefault(), pattern, value, sizeUnits[digitGroups])
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "00:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
        }
    }

    fun formatTimestamp(
        timeMillis: Long,
        pattern: String = "yyyy-MM-dd HH:mm:ss"
    ): String {
        if (timeMillis <= 0L) return ""
        val sdf = SimpleDateFormat(pattern, Locale.getDefault())
        return sdf.format(Date(timeMillis))
    }
}
