package me.larpvit.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A bottom-tab entry. */
data class NavItem(val label: String, val icon: RisoIcon)

/** The floating bar's own height: its body and the tab that rises above it. */
val NavBarHeight: Dp = 62.dp

/** The gap under the floating bar, above the phone's own nav bar. */
val NavBarGap: Dp = 12.dp

/**
 * How much of the bottom the floating bar covers, the phone's nav bar included. Scrolling
 * screens add it to their bottom padding so their last row can scroll clear of the bar.
 */
val LocalNavBarSpace = compositionLocalOf { 0.dp }

private val Raise = 10.dp
private const val StampMs = 460
private const val IconMs = 420

/** Of the stamp's time, how much the old tab takes to sink before the new one rises. */
private const val Sink = 0.4f

/**
 * The five tabs on a floating card. The open tab rises out of the card's top edge as a
 * solid tile with its icon and name; the rest are muted icons. Switching stamps: the old
 * tile sinks back into the card, the new one springs up in its place, and its icon plays
 * a small move of its own. Less motion snaps straight to the end.
 *
 * The outline is cut at the corners; [inked] draws it as a steady hand-inked line instead.
 * With [down] (a screen open above the tabs) no tab is up: the tile sinks into the card,
 * and stamps back up when you're on a tab again.
 */
