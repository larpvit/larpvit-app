package me.larpvit.ui

import me.larpvit.design.feltClickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.AcademicCalendar
import me.larpvit.data.LeaveVerdict
import me.larpvit.data.Snapshot
import me.larpvit.data.UiState
import me.larpvit.data.afterLeave
import me.larpvit.data.atRisk
import me.larpvit.data.classesOn
import me.larpvit.data.clock
import me.larpvit.data.dayNote
import me.larpvit.data.effectiveCalendar
import me.larpvit.data.percent
import me.larpvit.data.figure
import me.larpvit.data.spoken
import me.larpvit.data.shown
import me.larpvit.data.weekOf
import me.larpvit.design.Caption
import me.larpvit.design.Figure
import me.larpvit.design.HeavyRule
import me.larpvit.design.IconBox
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.RuledRow
import me.larpvit.design.Tile
import me.larpvit.design.TileShape
import me.larpvit.design.Words
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Short = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/**
 * The semester, month by month. A day opens to its classes and the points kept on it;
 * "If I skip" turns the months into a what-if: tap days off and see each course move.
 */
@Composable
internal fun CalendarView(state: UiState, snapshot: Snapshot, now: LocalDateTime) {
    val inks = LocalInks.current
    val repo = LocalRepo.current
    val cal = remember(snapshot) { snapshot.effectiveCalendar() }
    val week = remember(snapshot) { weekOf(snapshot) }
    val today = now.toLocalDate()
    val book by repo.points.book.collectAsState()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var skipping by rememberSaveable { mutableStateOf(false) }
    val plan = rememberSubjectLeave()

    if (cal == null || cal.days.isEmpty()) {
        Spacer(Modifier.height(10.dp))
        Words("No calendar from VTOP yet.", color = inks.muted)
        return
    }
    val kept = remember(book) {
        (book.livePoints.map { it.date } + book.liveFiles.map { it.date }).groupingBy { it }.eachCount()
    }
    val exams = remember(cal) { cal.examWindows() }
    val nextExam = exams.firstOrNull { !today.isAfter(it.third) }

    // The next exam, when there is one; days left are already in the line above.
    if (nextExam != null) {
        val days = nextExam.second.toEpochDay() - today.toEpochDay()
        Tile(Modifier.fillMaxWidth(), dots = inks.second, dotsAlpha = 0.7f, description = "${nextExam.first} in $days days") {
            Row(verticalAlignment = Alignment.Bottom) {
                Figure(if (days <= 0) "On" else "${days}d", 30.sp, color = if (days in 0..14) inks.a else inks.text)
                Spacer(Modifier.width(10.dp))
                Mono("To ${nextExam.first} · ${nextExam.second.format(Short)}", Modifier.padding(bottom = 4.dp))
            }
        }
    }

    val eligible: (LocalDate) -> Boolean = if (skipping) plan.selector(snapshot, now) else { _ -> true }
    AnimatedVisibility(skipping, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        SkipPanel(snapshot, plan, now, onClear = { plan.clear() }) {
            skipping = false
            plan.clear()
        }
    }

    // One month at a time, opening on this one: arrows or a swipe for the others.
    val months = remember(cal) { cal.days.groupBy { YearMonth.from(it.date) }.toSortedMap() }
    val first = months.firstKey()
    val last = months.lastKey()
    val thisMonth = YearMonth.from(today).let { if (it < first) first else if (it > last) last else it }
    var shownText by rememberSaveable { mutableStateOf(thisMonth.toString()) }
    val shown = YearMonth.parse(shownText)
    fun go(by: Long) {
        val next = shown.plusMonths(by)
        if (next >= first && next <= last) shownText = next.toString()
    }
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBox(RisoIcon.Back, "Previous month", { go(-1) }, tint = if (shown > first) inks.text else inks.rule)
        Column(
            Modifier.weight(1f).feltClickable(role = Role.Button) { shownText = thisMonth.toString() }
                .semantics { contentDescription = shown.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)) + if (shown != thisMonth) ". Back to this month" else "" },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Words(shown.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)), size = 22.sp, bold = true)
            Mono(if (shown == thisMonth) "${shown.year} · this month" else "${shown.year} · back to now", color = if (shown == thisMonth) inks.muted else inks.a)
        }
        IconBox(RisoIcon.Next, "Next month", { go(1) }, tint = if (shown < last) inks.text else inks.rule)
    }
    var drag by remember { mutableStateOf(0f) }
    androidx.compose.animation.AnimatedContent(
        shown,
        Modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    if (drag < -60f) go(1) else if (drag > 60f) go(-1)
                    drag = 0f
                },
                onDragCancel = { drag = 0f },
            ) { _, dx -> drag += dx }
        },
        transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (androidx.compose.animation.slideInHorizontally { it * dir / 3 } + fadeIn()) togetherWith
                (androidx.compose.animation.slideOutHorizontally { -it * dir / 3 } + fadeOut())
        },
        label = "month",
    ) { month ->
        Column {
            MonthGrid(
                cal, month, months[month].orEmpty().associateBy { it.date }, today, kept, skipping, plan.days.filter { eligible(it) && plan.selected(it) }.map { it.toString() }.toSet(),
                hasClasses = { eligible(it) && classesOn(week, it, cal).isNotEmpty() },
            ) { date ->
                if (skipping) {
                    if (!date.isBefore(today) && eligible(date) && classesOn(week, date, cal).isNotEmpty()) plan.toggle(date)
                } else {
                    open = date.toString()
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Legend()

    if (exams.isNotEmpty() && !skipping) {
        Spacer(Modifier.height(18.dp))
        Mono("Exams")
        Spacer(Modifier.height(4.dp))
        HeavyRule()
        exams.forEach { (type, from, to) ->
            val days = from.toEpochDay() - today.toEpochDay()
            val done = today.isAfter(to)
            RuledRow(padding = 10.dp, onClick = { shownText = YearMonth.from(from).toString() }, description = "$type, ${from.format(Short)}" + if (from != to) " to ${to.format(Short)}" else "") {
                Words(type, Modifier.weight(1f), bold = true, color = if (done) inks.muted else inks.text)
                Mono(if (from == to) from.format(Short) else "${from.format(Short)} – ${to.format(Short)}")
                Spacer(Modifier.width(12.dp))
                Mono(
                    when {
                        done -> "Done"
                        days <= 0 -> "Now"
                        else -> "${days}d"
                    },
                    Modifier.width(40.dp), align = TextAlign.End, color = if (!done && days in 0..14) inks.a else inks.muted,
                )
            }
        }
    }
    Spacer(Modifier.height(10.dp))

    open?.let { iso ->
        DaySheet(state, snapshot, cal, LocalDate.parse(iso), now, onDismiss = { open = null }) {
            plan.picks = listOf(iso)
            skipping = true
            open = null
        }
    }
}

@Composable
private fun Legend() {
    val inks = LocalInks.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        @Composable
        fun key(label: String, swatch: Modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(swatch.size(10.dp))
                Spacer(Modifier.width(5.dp))
                Mono(label)
            }
        }
        key("Classes", Modifier.background(inks.surface).border(1.dp, inks.rule))
        key("Exam", Modifier.background(inks.raised).border(1.dp, inks.muted))
        key("Off", Modifier.drawBehind { drawRect(inks.muted, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 2f)))) })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(inks.a))
            Spacer(Modifier.width(5.dp))
            Mono("Kept")
        }
    }
}

