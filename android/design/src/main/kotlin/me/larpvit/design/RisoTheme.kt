package me.larpvit.design

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/** Provides the inks and your ease settings to everything below. */
@Composable
fun RisoTheme(
    inks: Inks = Larp.inks(dark = false),
    lessMotion: Boolean? = null,
    haptics: Boolean? = null,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalInks provides inks,
        LocalLessMotion provides lessMotion,
        LocalHapticsOn provides haptics,
        content = content,
    )
}

/**
 * Plain text in the surface's ink. [label] uppercases the string and sets it as a mono label.
 * A colour the caller set in [style] wins.
 */
@Composable
fun InkText(
    text: String,
    modifier: Modifier = Modifier,
    label: Boolean = false,
    style: TextStyle = if (label) RisoType.label else RisoType.body,
    maxLines: Int = Int.MAX_VALUE,
) {
    val ink = contentInk()
    BasicText(
        if (label) text.uppercase() else text,
        modifier = modifier,
        style = style.copy(color = if (style.color != Color.Unspecified) style.color else if (label) ink.muted else ink.text),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A heading: the heavy display face, flat, in the text ink (or [color]). Sentence case. */
@Composable
fun Heading(
    text: String,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") uppercase: Boolean = false,
) {
    Figure(text, fontSize, modifier.semantics { heading() }, color = color, maxLines = 3)
}
