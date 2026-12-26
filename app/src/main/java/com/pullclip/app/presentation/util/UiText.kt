package com.pullclip.app.presentation.util

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/**
 * Text a ViewModel or background component wants to show, resolved in the UI so it follows
 * the user's language (and a language change while the app is open).
 */
sealed interface UiText {
    data class Plain(val value: String) : UiText

    class Res(@param:StringRes val id: Int, vararg val args: Any) : UiText {
        override fun equals(other: Any?) = other is Res && other.id == id && other.args.contentEquals(args)
        override fun hashCode() = 31 * id + args.contentHashCode()
    }

    /** A plural resource; [count] picks the form and is also the first format argument. */
    data class Plural(@param:PluralsRes val id: Int, val count: Int) : UiText
}

fun UiText.asString(resources: Resources): String = when (this) {
    is UiText.Plain -> value
    is UiText.Res -> resources.getString(id, *args)
    is UiText.Plural -> resources.getQuantityString(id, count, count)
}

fun UiText.asString(context: Context): String = asString(context.resources)

@Composable
@ReadOnlyComposable
fun UiText.asString(): String = when (this) {
    is UiText.Plain -> value
    is UiText.Res -> stringResource(id, *args)
    is UiText.Plural -> pluralStringResource(id, count, count)
}
