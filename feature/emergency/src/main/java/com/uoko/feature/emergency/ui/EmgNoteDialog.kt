package com.uoko.feature.emergency.ui

import android.app.Dialog
import android.content.Context
import android.view.WindowManager
import com.uoko.feature.emergency.databinding.EmgDialogNoteBinding

internal object EmgNoteDialog {

    private const val MAX_CARD_WIDTH_DP = 480f

    fun show(context: Context, title: String, message: String) {
        val dialog = Dialog(context, com.uoko.core.ui.R.style.ThemeOverlay_LingMou_CenteredDialog)
        val binding = EmgDialogNoteBinding.inflate(dialog.layoutInflater)
        dialog.setContentView(binding.root)

        binding.tvNoteTitle.text = title
        binding.tvNoteMessage.text = message
        binding.btnNoteOk.setOnClickListener { dialog.dismiss() }

        val metrics = context.resources.displayMetrics
        val side = context.resources.getDimensionPixelSize(com.uoko.core.ui.R.dimen.space_page) * 2
        val maxWindow = (MAX_CARD_WIDTH_DP * metrics.density).toInt() + side
        dialog.window?.setLayout(
            minOf(metrics.widthPixels, maxWindow),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }
}
