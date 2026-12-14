package me.larpvit.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import me.larpvit.data.HomeBlock
import me.larpvit.data.Look
import me.larpvit.data.Pins
import me.larpvit.design.Accent
import me.larpvit.design.Figure
import me.larpvit.design.HeavyRule
import me.larpvit.design.IconBox
import me.larpvit.design.IconGlyph
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Logo
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.Segments
import me.larpvit.design.SettingRow
import me.larpvit.design.TileShape
import me.larpvit.design.Toggle
import me.larpvit.design.Words
import me.larpvit.design.rememberHaptics
import kotlin.math.roundToInt

/** Text sizes on top of the phone's own. */
private val TextScales = listOf(0.9f, 1f, 1.15f, 1.3f)

/** Look and ease: accent, mode, where it opens, text size, contrast, motion, haptics, privacy. */
@Composable
internal fun LookScreen(route: Route) {
    val repo = LocalRepo.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val inks = LocalInks.current
    val state by repo.state.collectAsState()
    val look = state.look
    val haptics = rememberHaptics()
    RouteScreen(route, "Look") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Logo(size = 56.dp)
            Column {
                me.larpvit.design.Wordmark(size = 22.sp)
                Spacer(Modifier.height(4.dp))
                Mono("Icon follows your accent")
            }
        }
        Spacer(Modifier.height(18.dp))
        Mono("Accent")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Accent.entries.forEach { a ->
                val on = look.accentOf == a
                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(TileShape)
                        .then(if (on) Modifier.border(2.dp, inks.text, TileShape) else Modifier)
                        .padding(if (on) 4.dp else 0.dp)
                        .clip(TileShape)
                        .background(if (inks.dark) a.night else a.day)
                        .combinedClickableSafe {
                            haptics.tick()
                            repo.updateLook { it.copy(accent = a.name) }
                        }
                        .semantics { contentDescription = a.label; selected = on },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        var preview by remember { mutableStateOf(Tab.Today) }
        val motion = me.larpvit.design.rememberMotionEnabled()
        var replay by remember { mutableStateOf(0) }
        var down by remember { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(replay, motion) {
            if (replay > 0 && motion) {
                down = true
                kotlinx.coroutines.delay(190)
            }
            down = false
        }
        me.larpvit.design.Tile(Modifier.fillMaxWidth(), fill = inks.raised, dots = inks.a,
            onClick = { preview = Tab.Today; if (motion) replay++ }, description = "Preview Today") {
            Mono("Today · Preview", color = inks.a)
            Words("08:00   Applied Science", size = 17.sp, bold = true)
        }
        me.larpvit.design.RisoNavBar(Tabs, preview, { preview = it }, inked = look.inkedBar, down = down)
        Spacer(Modifier.height(14.dp))
        Mono("Mode")
        Spacer(Modifier.height(8.dp))
        Segments(listOf("Day", "Night", "Auto"), when (state.theme) { 1 -> 0; 2 -> 1; else -> 2 }, { repo.setTheme(when (it) { 0 -> 1; 1 -> 2; else -> 0 }) })
        Spacer(Modifier.height(16.dp))
        Mono("Opens on")
        Spacer(Modifier.height(8.dp))
        Segments(listOf("Today", "Week"), if (look.start == Tab.Week) 1 else 0, { repo.updateLook { l -> l.copy(start = if (it == 1) Tab.Week else Tab.Today) } })
        Spacer(Modifier.height(16.dp))
        Mono("Tab bar")
        Spacer(Modifier.height(8.dp))
        Segments(listOf("Cut", "Inked"), if (look.inkedBar) 1 else 0, { repo.updateLook { l -> l.copy(inkedBar = it == 1) } })

        ListHead(null, "Ease")
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Words("Text size", Modifier.weight(1f), size = 15.sp, medium = true)
            val i = TextScales.indexOfFirst { kotlin.math.abs(it - look.textScale) < 0.01f }.coerceAtLeast(1)
            IconBox(RisoIcon.TextSize, "Smaller text", { if (i > 0) repo.updateLook { it.copy(textScale = TextScales[i - 1]) } }, size = 44.dp, tint = if (i > 0) inks.text else inks.rule)
            Spacer(Modifier.width(8.dp))
            Figure("${(look.textScale * 100).roundToInt()}%", 18.sp, Modifier.width(64.dp))
            IconBox(RisoIcon.Plus, "Bigger text", { if (i < TextScales.lastIndex) repo.updateLook { it.copy(textScale = TextScales[i + 1]) } }, size = 44.dp, tint = if (i < TextScales.lastIndex) inks.text else inks.rule)
        }
        Toggled("Higher contrast", "No dots, firmer lines", look.contrast) { repo.updateLook { it.copy(contrast = !it.contrast) } }
        Toggled("Less motion", if (look.lessMotion == null) "As your phone has it" else null, look.lessMotion ?: !me.larpvit.design.rememberMotionEnabled()) {
            repo.updateLook { it.copy(lessMotion = !(it.lessMotion ?: false)) }
        }
        Toggled("Haptics", if (look.haptics == null) "As your phone has it" else null, look.haptics != false) {
            repo.updateLook { it.copy(haptics = it.haptics == false) }
        }
        Toggled("Breaks on Today", "Friends and deadlines between classes", look.breakHints) { repo.updateLook { it.copy(breakHints = !it.breakHints) } }
        Toggled("Hide notes from screenshots", "Points and class pages", look.hideNotes) { repo.updateLook { it.copy(hideNotes = !it.hideNotes) } }
    }
}

