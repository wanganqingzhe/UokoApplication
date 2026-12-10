package com.uoko.core.ui.widget

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.uoko.core.ui.R

object AppToast {

    private const val DURATION_MS = 2600L
    private const val FADE_MS = 180L

    private var current: View? = null

    fun show(context: Context, @StringRes message: Int) {
        show(context, context.getString(message))
    }

    fun show(context: Context, message: CharSequence) {
        if (message.isBlank()) return
        val activity = context.findActivity() ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (root !is FrameLayout) {
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            return
        }

        current?.let { root.removeView(it) }

        val density = activity.resources.displayMetrics.density
        fun px(value: Int) = (value * density).toInt()

        val text = TextView(activity).apply {
            text = message
            setTextAppearance(R.style.TextAppearance_LingMou_Body)
            setTextColor(ContextCompat.getColor(context, R.color.ink))
            gravity = Gravity.CENTER
            setPadding(px(15), px(11), px(15), px(11))
            background = ContextCompat.getDrawable(context, R.drawable.core_ui_bg_toast)
            alpha = 0f
        }

        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM
            marginStart = px(20)
            marginEnd = px(20)
            bottomMargin = px(16)
        }

        root.addView(text, params)
        current = text

        text.animate().alpha(1f).setDuration(FADE_MS).start()
        text.postDelayed({
            text.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
                root.removeView(text)
                if (current === text) current = null
            }.start()
        }, DURATION_MS)
    }

    private fun Context.findActivity(): Activity? {
        var ctx: Context? = this
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }
}
