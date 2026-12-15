package me.larpvit.ui

import me.larpvit.design.feltClickable
import me.larpvit.design.feltCombinedClickable
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import java.time.LocalDate
import me.larpvit.data.AcademicCalendar
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.border
import me.larpvit.data.atRisk
import me.larpvit.data.ClassSlot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.Snapshot
import me.larpvit.data.classesOn
import me.larpvit.data.clock
import me.larpvit.data.dayNote
import me.larpvit.data.effectiveCalendar
import me.larpvit.data.percent
import me.larpvit.data.spoken
import me.larpvit.data.shown
import me.larpvit.data.weekDates
import me.larpvit.data.weekOf
import me.larpvit.design.Heading
import me.larpvit.design.InkCard
import me.larpvit.design.InkChip
import me.larpvit.design.InkText
import me.larpvit.design.LocalInks
import me.larpvit.design.RisoType
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import me.larpvit.design.Figure
import me.larpvit.design.Mono
import me.larpvit.design.Words
import me.larpvit.design.edgeDots
import me.larpvit.design.halftone

/**
 * This week's dates, one at a time or side by side, each with the classes the calendar
 * says it runs: a Saturday on Wednesday's order shows Wednesday's classes, a holiday none.
 * The view comes first (Day, Grid, Month), then the day.
 */
