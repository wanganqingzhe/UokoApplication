package com.uoko.core.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.uoko.core.ui.R

class EmptyStateView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val iconView: ImageView
    private val titleView: TextView
    private val descView: TextView
    private val actionView: MaterialButton

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        val pad = (context.resources.displayMetrics.density * 24).toInt()
        setPadding(pad, pad, pad, pad)

        iconView = AppCompatImageView(context).apply {
            layoutParams = LayoutParams(dp(36), dp(36))
            imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.ink_tertiary))
            alpha = 0.7f
        }
        titleView = TextView(context).apply {
            setTextAppearance(R.style.TextAppearance_LingMou_Section)
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        }
        descView = TextView(context).apply {
            setTextAppearance(R.style.TextAppearance_LingMou_Body)
            setTextColor(ContextCompat.getColor(context, R.color.ink_secondary))
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
            visibility = View.GONE
        }
        actionView = MaterialButton(context).apply {
            setTextAppearance(R.style.TextAppearance_LingMou_Label)
            backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.brand_container)
            )
            setTextColor(ContextCompat.getColor(context, R.color.brand_deep))
            cornerRadius = dp(14)
            setPadding(dp(18), 0, dp(18), 0)
            visibility = View.GONE
        }
        val buttonParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(44))
        buttonParams.topMargin = dp(18)
        actionView.layoutParams = buttonParams

        addView(iconView)
        addView(titleView)
        addView(descView)
        addView(actionView)
    }

    fun render(
        @DrawableRes icon: Int?,
        title: CharSequence,
        description: CharSequence? = null,
        actionText: CharSequence? = null,
        onAction: (() -> Unit)? = null
    ) {
        if (icon != null) {
            iconView.visibility = View.VISIBLE
            iconView.setImageResource(icon)
        } else {
            iconView.visibility = View.GONE
        }
        titleView.text = title
        descView.text = description ?: ""
        descView.visibility = if (description.isNullOrBlank()) View.GONE else View.VISIBLE

        if (!actionText.isNullOrBlank() && onAction != null) {
            actionView.visibility = View.VISIBLE
            actionView.text = actionText
            actionView.setOnClickListener { onAction() }
        } else {
            actionView.visibility = View.GONE
            actionView.setOnClickListener(null)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
