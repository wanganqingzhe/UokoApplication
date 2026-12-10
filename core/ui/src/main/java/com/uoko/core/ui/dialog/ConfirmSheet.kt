package com.uoko.core.ui.dialog

import android.content.Context
import android.content.res.ColorStateList
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.uoko.core.ui.R
import com.uoko.core.ui.databinding.CoreUiSheetConfirmBinding
import com.uoko.core.ui.util.isVisible

object ConfirmSheet {

    fun show(
        context: Context,
        @StringRes title: Int,
        message: CharSequence? = null,
        @StringRes confirmText: Int = R.string.action_confirm,
        @StringRes cancelText: Int = R.string.action_cancel,
        @StringRes eyebrow: Int? = null,
        note: CharSequence? = null,
        danger: Boolean = false,
        onConfirm: () -> Unit
    ) {
        val dialog = BottomSheetDialog(context, R.style.ThemeOverlay_LingMou_BottomSheet)
        val binding = CoreUiSheetConfirmBinding.inflate(dialog.layoutInflater)
        dialog.setContentView(binding.root)

        binding.tvSheetEyebrow.isVisible(eyebrow != null)
        eyebrow?.let { binding.tvSheetEyebrow.setText(it) }

        binding.tvSheetTitle.setText(title)

        binding.tvSheetMessage.isVisible(!message.isNullOrBlank())
        binding.tvSheetMessage.text = message

        binding.tvSheetNote.isVisible(!note.isNullOrBlank())
        binding.tvSheetNote.text = note

        binding.btnSheetConfirm.setText(confirmText)
        if (danger) {
            binding.btnSheetConfirm.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.danger))
            binding.btnSheetConfirm.setTextColor(
                ContextCompat.getColor(context, R.color.bg_deep)
            )
        }
        binding.btnSheetConfirm.setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }

        binding.btnSheetCancel.setText(cancelText)
        binding.btnSheetCancel.setOnClickListener { dialog.dismiss() }

        val basePadding = binding.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(bottom = basePadding + bars.bottom)
            insets
        }

        dialog.show()
    }
}
