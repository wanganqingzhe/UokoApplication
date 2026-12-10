package com.uoko.core.ui.widget

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView
import com.uoko.core.ui.R

class SquareImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    private var aspectRatio: Float = 1f

    init {
        val typed = context.obtainStyledAttributes(attrs, R.styleable.SquareImageView)
        val ratio = typed.getFloat(R.styleable.SquareImageView_aspectRatio, 1f)
        typed.recycle()
        aspectRatio = if (ratio > 0f) ratio else 1f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = (width / aspectRatio).toInt()
        setMeasuredDimension(width, height)
    }
}
