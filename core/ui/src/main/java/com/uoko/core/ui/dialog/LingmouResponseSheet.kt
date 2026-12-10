package com.uoko.core.ui.dialog

import android.content.Context
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.uoko.core.common.capability.CapabilityResult
import com.uoko.core.common.capability.CapabilityStatus
import com.uoko.core.ui.R
import com.uoko.core.ui.databinding.CoreUiSheetResponseBinding

object LingmouResponseSheet {

    data class Action(
        val label: CharSequence,
        val onClick: () -> Unit
    )

    data class Content(
        val code: CharSequence,
        val title: CharSequence,
        val fact: CharSequence,
        val impact: CharSequence,
        val status: CapabilityStatus = CapabilityStatus.UNAVAILABLE,
        val systemDetail: CharSequence? = null,
        val dataNote: CharSequence? = null,
        val alternatives: CharSequence? = null,
        val actions: List<Action> = emptyList(),
        val defaultFocusIndex: Int = -1
    )

    fun show(context: Context, content: Content): BottomSheetDialog {
        val dialog = BottomSheetDialog(context, R.style.ThemeOverlay_LingMou_BottomSheet)
        val binding = CoreUiSheetResponseBinding.inflate(dialog.layoutInflater)
        dialog.setContentView(binding.root)
        dialog.setCancelable(true)

        binding.tvResponseCode.text = content.code
        binding.badgeStatus.bind(content.status)
        binding.tvResponseTitle.text = content.title
        binding.tvResponseFact.text = content.fact
        binding.tvResponseImpact.text = content.impact

        binding.tvResponseSystemDetail.isVisible = !content.systemDetail.isNullOrBlank()
        binding.tvResponseSystemDetail.text = content.systemDetail

        binding.tvResponseDataNote.text = content.dataNote
            ?: defaultDataNote(context)

        binding.tvResponseAlternatives.isVisible = !content.alternatives.isNullOrBlank()
        binding.tvResponseAlternatives.text = content.alternatives

        val buttons = listOf(
            binding.btnResponsePrimary,
            binding.btnResponseSecondary,
            binding.btnResponseTertiary,
            binding.btnResponseQuaternary
        )
        val shown = content.actions.take(buttons.size)
        shown.forEachIndexed { index, action ->
            val button = buttons[index]
            button.isVisible = true
            button.text = action.label
            button.setOnClickListener {
                dialog.dismiss()
                action.onClick()
            }
        }
        if (shown.isEmpty()) {
            val button = buttons.last()
            button.isVisible = true
            button.text = context.getString(R.string.action_close)
            button.setOnClickListener { dialog.dismiss() }
        }
        binding.btnResponseClose.setOnClickListener { dialog.dismiss() }

        val focusIndex = content.defaultFocusIndex
        if (focusIndex in shown.indices) {
            buttons[focusIndex].requestFocus()
        }

        val basePadding = binding.responseRoot.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.responseRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(bottom = basePadding + bars.bottom)
            insets
        }

        dialog.show()
        return dialog
    }

    fun show(
        context: Context,
        result: CapabilityResult,
        actions: List<Action> = emptyList(),
        defaultFocusIndex: Int = -1
    ): BottomSheetDialog = show(
        context,
        Content(
            code = result.code.id,
            title = result.title,
            fact = result.detail,
            impact = result.impact,
            status = result.status,
            systemDetail = result.systemDetail,
            dataNote = dataNote(context, result),
            alternatives = if (result.alternatives.isEmpty()) null else context.getString(
                R.string.response_alternatives_prefix,
                result.alternatives.joinToString("、")
            ),
            actions = actions,
            defaultFocusIndex = defaultFocusIndex
        )
    )

    private fun defaultDataNote(context: Context): CharSequence =
        context.getString(R.string.response_data_note_default)

    private fun dataNote(context: Context, result: CapabilityResult): CharSequence = when {
        result.dataUploaded -> context.getString(R.string.response_data_note_uploaded)
        result.dataRead -> context.getString(R.string.response_data_note_read)
        else -> defaultDataNote(context)
    }
}
