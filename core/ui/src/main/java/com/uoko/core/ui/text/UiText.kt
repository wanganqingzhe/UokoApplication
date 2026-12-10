package com.uoko.core.ui.text

import android.content.Context
import androidx.annotation.StringRes

sealed interface UiText {

    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    data class Raw(val text: String) : UiText

    fun resolve(context: Context): String = when (this) {
        is Res -> if (args.isEmpty()) context.getString(id) else context.getString(id, *args.toTypedArray())
        is Raw -> text
    }

    companion object {
        fun of(@StringRes id: Int): UiText = Res(id)

        fun of(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())

        fun raw(text: String): UiText = Raw(text)
    }
}

fun String.toUiText(): UiText = UiText.Raw(this)
