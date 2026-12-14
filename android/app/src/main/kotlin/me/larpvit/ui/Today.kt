package me.larpvit.ui

import androidx.compose.runtime.setValue

import me.larpvit.ui.map.showOnMap
import me.larpvit.data.hint
import me.larpvit.data.remainingFor
import me.larpvit.data.summary
import me.larpvit.design.feltClickable
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.ClassSlot
import me.larpvit.data.HomeBlock
import me.larpvit.data.Look
import me.larpvit.data.Snapshot
import me.larpvit.data.UiState
import me.larpvit.data.atRisk
import me.larpvit.data.clock
import me.larpvit.data.codeFor
import me.larpvit.data.key
import me.larpvit.data.overallPercent
import me.larpvit.data.percent
import me.larpvit.data.figure
import me.larpvit.data.spoken
import me.larpvit.data.shown
import me.larpvit.data.planFor
import me.larpvit.data.vtopDate
import me.larpvit.data.weekOf
import me.larpvit.design.AccentBlock
import me.larpvit.design.isLargeText
import me.larpvit.design.Avatar
import me.larpvit.design.Caption
import me.larpvit.design.Figure
import me.larpvit.design.FigureUnit
import me.larpvit.design.IconBox
import me.larpvit.design.Inks
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.PinButton
import me.larpvit.design.RisoIcon
import me.larpvit.design.StatChip
import me.larpvit.design.Tile
import me.larpvit.design.TileShape
import me.larpvit.design.Wordmark
import me.larpvit.design.Words
import me.larpvit.design.edgeDots
import me.larpvit.design.rememberHalftoneBrush
import me.larpvit.design.rememberHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val Day = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/**
 * Today, the Riso grid: your picture with the overall figure on it and the one course at
 * risk beside it; the courses as chips; now, due and the next exam; the class after; and
 * four pinned shortcuts. Hold anything to edit Home.
 */
@Composable
internal fun TodayScreen(state: UiState, snapshot: Snapshot) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val haptics = rememberHaptics()
    val now = currentMinute()
    val today = now.toLocalDate()
    val look = state.look
    val hold: () -> Unit = {
        haptics.heavy()
        nav.go(Route.EditHome)
    }

    TabColumn {
        // Top bar: the wordmark, search and you.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Wordmark() }
            IconBox(RisoIcon.Search, "Search everything", { nav.go(Route.Find) })
            MascotAvatar(state.mascot, 44.dp) { nav.go(Route.You) }
        }
        Spacer(Modifier.height(8.dp))
        Mono(today.format(Day) + " · " + shortSemester(snapshot.semester.name).uppercase() + (state.busy?.let { " · Syncing" } ?: ""))
        if (state.otpWait) OtpPrompt(Modifier.padding(top = 12.dp))

        val rows = snapshot.attendance
        val exempt = snapshot.attendanceExempt
        val risk = if (exempt) null else rows.filter { it.atRisk }.minByOrNull { it.percent }
        val plan = remember(snapshot, now) { planFor(weekOf(snapshot), now, snapshot.calendar) }

        if (snapshot.changes.isNotEmpty()) {
            var expanded by androidx.compose.runtime.saveable.rememberSaveable(snapshot.changes) { androidx.compose.runtime.mutableStateOf(false) }
            LinkRow("Latest changes", if (expanded) "Hide" else snapshot.changes.size.toString()) { expanded = !expanded }
            if (expanded) snapshot.changes.forEach { Words(it, size = 15.sp) }
        }
        if (look.breakHints) {
            val minute = now.hour * 60 + now.minute
            plan.today.zipWithNext().firstOrNull { (a, b) -> minute >= a.meeting.end && b.meeting.start - minute >= 30 }?.let { (a, b) ->
                val count = me.larpvit.data.breakMatches(state.friends, a.meeting.day, minute, b.meeting.start).size
                LinkRow("Free until ${me.larpvit.data.clock(b.meeting.start)}", "$count friends free") {
                    nav.go(Route.FreeGap(today.toEpochDay(), minute, b.meeting.start))
                }
                val due = snapshot.assignments.flatMap { it.items }.count { !it.hasSubmission && it.dueDay() in listOf(today, today.plusDays(1)) }
                if (due > 0) LinkRow("Due by tomorrow", due.toString()) { repo.academicsFocus.value = StudyTab.Tasks; nav.tab(Tab.Study) }
            }
        }
        var first = true
        look.blocks.forEach { block ->
            when (block) {
                HomeBlock.Attendance -> {
                    Spacer(Modifier.height(14.dp))
                    AttendanceRowBlock(state, snapshot, look, risk, now, hold)
                }
                HomeBlock.Courses -> if (rows.isNotEmpty()) {
                    Spacer(Modifier.height(if (first) 14.dp else 8.dp))
                    CourseChips(state, snapshot, exempt, hold)
                }
                HomeBlock.Tiles -> {
                    Spacer(Modifier.height(if (first) 14.dp else 10.dp))
                    DayTiles(snapshot, plan, today, accentNow = risk == null || HomeBlock.Attendance.id in look.hidden, hold = hold)
                }
                HomeBlock.Next -> NextRow(plan, today, hold)
                HomeBlock.Pinned -> {
                    Spacer(Modifier.height(16.dp))
                    PinnedRow(look, hold)
                }
            }
            first = false
        }
    }
}

