package com.uoko.core.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.uoko.core.ui.R

class RingProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcRect = RectF()

    private var progress: Int = 0
    private var strokeWidthPx: Float = context.resources.displayMetrics.density * 5f

    init {
        val typed = context.obtainStyledAttributes(attrs, R.styleable.RingProgressView)
        progress = typed.getInt(R.styleable.RingProgressView_ringProgress, 0).coerceIn(0, 100)
        strokeWidthPx = typed.getDimension(
            R.styleable.RingProgressView_ringStrokeWidth,
            strokeWidthPx
        )
        trackPaint.color = typed.getColor(
            R.styleable.RingProgressView_ringTrackColor,
            ContextCompat.getColor(context, R.color.divider)
        )
        progressPaint.color = typed.getColor(
            R.styleable.RingProgressView_ringColor,
            ContextCompat.getColor(context, R.color.aqua)
        )
        typed.recycle()
        trackPaint.strokeWidth = strokeWidthPx
        progressPaint.strokeWidth = strokeWidthPx
    }

    fun setProgress(value: Int, color: Int? = null) {
        progress = value.coerceIn(0, 100)
        color?.let { progressPaint.color = it }
        invalidate()
    }

    fun setRingColor(color: Int) {
        progressPaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val diameter = minOf(width, height).toFloat() - strokeWidthPx
        val left = (width - diameter) / 2f
        val top = (height - diameter) / 2f
        arcRect.set(left, top, left + diameter, top + diameter)

        canvas.drawArc(arcRect, START_ANGLE, 360f, false, trackPaint)
        if (progress > 0) {
            canvas.drawArc(arcRect, START_ANGLE, 360f * progress / 100f, false, progressPaint)
        }
    }

    private companion object {
        const val START_ANGLE = -90f
    }
}