@Composable
private fun MonthGrid(
    cal: AcademicCalendar,
    month: YearMonth,
    byDate: Map<LocalDate, me.larpvit.data.CalDay>,
    today: LocalDate,
    kept: Map<String, Int>,
    skipping: Boolean,
    skipped: Set<String>,
    hasClasses: (LocalDate) -> Boolean,
    onDay: (LocalDate) -> Unit,
) {
    val inks = LocalInks.current
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth()) {
        listOf("M", "T", "W", "T", "F", "S", "S").forEach {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Mono(it) }
        }
    }
    Spacer(Modifier.height(4.dp))
    val lead = month.atDay(1).dayOfWeek.value - 1
    val cells = lead + month.lengthOfMonth()
    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
    for (row in 0 until (cells + 6) / 7) {
        Row(Modifier.fillMaxWidth()) {
            for (col in 0 until 7) {
                val n = row * 7 + col - lead + 1
                Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp)) {
                    if (n !in 1..month.lengthOfMonth()) return@Box
                    val date = month.atDay(n)
                    val d = byDate[date]
                    val iso = date.toString()
                    val off = d != null && !d.instructional && !d.exam
                    val isSkipped = skipping && iso in skipped
                    val past = date.isBefore(today)
                    val fill by animateColorAsState(
                        when {
                            isSkipped -> inks.a
                            d?.exam == true -> inks.raised
                            d?.instructional == true -> inks.surface
                            else -> Color.Transparent
                        },
                        label = "day",
                    )
                    val ink = when {
                        isSkipped -> inks.on
                        past || off || d == null -> inks.muted
                        else -> inks.text
                    }
                    val canSkip = skipping && !past && hasClasses(date)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(TileShape)
                            .background(fill)
                            .then(
                                when {
                                    date == today -> Modifier.border(2.dp, inks.text, TileShape)
                                    off -> Modifier.drawBehind {
                                        drawRoundRect(inks.rule, style = Stroke(1.dp.toPx(), pathEffect = dash), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
                                    }
                                    d?.exam == true -> Modifier.border(1.dp, inks.muted, TileShape)
                                    d?.instructional == true -> Modifier.border(1.dp, inks.rule, TileShape)
                                    else -> Modifier
                                },
                            )
                            .then(if (skipping && !canSkip && !isSkipped) Modifier.background(inks.paper.copy(alpha = 0.55f)) else Modifier)
                            .feltClickable(role = Role.Button) { onDay(date) }
                            .semantics {
                                contentDescription = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)) +
                                    (d?.let { if (it.instructional) "" else ", ${it.type}" } ?: "") +
                                    (kept[iso]?.let { ", $it kept" } ?: "") + (if (isSkipped) ", skipped" else "")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Words("$n", size = 14.sp, bold = d?.instructional == true || d?.exam == true, color = ink)
                            val order = d?.takeIf { it.instructional && it.dayOrder in 1..7 && it.dayOrder != date.dayOfWeek.value }?.dayOrder
                            if (order != null) Mono(java.time.DayOfWeek.of(order).getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH).take(2), color = if (isSkipped) inks.on else inks.a)
                            else if (d?.exam == true) Mono(d.type.take(4), color = ink)
                        }
                        if ((kept[iso] ?: 0) > 0) {
                            Box(Modifier.align(Alignment.TopEnd).offset((-4).dp, 4.dp).size(5.dp).clip(CircleShape).background(if (isSkipped) inks.on else inks.a))
                        }
                    }
                }
            }
        }
    }
    val runs = remember(byDate) { noteRuns(byDate.values.mapNotNull { d -> d.note?.let { d.date to it } }) }
    if (runs.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        runs.forEach { (from, to, note) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Mono(if (from == to) "${from.dayOfMonth}" else "${from.dayOfMonth}–${to.dayOfMonth}", Modifier.width(64.dp), color = LocalInks.current.a)
                Words(note, size = 13.sp, maxLines = 1)
            }
        }
    }
}