private fun initialOf(snapshot: Snapshot): String =
    snapshot.profile?.name?.trim()?.firstOrNull { it.isLetter() }?.uppercase() ?: "Y"

/** Row 1: the picture with the overall figure as its caption, and the red block for the course at risk. */
@Composable
private fun AttendanceRowBlock(state: UiState, snapshot: Snapshot, look: Look, risk: me.larpvit.vtop.AttendanceRow?, now: LocalDateTime, hold: () -> Unit) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val overall = overallPercent(snapshot.attendance)
    Split(isLargeText()) {
        // The picture: your photo or a print, with the figure on a paper caption at its foot.
        Box(
            Modifier
                .share(if (risk != null) 1.25f else 1f)
                .defaultMinSize(minHeight = 156.dp)
                .fillMaxHeight()
                .clip(TileShape)
                .background(inks.surface)
                .border(1.dp, inks.rule, TileShape),
        ) {
            Tile(
                Modifier.matchParentSize(), border = false, onClick = { nav.tab(Tab.Attendance) }, onLongClick = hold,
                description = "Attendance ${overall ?: "unknown"} percent overall. Opens attendance.",
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) {
                HomePicture(look, state.pictureAt, repo.picturePhoto, Modifier.fillMaxSize())
            }
            IconBox(
                RisoIcon.Pencil, "Change your picture", { nav.go(Route.EditHome) },
                Modifier.align(Alignment.TopEnd).padding(6.dp), fill = inks.paper,
            )
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .clip(RoundedCornerShape(topEnd = 3.dp))
                    .background(inks.paper)
                    .padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
            ) {
                FigureUnit(overall?.toString() ?: "—", "%", 56.sp, 20.sp)
                Spacer(Modifier.height(6.dp))
                Mono("Attendance")
            }
        }
        if (risk != null) {
            val name = risk.courseName
            val left = snapshot.remainingFor(risk, now)
            AccentBlock(
                Modifier.share(1f),
                onClick = {
                    repo.attendanceFocus.value = risk.key
                    nav.tab(Tab.Attendance)
                },
                onLongClick = hold,
                description = "At risk: $name at ${risk.spoken}. ${risk.hint(left)}.",
            ) {
                Mono("At risk")
                Spacer(Modifier.height(6.dp))
                Figure("${risk.shown}", 30.sp)
                Spacer(Modifier.height(2.dp))
                Words(name, size = 14.sp, bold = true, maxLines = 2)
                Spacer(Modifier.height(6.dp))
                Mono(risk.summary(left), maxLines = 3)
            }
        }
    }
}

/** Every course as a chip, worst first, at most six to a row (three with large text) and the rows even; the one at risk on the accent. */
@Composable
private fun CourseChips(state: UiState, snapshot: Snapshot, exempt: Boolean, hold: () -> Unit) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val rows = snapshot.attendance.filter { it.total > 0 }.sortedBy { it.percent }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Five courses make one row of five, eight make two of four: no holes at the end.
        val most = if (isLargeText()) 3 else 6
        val lines = (rows.size + most - 1) / most
        val across = if (lines == 0) 1 else (rows.size + lines - 1) / lines
        rows.chunked(across).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                line.forEach { r ->
                    StatChip(
                        r.figure, state.codeFor(r), Modifier.weight(1f),
                        hot = !exempt && r.atRisk,
                        onClick = {
                            repo.attendanceFocus.value = r.key
                            nav.tab(Tab.Attendance)
                        },
                        description = "${r.courseName}, ${r.spoken}" + if (!exempt && r.atRisk) ", at risk" else "",
                    )
                }
                repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** The class that's on (or next), what's due this week, and days to the next exam. */
