package me.larpvit.ui.map

import me.larpvit.design.feltClickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.layout.onSizeChanged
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
 * and the walk between them is drawn along the corridors. Floors above the plan, pinch to zoom.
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
                FloorPicker(building.floors.map { it.label }, floor.label, goalFloor.takeIf { goal.isNotBlank() }) {
                    floorLabel = it
                    from = null
                }
                Spacer(Modifier.height(6.dp))
                androidx.compose.runtime.key(floor) {
                    Plan(floor, target, from, walk, Modifier.fillMaxWidth().height(460.dp)) { tapped ->
                        if (goal.isBlank()) {
                            goal = tapped
                            goalFloor = floor.label
                        } else if (target != null && !Indoor.same(tapped, target)) from = tapped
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
        Mono(Indoor.Credit, color = inks.muted, maxLines = 2)
    }
}

/** Floors in order; the one you're going to marked with a dot, the one shown in the accent. */
@Composable
private fun FloorPicker(floors: List<String>, shown: String, goal: String?, onPick: (String) -> Unit) {
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        floors.forEach { f ->
            val on = f.equals(shown, ignoreCase = true)
            Box(
                Modifier
                    .weight(1f).height(40.dp)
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
    val measurer = rememberTextMeasurer(cacheSize = 180)
    var zoom by remember(floor) { mutableFloatStateOf(1f) }
    var pan by remember(floor) { mutableStateOf(Offset.Zero) }
    val (lo, hi) = remember(floor) { floor.bounds }
    val label = RisoType.label
    var raised by rememberSaveable { mutableStateOf(true) }
    var viewport by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val labels = remember { mutableListOf<Pair<Rect, String>>() }
    val outlines = remember(floor) { floor.walls + floor.rooms.flatMap { it.rings } }
    val order = remember(floor, target, from) {
        floor.rooms.sortedBy { when {
            target != null && Indoor.same(it.id, target) -> 0
            from != null && Indoor.same(it.id, from) -> 1
            else -> 2
        } }
    }
    fun reset() { zoom = 1f; pan = Offset.Zero }
    fun focus(z: Float, centre: Offset) {
        val mid = Offset(viewport.width / 2f, viewport.height / 2f)
        zoom = z.coerceIn(1f, 12f)
        pan = if (zoom == 1f) Offset.Zero else mid - centre * zoom
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        fun adjust(factor: Float) {
            val mid = Offset(viewport.width / 2f, viewport.height / 2f)
            focus(zoom * factor, (mid - pan) / zoom)
        }
        PlanButton("−", "Zoom out", Modifier.weight(1f)) { adjust(.67f) }
        PlanButton("+", "Zoom in", Modifier.weight(1f)) { adjust(1.5f) }
        PlanButton("Fit", "Fit floor", Modifier.weight(1.5f)) { reset() }
        PlanButton(if (raised) "2.5D" else "2D", "Switch floor view", Modifier.weight(1.5f), raised) {
            raised = !raised
            reset()
        }
    }
    Spacer(Modifier.height(6.dp))
    Canvas(
        modifier.onSizeChanged { viewport = it }
            .clip(TileShape)
            .background(inks.surface)
            .border(1.dp, inks.rule, TileShape)
            .pointerInput(floor) {
                detectTransformGestures { centroid, move, gesture, _ ->
                    val z = (zoom * gesture).coerceIn(1f, 12f)
                    // Zoom about the fingers, then follow them.
                    val next = (pan - centroid) * (z / zoom) + centroid + move
                    pan = Offset(next.x.coerceIn(size.width * (1f-z), 0f), next.y.coerceIn(size.height * (1f-z), 0f))
                    zoom = z
                }
            }
            .pointerInput(floor, zoom, pan, raised) {
                detectTapGestures(onDoubleTap = { at ->
                    if (zoom >= 4f) reset() else focus(zoom * 2f, (at - pan) / zoom)
                }) { at ->
                    val id = labels.firstOrNull { it.first.contains(at) }?.second
                    if (id != null) {
                        tap.value(id)
                        return@detectTapGestures
                    }
                    val fit = fit(size.width.toFloat(), size.height.toFloat(), lo, hi, raised)
                    val p = fit.toPlan((at - pan) / zoom)
                    floor.rooms.firstOrNull { r -> r.rings.any { inside(p, it) } }?.let { tap.value(it.id) }
                }
            }
            .semantics { contentDescription = "Plan of floor ${floor.label}" + (target?.let { ", room $it marked" } ?: "") },
    ) {
        val fit = fit(size.width, size.height, lo, hi, raised)
        fun path(ring: List<Pt>) = Path().apply {
            ring.forEachIndexed { i, p -> val o = fit.toScreen(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
            close()
        }
        withTransform({ translate(pan.x, pan.y); scale(zoom, zoom, Offset.Zero) }) {
            val hair = 1.dp.toPx() / zoom
            if (raised) {
                // Give partitions and room slabs the same projection. A slight horizontal
                // offset keeps long, narrow sides visible even on north-south wings.
                val depth = Offset(2.dp.toPx(), 4.dp.toPx()) / zoom
                val lit = Path()
                val shade = Path()
                for (ring in outlines) {
                    ring.forEachIndexed { i, a ->
                        val p = fit.toScreen(a)
                        val q = fit.toScreen(ring[(i + 1) % ring.size])
                        val side = if (kotlin.math.abs(p.x-q.x) > kotlin.math.abs(p.y-q.y)) lit else shade
                        val (left, right) = if ((q.x-p.x)*depth.y > (q.y-p.y)*depth.x) p to q else q to p
                        side.moveTo(left.x, left.y)
                        side.lineTo(right.x, right.y)
                        side.lineTo(right.x + depth.x, right.y + depth.y)
                        side.lineTo(left.x + depth.x, left.y + depth.y)
                        side.close()
                    }
                }
                drawPath(shade, inks.muted)
                drawPath(lit, androidx.compose.ui.graphics.lerp(inks.rule, inks.muted, .48f))
            }
            floor.walls.forEach {
                val outline = path(it)
                drawPath(outline, if (raised) inks.paper else inks.raised)
                if (raised) drawPath(outline, inks.rule, style = Stroke(hair * .65f))
            }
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
        labels.clear()
        val gap = 2.dp.toPx()
        val safe = Rect(gap, gap, size.width-gap, size.height-gap)
        val captions = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
        val anchors = order.map { fit.toScreen(it.centre) * zoom + pan }
        for ((index, room) in order.withIndex()) {
            val anchor = anchors[index]
            if (!safe.contains(anchor)) continue
            val goal = target != null && Indoor.same(room.id, target)
            val start = from != null && Indoor.same(room.id, from)
            val selected = goal || start
            val style = label.copy(color = if (selected) inks.on else inks.text,
                fontWeight = FontWeight.Bold, fontSize = if (selected) 13.sp else 11.sp,
                letterSpacing = 0.sp, lineHeight = if (selected) 15.sp else 13.sp)
            val text = measurer.measure(room.id, style, softWrap = false, maxLines = 1)
            val width = text.size.width + gap * 2
            val height = text.size.height + gap
            val ring = room.rings.firstOrNull() ?: continue
            val span = (ring.maxOf { it.x } - ring.minOf { it.x }).toFloat() * fit.s * zoom
            val narrow = span < width - gap
            val rect = roomLabelBox(anchor, width, height, safe, labels, anchors, narrow) ?: continue
            labels.add(rect to room.id)
            val leader = (anchor - rect.center).getDistance() > gap
            if (leader) {
                drawLine(inks.muted, anchor, rect.center, 1.dp.toPx())
                drawCircle(inks.text, gap * .75f, anchor)
            }
            captions.add(text)
        }
        // Paint all leaders first, so a later callout cannot cover a neighbouring digit.
        labels.forEachIndexed { i, (rect, id) ->
            val text = captions[i]
            val fill = when {
                target != null && Indoor.same(id, target) -> inks.a
                from != null && Indoor.same(id, from) -> inks.second
                else -> inks.paper
            }
            drawRoundRect(fill, rect.topLeft, rect.size, CornerRadius(gap))
            drawText(text, topLeft = rect.topLeft + Offset(gap, gap/2))
        }
    }

    Spacer(Modifier.height(6.dp))
    val rooms = remember(floor) { floor.rooms.sortedBy { it.id.padStart(6, '0') } }
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        items(rooms) { room ->
            PlanButton(room.id, "Room " + room.id, Modifier,
                listOfNotNull(target, from).any { Indoor.same(it, room.id) }) {
                val fit = fit(viewport.width.toFloat(), viewport.height.toFloat(), lo, hi, raised)
                if (target == null || Indoor.same(target, room.id)) focus(max(zoom, 3f), fit.toScreen(room.centre))
                else reset()
                tap.value(room.id)
            }
        }
    }
}

@Composable
private fun PlanButton(text: String, description: String, modifier: Modifier, active: Boolean = false, onClick: () -> Unit) {
    val inks = LocalInks.current
    Box(modifier.height(40.dp).clip(TileShape).background(if (active) inks.a else inks.surface)
        .border(1.dp, if (active) inks.a else inks.rule, TileShape)
        .feltClickable(role = Role.Button) { onClick() }
        .semantics { contentDescription = description }
        .padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Mono(text, color = if (active) inks.on else inks.text)
    }
}

private val labelOffsets = (-10..10).flatMap { dy -> (-6..6).map { dx -> dx / 2f to dy / 2f } }
    .sortedBy { (dx, dy) -> 3f * dx * dx + dy * dy }

internal fun roomLabelBox(anchor: Offset, width: Float, height: Float, safe: Rect, used: List<Pair<Rect, String>>,
    anchors: List<Offset> = emptyList(), narrow: Boolean = false,
): Rect? {
    if (width > safe.width || height > safe.height) return null
    var fallback: Rect? = null
    // Give narrow parallel rows their own left/right gutters. Keep each leader
    // horizontal wherever possible instead of stacking labels down the corridor.
    val left = anchor.x < safe.center.x
    val direction = if (left) -1 else 1
    if (narrow) {
        for (dy in listOf(0f, -.5f, .5f, -1f, 1f)) {
            for (dir in listOf(direction, -direction)) {
                val x = anchor.x + dir * (width + 2f) - width / 2
                val y = anchor.y - height / 2 + dy * (height + 1)
                if (x < safe.left || x+width > safe.right || y < safe.top || y+height > safe.bottom) continue
                val box = Rect(x, y, x+width, y+height)
                if (used.none { it.first.overlaps(box) } && anchors.none { box.contains(it) }) return box
            }
        }
    }
    for ((dx, dy) in labelOffsets) {
        val x = (anchor.x - width/2 + dx*direction*(width+1)).coerceIn(safe.left, safe.right-width)
        val y = (anchor.y - height/2 + dy*(height+1)).coerceIn(safe.top, safe.bottom-height)
        val box = Rect(x, y, x+width, y+height)
        if (used.any { it.first.overlaps(box) }) continue
        if (fallback == null) fallback = box
        if (narrow && kotlin.math.abs(box.center.x - anchor.x) < width*.8f && kotlin.math.abs(dy) <= 1f) continue
        if (anchors.none { it != anchor && box.contains(it) }) return box
    }
    return fallback
}

/** Plan units to pixels: fitted with a margin, y flipped so north is up. */
internal class Fit(val s: Float, val sy: Float, val ox: Float, val oy: Float, val lo: Pt, val hi: Pt) {
    fun toScreen(p: Pt) = Offset(ox + ((p.x - lo.x) * s).toFloat(), oy + ((hi.y - p.y) * sy).toFloat())
    fun toPlan(o: Offset) = Pt(lo.x + (o.x - ox) / s, hi.y - (o.y - oy) / sy)
}

internal fun fit(w: Float, h: Float, lo: Pt, hi: Pt, raised: Boolean): Fit {
    val margin = min(w, h) * .06f
    val tilt = if (raised) .84f else 1f
    val spanX = max(hi.x - lo.x, 1e-9)
    val spanY = max(hi.y - lo.y, 1e-9)
    val s = min((w - 2 * margin) / spanX, (h - 2 * margin) / (spanY * tilt)).toFloat()
    val ox = (w - (spanX * s).toFloat()) / 2
    val oy = (h - (spanY * s * tilt).toFloat()) / 2
    return Fit(s, s * tilt, ox, oy, lo, hi)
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
