package com.uoko.core.ui.dialog

import android.app.Dialog
import android.content.Context
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import com.uoko.core.ui.R
import com.uoko.core.ui.databinding.CoreUiDialogCapabilityInputBinding
import com.uoko.core.ui.databinding.CoreUiItemDialogFieldBinding

internal object DialogSizing {

    private const val MAX_CARD_WIDTH_DP = 480f

    fun applyCardWidth(context: Context, dialog: Dialog) {
        val dm = context.resources.displayMetrics
        val side = context.resources.getDimensionPixelSize(R.dimen.space_page) * 2
        val maxWindow = (MAX_CARD_WIDTH_DP * dm.density).toInt() + side
        val width = minOf(dm.widthPixels, maxWindow)
        dialog.window?.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
    }
}

object CapabilityInputDialog {

    data class Field(
        val label: String? = null,
        val hint: String = "",
        val value: String = "",
        val inputType: Int = InputType.TYPE_CLASS_TEXT
    )

    fun show(
        context: Context,
        title: String,
        message: String? = null,
        fields: List<Field>,
        onConfirm: (List<String>) -> Unit
    ) {
        val dialog = Dialog(context, R.style.ThemeOverlay_LingMou_CenteredDialog)
        val binding = CoreUiDialogCapabilityInputBinding.inflate(dialog.layoutInflater)
        dialog.setContentView(binding.root)

        binding.tvCapInputTitle.text = title
        if (message.isNullOrBlank()) {
            binding.tvCapInputMessage.visibility = View.GONE
        } else {
            binding.tvCapInputMessage.text = message
            binding.tvCapInputMessage.visibility = View.VISIBLE
        }

        val editors = mutableListOf<EditText>()
        val gap = context.resources.getDimensionPixelSize(R.dimen.space_4)
        fields.forEachIndexed { index, field ->
            val row = CoreUiItemDialogFieldBinding.inflate(
                dialog.layoutInflater, binding.layoutCapInputFields, false
            )
            if (field.label.isNullOrBlank()) {
                row.tvFieldLabel.visibility = View.GONE
            } else {
                row.tvFieldLabel.text = field.label
                row.tvFieldLabel.visibility = View.VISIBLE
            }
            row.etFieldValue.hint = field.hint
            row.etFieldValue.setText(field.value)
            row.etFieldValue.inputType = field.inputType
            row.etFieldValue.imeOptions =
                if (index == fields.lastIndex) EditorInfo.IME_ACTION_DONE
                else EditorInfo.IME_ACTION_NEXT
            binding.layoutCapInputFields.addView(
                row.root,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = if (index == 0) 0 else gap }
            )
            editors += row.etFieldValue
        }

        binding.btnCapInputConfirm.setOnClickListener {
            dialog.dismiss()
            onConfirm(editors.map { it.text.toString().trim() })
        }
        binding.btnCapInputCancel.setOnClickListener { dialog.dismiss() }
        binding.btnCapInputClose.setOnClickListener { dialog.dismiss() }

        dialog.setCanceledOnTouchOutside(false)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        DialogSizing.applyCardWidth(context, dialog)
        dialog.show()
    }
}
