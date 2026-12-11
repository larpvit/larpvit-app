package me.larpvit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.design.IconBox
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.Segments
import me.larpvit.design.TileShape
import me.larpvit.design.Words
import me.larpvit.design.feltClickable
import me.larpvit.design.rememberHaptics
import me.larpvit.design.rememberMotionEnabled

/**
 * Making your mascot: the face, big, and under it every part as a row of small copies of your
 * own face wearing each option, so you pick by looking. Changes save as you make them; Undo
 * takes it back to how it was when you came in.
 */
@Composable
internal fun MascotScreen(route: Route) {
    val repo = LocalRepo.current
    val inks = LocalInks.current
    val parts = rememberMascotParts()
    val haptics = rememberHaptics()
    val state by repo.state.collectAsState()
    val start = remember { Mascot.parse(state.mascot).fit(parts) }
    var m by remember { mutableStateOf(start) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(m) { if (m.encode() != state.mascot) repo.setMascot(m.encode()) }

    // Every change gives the face a small bounce, so you see it land.
    val motion = rememberMotionEnabled()
    val pop = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(m) {
        if (first) { first = false; return@LaunchedEffect }
        if (!motion) return@LaunchedEffect
        pop.snapTo(0.94f)
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
    }

    RouteScreen(route, "Mascot", actions = {
        IconBox(RisoIcon.Undo, "Back to how it was", { m = start })
        IconBox(RisoIcon.Shuffle, "Shuffle", { haptics.confirm(); m = Mascot.shuffle(parts) })
    }) {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            MascotView(
                m,
                Modifier
                    .size(208.dp)
                    .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    .clip(TileShape)
                    .border(1.dp, inks.rule, TileShape)
                    .semantics { contentDescription = "Your mascot" },
            )
        }
        Spacer(Modifier.height(10.dp))
        Segments(listOf("Face", "Hair", "Wear", "Back", "Print"), tab, { tab = it })
        Spacer(Modifier.height(4.dp))

        when (tab) {
            0 -> {
                Options("Head", parts["head"].size, m.head, m, { m.copy(head = it) }, BustView) { m = it }
                Swatches("Skin", parts.skins.map { it.second }, parts.skins.map { it.first }, m.skin) { m = m.copy(skin = it) }
                Options("Eyes", parts["eyes"].size, m.eyes, m, { m.copy(eyes = it) }, FaceView) { m = it }
                Options("Brows", parts["brows"].size, m.brows, m, { m.copy(brows = it) }, FaceView) { m = it }
                Options("Mouth", parts["mouth"].size, m.mouth, m, { m.copy(mouth = it) }, FaceView) { m = it }
                Options("Cheeks", parts["cheeks"].size, m.cheeks, m, { m.copy(cheeks = it) }, FaceView) { m = it }
                Options("Ears", parts["ears"].size, m.ears, m, { m.copy(ears = it) }) { m = it }
                Options("Extras", parts["face"].size, m.face, m, { m.copy(face = it) }, FaceView) { m = it }
            }
            1 -> {
                Options("Hair", parts["hair"].size, m.hair, m, { m.copy(hair = it) }) { m = it }
                Colours("Hair colour", m.hairColor) { m = m.copy(hairColor = it) }
                Options("Hat", parts["hat"].size, m.hat, m, { m.copy(hat = it) }) { m = it }
                Colours("Hat colour", m.hatColor) { m = m.copy(hatColor = it) }
            }
            2 -> {
                Options("Top", parts["outfit"].size, m.outfit, m, { m.copy(outfit = it) }, TopView) { m = it }
                Colours("Colour", m.outfitColor) { m = m.copy(outfitColor = it) }
                Colours("Trim", m.outfit2Color) { m = m.copy(outfit2Color = it) }
            }
            3 -> {
                Options("Background", parts["bg"].size, m.bg, m, { m.copy(bg = it) }) { m = it }
                Colours("Colour", m.bgColor) { m = m.copy(bgColor = it) }
                Colours("Pattern", m.bg2Color) { m = m.copy(bg2Color = it) }
            }
            else -> {
                Options("Print", parts.prints.size, m.print, m, { m.copy(print = it) }, BustView, names = parts.prints) { m = it }
                Label("Lean")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconBox(RisoIcon.Minus, "Lean left", { haptics.step(); m = m.copy(tilt = (m.tilt - 1).coerceAtLeast(-8)) })
                    Words(if (m.tilt == 0) "Upright" else "${kotlin.math.abs(m.tilt)}° ${if (m.tilt < 0) "left" else "right"}", Modifier.width(96.dp), size = 15.sp, medium = true)
                    IconBox(RisoIcon.Plus, "Lean right", { haptics.step(); m = m.copy(tilt = (m.tilt + 1).coerceAtMost(8)) })
                }
                Spacer(Modifier.height(6.dp))
                ToggleRow("Grain", "A speckle in the ink, like a real print.", m.grain) { haptics.toggle(!m.grain); m = m.copy(grain = !m.grain) }
            }
        }
    }
}

