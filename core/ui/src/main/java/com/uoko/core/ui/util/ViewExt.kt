package com.uoko.core.ui.util

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

fun View.isVisible(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.GONE
}

fun View.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun Context.color(@ColorRes id: Int): Int = ContextCompat.getColor(this, id)

fun ImageView.setTintRes(@ColorRes colorRes: Int) {
    imageTintList = ColorStateList.valueOf(context.color(colorRes))
}

fun ImageView.setIcon(@DrawableRes drawableRes: Int, @ColorRes tintRes: Int? = null) {
    setImageResource(drawableRes)
    tintRes?.let { setTintRes(it) }
}

fun TextView.setTextOrGone(text: CharSequence?) {
    if (text.isNullOrBlank()) {
        visibility = View.GONE
    } else {
        visibility = View.VISIBLE
        this.text = text
    }
}

fun RecyclerView.setupVertical(divider: Boolean = false, dividerColor: Int? = null) {
    layoutManager = LinearLayoutManager(context, RecyclerView.VERTICAL, false)
    if (divider) {
        val decoration = DividerItemDecoration(context, DividerItemDecoration.VERTICAL)
        dividerColor?.let {
            decoration.setDrawable(ContextCompat.getDrawable(context, com.uoko.core.ui.R.drawable.core_ui_divider)!!)
        }
        addItemDecoration(decoration)
    }
}