@Composable
internal fun WeekTab(snapshot: Snapshot) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val week = remember(snapshot) { weekOf(snapshot) }
    val calendar = remember(snapshot) { snapshot.effectiveCalendar() }
    val now = currentMinute()
    val todayDate = now.toLocalDate()
    val dates = remember(snapshot, todayDate) { weekDates(todayDate) }
    var picked by rememberSaveable { mutableStateOf(todayDate.toString()) }
    val date = LocalDate.parse(picked).takeIf { it in dates } ?: dates.firstOrNull { it == todayDate } ?: dates.first()
    val inks = LocalInks.current
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val book by repo.points.book.collectAsState()
    var renaming by remember { mutableStateOf<String?>(null) }
    val ui by repo.state.collectAsState()

    TabColumn {
        TabTitle("Week") {
            me.larpvit.design.IconBox(me.larpvit.design.RisoIcon.People, "Free with friends", { nav.go(Route.Friends) })
        }
        val span = "${dates.first().dayOfMonth}–${dates.last().format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))}"
        val left = calendar?.instructionalDaysLeft(todayDate)
        Mono(listOfNotNull(span, shortSemester(snapshot.semester.name).uppercase(), left?.takeIf { it > 0 }?.let { "$it days left" }).joinToString(" · "), Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(12.dp))
        me.larpvit.design.Segments(listOf("Day", "Grid", "Month"), mode, { mode = it })
        Spacer(Modifier.height(14.dp))
        if (mode == 1) {
            WeekGrid(week, calendar, dates.filter { it.dayOfWeek != DayOfWeek.SUNDAY || classesOn(week, it, calendar).isNotEmpty() }, todayDate, now.hour * 60 + now.minute, snapshot.attendanceExempt, ui.look.courseColors) { d ->
                picked = dates.first { it.dayOfWeek.value == d }.toString()
                mode = 0
            }
            return@TabColumn
        }
        if (mode == 2) {
            CalendarView(ui, snapshot, now)
            return@TabColumn
        }

        // The strip: past days muted, today's chosen day solid, another day's order dotted, a holiday dashed.
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            dates.forEach { d ->
                val on = d == date
                val order = calendar?.timetableDay(d)
                val swapped = order != null && order != d.dayOfWeek.value
                val off = calendar != null && order == null
                val past = d.isBefore(todayDate)
                val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                Column(
                    Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(me.larpvit.design.TileShape)
                        .background(if (on) inks.text else if (off) Color.Transparent else inks.surface)
                        .then(
                            when {
                                on -> Modifier
                                off -> Modifier.drawBehind {
                                    drawRoundRect(inks.rule, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx(), pathEffect = dash), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
                                }
                                else -> Modifier.border(1.dp, inks.rule, me.larpvit.design.TileShape)
                            },
                        )
                        .then(if (swapped && !on) Modifier.edgeDots(inks.second, alpha = 0.8f, width = 7.dp) else Modifier)
                        .feltClickable(role = Role.Tab) { picked = d.toString() }
                        .semantics {
                            contentDescription = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)) +
                                (if (off) ", no classes" else "") + (if (swapped) ", runs ${DayOfWeek.of(order!!).getDisplayName(TextStyle.FULL, Locale.ENGLISH)}" else "")
                            selected = on
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val ink = if (on) inks.paper else if (past || off) inks.muted else inks.text
                    Mono(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).take(2), color = ink)
                    Spacer(Modifier.height(4.dp))
                    Figure(d.dayOfMonth.toString(), 18.sp, color = ink)
                }
            }
        }
        val swaps = dates.mapNotNull { d -> calendar?.timetableDay(d)?.takeIf { it != d.dayOfWeek.value }?.let { d to it } }
        val holidays = calendar != null && dates.any { calendar.timetableDay(it) == null }
        if (swaps.isNotEmpty() || holidays) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                swaps.firstOrNull()?.let { (_, order) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).halftone(inks.second, cell = 3.dp))
                        Spacer(Modifier.width(5.dp))
                        Mono("Runs ${DayOfWeek.of(order).getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}")
                    }
                }
                if (holidays) Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).drawBehind {
                        drawRect(inks.muted, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3f, 2f))))
                    })
                    Spacer(Modifier.width(5.dp))
                    Mono("No classes")
                }
            }
        }
        calendar?.dayNote(date)?.let { Mono(it, Modifier.padding(top = 8.dp), color = inks.a, maxLines = 2) }
        Spacer(Modifier.height(14.dp))
        me.larpvit.design.HeavyRule()

        val classes = classesOn(week, date, calendar)
        if (classes.isEmpty()) {
            Spacer(Modifier.height(18.dp))
            Mono(if (snapshot.timetable.isEmpty()) "No timetable yet" else "No classes", Modifier.fillMaxWidth(), align = androidx.compose.ui.text.style.TextAlign.Center)
        }
        val minute = now.hour * 60 + now.minute
        val upcoming = classes.indexOfFirst { date > todayDate || (date == todayDate && it.meeting.start > minute) }
        classes.forEachIndexed { i, slot ->
            val m = slot.meeting
            val live = date == todayDate && minute >= m.start && minute < m.end
            val done = date.isBefore(todayDate) || (date == todayDate && minute >= m.end)
            val notes = book.count(slot.course.courseCode, date.toString(), m.start)
            ClassRow(
                slot, live, done, i == upcoming, notes, snapshot.attendanceExempt, if (live) m.end - minute else 0,
                color = ui.look.courseColors[slot.course.courseCode]?.let { Color(it) },
                onOpen = { nav.go(Route.ClassPage(slot.course.courseCode, date.toString(), m.start)) },
                onHold = { renaming = slot.course.courseCode },
            )
            // A gap of half an hour or more before the next class.
            classes.getOrNull(i + 1)?.let { next ->
                val gap = next.meeting.start - m.end
                if (gap >= 30) {
                    val friends = ui.friends.filterNot { it.plan }
                    val count = remember(friends, date, m, gap) { me.larpvit.data.breakMatches(friends, m.day, m.end, m.end + gap).size }
                    FreeRow(m.end, gap, if (friends.isEmpty()) "Find a friend" else "$count friends · 30 min+") {
                        nav.go(Route.FreeGap(date.toEpochDay(), m.end, next.meeting.start))
                    }
                }
            }
        }
    }
    renaming?.let { RenameSheet(it) { renaming = null } }
}

