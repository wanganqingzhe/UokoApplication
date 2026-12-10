package com.uoko.core.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.uoko.core.ui.R

class SplashLogoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.brand)
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.aqua)
    }

    private val dotHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.aqua)
    }

    private val eyePath = Path()
    private val measure = PathMeasure()

    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private var animator: ValueAnimator? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        buildEyePath(w.toFloat(), h.toFloat())
    }

    private fun buildEyePath(w: Float, h: Float) {
        val left = w * 0.12f
        val right = w * 0.88f
        val centerX = w * 0.5f
        val centerY = h * 0.5f
        val lift = h * 0.26f
        eyePath.reset()
        eyePath.moveTo(left, centerY)
        eyePath.cubicTo(
            left + (centerX - left) * 0.55f, centerY - lift,
            right - (right - centerX) * 0.55f, centerY - lift,
            right, centerY
        )
        eyePath.cubicTo(
            right - (right - centerX) * 0.55f, centerY + lift * 0.78f,
            left + (centerX - left) * 0.55f, centerY + lift * 0.78f,
            left, centerY
        )
        measure.setPath(eyePath, false)
    }

    fun play(totalMs: Long = 760L, onEnded: (() -> Unit)? = null) {
        animator?.cancel()
        val start = progress
        animator = ValueAnimator.ofFloat(start, 1f).apply {
            duration = ((1f - start) * totalMs).toLong().coerceAtLeast(1L)
            interpolator = DecelerateInterpolator()
            addUpdateListener { progress = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    onEnded?.invoke()
                }
            })
            start()
        }
    }

    fun settle() {
        animator?.cancel()
        progress = 1f
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (progress <= 0f) return

        val w = width.toFloat()
        val h = height.toFloat()
        val centerX = w * 0.5f
        val centerY = h * 0.5f

        val appear = (progress / PHASE_APPEAR).coerceIn(0f, 1f)
        val scan = ((progress - PHASE_APPEAR) / (PHASE_SCAN_END - PHASE_APPEAR)).coerceIn(0f, 1f)
        val settle = ((progress - PHASE_SCAN_END) / (1f - PHASE_SCAN_END)).coerceIn(0f, 1f)

        arcPaint.alpha = ((0.35f + 0.65f * maxOf(appear * 0.4f, scan)) * 255).toInt()
            .coerceIn(0, 255)
        val trim = if (scan <= 0f) appear * 0.12f else 0.12f + scan * 0.88f
        drawTrimmedPath(canvas, trim)

        val travel = if (settle > 0f) {
            0.78f - 0.28f * settle
        } else {
            0.30f + 0.48f * scan
        }
        val dotX = w * travel
        val dotY = centerY
        val dotAlpha = if (settle >= 1f) 1f else maxOf(appear, 0.55f + 0.45f * scan)
        val radius = 4.5f * density

        dotHaloPaint.alpha = (dotAlpha * 0.20f * 255).toInt().coerceIn(0, 255)
        canvas.drawCircle(dotX, dotY, radius * 3.1f, dotHaloPaint)
        dotPaint.alpha = (dotAlpha * 255).toInt().coerceIn(0, 255)
        canvas.drawCircle(dotX, dotY, radius, dotPaint)
    }

    private fun drawTrimmedPath(canvas: Canvas, fraction: Float) {
        val length = measure.length
        if (length <= 0f) {
            canvas.drawPath(eyePath, arcPaint)
            return
        }
        val dst = Path()
        measure.getSegment(0f, length * fraction.coerceIn(0f, 1f), dst, true)
        canvas.drawPath(dst, arcPaint)
    }

    private companion object {
        const val PHASE_APPEAR = 0.237f

        const val PHASE_SCAN_END = 0.684f
    }
}
