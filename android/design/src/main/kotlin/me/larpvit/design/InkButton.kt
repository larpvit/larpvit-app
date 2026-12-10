package me.larpvit.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * A button: mono 600 12, uppercase, 48 tall. Solid in the text ink for the action that
 * matters; [quiet] is an outline; [raised] is the grey-step block ("PLAN A LEAVE →").
 * [accent] prints it on the accent, for the one thing on a screen that needs doing.
 */
@Composable
fun InkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    quiet: Boolean = false,
    fillWidth: Boolean = false,
    raised: Boolean = false,
    accent: Boolean = false,
) {
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    val (ground, ink) = when {
        !enabled -> inks.surface to inks.muted
        accent -> inks.a to inks.on
        quiet -> Color.Transparent to inks.text
        raised -> inks.raised to inks.text
        else -> inks.text to inks.paper
    }
    Row(
        modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minHeight = 48.dp)
            .clip(TileShape)
            .background(ground)
            .then(if (quiet || !enabled) Modifier.border(1.dp, inks.rule, TileShape) else Modifier)
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Button) { haptics.tick(); onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        BasicText(text.uppercase(), style = RisoType.button.copy(color = ink, textAlign = TextAlign.Center))
    }
}