/** One class in the day: struck through when it's over, the accent block while it's on. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ClassRow(slot: ClassSlot, live: Boolean, done: Boolean, upcoming: Boolean, notes: Int, exempt: Boolean, minutesLeft: Int, color: Color?, onOpen: () -> Unit, onHold: () -> Unit) {
    val inks = LocalInks.current
    val m = slot.meeting
    val type = if (slot.isLab) "Lab" else "Theory"
    val att = slot.attendance
    val timeWidth = with(androidx.compose.ui.platform.LocalDensity.current) { 17.sp.toDp() * 3.1f }
    val risk = !exempt && att != null && att.atRisk
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = (timeWidth + 9.dp).toPx()
                drawLine(inks.rule, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                if (live || upcoming || color != null) {
                    val center = Offset(x, 21.dp.toPx())
                    drawCircle(color ?: inks.a, 5.dp.toPx(), center)
                    if (!live) drawCircle(inks.paper, 3.dp.toPx(), center)
                }
            }
            .feltCombinedClickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, role = Role.Button, onLongClick = onHold, onClick = onOpen)
            .drawBehind { drawRect(inks.rule, Offset(0f, size.height - 1.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
            .semantics(mergeDescendants = true) {
                contentDescription = "${slot.course.courseName}, ${clock(m.start)} to ${clock(m.end)}, ${slot.course.venue}, $type" +
                    (if (live) ", on now, $minutesLeft minutes left" else if (done) ", over" else "") +
                    (att?.let { ", ${it.spoken}" } ?: "") + (if (notes > 0) ", $notes kept" else "")
            }
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(19.dp),
    ) {
        Column(Modifier.width(timeWidth)) {
            Figure(clock(m.start), 17.sp, color = if (live) inks.a else if (done) inks.muted else inks.text)
            Mono(clock(m.end), Modifier.padding(top = 3.dp))
        }
        if (live) {
            me.larpvit.design.AccentBlock(Modifier.weight(1f), onClick = onOpen, onLongClick = onHold) {
                Mono("Now · $minutesLeft min left")
                Spacer(Modifier.height(4.dp))
                Words(slot.course.courseName, size = 16.sp, bold = true, maxLines = 2)
                Words(listOf(slot.course.venue, type).filter { it.isNotBlank() }.joinToString(" · "), size = 12.sp, maxLines = 1)
            }
        } else {
            Column(Modifier.weight(1f)) {
                BasicText(
                    slot.course.courseName,
                    style = RisoType.body.copy(
                        fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = if (done) inks.muted else inks.text,
                        textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    ),
                    maxLines = 2,
                )
                Spacer(Modifier.height(2.dp))
                if (risk && !done) {
                    Row {
                        Words("${att!!.shown} · don't miss", size = 12.sp, bold = true, color = inks.a)
                        Words(" · " + listOf(slot.course.venue, type).filter { it.isNotBlank() }.joinToString(" · "), size = 12.sp, color = inks.muted, maxLines = 1)
                    }
                } else {
                    Words(
                        listOfNotNull(slot.course.venue.ifBlank { null }, type, att?.shown.takeIf { !done }).joinToString(" · "),
                        size = 12.sp, color = inks.muted, maxLines = 1,
                    )
                }
            }
        }
        if (notes > 0) {
            Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                me.larpvit.design.IconGlyph(me.larpvit.design.RisoIcon.Note, inks.muted, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Mono("$notes")
            }
        }
    }
}

/** A free stretch between classes, on a dashed rule. */
@Composable
private fun FreeRow(from: Int, minutes: Int, hint: String, onFind: () -> Unit) {
    val timeWidth = with(androidx.compose.ui.platform.LocalDensity.current) { 17.sp.toDp() * 3.1f }
    val inks = LocalInks.current
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = (timeWidth + 9.dp).toPx()
                drawLine(inks.rule, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                drawLine(inks.rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            }
            .feltClickable(role = Role.Button, onClick = onFind)
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(19.dp),
    ) {
        Mono(clock(from), Modifier.width(timeWidth).padding(top = 1.dp))
        val length = if (minutes >= 60) "${minutes / 60}h" + if (minutes % 60 > 0) " ${minutes % 60}m" else "" else "$minutes min"
        Mono("$length free · $hint →", color = inks.a, maxLines = 2)
    }
}

/**
 * This week's dates side by side, each class a block at its real time; at-risk courses
 * print in ink A. A day on another weekday's order says so under its name ("as Wed").
 * A line marks now in today's column. Tapping a block shows its room, course and time.
 */