@Composable
fun RisoNavBar(
    items: List<NavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    inked: Boolean = false,
    down: Boolean = false,
) {
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    val motion = rememberMotionEnabled()
    val scope = rememberCoroutineScope()

    // A stamp runs from the tab that was up to the one that's open; p is its progress.
    var from by remember { mutableIntStateOf(selected) }
    var to by remember { mutableIntStateOf(selected) }
    var sinkFrom by remember { mutableFloatStateOf(1f) }
    val p = remember { Animatable(if (down) Sink else 1f) }
    val iconT = remember { Animatable(1f) }

    LaunchedEffect(selected, down, motion) {
        // Park at the midpoint between stamps while a route covers the tabs.
        val goal = if (down) Sink else 1f
        if (selected == to && p.value == goal) return@LaunchedEffect
        // A tap mid-stamp starts the next one from wherever the tile is now.
        val now = stamp(from, to, p.value, sinkFrom)
        from = now.slot
        sinkFrom = now.raise.coerceAtMost(1f)
        to = selected
        if (!motion) {
            from = selected
            p.snapTo(goal)
            iconT.snapTo(1f)
            return@LaunchedEffect
        }
        val start = if (sinkFrom == 0f) Sink else 0f
        p.snapTo(start)
        if (down) {
            p.animateTo(Sink, tween((StampMs * Sink).toInt(), easing = LinearEasing))
            return@LaunchedEffect
        }
        coroutineScope {
            launch { p.animateTo(1f, tween((StampMs * (1f - start)).toInt(), easing = LinearEasing)) }
            launch {
                delay((StampMs * (Sink - start)).toLong())
                iconT.snapTo(0f)
                iconT.animateTo(1f, tween(IconMs, easing = LinearEasing))
            }
        }
    }

    val s = stamp(from, to, p.value, sinkFrom)
    val outlineColor = if (inked) inks.text else inks.rule
    val tileIcon = lerp(inks.a, inks.paper, 0.22f)

    // The name in the tile stops growing past 130 %, like the tab names always have.
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1.3f))) {
        BoxWithConstraints(modifier.widthIn(max = 520.dp).fillMaxWidth().height(NavBarHeight)) {
            val density = LocalDensity.current
            val n = items.size
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val slotW = w / n
            val raise = with(density) { Raise.toPx() }
            val gap = with(density) { 3.dp.toPx() }
            val x0 = if (s.slot == 0) 0f else s.slot * slotW + gap
            val x1 = if (s.slot == n - 1) w else (s.slot + 1) * slotW - gap
            val tileTop = with(density) { 4.dp.toPx() } + raise * (1f - s.raise)
            val tileLeft = x0 + gap
            val tileRight = x1 - gap
            val tileBottom = h - with(density) { 6.dp.toPx() }
            val tileScale = 0.7f + 0.3f * s.raise.coerceIn(0f, 1f)

            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val top = raise - raise * s.raise
                        val outline = listOf(
                            Offset(0f, raise), Offset(x0, raise), Offset(x0, top), Offset(x1, top),
                            Offset(x1, raise), Offset(size.width, raise), Offset(size.width, size.height), Offset(0f, size.height),
                        )
                        val cut = 7.dp.toPx()
                        val tab = 5.dp.toPx()
                        val cuts = floatArrayOf(cut, 0f, tab, tab, 0f, cut, cut, cut)
                        val tile = listOf(Offset(tileLeft, tileTop), Offset(tileRight, tileTop), Offset(tileRight, tileBottom), Offset(tileLeft, tileBottom))
                        val tileCuts = FloatArray(4) { 4.dp.toPx() }
                        val ink = InkLine(1.dp.toPx())
                        val bar = Path()
                        val block = Path()
                        if (inked) {
                            bar.inked(chamfer(outline, FloatArray(8) { cuts[it] * 0.8f }), seed = 3, amp = 1.6f, line = ink)
                            block.inked(chamfer(tile, tileCuts), seed = 4, amp = 1f, line = ink)
                        } else {
                            bar.straight(chamfer(outline, cuts))
                            block.straight(chamfer(tile, tileCuts))
                        }
                        drawPath(bar, if (inks.dark) inks.surface else inks.raised)
                        drawPath(bar, outlineColor, style = Stroke(if (inked) 1.3.dp.toPx() else 1.dp.toPx(), join = StrokeJoin.Round))
                        val pivot = Offset((tileLeft + tileRight) / 2, (tileTop + tileBottom) / 2)
                        scale(tileScale, pivot = pivot) { drawPath(block, inks.text, alpha = s.alpha) }
                    },
            )

            // The tap targets: a fifth of the width each, the full height.
            Row(Modifier.fillMaxSize().selectableGroup()) {
                items.forEachIndexed { i, item ->
                    val on = i == selected && !down
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(on, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) {
                                haptics.tick()
                                // The open tab again: its icon plays once more.
                                if (on && motion && p.value >= 1f) scope.launch {
                                    iconT.snapTo(0f)
                                    iconT.animateTo(1f, tween(IconMs, easing = LinearEasing))
                                }
                                onSelect(i)
                            }
                            .semantics { contentDescription = item.label }
                            .padding(top = Raise),
                        contentAlignment = Alignment.Center,
                    ) {
                        val hidden = i == s.slot && (s.rising || s.raise > 0.5f)
                        IconGlyph(item.icon, inks.muted, Modifier.size(20.dp).graphicsLayer { alpha = if (hidden) 0f else 1f })
                    }
                }
            }

            // What's printed on the tile; it doesn't take taps and isn't read twice.
            val item = items[s.slot]
            val t = if (s.rising) iconT.value else 1f
            val tileW = tileRight - tileLeft
            val measurer = rememberTextMeasurer()
            val labelStyle = remember(item.label, tileW, measurer) {
                // Shrinks a little for a long name rather than cutting it off.
                val pad = with(density) { 4.dp.toPx() }
                listOf(11f, 10.5f, 10f, 9.5f).map { RisoType.tab.copy(fontSize = it.sp) }
                    .firstOrNull { measurer.measure(item.label, it, maxLines = 1).size.width <= tileW - pad }
                    ?: RisoType.tab.copy(fontSize = 9.5.sp)
            }
            Box(
                Modifier
                    .offset { IntOffset(tileLeft.roundToInt(), tileTop.roundToInt()) }
                    .size(with(density) { tileW.toDp() }, with(density) { (tileBottom - tileTop).coerceAtLeast(0f).toDp() })
                    .graphicsLayer {
                        scaleX = tileScale
                        scaleY = tileScale
                        alpha = s.alpha
                    }
                    .clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconGlyph(item.icon, tileIcon, Modifier.size(20.dp).graphicsLayer { iconMove(item.icon, t) })
                    val l = ((t - 0.15f) / 0.7f).coerceIn(0f, 1f)
                    BasicText(
                        item.label,
                        Modifier.graphicsLayer {
                            alpha = l
                            translationY = 6.dp.toPx() * (1f - l)
                        },
                        style = labelStyle.copy(color = inks.paper),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Where a stamp is: which slot the tile is at, how far up (past 1 on the spring), how solid. */
private class Stamp(val slot: Int, val raise: Float, val alpha: Float, val rising: Boolean)

private fun stamp(from: Int, to: Int, p: Float, sinkFrom: Float): Stamp =
    if (p <= Sink) {
        val u = p / Sink
        val r = sinkFrom * (1f - u * u * u)
        Stamp(from, r, r, rising = false)
    } else {
        val u = ((p - Sink) / (1f - Sink) * 1.1f).coerceAtMost(1f)
        Stamp(to, back(u, 1.4f), (u * 2f).coerceAtMost(1f), rising = true)
    }

/** Ease out with a small overshoot past 1. */
private fun back(t: Float, c: Float): Float {
    val x = t - 1f
    return 1f + (c + 1f) * x * x * x + c * x * x
}

/** Each tab's icon arriving: the sun turns, the book opens, the week's page flips down, the campus rises. */
private fun GraphicsLayerScope.iconMove(icon: RisoIcon, t: Float) {
    if (t >= 1f) return
    val e = FastOutSlowInEasing.transform(t)
    when (icon) {
        RisoIcon.Today -> {
            rotationZ = -120f * (1f - e)
            scaleX = 0.5f + 0.5f * e
            scaleY = scaleX
        }
        RisoIcon.Academics -> rotationY = 90f * (1f - e)
        RisoIcon.Week -> {
            transformOrigin = TransformOrigin(0.5f, 0f)
            rotationX = -90f * (1f - e)
        }
        RisoIcon.Campus -> {
            transformOrigin = TransformOrigin(0.5f, 1f)
            scaleY = keys(t, 0.2f, 1.12f, 1f)
        }
        // A tick, or anything else: pops in.
        else -> {
            scaleX = keys(t, 0.3f, 1.2f, 1f)
            scaleY = scaleX
            rotationZ = keys(t, -15f, 4f, 0f)
        }
    }
}

/** a to b by 60 % of the way, easing out, then b to c. */
private fun keys(t: Float, a: Float, b: Float, c: Float): Float =
    if (t < 0.6f) a + (b - a) * FastOutSlowInEasing.transform(t / 0.6f)
    else b + (c - b) * FastOutSlowInEasing.transform((t - 0.6f) / 0.4f)

/** Cuts each corner of a closed outline by up to [cuts] (0 keeps it sharp). Always gives two points a corner, so the count never changes. */
private fun chamfer(pts: List<Offset>, cuts: FloatArray): List<Offset> {
    val out = ArrayList<Offset>(pts.size * 2)
    for (i in pts.indices) {
        val p = pts[i]
        val a = pts[(i - 1 + pts.size) % pts.size]
        val b = pts[(i + 1) % pts.size]
        val li = (a - p).getDistance()
        val lo = (b - p).getDistance()
        if (cuts[i] <= 0f || li < 0.5f || lo < 0.5f) {
            out += p
            out += p
            continue
        }
        val k = min(cuts[i], min(li / 2, lo / 2))
        out += p + (a - p) / li * k
        out += p + (b - p) / lo * k
    }
    return out
}

private fun Path.straight(pts: List<Offset>) {
    moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
    close()
}

/** Sizes for the hand-inked line, in px. */
private class InkLine(dp: Float) {
    val jitter = 0.6f * dp
    val inset = 3.5f * dp
    val reach = 70f * dp
    val unit = dp
}

/**
 * A steady hand-drawn line round [pts]: each edge bends a little at three seeded points, so
 * the same outline always wobbles the same way and stretches, not redraws, as the tab moves.
 */
private fun Path.inked(pts: List<Offset>, seed: Int, amp: Float, line: InkLine) {
    val d = ArrayList<Offset>(pts.size * 6)
    for (i in pts.indices) {
        val p = pts[i]
        val q = pts[(i + 1) % pts.size]
        val dx = q.x - p.x
        val dy = q.y - p.y
        val len = hypot(dx, dy).coerceAtLeast(0.001f)
        val ux = dx / len
        val uy = dy / len
        fun j(k: Int) = (hash(seed, i, k) - 0.5f) * 2f
        d += Offset(p.x + j(9) * line.jitter, p.y + j(8) * line.jitter)
        val ins = min(line.inset, len / 4)
        val a = amp * line.unit * min(1f, len / line.reach)
        d += Offset(p.x + ux * ins, p.y + uy * ins)
        for (k in 1..3) {
            val t = k / 4f
            val o = j(k) * a
            d += Offset(p.x + dx * t - uy * o, p.y + dy * t + ux * o)
        }
        d += Offset(q.x - ux * ins, q.y - uy * ins)
    }
    fun mid(a: Offset, b: Offset) = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
    val start = mid(d.last(), d[0])
    moveTo(start.x, start.y)
    for (i in d.indices) {
        val c = d[i]
        val m = mid(c, d[(i + 1) % d.size])
        quadraticTo(c.x, c.y, m.x, m.y)
    }
    close()
}

private fun hash(a: Int, b: Int, c: Int): Float {
    val x = sin(a * 127.1 + b * 311.7 + c * 74.7) * 43758.5453
    return (x - floor(x)).toFloat()
}