/** Days in a row with the same note fold into one line: 20 to 31 Winter Vacation is one run, not twelve. */
internal fun noteRuns(notes: List<Pair<LocalDate, String>>): List<Triple<LocalDate, LocalDate, String>> {
    val out = mutableListOf<Triple<LocalDate, LocalDate, String>>()
    notes.sortedBy { it.first }.forEach { (date, note) ->
        val last = out.lastOrNull()
        if (last != null && last.third == note && last.second.plusDays(1) == date) out[out.size - 1] = last.copy(second = date)
        else out += Triple(date, date, note)
    }
    return out
}

/** The what-if: every course a skipped day touches, now and after. */
@Composable
private fun SkipPanel(snapshot: Snapshot, plan: SubjectLeave, now: LocalDateTime, onClear: () -> Unit, onDone: () -> Unit) {
    val inks = LocalInks.current
    val days = plan.days
    val impacts = remember(snapshot, plan.picks, now.toLocalDate(), now.hour, now.minute) { snapshot.afterLeave(plan.common, now, plan.exceptions).filter { it.missed > 0 } }
    Spacer(Modifier.height(10.dp))
    Tile(Modifier.fillMaxWidth(), border = true, contentPadding = PaddingValues(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Mono("If I skip", color = inks.a)
                Words(if (days.isEmpty()) "Tap days" else "${days.size} day${if (days.size == 1) "" else "s"}", size = 18.sp, bold = true)
            }
            if (days.isNotEmpty()) IconBox(RisoIcon.Trash, "Clear days", onClear)
            Spacer(Modifier.width(6.dp))
            IconBox(RisoIcon.Close, "Done", onDone)
        }
        if (impacts.isNotEmpty()) Spacer(Modifier.height(6.dp))
        impacts.forEach { i ->
            val low = !snapshot.attendanceExempt && i.after.atRisk
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp, horizontal = 0.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Words(i.row.courseName, size = 14.sp, bold = true, maxLines = 1)
                    Caption(
                        (if (me.larpvit.data.isLabType(i.row.classType)) "Lab" else "Theory") + " · −${i.missed}" + (if (i.between > 0) " · +${i.between} before" else "") + when (i.verdict) {
                            LeaveVerdict.OutOfReach -> " · can't climb back"
                            LeaveVerdict.Recoverable -> " · can climb back"
                            else -> ""
                        },
                        maxLines = 1, color = if (i.verdict == LeaveVerdict.OutOfReach) inks.a else Color.Unspecified,
                    )
                }
                Figure(i.row.figure, 16.sp, color = inks.muted)
                Mono("  →  ")
                Figure("${i.after.shown}", 20.sp, color = if (low) inks.a else inks.text)
            }
        }
    }
}

