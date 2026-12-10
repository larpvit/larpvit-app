package me.larpvit.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A card: a [Tile]. One that needs you ([plate] set) gets an accent bar down its left edge.
 * [kind] says what the card is about; it no longer changes the colour.
 */
@Composable
fun InkCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") kind: Kind? = null,
    fill: Color? = null,
    plate: Color? = null,
    @Suppress("UNUSED_PARAMETER") plateOffset: Dp = 0.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val inks = LocalInks.current
    Tile(
        if (plate != null) modifier.drawBehind { drawRect(inks.a, size = Size(4.dp.toPx(), size.height)) } else modifier,
        fill = fill ?: inks.surface,
        onClick = onClick,
        contentPadding = contentPadding,
        content = content,
    )
}

/** A small tag: room, slot, "6 days left". [solid] prints it in the text ink. */
@Composable
fun InkChip(text: String, modifier: Modifier = Modifier, solid: Boolean = false) {
    val inks = LocalInks.current
    Box(
        modifier
            .clip(TileShape)
            .background(if (solid) inks.text else Color.Transparent)
            .border(1.dp, if (solid) inks.text else inks.rule, TileShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        BasicText(text.uppercase(), maxLines = 1, softWrap = false, style = RisoType.label.copy(color = if (solid) inks.paper else inks.text))
    }
}
