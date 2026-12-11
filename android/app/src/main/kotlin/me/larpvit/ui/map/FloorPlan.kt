package me.larpvit.ui.map

import me.larpvit.design.feltClickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.design.AccentBlock
import me.larpvit.design.Figure
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoType
import me.larpvit.design.Tile
import me.larpvit.design.TileShape
import me.larpvit.design.Words
import me.larpvit.design.rememberHaptics
import me.larpvit.map.Indoor
import me.larpvit.map.IndoorBuilding
import me.larpvit.map.IndoorFloor
import me.larpvit.map.Pt
import me.larpvit.ui.BackButton
import me.larpvit.ui.Gutter
import me.larpvit.ui.LocalNav
import me.larpvit.ui.LocalRepo
import me.larpvit.ui.Route
import kotlin.math.max
import kotlin.math.min

/**
 * One floor of TT, SJT or PRP: the room you're going to in the accent; tap the room you're in
 * and the walk between them is drawn along the corridors. Floors on the right, pinch to zoom.
 */
@Composable
internal fun FloorPlanScreen(route: Route.Floor) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    var attempt by remember { mutableIntStateOf(0) }
    val loaded by produceState<Result<IndoorBuilding>?>(null, route.building, attempt) {
        value = runCatching { repo.indoor.building(route.building) }
    }
    val entry = repo.indoor.index.firstOrNull { it.id == route.building }
    var floorLabel by rememberSaveable { mutableStateOf(route.floor) }
    var from by rememberSaveable { mutableStateOf<String?>(null) }
    // Opened on a building alone, the first room you tap is where you're going.
    var goal by rememberSaveable { mutableStateOf(route.room) }
    var goalFloor by rememberSaveable { mutableStateOf(route.floor) }
    val target = goal.ifBlank { null }?.takeIf { floorLabel.equals(goalFloor, ignoreCase = true) }

    Column(Modifier.fillMaxSize().background(inks.paper).verticalScroll(rememberScrollState()).padding(horizontal = Gutter).padding(top = 8.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BackButton { nav.back() }
            Column(Modifier.weight(1f)) {
                Mono("${entry?.short ?: route.building.uppercase()} · floor $floorLabel")
                Spacer(Modifier.height(4.dp))
                Figure(entry?.name ?: route.building.uppercase(), 22.sp, maxLines = 2)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tile(
                Modifier.weight(1f).fillMaxHeight(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                onClick = if (from != null) ({ from = null }) else null,
                description = from?.let { "From $it. Tap to clear." } ?: "From: tap the room you're in on the plan",
            ) {
                Mono("From")
                Spacer(Modifier.height(3.dp))
                Words(from?.let { "${entry?.short.orEmpty()}-$it" } ?: if (goal.isBlank()) "–" else "Tap a room", size = 14.sp, bold = from != null, color = if (from == null) inks.muted else inks.text, maxLines = 1)
            }
            if (goal.isBlank()) {
                Tile(Modifier.weight(1f).fillMaxHeight(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                    Mono("To")
                    Spacer(Modifier.height(3.dp))
                    Words("Tap a room", size = 14.sp, color = inks.muted, maxLines = 1)
                }
            } else {
                AccentBlock(
                    Modifier.weight(1f).fillMaxHeight(), dots = false, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    onClick = if (route.room.isBlank()) ({ goal = ""; from = null }) else null,
                ) {
                    Mono("To")
                    Spacer(Modifier.height(3.dp))
                    Words("${entry?.short.orEmpty()}-$goal", size = 14.sp, bold = true, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        val building = loaded?.getOrNull()
        when {
            loaded == null -> Box(Modifier.fillMaxWidth().height(360.dp), contentAlignment = Alignment.Center) { me.larpvit.design.LoadingPlate(lines = 3) }
            building == null -> Column(Modifier.fillMaxWidth().height(360.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Mono("Couldn't open the plan", align = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                InkButton("Try again", { attempt++ }, quiet = true)
            }
            else -> {
                val floor = building.floor(floorLabel) ?: building.floors.first()
                val walk = remember(floor, from, target) { if (from != null && target != null) Indoor.route(floor, from!!, target) else null }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Plan(floor, target, from, walk, Modifier.weight(1f).height(420.dp)) { tapped ->
                        if (goal.isBlank()) {
                            goal = tapped
                            goalFloor = floor.label
                        } else if (target != null && !Indoor.same(tapped, target)) from = tapped
                    }
                    FloorPicker(building.floors.map { it.label }.reversed(), floor.label, goalFloor.takeIf { goal.isNotBlank() }) {
                        floorLabel = it
                        from = null
                    }
                }
                Spacer(Modifier.height(10.dp))
                Mono(
                    when {
                        target == null -> if (goal.isBlank()) "Tap where you're going" else "$goal · floor $goalFloor"
                        from == null -> "Tap where you are"
                        walk == null -> "No corridor between"
                        else -> "$from → $goal"
                    },
                    maxLines = 2,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Mono(Indoor.Credit + " · map by Jeman", color = inks.muted, maxLines = 2)
    }
}

/** Floors top to bottom; the one you're going to marked with a dot, the one shown in the accent. */
@Composable
private fun FloorPicker(floors: List<String>, shown: String, goal: String?, onPick: (String) -> Unit) {
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        floors.forEach { f ->
            val on = f.equals(shown, ignoreCase = true)
            Box(
                Modifier
                    .size(48.dp, 40.dp)
                    .clip(TileShape)
                    .background(if (on) inks.a else inks.surface)
                    .then(if (on) Modifier else Modifier.border(1.dp, inks.rule, TileShape))
                    .feltClickable(role = Role.Tab) { haptics.tick(); onPick(f) }
                    .semantics { contentDescription = "Floor $f" + if (goal != null && f.equals(goal, true)) ", your room" else ""; selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Mono(f, color = if (on) inks.on else inks.text)
                if (goal != null && f.equals(goal, ignoreCase = true) && !on) {
                    Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(5.dp).clip(TileShape).background(inks.a))
                }
            }
        }
    }
}

/** The floor drawn to fit, north up; pinch and drag to look closer, tap a room to pick it. */
@Composable
private fun Plan(floor: IndoorFloor, target: String?, from: String?, walk: List<Pt>?, modifier: Modifier, onTap: (String) -> Unit) {
    val inks = LocalInks.current
    // The gesture outlives a recomposition; it calls whatever onTap is now.
    val tap = androidx.compose.runtime.rememberUpdatedState(onTap)
    val measurer = rememberTextMeasurer()
    var zoom by remember(floor) { mutableFloatStateOf(1f) }
    var pan by remember(floor) { mutableStateOf(Offset.Zero) }
    val (lo, hi) = remember(floor) { floor.bounds }
    val label = RisoType.label
    Canvas(
        modifier
            .clip(TileShape)
            .background(inks.surface)
            .border(1.dp, inks.rule, TileShape)
            .pointerInput(floor) {
                detectTransformGestures { centroid, move, gesture, _ ->
                    val z = (zoom * gesture).coerceIn(1f, 6f)
                    // Zoom about the fingers, then follow them.
                    pan = (pan - centroid) * (z / zoom) + centroid + move
                    zoom = z
                }
            }
            .pointerInput(floor, zoom, pan) {
                detectTapGestures { at ->
                    val fit = fit(size.width.toFloat(), size.height.toFloat(), lo, hi)
                    val p = fit.toPlan((at - pan) / zoom)
                    floor.rooms.firstOrNull { r -> r.rings.firstOrNull()?.let { inside(p, it) } == true }?.let { tap.value(it.id) }
                }
            }
            .semantics { contentDescription = "Plan of floor ${floor.label}" + (target?.let { ", room $it marked" } ?: "") },
    ) {
        val fit = fit(size.width, size.height, lo, hi)
        fun path(ring: List<Pt>) = Path().apply {
            ring.forEachIndexed { i, p -> val o = fit.toScreen(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
            close()
        }
        withTransform({ translate(pan.x, pan.y); scale(zoom, zoom, Offset.Zero) }) {
            val hair = 1.dp.toPx() / zoom
            floor.walls.forEach { drawPath(path(it), inks.raised) }
            floor.rooms.forEach { r ->
                val fill = when {
                    target != null && Indoor.same(r.id, target) -> inks.a
                    from != null && Indoor.same(r.id, from) -> inks.second
                    else -> inks.paper
                }
                r.rings.forEach { ring ->
                    val p = path(ring)
                    drawPath(p, fill)
                    drawPath(p, inks.rule, style = Stroke(hair))
                }
            }
            walk?.let { pts ->
                val line = Path().apply { pts.forEachIndexed { i, p -> val o = fit.toScreen(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                drawPath(line, inks.a, style = Stroke(3.dp.toPx() / zoom, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx() / zoom, 5.dp.toPx() / zoom))))
                drawCircle(inks.second, 4.dp.toPx() / zoom, fit.toScreen(pts.first()))
                drawCircle(inks.a, 4.dp.toPx() / zoom, fit.toScreen(pts.last()))
            }
        }
        // Room numbers stay the same size as you zoom, only where they fit, never over another;
        // the rooms you picked first.
        val taken = ArrayList<androidx.compose.ui.geometry.Rect>()
        floor.rooms.sortedByDescending { (target != null && Indoor.same(it.id, target)) || (from != null && Indoor.same(it.id, from)) }.forEach { r ->
            val ring = r.rings.firstOrNull() ?: return@forEach
            val xs = ring.map { fit.toScreen(it).x }
            val width = (xs.max() - xs.min()) * zoom
            val hot = target != null && Indoor.same(r.id, target)
            val style = if (hot) label.copy(color = inks.on, fontWeight = FontWeight.Bold, fontSize = 11.sp) else label.copy(color = if (from != null && Indoor.same(r.id, from)) inks.on else inks.muted, fontSize = 9.sp)
            val m = measurer.measure(r.id, style)
            if (m.size.width > width - 4 && !hot) return@forEach
            val c = fit.toScreen(r.centre) * zoom + pan
            if (c.x < 0 || c.y < 0 || c.x > size.width || c.y > size.height) return@forEach
            val box = androidx.compose.ui.geometry.Rect(c.x - m.size.width / 2f - 2f, c.y - m.size.height / 2f, c.x + m.size.width / 2f + 2f, c.y + m.size.height / 2f)
            if (taken.any { it.overlaps(box) }) return@forEach
            taken += box
            drawText(m, topLeft = Offset(c.x - m.size.width / 2f, c.y - m.size.height / 2f))
        }
    }
}

/** Plan units to pixels: fitted with a margin, y flipped so north is up. */
private class Fit(val s: Float, val ox: Float, val oy: Float, val lo: Pt, val hi: Pt) {
    fun toScreen(p: Pt) = Offset(ox + ((p.x - lo.x) * s).toFloat(), oy + ((hi.y - p.y) * s).toFloat())
    fun toPlan(o: Offset) = Pt(lo.x + (o.x - ox) / s, hi.y - (o.y - oy) / s)
}

private fun fit(w: Float, h: Float, lo: Pt, hi: Pt): Fit {
    val margin = 12f
    val spanX = max(hi.x - lo.x, 1e-9)
    val spanY = max(hi.y - lo.y, 1e-9)
    val s = min((w - 2 * margin) / spanX, (h - 2 * margin) / spanY).toFloat()
    val ox = (w - (spanX * s).toFloat()) / 2
    val oy = (h - (spanY * s).toFloat()) / 2
    return Fit(s, ox, oy, lo, hi)
}

/** Even-odd ray cast. */
private fun inside(p: Pt, ring: List<Pt>): Boolean {
    var hit = false
    var j = ring.lastIndex
    for (i in ring.indices) {
        val a = ring[i]
        val b = ring[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) hit = !hit
        j = i
    }
    return hit
}