@Composable
private fun WeekGrid(
    week: Map<Int, List<ClassSlot>>,
    calendar: AcademicCalendar?,
    dates: List<LocalDate>,
    todayDate: LocalDate,
    minute: Int,
    exempt: Boolean,
    colors: Map<String, Int>,
    onDay: (Int) -> Unit,
) {
    val inks = LocalInks.current
    val byDate = dates.associateWith { classesOn(week, it, calendar) }
    val all = byDate.values.flatten()
    if (all.isEmpty()) {
        InkText("No classes this week.")
        return
    }
    var detail by remember { mutableStateOf<Pair<LocalDate, ClassSlot>?>(null) }
    detail?.let { (day, slot) ->
        PaperSheet({ detail = null }) {
            Figure(slot.course.courseName, 23.sp, maxLines = 3)
            InkText("$day · ${clock(slot.meeting.start)} – ${clock(slot.meeting.end)}")
            InkText(slot.course.venue)
            me.larpvit.design.InkButton("View day", { detail = null; onDay(day.dayOfWeek.value) })
        }
    }
    if (!exempt && all.any { it.attendance?.atRisk == true }) Mono("!  Attendance below 75%", color = inks.a)
    val startH = all.minOf { it.meeting.start } / 60
    val endH = (all.maxOf { it.meeting.end } + 59) / 60
    val hour = 54.dp
    // Each date's order when it isn't its own weekday's; the header grows a line for it.
    val swapped = dates.associateWith { date ->
        calendar?.takeIf { it.day(date)?.instructional == true }?.timetableDay(date)?.takeIf { it != date.dayOfWeek.value }
    }
    val head = if (swapped.values.any { it != null }) 38.dp else 24.dp
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.width(30.dp)) {
            Spacer(Modifier.height(head))
            for (h in startH until endH) Box(Modifier.height(hour)) { InkText("%02d".format(h), style = RisoType.small) }
        }
        dates.forEach { date ->
            val today = date == todayDate
            Column(Modifier.weight(1f)) {
                Column(Modifier.fillMaxWidth().height(head), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    InkText(date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), label = true)
                    swapped[date]?.let {
                        BasicText(
                            "as " + DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                            style = RisoType.small.copy(color = inks.a, fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(hour * (endH - startH))
                        .background(if (today) inks.b.copy(alpha = 0.07f) else Color.Transparent),
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        val hp = hour.toPx()
                        for (i in 0..(endH - startH)) drawLine(inks.rule, Offset(0f, i * hp), Offset(size.width, i * hp), 1.dp.toPx())
                        if (today && minute in startH * 60..endH * 60) {
                            val y = (minute - startH * 60) / 60f * hp
                            drawLine(inks.a, Offset(0f, y), Offset(size.width, y), 2.5.dp.toPx())
                        }
                    }
                    byDate.getValue(date).forEach { slot ->
                        val m = slot.meeting
                        val custom = colors[slot.course.courseCode]?.let { Color(it) }
                        val foreground = if (custom == null) inks.paper else Color.White
                        val risk = slot.attendance?.atRisk == true && !exempt
                        Box(
                            Modifier
                                .padding(top = hour * ((m.start - startH * 60) / 60f))
                                .padding(horizontal = 2.dp)
                                .fillMaxWidth()
                                .height(hour * ((m.end - m.start) / 60f))
                                .clip(RoundedCornerShape(4.dp))
                                .background(custom ?: if (risk) inks.a else inks.b)
                                .feltClickable(role = Role.Button) { detail = date to slot }
                                .padding(3.dp),
                        ) {
                            Column {
                                BasicText((if (risk) "!" else "") + courseInitials(slot.course.courseName), style = RisoType.small.copy(color = foreground, fontSize = 11.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                                BasicText(slot.course.venue, style = RisoType.small.copy(color = foreground, fontSize = 9.sp), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "Problem Solving using Python" → "PSP"; short names stay as they are. */
internal fun courseInitials(name: String): String {
    val words = name.split(' ', '-').filter { it.isNotBlank() && it.lowercase() !in setOf("using", "and", "of", "the", "for", "in", "to", "with") }
    return if (words.size <= 1) name.take(6) else words.take(4).joinToString("") { it.first().uppercase() }
}