@Composable
private fun Toggled(title: String, caption: String?, on: Boolean, onClick: () -> Unit) {
    SettingRow(title, Modifier.semantics { selected = on }, caption = caption, onClick = onClick) { Toggle(on) }
}

/** Hold Home to get here: the picture, the blocks in order (drag to move, the eye to hide), and pinned shortcuts. */
@Composable
internal fun EditHomeScreen(route: Route) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val state by repo.state.collectAsState()
    val look = state.look
    var note by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            note = if (repo.setPicturePhoto(uri)) null else "Couldn't read that image"
            if (note == null) repo.updateLook { it.copy(photo = true) }
        }
    }
    var prints by rememberSaveable { mutableStateOf(!look.photo) }

    RouteScreen(route, "Edit Home", actions = { InkButton("Done", { nav.back() }) }) {
        // The picture as Home shows it, with its two sources.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1.25f).height(140.dp).clip(TileShape).border(1.dp, inks.rule, TileShape)) {
                HomePicture(look, state.pictureAt, repo.picturePhoto, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InkButton("Photo", { runCatching { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }, raised = !look.photo, accent = look.photo, fillWidth = true, modifier = Modifier.fillMaxWidth())
                InkButton("Prints", { prints = true; repo.updateLook { it.copy(photo = false) } }, raised = look.photo, accent = !look.photo, fillWidth = true, modifier = Modifier.fillMaxWidth())
                if (look.photo) InkButton("Remove", { repo.removePicturePhoto(); repo.updateLook { it.copy(photo = false) } }, quiet = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
            }
        }
        note?.let { Spacer(Modifier.height(6.dp)); Mono(it, color = inks.a) }
        Spacer(Modifier.height(8.dp))
        if (!look.photo) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(Look.Prints) { i ->
                    val on = look.print == i
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(TileShape)
                            .border(if (on) 2.dp else 1.dp, if (on) inks.text else inks.rule, TileShape)
                            .combinedClickableSafe { haptics.tick(); repo.updateLook { it.copy(print = i, photo = false) } }
                            .semantics { contentDescription = "Print: ${PrintNames.getOrElse(i) { "$i" }}"; selected = on },
                    ) { PrintArt(i, Modifier.fillMaxSize()) }
                }
            }
        } else {
            Mono("Show")
            Spacer(Modifier.height(6.dp))
            val stops = listOf(0f, 0.5f, 1f)
            Segments(listOf("Top", "Middle", "Bottom"), stops.indexOfFirst { kotlin.math.abs(it - look.focus) < 0.01f }.coerceAtLeast(1), { repo.updateLook { l -> l.copy(focus = stops[it]) } })
        }

        Spacer(Modifier.height(18.dp))
        HeavyRule()
        BlockList(look, onMove = { from, to ->
            val order = (look.home.mapNotNull(HomeBlock::of) + HomeBlock.entries).distinct().map { it.id }.toMutableList()
            val item = order.removeAt(from)
            order.add(to, item)
            repo.updateLook { it.copy(home = order) }
        }, onHide = { id ->
            repo.updateLook { it.copy(hidden = if (id in it.hidden) it.hidden - id else it.hidden + id) }
        })

        Spacer(Modifier.height(18.dp))
        // What Home shows, so a mess pin swapped for the library reads as the library here too.
        val pinned = homePins(look.pins, state.campus).map { it.id }
        Row(verticalAlignment = Alignment.Bottom) {
            Figure("Pinned", 18.sp, Modifier.weight(1f))
            Mono("${pinned.size} of ${Pins.Max}")
        }
        Spacer(Modifier.height(8.dp))
        pinsFor(state.campus).chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                row.forEach { p ->
                    val on = p.id in pinned
                    val full = pinned.size >= Pins.Max
                    Column(
                        Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 60.dp)
                            .clip(TileShape)
                            .background(if (on) inks.text else inks.surface)
                            .then(if (on) Modifier else Modifier.border(1.dp, inks.rule, TileShape))
                            .combinedClickableSafe {
                                if (on) repo.updateLook { it.copy(pins = pinned - p.id) }
                                else if (!full) repo.updateLook { it.copy(pins = pinned + p.id) }
                                else haptics.reject()
                            }
                            .semantics { contentDescription = p.label; selected = on }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        IconGlyph(p.icon, if (on) inks.paper else if (full) inks.muted else inks.text)
                        Spacer(Modifier.height(4.dp))
                        Mono(p.label, color = if (on) inks.paper else inks.muted)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private val RowHeight = 52.dp

/** Home's blocks: all can move, and the picture always stays visible. */
@Composable
private fun BlockList(look: Look, onMove: (Int, Int) -> Unit, onHide: (String) -> Unit) {
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    val order = (look.home.mapNotNull(HomeBlock::of) + HomeBlock.entries).distinct()
    val rowPx = with(LocalDensity.current) { RowHeight.toPx() }
    var dragging by remember { mutableStateOf<Int?>(null) }
    var dy by remember { mutableFloatStateOf(0f) }
    Column {
        order.forEachIndexed { i, b ->
            val required = b == HomeBlock.Attendance
            val hidden = b.id in look.hidden
            val lifted = dragging == i
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(RowHeight)
                    .then(if (lifted) Modifier.offset { IntOffset(0, dy.roundToInt()) }.graphicsLayer { shadowElevation = 6f } else Modifier)
                    .background(if (lifted) inks.surface else inks.paper)
                    .then(Modifier.padding(horizontal = 2.dp))
                    .semantics(mergeDescendants = true) {
                        contentDescription = b.title + if (hidden) ", hidden" else ""
                        customActions = listOfNotNull(
                            CustomAccessibilityAction("Move up") { if (i > 0) { onMove(i, i - 1); true } else false },
                            CustomAccessibilityAction("Move down") { if (i < order.lastIndex) { onMove(i, i + 1); true } else false },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .then(
                            Modifier.pointerInput(order) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { dragging = i; dy = 0f; haptics.tick() },
                                    onDragEnd = {
                                        val to = (i + (dy / rowPx).roundToInt()).coerceIn(0, order.lastIndex)
                                        if (to != i) onMove(i, to)
                                        dragging = null; dy = 0f
                                    },
                                    onDragCancel = { dragging = null; dy = 0f },
                                    onDrag = { change, amount -> change.consume(); dy += amount.y },
                                )
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) { IconGlyph(RisoIcon.Drag, inks.muted) }
                Words(b.title, Modifier.weight(1f), size = 15.sp, medium = true, color = if (hidden) inks.muted else inks.text, maxLines = 1)
                if (required) Mono("Always on")
                else IconBox(if (hidden) RisoIcon.EyeOff else RisoIcon.Eye, if (hidden) "Show ${b.title}" else "Hide ${b.title}", { onHide(b.id) }, border = false, tint = if (hidden) inks.muted else inks.text)
            }
            me.larpvit.design.Rule()
        }
    }
}