@Composable
private fun DayTiles(snapshot: Snapshot, plan: me.larpvit.data.TodayPlan, today: LocalDate, accentNow: Boolean, hold: () -> Unit) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val due = remember(snapshot, today) {
        snapshot.assignments.flatMap { it.items }
            .filter { !it.hasSubmission }
            .count { a -> vtopDate(a.due)?.let { !it.isBefore(today) && ChronoUnit.DAYS.between(today, it) <= 7 } == true }
    }
    val exam = remember(snapshot, today) {
        snapshot.exams.mapNotNull { e -> vtopDate(e.date)?.takeIf { !it.isBefore(today) }?.let { e to it } }.minByOrNull { it.second }
    }
    val stack = isLargeText()
    Split(stack) {
        val slot = plan.now ?: plan.next
        val on = plan.now != null
        val label = when {
            on -> "Now"
            slot == null -> "Free"
            plan.nextInDays == 0 -> "Next"
            plan.nextInDays == 1 -> "Tomorrow"
            else -> plan.nextDate?.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)) ?: "Next"
        }
        val date = if (on || plan.nextInDays == 0) today else plan.nextDate ?: today
        Tile(
            Modifier.share(1.3f).defaultMinSize(minHeight = 118.dp),
            fill = if (accentNow) inks.a else inks.raised,
            onClick = { slot?.let { nav.go(Route.ClassPage(it.course.courseCode, date.toString(), it.meeting.start)) } ?: nav.tab(Tab.Week) },
            onLongClick = hold,
            description = slot?.let { "$label: ${it.course.courseName} at ${clock(it.meeting.start)} in ${it.course.venue}. Opens the class." } ?: "No classes coming up.",
        ) {
            val venue = slot?.course?.venue.orEmpty()
            val map = venue.isNotBlank() && repo.state.value.campus.hasMap
            Mono(label + if (venue.isBlank()) "" else " · $venue" + if (map) " ↗" else "",
                Modifier.then(if (map) Modifier.feltClickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Show room on map") {
                    nav.showOnMap(repo, venue)
                } else Modifier), color = if (accentNow) inks.on else inks.a, maxLines = 2)
            Spacer(Modifier.height(10.dp))
            Figure(slot?.let { clock(it.meeting.start) } ?: "—", 34.sp)
            Spacer(Modifier.height(4.dp))
            Words(slot?.course?.courseName ?: "Nothing on", size = 15.sp, bold = true, maxLines = 2)
            if (slot != null) {
                Spacer(Modifier.height(2.dp))
                Caption((if (slot.isLab) "Lab" else "Theory") + " · ends " + clock(slot.meeting.end), maxLines = 1)
            }
        }
        Column(Modifier.share(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(
                Modifier.fillMaxWidth().then(if (stack) Modifier else Modifier.weight(1f)),
                onClick = {
                    repo.academicsFocus.value = StudyTab.Tasks
                    nav.tab(Tab.Study)
                },
                onLongClick = hold,
                description = "$due due this week. Opens tasks.",
                contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
            ) {
                Figure(due.toString(), 28.sp, color = if (due == 0) inks.muted else inks.text)
                Spacer(Modifier.height(4.dp))
                Mono("Due this week")
            }
            val days = exam?.let { ChronoUnit.DAYS.between(today, it.second) }
            Tile(
                Modifier.fillMaxWidth().then(if (stack) Modifier else Modifier.weight(1f)), dots = inks.second, dotsAlpha = 0.7f,
                onClick = {
                    repo.academicsFocus.value = StudyTab.Exams
                    nav.tab(Tab.Study)
                },
                onLongClick = hold,
                description = exam?.let { "${it.first.type.ifBlank { "Exam" }} in $days days. Opens exams." } ?: "No exams scheduled.",
                contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
            ) {
                Figure(if (days != null) "${days}d" else "—", 28.sp, color = if (days == null) inks.muted else inks.text)
                Spacer(Modifier.height(4.dp))
                Mono(exam?.let { "To ${it.first.type.ifBlank { "exam" }}" } ?: "No exams")
            }
        }
    }
}

