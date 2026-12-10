package com.uoko.core.data.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.uoko.core.common.util.AppLogger
import kotlin.math.max
import kotlin.math.min

data class ImageQuality(
    val blurVariance: Double,
    val brightness: Double
) {
    val isProbablyBlurry: Boolean get() = blurVariance < BLUR_VARIANCE_THRESHOLD

    val isProbablyOverexposed: Boolean get() = brightness > OVEREXPOSED_THRESHOLD

    companion object {
        const val BLUR_VARIANCE_THRESHOLD = 22.0
        const val OVEREXPOSED_THRESHOLD = 238.0
    }
}

object ImageQualityAnalyzer {

    private const val TAG = "ImageQualityAnalyzer"
    private const val TARGET_SIZE = 48

    fun analyze(context: Context, uri: Uri): ImageQuality? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        }.onFailure { AppLogger.w(TAG, "decodeBounds failed", it) }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val shortest = min(bounds.outWidth, bounds.outHeight)
        val sample = max(1, shortest / TARGET_SIZE)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val bitmap = runCatching {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }.onFailure { AppLogger.w(TAG, "decode failed", it) }.getOrNull() ?: return null

        return try {
            compute(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun compute(bitmap: Bitmap): ImageQuality? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 8 || height < 8) return null

        val gray = IntArray(width * height)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        var brightnessSum = 0.0
        for (i in pixels.indices) {
            val color = pixels[i]
            val r = (color shr 16) and 0xFF
            val g = (color shr 8) and 0xFF
            val b = color and 0xFF
            val value = (r * 299 + g * 587 + b * 114) / 1000
            gray[i] = value
            brightnessSum += value
        }
        val brightness = brightnessSum / gray.size

        var sum = 0.0
        var sumSquares = 0.0
        var count = 0
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val index = y * width + x
                val laplacian = 4 * gray[index] -
                    gray[index - 1] - gray[index + 1] -
                    gray[index - width] - gray[index + width]
                sum += laplacian
                sumSquares += laplacian.toDouble() * laplacian
                count++
            }
        }
        if (count == 0) return null
        val mean = sum / count
        val variance = (sumSquares / count) - mean * mean

        return ImageQuality(blurVariance = variance, brightness = brightness)
    }
}
