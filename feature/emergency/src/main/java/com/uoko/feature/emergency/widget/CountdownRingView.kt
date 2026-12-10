package com.uoko.feature.emergency.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.uoko.core.ui.R

class CountdownRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var progress: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val strokeWidth = 6f * density
    private val arcRect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = this@CountdownRingView.strokeWidth
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.divider)
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = this@CountdownRingView.strokeWidth
        strokeCap = Paint.Cap.ROUND
    }

    private val dangerColor = ContextCompat.getColor(context, R.color.danger)

    private var breathe = 0f
    private var breatheAnimator: ValueAnimator? = null

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val inset = strokeWidth / 2f + 2f * density
        arcRect.set(inset, inset, w - inset, h - inset)
        arcPaint.shader = SweepGradient(
            w / 2f,
            h / 2f,
            intArrayOf(dangerColor, lighten(dangerColor), dangerColor),
            floatArrayOf(0f, 0.5f, 1f)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (arcRect.isEmpty) return

        canvas.drawArc(arcRect, 0f, 360f, false, trackPaint)

        if (progress > 0f) {
            trackPaint.color = dangerColor
            trackPaint.alpha = (40 + 60 * breathe).toInt().coerceIn(0, 255)
            canvas.drawArc(arcRect, -90f, 360f * progress, false, trackPaint)
            canvas.drawArc(arcRect, -90f, 360f * progress, false, arcPaint)
            trackPaint.color = ContextCompat.getColor(context, R.color.divider)
            trackPaint.alpha = 255
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        breatheAnimator?.cancel()
        breatheAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2200L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = LinearInterpolator()
            addUpdateListener {
                breathe = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        breatheAnimator?.cancel()
        breatheAnimator = null
        super.onDetachedFromWindow()
    }

    private fun lighten(color: Int): Int {
        val r = ((color shr 16 and 0xFF) + (255 - (color shr 16 and 0xFF)) / 3).coerceAtMost(255)
        val g = ((color shr 8 and 0xFF) + (255 - (color shr 8 and 0xFF)) / 3).coerceAtMost(255)
        val b = ((color and 0xFF) + (255 - (color and 0xFF)) / 3).coerceAtMost(255)
        return Color.rgb(r, g, b)
    }

    fun reset(initial: Float) {
        progress = initial
        invalidate()
    }

    companion object {
        val TRANSPARENT: Int = Color.TRANSPARENT
    }
}
