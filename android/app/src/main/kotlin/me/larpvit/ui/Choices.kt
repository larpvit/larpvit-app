package me.larpvit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.larpvit.design.Segments
import me.larpvit.design.rememberHaptics

/** One of a few: equal segments when they fit (four or fewer, short), else a wrap of chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChoiceRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val haptics = rememberHaptics()
    if (options.size <= 4 && options.all { it.length <= 10 }) {
        Segments(options, selected, onSelect)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier) {
        options.forEachIndexed { i, label -> SmallChip(label, i == selected) { haptics.tick(); onSelect(i) } }
    }
}
