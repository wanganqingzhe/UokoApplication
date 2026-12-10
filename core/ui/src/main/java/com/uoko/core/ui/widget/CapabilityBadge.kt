package com.uoko.core.ui.widget

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import com.uoko.core.common.capability.CapabilityStatus
import com.uoko.core.ui.R

class CapabilityBadge @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatTextView(context, attrs) {

    init {
        setTextAppearance(R.style.TextAppearance_LingMou_Caption)
        val p = resources.getDimensionPixelSize(R.dimen.space_2)
        val px = resources.getDimensionPixelSize(R.dimen.space_3)
        setPadding(px, p, px, p)
        includeFontPadding = false
        bind(CapabilityStatus.UNAVAILABLE)
    }

    fun bind(status: CapabilityStatus) {
        val (label, fg, bg) = when (status) {
            CapabilityStatus.AVAILABLE -> Triple(
                R.string.capability_status_available, R.color.on_aqua_container, R.color.aqua_container
            )
            CapabilityStatus.NEEDS_PERMISSION -> Triple(
                R.string.capability_status_permission, R.color.on_amber_container, R.color.amber_container
            )
            CapabilityStatus.DEVICE_LIMITED -> Triple(
                R.string.capability_status_limited, R.color.on_amber_container, R.color.amber_container
            )
            CapabilityStatus.PROCESSING -> Triple(
                R.string.capability_status_processing, R.color.on_brand_container, R.color.brand_container
            )
            CapabilityStatus.UNAVAILABLE -> Triple(
                R.string.capability_status_unavailable, R.color.ink_secondary, R.color.bg_elevated
            )
        }
        text = context.getString(label)
        setTextColor(ContextCompat.getColor(context, fg))
        background = GradientDrawable().apply {
            cornerRadius = resources.getDimension(R.dimen.radius_pill)
            setColor(ContextCompat.getColor(context, bg))
        }
        contentDescription = context.getString(R.string.capability_badge_desc, text)
    }
}