/** A day opened: what it is, its classes, what you kept on it, and the way into "If I skip". */
@Composable
private fun DaySheet(state: UiState, snapshot: Snapshot, cal: AcademicCalendar, date: LocalDate, now: LocalDateTime, onDismiss: () -> Unit, onSkip: () -> Unit) {
    val inks = LocalInks.current
    val nav = LocalNav.current
    val repo = LocalRepo.current
    val book by repo.points.book.collectAsState()
    val week = remember(snapshot) { weekOf(snapshot) }
    val classes = remember(snapshot, date) { classesOn(week, date, cal) }
    val points = book.livePoints.filter { it.date == date.toString() }.sortedBy { it.start }
    val files = book.liveFiles.filter { it.date == date.toString() }
    val d = cal.day(date)
    val today = now.toLocalDate()
    PaperSheet(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Figure("${date.dayOfMonth}", 52.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Mono(date.format(DateTimeFormatter.ofPattern("EEEE · MMMM", Locale.ENGLISH)))
                val what = listOfNotNull(
                    d?.takeIf { !it.instructional }?.type,
                    cal.dayNote(date),
                    d?.note?.takeIf { it != cal.dayNote(date) },
                ).distinct().joinToString(" · ")
                if (what.isNotBlank()) Words(what, size = 14.sp, bold = true, color = inks.a, maxLines = 2)
                else if (date == today) Words("Today", size = 14.sp, bold = true)
            }
            IconBox(RisoIcon.Close, "Close", onDismiss)
        }
        Spacer(Modifier.height(12.dp))
        HeavyRule()
        if (classes.isEmpty() && points.isEmpty() && files.isEmpty()) {
            Spacer(Modifier.height(18.dp))
            Mono("No classes", Modifier.fillMaxWidth(), align = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
        }
        classes.forEach { slot ->
            val m = slot.meeting
            val att = slot.attendance
            val risk = att != null && att.atRisk && !snapshot.attendanceExempt
            val count = book.count(slot.course.courseCode, date.toString(), m.start)
            RuledRow(
                padding = 11.dp,
                onClick = {
                    onDismiss()
                    nav.go(Route.ClassPage(slot.course.courseCode, date.toString(), m.start))
                },
                description = "${slot.course.courseName}, ${clock(m.start)}, ${slot.course.venue}" + (att?.let { ", ${it.spoken}" } ?: ""),
            ) {
                Figure(clock(m.start), 16.sp, Modifier.width(56.dp), color = if (date.isBefore(today)) inks.muted else inks.text)
                Column(Modifier.weight(1f)) {
                    Words(slot.course.courseName, size = 15.sp, bold = true, maxLines = 1)
                    Caption(listOf(slot.course.venue, if (slot.isLab) "Lab" else "Theory").filter { it.isNotBlank() }.joinToString(" · ") + if (count > 0) " · $count kept" else "", maxLines = 1)
                }
                att?.let { Figure("${it.shown}", 16.sp, color = if (risk) inks.a else inks.muted) }
            }
        }
        if (points.isNotEmpty() || files.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Mono("Kept")
            points.forEach { p ->
                RuledRow(
                    padding = 10.dp,
                    onClick = {
                        onDismiss()
                        nav.go(Route.ClassPage(p.course, p.date, p.start))
                    },
                    description = "${snapshot.courseTitle(p.course)}: ${p.text}",
                ) {
                    Mono(state.chipCode(snapshot, p.course), Modifier.width(56.dp), color = inks.a)
                    Words(
                        p.text, Modifier.weight(1f), size = 14.sp, maxLines = 2,
                        color = if (p.done) inks.muted else inks.text,
                    )
                    if (p.remindAt != null) me.larpvit.design.IconGlyph(RisoIcon.Bell, inks.muted, Modifier.size(16.dp))
                }
            }
            if (files.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Caption(filesText(files))
            }
        }
        if (!date.isBefore(today) && classes.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            InkButton("If I skip this day", onSkip, fillWidth = true, accent = true, modifier = Modifier.fillMaxWidth())
        }
    }
}