/** The top and its collar, closer than the whole face. */
private val TopView = Rect(20f, 40f, 80f, 100f)

@Composable
private fun Label(text: String) {
    Spacer(Modifier.height(14.dp))
    Mono(text)
    Spacer(Modifier.height(8.dp))
}

/** A row of small copies of the mascot, each wearing one option of a part. */
@Composable
private fun Options(
    title: String,
    count: Int,
    selected: Int,
    m: Mascot,
    with: (Int) -> Mascot,
    view: Rect = Rect(0f, 0f, 100f, 100f),
    names: List<String>? = null,
    onPick: (Mascot) -> Unit,
) {
    val inks = LocalInks.current
    Label(title)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 1).coerceAtLeast(0))
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 8.dp)) {
        itemsIndexed(List(count) { it }) { _, i ->
            val on = i == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MascotView(
                    with(i),
                    Modifier
                        .size(64.dp)
                        .clip(TileShape)
                        .border(if (on) 2.dp else 1.dp, if (on) inks.a else inks.rule, TileShape)
                        .feltClickable(role = Role.RadioButton) { onPick(with(i)) }
                        .semantics { this.selected = on; contentDescription = "$title ${i + 1}${names?.getOrNull(i)?.let { ", $it" }.orEmpty()}" },
                    view = view,
                )
                if (names != null) {
                    Spacer(Modifier.height(4.dp))
                    Mono(names.getOrElse(i) { "" }, color = if (on) inks.a else inks.muted)
                }
            }
        }
    }
}

/** The palette every coloured part shares; the first four follow your theme. */
@Composable
private fun Colours(title: String, selected: Int, onPick: (Int) -> Unit) {
    val parts = rememberMascotParts()
    val inks = LocalInks.current
    val colours = parts.colors.map { (_, v) ->
        when (v) {
            "theme:a" -> inks.a
            "theme:b" -> inks.b
            "theme:text" -> inks.text
            "theme:raised" -> inks.raised
            else -> MascotParts.hexColor(v)
        }
    }
    Swatches(title, colours, parts.colors.map { it.first }, selected, themed = 4, onPick = onPick)
}

@Composable
private fun Swatches(title: String, colours: List<Color>, names: List<String>, selected: Int, themed: Int = 0, onPick: (Int) -> Unit) {
    val inks = LocalInks.current
    Label(title)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 2).coerceAtLeast(0))
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(colours) { i, c ->
            val on = i == selected
            Box(
                Modifier
                    .size(40.dp)
                    .clip(TileShape)
                    .border(if (on) 2.dp else 1.dp, if (on) inks.text else inks.rule, TileShape)
                    .padding(if (on) 5.dp else 3.dp)
                    .clip(TileShape)
                    .background(c)
                    .feltClickable(role = Role.RadioButton) { onPick(i) }
                    .semantics { this.selected = on; contentDescription = names.getOrElse(i) { "Colour" } + if (i < themed) ", follows your theme" else "" },
                contentAlignment = Alignment.Center,
            ) {
                // The theme's own colours carry a small dot: they change when your ink does.
                if (i < themed) Box(Modifier.size(6.dp).clip(CircleShape).background(if (c.luminanceIsLight()) Color(0xFF1C1C1F) else Color(0xFFF7F4EE)))
            }
        }
    }
}

private fun Color.luminanceIsLight() = (0.299f * red + 0.587f * green + 0.114f * blue) > 0.6f
