package me.larpvit.design

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Indication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.semantics.Role

/*
 * The foundation's tap modifiers, felt: the same arguments, plus a click under the finger
 * (a heavier one for a long press, an on/off pair for a switch). Use these instead of the bare
 * ones so every tap in the app answers the same way.
 */

fun Modifier.feltClickable(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val h = rememberHaptics()
    clickable(enabled = enabled, onClickLabel = onClickLabel, role = role) { h.tick(); onClick() }
}

fun Modifier.feltClickable(
    interactionSource: MutableInteractionSource?,
    indication: Indication?,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val h = rememberHaptics()
    clickable(interactionSource, indication, enabled, onClickLabel, role) { h.tick(); onClick() }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.feltCombinedClickable(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val h = rememberHaptics()
    combinedClickable(
        enabled = enabled, onClickLabel = onClickLabel, role = role, onLongClickLabel = onLongClickLabel,
        onLongClick = onLongClick?.let { l -> { h.heavy(); l() } },
        onDoubleClick = onDoubleClick?.let { d -> { h.tick(); d() } },
    ) { h.tick(); onClick() }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.feltCombinedClickable(
    interactionSource: MutableInteractionSource?,
    indication: Indication?,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val h = rememberHaptics()
    combinedClickable(
        interactionSource = interactionSource, indication = indication, enabled = enabled, onClickLabel = onClickLabel,
        role = role, onLongClickLabel = onLongClickLabel,
        onLongClick = onLongClick?.let { l -> { h.heavy(); l() } },
        onDoubleClick = onDoubleClick?.let { d -> { h.tick(); d() } },
    ) { h.tick(); onClick() }
}

fun Modifier.feltToggleable(
    value: Boolean,
    enabled: Boolean = true,
    role: Role? = null,
    onValueChange: (Boolean) -> Unit,
): Modifier = composed {
    val h = rememberHaptics()
    toggleable(value = value, enabled = enabled, role = role) { h.toggle(it); onValueChange(it) }
}

fun Modifier.feltToggleable(
    value: Boolean,
    interactionSource: MutableInteractionSource?,
    indication: Indication?,
    enabled: Boolean = true,
    role: Role? = null,
    onValueChange: (Boolean) -> Unit,
): Modifier = composed {
    val h = rememberHaptics()
    toggleable(value, interactionSource, indication, enabled, role) { h.toggle(it); onValueChange(it) }
}

fun Modifier.feltSelectable(
    selected: Boolean,
    enabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val h = rememberHaptics()
    selectable(selected = selected, enabled = enabled, role = role) { h.tick(); onClick() }
}

fun Modifier.feltSelectable(
    selected: Boolean,
    interactionSource: MutableInteractionSource?,
    indication: Indication?,
    enabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val h = rememberHaptics()
    selectable(selected, interactionSource, indication, enabled, role) { h.tick(); onClick() }
}
