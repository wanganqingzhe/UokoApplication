package com.uoko.core.ui.media

import android.net.Uri
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.uoko.core.ui.R

object ThumbnailLoader {

    private const val MOSAIC_SIZE = 28

    fun load(target: ImageView, uri: Uri?, sensitive: Boolean = false, corner: Boolean = true) {
        if (uri == null) {
            target.setImageResource(R.drawable.core_ui_thumb_placeholder)
            return
        }
        val builder = Glide.with(target)
            .load(uri)
            .placeholder(R.drawable.core_ui_thumb_placeholder)
            .error(R.drawable.core_ui_thumb_placeholder)

        if (sensitive) {
            target.scaleType = ImageView.ScaleType.FIT_XY
            builder.override(MOSAIC_SIZE, MOSAIC_SIZE).centerCrop().into(target)
        } else {
            target.scaleType = ImageView.ScaleType.CENTER_CROP
            builder.centerCrop().into(target)
        }
    }

    fun loadPreview(target: ImageView, uri: Uri?) {
        if (uri == null) return
        Glide.with(target)
            .load(uri)
            .placeholder(R.drawable.core_ui_thumb_placeholder)
            .error(R.drawable.core_ui_thumb_placeholder)
            .fitCenter()
            .into(target)
    }

    fun clear(target: ImageView) {
        Glide.with(target.context.applicationContext).clear(target)
    }
}
