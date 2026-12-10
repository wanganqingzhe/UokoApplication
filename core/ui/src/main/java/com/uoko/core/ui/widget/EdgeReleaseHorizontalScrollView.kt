package com.uoko.core.ui.widget

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.HorizontalScrollView
import kotlin.math.abs

class EdgeReleaseHorizontalScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : HorizontalScrollView(context, attrs) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f
    private var draggingHorizontally = false
    private var startedAtEdge = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
                draggingHorizontally = false
                startedAtEdge = false
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - startX
                val dy = ev.y - startY
                if (!draggingHorizontally && abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    draggingHorizontally = true
                    startedAtEdge = atEdge(dx)
                }
                if (draggingHorizontally && startedAtEdge && atEdge(dx)) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                draggingHorizontally = false
                startedAtEdge = false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun atEdge(dx: Float): Boolean {
        val child = getChildAt(0) ?: return true
        val max = (child.width - width + paddingStart + paddingEnd).coerceAtLeast(0)
        return (dx > 0 && scrollX <= 0) || (dx < 0 && scrollX >= max)
    }
}