/** The class after the one in the tile, in one line. */
@Composable
private fun NextRow(plan: me.larpvit.data.TodayPlan, today: LocalDate, hold: () -> Unit) {
    val nav = LocalNav.current
    val inks = LocalInks.current
    // The tile shows what's on, or else the next class; this row shows the one after that, today.
    val shown = plan.now ?: plan.next.takeIf { plan.nextInDays == 0 }
    val after: ClassSlot = plan.today.firstOrNull { shown != null && it.meeting.start > shown.meeting.start } ?: return
    Spacer(Modifier.height(8.dp))
    Tile(
        Modifier.fillMaxWidth(),
        onClick = { nav.go(Route.ClassPage(after.course.courseCode, today.toString(), after.meeting.start)) },
        onLongClick = hold,
        description = "Then at ${clock(after.meeting.start)}: ${after.course.courseName} in ${after.course.venue}.",
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Mono("Next", color = inks.a)
            Words("${clock(after.meeting.start)} ${after.course.courseName}", Modifier.weight(1f), size = 14.sp, medium = true, maxLines = 1)
            Mono(after.course.venue)
        }
    }
}

/** Four shortcuts you pick, and a button to add one while there's room. */
@Composable
private fun PinnedRow(look: Look, hold: () -> Unit) {
    val nav = LocalNav.current
    val repo = LocalRepo.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Figure("Pinned", 18.sp, Modifier.weight(1f))
        Box(
            Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                .semantics { role = Role.Button; contentDescription = "Edit pinned shortcuts" }
                .then(Modifier.clickableNoRipple { nav.go(Route.EditHome) }),
            contentAlignment = Alignment.CenterEnd,
        ) { Mono("Edit") }
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val pins = homePins(look.pins, repo.state.value.campus).take(me.larpvit.data.Pins.Max)
        pins.forEach { p -> PinButton(p.icon, p.label, { p.open(nav, repo) }, Modifier.weight(1f), onLongClick = hold) }
        if (pins.size < me.larpvit.data.Pins.Max) {
            PinButton(RisoIcon.Plus, "Add", { nav.go(Route.EditHome) }, Modifier.weight(1f))
            repeat(me.larpvit.data.Pins.Max - pins.size - 1) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A tap target with no ripple: the Riso grid shows presses by sinking tiles, not by splashes. */
@Composable
internal fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    feltClickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)

// ---- The picture ----

/** Home's picture: your photo (cropped where you set it), or a print in the app's inks. */
@Composable
internal fun HomePicture(look: Look, photoAt: Long, photo: File, modifier: Modifier = Modifier) {
    val image by produceState<ImageBitmap?>(null, look.photo, photoAt) {
        value = if (look.photo && photo.exists()) withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(photo.path)?.asImageBitmap() }.getOrNull()
        } else null
    }
    val img = image
    if (img != null) {
        Image(img, contentDescription = null, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, look.focus * 2 - 1), modifier = modifier)
    } else {
        PrintArt(look.print, modifier)
    }
}

/** Names for the prints, for Edit Home. */
internal val PrintNames = listOf("Campus", "Dots", "Paper", "Night")

/** The built-in prints: flat shapes and halftone in the app's inks, so they follow your accent and Day or Night. */
@Composable
internal fun PrintArt(print: Int, modifier: Modifier = Modifier) {
    val inks = LocalInks.current
    val blue = rememberHalftoneBrush(inks.second, cell = 5.dp, dotRatio = 0.21f)
    Canvas(modifier.background(inks.surface)) { drawPrint(print, inks, blue) }
}

