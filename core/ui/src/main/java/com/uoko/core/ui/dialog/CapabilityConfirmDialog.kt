package com.uoko.core.ui.dialog

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import androidx.core.content.ContextCompat
import com.uoko.core.ui.R
import com.uoko.core.ui.databinding.CoreUiSheetCapabilityConfirmBinding

object CapabilityConfirmDialog {

    fun show(
        context: Context,
        action: String,
        detail: String? = null,
        danger: Boolean = false,
        eyebrow: String? = null,
        title: String? = null,
        message: String? = null,
        confirmLabel: String? = null,
        onConfirm: () -> Unit
    ) {
        val dialog = Dialog(context, R.style.ThemeOverlay_LingMou_CenteredDialog)
        val binding = CoreUiSheetCapabilityConfirmBinding.inflate(dialog.layoutInflater)
        dialog.setContentView(binding.root)
        DialogSizing.applyCardWidth(context, dialog)

        eyebrow?.let { binding.tvCapSheetEyebrow.text = it }
        title?.let { binding.tvCapSheetTitle.text = it }
        message?.let { binding.tvCapSheetMessage.text = it }
        confirmLabel?.let { binding.btnCapSheetConfirm.text = it }

        binding.tvCapSheetAction.text = action
        binding.tvCapSheetDetail.text = detail ?: context.getString(R.string.cap_sheet_message)

        if (danger) {
            binding.btnCapSheetConfirm.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.danger))
            binding.btnCapSheetConfirm.setTextColor(
                ContextCompat.getColor(context, R.color.bg_deep)
            )
        }

        binding.btnCapSheetConfirm.setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }
        binding.btnCapSheetCancel.setOnClickListener { dialog.dismiss() }
        binding.btnCapSheetClose.setOnClickListener { dialog.dismiss() }

        dialog.show()
    }
}