private fun DrawScope.drawPrint(print: Int, inks: Inks, blue: androidx.compose.ui.graphics.Brush) {
    // Every print is drawn in a 200 × 156 box, scaled to cover (like the mockup's "slice").
    val s = maxOf(size.width / 200f, size.height / 156f)
    val ox = (size.width - 200f * s) / 2
    val oy = (size.height - 156f * s) / 2
    fun x(v: Float) = ox + v * s
    fun y(v: Float) = oy + v * s
    fun path(block: Path.() -> Unit) = Path().apply(block)
    when (print % Look.Prints) {
        // Campus: a blue dot sky, an ochre sun, a hill, two blocks, a dark foreground.
        0 -> {
            if (inks.dots) drawRect(blue, alpha = 0.55f)
            drawCircle(inks.food, 24f * s, Offset(x(150f), y(44f)))
            drawPath(path {
                moveTo(x(0f), y(104f)); quadraticTo(x(40f), y(70f), x(80f), y(92f))
                quadraticTo(x(120f), y(114f), x(160f), y(80f)); quadraticTo(x(180f), y(70f), x(200f), y(86f))
                lineTo(x(200f), y(156f)); lineTo(x(0f), y(156f)); close()
            }, inks.raised)
            drawRect(inks.text, Offset(x(112f), y(58f)), Size(16f * s, 44f * s))
            drawRect(inks.text, Offset(x(132f), y(70f)), Size(12f * s, 32f * s))
            drawPath(path {
                moveTo(x(0f), y(128f)); quadraticTo(x(60f), y(104f), x(120f), y(122f))
                quadraticTo(x(160f), y(134f), x(200f), y(116f))
                lineTo(x(200f), y(156f)); lineTo(x(0f), y(156f)); close()
            }, if (inks.dark) inks.page else inks.text.copy(alpha = 0.9f))
        }
        // Dots: halftone that swells from the corner, with one accent disc.
        1 -> {
            val step = 9f * s
            var yy = step / 2
            var row = 0
            while (yy < size.height) {
                var xx = step / 2 + if (row % 2 == 1) step / 2 else 0f
                while (xx < size.width) {
                    val t = ((xx / size.width) + (yy / size.height)) / 2f
                    drawCircle(inks.second, step * (0.08f + 0.34f * t), Offset(xx, yy))
                    xx += step
                }
                yy += step
                row++
            }
            drawCircle(inks.a, 30f * s, Offset(x(58f), y(54f)))
        }
        // Paper: strips laid by hand, like the logo.
        2 -> {
            drawRect(inks.raised)
            rotate(-6f, Offset(x(60f), y(70f))) { drawRect(inks.text, Offset(x(30f), y(10f)), Size(34f * s, 130f * s)) }
            rotate(4f, Offset(x(120f), y(118f))) { drawRect(inks.a, Offset(x(40f), y(100f)), Size(150f * s, 34f * s)) }
            rotate(10f, Offset(x(140f), y(46f))) { drawRect(inks.second, Offset(x(110f), y(16f)), Size(60f * s, 60f * s)) }
        }
        // Night: dark hills under a moon and a blue dot sky.
        else -> {
            drawRect(inks.text.copy(alpha = if (inks.dark) 0.12f else 0.85f))
            if (inks.dots) drawRect(blue, alpha = 0.4f)
            drawCircle(inks.paper, 18f * s, Offset(x(48f), y(40f)))
            drawCircle(inks.text.copy(alpha = if (inks.dark) 0.12f else 0.85f), 18f * s, Offset(x(56f), y(34f)))
            drawPath(path {
                moveTo(x(0f), y(112f)); quadraticTo(x(70f), y(76f), x(130f), y(104f))
                quadraticTo(x(170f), y(120f), x(200f), y(96f))
                lineTo(x(200f), y(156f)); lineTo(x(0f), y(156f)); close()
            }, inks.raised)
            drawRect(inks.a, Offset(x(140f), y(84f)), Size(10f * s, 10f * s))
        }
    }
}

/** Shares out a row by weight. */
internal interface SplitScope {
    fun Modifier.share(weight: Float): Modifier
}

/**
 * Tiles side by side, matched in height; with large text they stack at full width instead,
 * so words stay whole rather than breaking inside a narrow tile.
 */
@Composable
internal fun Split(stack: Boolean, content: @Composable SplitScope.() -> Unit) {
    if (stack) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val scope = remember { object : SplitScope { override fun Modifier.share(weight: Float) = fillMaxWidth() } }
            scope.content()
        }
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val row = this
            val scope = remember(row) { object : SplitScope { override fun Modifier.share(weight: Float) = with(row) { this@share.weight(weight) }.fillMaxHeight() } }
            scope.content()
        }
    }
}
