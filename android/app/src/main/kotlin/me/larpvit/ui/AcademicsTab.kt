package me.larpvit.ui

import me.larpvit.data.key

import me.larpvit.data.shown

import me.larpvit.data.effectiveCalendar

import me.larpvit.design.Segments
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import me.larpvit.design.feltClickable
import androidx.compose.foundation.layout.defaultMinSize
import me.larpvit.design.RuledRow
import me.larpvit.design.HeavyRule
import me.larpvit.design.Words
import me.larpvit.design.TileShape
import me.larpvit.design.Caption
import me.larpvit.design.Figure
import me.larpvit.design.Tile
import me.larpvit.design.Mono
import me.larpvit.design.InkButton
import androidx.compose.runtime.mutableStateOf
import me.larpvit.data.isLabType
import androidx.compose.foundation.background
import me.larpvit.design.RisoIcon
import me.larpvit.design.IconGlyph
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import me.larpvit.data.facultyKey
import android.net.Uri
import java.time.ZoneId
import java.time.LocalTime
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import android.provider.CalendarContract
import android.content.Intent
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.togetherWith
import me.larpvit.design.printIn
import me.larpvit.data.GradePoints
import me.larpvit.data.Snapshot
import me.larpvit.data.neededAverage
import me.larpvit.data.projectCgpa
import me.larpvit.design.HalftoneBar
import me.larpvit.data.vtopDate
import me.larpvit.data.gradedCourses
import me.larpvit.data.mergedByCourse
import me.larpvit.design.Heading
import me.larpvit.design.InkCard
import me.larpvit.design.InkChip
import me.larpvit.design.InkText
import me.larpvit.design.LocalInks
import me.larpvit.design.RisoType
import me.larpvit.design.Rule
import me.larpvit.vtop.Assignment
import me.larpvit.vtop.CourseMarks
import me.larpvit.vtop.Exam
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Marks, assignments, exams, grades, materials and faculty for the selected semester, one segment at a time. */
@Composable
internal fun AcademicsTab(snapshot: Snapshot) {
    var segment by rememberSaveable { mutableIntStateOf(0) }
    // A shortcut on Home can ask for a section.
    val repo = LocalRepo.current
    val focus by repo.academicsFocus.collectAsState()
    androidx.compose.runtime.LaunchedEffect(focus) {
        focus?.let { segment = it; repo.academicsFocus.value = null }
    }
    val motion = me.larpvit.design.rememberMotionEnabled()
    val state by repo.state.collectAsState()
    val today = java.time.LocalDate.now()
    val open = snapshot.assignments.sumOf { c -> c.items.count { a -> a.canUpload && !a.hasSubmission && (a.dueDay()?.let { !it.isBefore(today) } ?: false) } }
    val scenario = remember(snapshot) { GradeScenario(snapshot) }
    val showProjection = segment == StudyTab.Grades && scenario.courses.isNotEmpty()
    val body: @Composable () -> Unit = {
        TabColumn {
            TabTitle("Study")
            Spacer(Modifier.height(14.dp))
            val haptics = me.larpvit.design.rememberHaptics()
            SegmentBar(StudySegments, segment, mapOf(StudyTab.Tasks to open)) {
                if (it != segment) haptics.tick()
                segment = it
            }
            Spacer(Modifier.height(14.dp))
            androidx.compose.animation.AnimatedContent(
                segment,
                transitionSpec = {
                    if (!motion) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    else androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))
                },
                label = "segment",
            ) { s ->
                Column {
                    when (s) {
                        StudyTab.Notes -> NotesPane(state, snapshot)
                        StudyTab.Marks -> MarksSegment(snapshot)
                        StudyTab.Tasks -> AssignmentsSegment(snapshot)
                        StudyTab.Exams -> ExamsSegment(snapshot)
                        StudyTab.Grades -> GradesSegment(snapshot, scenario)
                        StudyTab.Files -> MaterialsSegment(snapshot)
                        else -> FacultySegment(snapshot)
                    }
                }
            }
        }
    }
    if (showProjection) WithSummary({ Projection(snapshot, scenario) }, body) else body()
}

// ---- marks -------------------------------------------------------------------------

@Composable
private fun MarksSegment(snapshot: Snapshot) {
    if (snapshot.marks.isEmpty()) {
        InkText("No marks for ${snapshot.semester.name} yet.")
        return
    }
    // Courses with marks first, then the rest, each group in VTOP's order.
    val courses = snapshot.marks.sortedBy { it.items.none { m -> m.weighted != null } }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val nav = LocalNav.current
        courses.forEach {
            CourseMarksCard(it)
            LinkRow("Course overview", it.courseCode) { nav.go(Route.Overview(it.courseCode)) }
        }
    }
}

@Composable
private fun CourseMarksCard(course: CourseMarks) {
    val inks = LocalInks.current
    val counted = course.items.filter { it.weighted != null && it.weightage != null }
    val got = counted.sumOf { it.weighted!! }
    val outOf = counted.sumOf { it.weightage!! }
    InkCard(Modifier.fillMaxWidth(), kind = me.larpvit.design.Kind.Exams, plateOffset = 4.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                InkText(course.courseName, style = RisoType.title, maxLines = 2)
                InkText("${course.courseCode} · ${course.courseType}", style = RisoType.small, maxLines = 1)
            }
            if (counted.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Heading(fmt(got), 30.sp)
                    InkText("of ${fmt(outOf)}", style = RisoType.small)
                }
            }
        }
        if (course.items.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            InkText("Nothing marked yet.", style = RisoType.small)
            return@InkCard
        }
        Spacer(Modifier.height(12.dp))
        Rule()
        course.items.forEach { m ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    InkText(m.title, style = RisoType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
                    val note = listOf(m.status.takeIf { it.isNotBlank() && !it.equals("Present", true) }, m.remark.ifBlank { null })
                        .filterNotNull().joinToString(" · ")
                    if (note.isNotEmpty()) InkText(note, style = RisoType.small)
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    InkText(
                        if (m.scored == null) "–" else "${fmt(m.scored!!)}/${m.max?.let(::fmt) ?: "?"}",
                        style = RisoType.body.copy(fontWeight = FontWeight.SemiBold),
                    )
                    if (m.weightage != null) {
                        InkText("Counts for ${m.weighted?.let(::fmt) ?: "–"} of ${fmt(m.weightage!!)}", style = RisoType.small)
                    }
                }
            }
        }
    }
}

// ---- assignments -------------------------------------------------------------------

internal fun Assignment.dueDay(): LocalDate? = vtopDate(due)

@Composable
private fun AssignmentsSegment(snapshot: Snapshot) {
    val courses = snapshot.assignments.filter { it.items.isNotEmpty() }
    // Photograph pages into one PDF, then pick which assignment it goes to.
    val repo = LocalRepo.current
    InkButton("Scan to PDF", { repo.scanner.open(me.larpvit.scan.ScanTarget()) }, quiet = true, fillWidth = true, modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp))
    MoodleLink(snapshot)
    if (courses.isEmpty()) {
        InkText("No assignments for ${snapshot.semester.name} yet.")
        return
    }
    val today = LocalDate.now()
    var byCourse by remember { mutableStateOf(false) }
    Segments(listOf("Due date", "Course"), if (byCourse) 1 else 0, { byCourse = it == 1 })
    Spacer(Modifier.height(12.dp))
    if (!byCourse) {
        val nav = LocalNav.current
        var expanded by rememberSaveable { mutableStateOf(false) }
        val tasks = courses.flatMap { c -> c.items.mapIndexed { i, a -> Triple(c, i, a) } }
            .sortedBy { it.third.dueDay() ?: LocalDate.MAX }
        val (submitted, pending) = tasks.partition { it.third.hasSubmission }
        @Composable fun TaskRow(entry: Triple<me.larpvit.vtop.CourseAssignments, Int, Assignment>) {
            val (c, i, a) = entry
            val route = Route.Assignment(c.classId, a.routeCode(i))
            Row(Modifier.fillMaxWidth().sharedCard(route.sharedKey)
                .feltClickable(role = Role.Button) { nav.go(route) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Words(a.title, bold = true, size = 16.sp)
                    Caption(c.courseName + " · " + c.courseType)
                    val due = a.dueDay()?.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
                    Mono(listOfNotNull(due?.let { "Due $it" }, a.weightage?.let { "${fmt(it)}%" },
                        "Paper".takeIf { a.hasQuestion }, "Upload open".takeIf { a.canUpload && !a.hasSubmission }).joinToString(" · "), maxLines = 2)
                }
                AssignmentChip(a, today)
            }
            Rule()
        }
        pending.forEach { TaskRow(it) }
        if (submitted.isNotEmpty()) {
            LinkRow("Submitted (${submitted.size})", if (expanded) "Hide" else "Show") { expanded = !expanded }
            if (expanded) submitted.forEach { TaskRow(it) }
        }
        return
    }
    // Courses with something still to hand in come first, soonest due first.
    val ordered = courses.sortedWith(
        compareBy(nullsLast()) { c ->
            c.items.filter { it.updated == null }.mapNotNull { it.dueDay() }.filter { !it.isBefore(today) }.minOrNull()
        },
    )
    val nav = LocalNav.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ordered.forEachIndexed { ci, c ->
            InkCard(Modifier.fillMaxWidth().printIn(ci), kind = me.larpvit.design.Kind.Assignments, plateOffset = 4.dp) {
                InkText(c.courseName, style = RisoType.title, maxLines = 2)
                InkText("${c.courseCode} · ${c.courseType}", style = RisoType.small, maxLines = 1)
                Spacer(Modifier.height(10.dp))
                Rule()
                c.items.forEachIndexed { i, a ->
                    // Each assignment opens its own screen (downloads, upload), growing out of its row.
                    val route = Route.Assignment(c.classId, a.routeCode(i))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .sharedCard(route.sharedKey)
                            .feltClickable(role = androidx.compose.ui.semantics.Role.Button) { nav.go(route) }
                            .padding(top = 10.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            InkText(a.title, style = RisoType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
                            val bits = listOfNotNull(
                                a.dueDay()?.let { "Due ${it.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))}" },
                                a.weightage?.let { "${fmt(it)}%" },
                                "question paper".takeIf { a.hasQuestion },
                                "upload open".takeIf { a.canUpload && a.updated == null },
                            )
                            if (bits.isNotEmpty()) InkText(bits.joinToString(" · "), style = RisoType.small)
                        }
                        Spacer(Modifier.width(10.dp))
                        AssignmentChip(a, today)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AssignmentChip(a: Assignment, today: LocalDate) {
    val day = a.dueDay()
    val days = day?.let { ChronoUnit.DAYS.between(today, it).toInt() }
    when {
        a.updated != null -> InkChip("Submitted")
        days == null -> InkChip("No date")
        days < 0 -> InkChip("Overdue", solid = true)
        days == 0 -> InkChip("Today", solid = true)
        days == 1 -> InkChip("Tomorrow", solid = true)
        else -> InkChip("$days days", solid = days <= 7)
    }
}

// ---- exams -------------------------------------------------------------------------

internal fun Exam.day(): LocalDate? = vtopDate(date)

@Composable
private fun ExamsSegment(snapshot: Snapshot) {
    val exams = snapshot.exams
    if (exams.isEmpty()) {
        Mono("No exams scheduled yet")
        return
    }
    val nav = LocalNav.current
    val repo = LocalRepo.current
    val inks = LocalInks.current
    val book by repo.points.book.collectAsState()
    val now = currentMinute()
    val today = now.toLocalDate()
    val dated = exams.mapNotNull { e -> e.day()?.let { e to it } }
    val (done, upcoming) = dated.partition { it.second.isBefore(today) }.let { (d, u) -> d.sortedByDescending { it.second } to u.sortedBy { it.second } }

    // What an exam covers: this course since its last exam.
    fun cover(e: Exam, day: LocalDate): Route.Revision {
        val before = dated.filter { it.first.courseCode == e.courseCode && it.second.isBefore(day) }.maxByOrNull { it.second }
        return Route.Revision(e.courseCode, before?.second?.plusDays(1)?.toString().orEmpty(), day.toString(), before?.first?.type.orEmpty())
    }
    fun counts(r: Route.Revision): Pair<Int, Int> {
        val from = r.from.ifBlank { null }
        fun inside(course: String, date: String) = course == r.code && (from == null || date >= from) && date <= r.until
        return book.livePoints.count { inside(it.course, it.date) } to book.liveFiles.count { inside(it.course, it.date) }
    }

    upcoming.firstOrNull()?.let { (e, day) ->
        val days = ChronoUnit.DAYS.between(today, day).toInt()
        val r = cover(e, day)
        val (points, files) = counts(r)
        Tile(
            Modifier.fillMaxWidth(), fill = inks.raised, border = false,
            description = "${e.type.ifBlank { "Exam" }}, ${e.courseName}, in $days days",
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Mono("${e.type.ifBlank { "Exam" }} · " + when (days) { 0 -> "today"; 1 -> "tomorrow"; else -> "in $days days" }, color = inks.a)
                    Spacer(Modifier.height(8.dp))
                    Figure(e.courseName, 26.sp, maxLines = 2)
                }
                Spacer(Modifier.width(8.dp))
                Figure(if (days == 0) "Today" else "${days}d", if (days == 0) 28.sp else 40.sp)
            }
            Spacer(Modifier.height(10.dp))
            Rule()
            val fields = listOf("Date" to day.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)),
                "Time" to examStart(e), "Room" to e.venue, "Seat" to e.seat)
            fields.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    pair.forEach { (name, value) ->
                        Column(Modifier.weight(1f)) {
                            Mono(name)
                            Figure(value.ifBlank { "—" }, if (name == "Seat" && days == 0) 28.sp else 18.sp, maxLines = 2)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(TileShape)
                    .background(inks.paper)
                    .feltClickable(role = Role.Button) { nav.go(r) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Words(if (r.exam.isBlank()) "All term" else "Since ${r.exam}", Modifier.weight(1f), size = 14.sp, bold = true)
                Mono(listOf("$points point" + if (points == 1) "" else "s", "$files file" + if (files == 1) "" else "s").joinToString(" · "))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val context = LocalContext.current
                InkButton("Calendar", { addToCalendar(context, e) }, Modifier.weight(1f), quiet = true, fillWidth = true)
                InkButton("Exam board", { nav.go(Route.ExamBoard) }, Modifier.weight(1f), quiet = true, fillWidth = true)
            }
            PastPapers(e.courseCode)
        }
    }
    if (upcoming.any { it.second > today }) {
        val term = snapshot.semester.id
        var actions by remember(term) { mutableStateOf(repo.revisionActions(term)) }
        val anchor = me.larpvit.data.revisionAnchor(actions["anchor"], now)
        LaunchedEffect(term, today) {
            if (actions["anchor"] != anchor.toString()) {
                actions = actions + ("anchor" to anchor.toString())
                repo.saveRevisionActions(term, actions)
            }
        }
        val week = remember(snapshot) { me.larpvit.data.weekOf(snapshot) }
        val calendar = remember(snapshot) { snapshot.effectiveCalendar() }
        val meetings = { day: LocalDate -> me.larpvit.data.classesOn(week, day, calendar).map { it.meeting } }
        val blocks = remember(snapshot, anchor, actions) {
            val base = me.larpvit.data.revisionPlan(anchor, upcoming, meetings)
            me.larpvit.data.revisedBlocks(base, actions, now, upcoming, meetings)
        }
        ListHead(null, "Revision plan")
        var expanded by rememberSaveable { mutableStateOf(false) }
        var moving by rememberSaveable { mutableStateOf("") }
        var outcome by remember(today) { mutableStateOf("") }
        fun record(key: String, action: String) {
            outcome = ""
            actions = if (action.isEmpty()) actions - key else actions + (key to action)
            repo.saveRevisionActions(term, actions)
            moving = ""
        }
        val completed = actions.count { it.key.startsWith("status|") && it.value == "Done" }
        Words("45 min each · $completed completed this term", size = 14.sp)
        val skipped = blocks.keys.count { actions["status|$it"] == "Skip" }
        if (skipped > 0) LinkRow("Reschedule skipped", skipped.toString()) {
            val updated = me.larpvit.data.redistributeSkipped(blocks, actions, now, upcoming, meetings)
            val left = blocks.keys.count { updated["status|$it"] == "Skip" }
            outcome = if (left == 0) "All skipped sessions rescheduled." else "$left still skipped. No later slot available."
            actions = updated
            repo.saveRevisionActions(term, actions)
            moving = ""
        }
        if (outcome.isNotEmpty()) Words(outcome, size = 14.sp)
        if (blocks.isEmpty()) Mono("No available sessions in the next seven days")
        if (snapshot.timetable.isEmpty()) Mono("No timetable yet. Check for clashes.")
        val ordered = blocks.entries.sortedWith(compareBy({ actions["status|${it.key}"] != null }, { it.value.day }, { it.value.start }))
        ordered.take(if (expanded) ordered.size else 2).forEach { (key, block) ->
            val e = block.exam
            val status = actions["status|$key"]
            LinkRow(e.courseCode, block.day.format(DayLong),
                preview = "${me.larpvit.data.clock(block.start)}–${me.larpvit.data.clock(block.start + 45)} · ${e.courseName}") {
                nav.go(cover(e, requireNotNull(e.day())))
            }
            if (status == "Done" || status == "Skip") LinkRow(if (status == "Done") "Completed" else "Skipped", "Undo") { record("status|$key", "") }
            else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallChip("Done", false) { record("status|$key", "Done") }
                    SmallChip("Skip", false) { record("status|$key", "Skip") }
                    SmallChip("Move", moving == key) { moving = if (moving == key) "" else key }
                }
                if (moving == key) {
                    val choices = me.larpvit.data.alternatives(block, now, upcoming, blocks.values.toList(), meetings)
                    if (choices.isEmpty()) Mono("No other free slot before this exam")
                    choices.forEach { option ->
                        LinkRow(option.day.format(DayLong), me.larpvit.data.clock(option.start)) {
                            record(key, "${option.day}/${option.start}")
                        }
                    }
                }
            }
        }
        if (blocks.size > 2) InkButton(if (expanded) "Show less" else "All ${blocks.size} sessions", { expanded = !expanded }, quiet = true)
    }
    if (upcoming.size > 1) {
        ListHead(null, "More exams")
        upcoming.drop(1).forEach { (e, day) -> ExamRow(e, day) { nav.go(cover(e, day)) } }
    }
    if (done.isNotEmpty()) {
        ListHead(null, "Done")
        done.forEach { (e, day) -> ExamRow(e, day, Modifier.alpha(0.55f)) { nav.go(cover(e, day)) } }
    }
}

/** VTOP's "09:30 AM - 11:00 AM" as "09:30", like every other time here. */
private fun examStart(e: Exam): String {
    val raw = e.time.substringBefore("-").trim()
    return runCatching { LocalTime.parse(raw.uppercase(), DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)).format(DateTimeFormatter.ofPattern("HH:mm")) }.getOrDefault(raw)
}

/** "Fri 19 Dec · 09:00 · TT-301 · seat 42" */
private fun examLine(e: Exam, day: LocalDate): String = listOf(
    day.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)),
    examStart(e),
    e.venue,
    e.seat.takeIf { it.isNotBlank() }?.let { "seat $it" }.orEmpty(),
).filter { it.isNotBlank() }.joinToString(" · ")

/** One exam in the list: its day of the month, the course, when and where. Opens what it covers. */
@Composable
private fun ExamRow(e: Exam, day: LocalDate, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    RuledRow(modifier, onClick = onOpen, padding = 12.dp, description = "${e.type} ${e.courseName}, ${examLine(e, day)}") {
        Figure(day.dayOfMonth.toString(), 18.sp, Modifier.width(40.dp))
        Column(Modifier.weight(1f)) {
            Words(e.courseName, size = 15.sp, bold = true, maxLines = 2)
            Spacer(Modifier.height(3.dp))
            Mono(listOf(e.type, day.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)), examStart(e), e.venue).filter { it.isNotBlank() }.joinToString(" · "))
        }
    }
}

/** An exam's revision: the course's points and files since its last exam, already in order. */
@Composable
internal fun RevisionScreen(route: Route.Revision) {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    val snapshot = state.snapshot ?: return
    val name = snapshot.timetable.firstOrNull { it.courseCode == route.code }?.courseName ?: route.code
    RouteScreen(route, name, if (route.exam.isBlank()) "All term" else "Since ${route.exam}") {
        PastPapers(route.code)
        NotesPane(state, snapshot, only = route.code, from = route.from.ifBlank { null }?.let(LocalDate::parse), until = LocalDate.parse(route.until))
    }
}

@Composable
internal fun ExamCard(exam: Exam, today: LocalDate, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val day = exam.day()
    val days = day?.let { ChronoUnit.DAYS.between(today, it).toInt() }
    InkCard(modifier.fillMaxWidth(), onClick = onClick, kind = me.larpvit.design.Kind.Exams, plateOffset = 4.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(70.dp)) {
                Heading(day?.dayOfMonth?.toString() ?: "?", 30.sp)
                InkText(day?.format(DateTimeFormatter.ofPattern("MMM · EEE", Locale.ENGLISH)) ?: exam.date, style = RisoType.small)
            }
            Column(Modifier.weight(1f)) {
                InkText(exam.courseName, style = RisoType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
                InkText(listOf(exam.time, exam.venue).filter { it.isNotBlank() }.joinToString(" · "), style = RisoType.small)
                if (exam.seat.isNotBlank()) InkText("Seat ${exam.seat}", style = RisoType.small)
                if (days != null && days >= 0) {
                    val context = LocalContext.current
                    Box(Modifier.padding(top = 6.dp).feltClickable(role = Role.Button) { addToCalendar(context, exam) }) {
                        InkChip("Add to calendar")
                    }
                }
            }
            if (days != null && days >= 0) {
                Spacer(Modifier.width(8.dp))
                InkChip(
                    when (days) {
                        0 -> "Today"
                        1 -> "Tomorrow"
                        else -> "$days days"
                    },
                    solid = days <= 7,
                )
            }
        }
    }
}

/** Opens the calendar app with the exam filled in; all-day if VTOP's time can't be read. */
internal fun addToCalendar(context: Context, exam: Exam) {
    val day = exam.day() ?: return
    val clock = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)
    val times = exam.time.split("-").map { it.trim().uppercase() }
    val start = times.getOrNull(0)?.let { runCatching { LocalTime.parse(it, clock) }.getOrNull() }
    val end = times.getOrNull(1)?.let { runCatching { LocalTime.parse(it, clock) }.getOrNull() }
    val zone = ZoneId.systemDefault()
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, "${exam.type.ifBlank { "Exam" }}: ${exam.courseName}")
        .putExtra(CalendarContract.Events.EVENT_LOCATION, exam.venue)
        .putExtra(CalendarContract.Events.DESCRIPTION, listOf(exam.courseCode, exam.seat.takeIf { it.isNotBlank() }?.let { "Seat $it" }).filterNotNull().joinToString(" · "))
    if (start != null) {
        intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, day.atTime(start).atZone(zone).toInstant().toEpochMilli())
        intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, day.atTime(end ?: start.plusHours(1)).atZone(zone).toInstant().toEpochMilli())
    } else {
        intent.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, day.atStartOfDay(zone).toInstant().toEpochMilli())
    }
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

// ---- faculty -----------------------------------------------------------------------

/**
 * Who teaches what, course first: each course with its theory and lab teachers, their
 * cabin (a tap from the map) and email. Search by course, code, slot or name. Your
 * proctor, HOD and dean follow.
 */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun FacultySegment(snapshot: Snapshot) {
    val context = LocalContext.current
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val campus by repo.campus.state.collectAsState()
    LaunchedEffect(Unit) { repo.campus.refresh(me.larpvit.data.Section.People) }
    var query by rememberSaveable { mutableStateOf("") }
    val wanted by repo.facultyFocus.collectAsState()
    LaunchedEffect(wanted) {
        wanted?.let {
            query = titleCase(it)
            repo.facultyFocus.value = null
        }
    }

    val details = remember(snapshot.faculty) { snapshot.faculty.associateBy { facultyKey(it.name) } }
    // One entry per course, in timetable order, holding each component (theory, lab).
    val courses = remember(snapshot.timetable) {
        snapshot.timetable.filter { it.courseCode.isNotBlank() }.groupBy { it.courseCode }.values.toList()
    }
    val index = remember(courses, details) {
        me.larpvit.search.Fuzzy.Index(
            courses,
            listOf(
                me.larpvit.search.Fuzzy.Field("course", 3f),
                me.larpvit.search.Fuzzy.Field("faculty", 2.5f),
                me.larpvit.search.Fuzzy.Field("code", 2f),
                me.larpvit.search.Fuzzy.Field("more", 1f),
            ),
        ) { parts ->
            listOf(
                parts.first().courseName,
                parts.joinToString(" ") { titleCase(it.faculty) },
                parts.first().courseCode,
                parts.joinToString(" ") { listOf(it.slot, it.venue, it.courseType, details[facultyKey(it.faculty)]?.department.orEmpty()).joinToString(" ") },
            )
        }
    }
    val hits = remember(query, index) { if (query.isBlank()) null else index.search(query) }
    val shown = hits?.map { it.item } ?: courses

    me.larpvit.design.InkField(query, { query = it }, "Course, code or any teacher", Modifier.fillMaxWidth())
    Spacer(Modifier.height(14.dp))
    if (courses.isEmpty()) {
        InkText("No timetable for ${snapshot.semester.name} yet. Type three letters of any teacher's name to look them up on VTOP.", style = RisoType.small)
    } else {
        if (shown.isEmpty()) InkText("None of your courses match \"$query\".", style = RisoType.small)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            shown.forEach { parts ->
                val hit = hits?.firstOrNull { it.item === parts }
                InkCard(Modifier.fillMaxWidth(), kind = me.larpvit.design.Kind.Classes, plateOffset = 4.dp) {
                    val name = parts.first().courseName
                    androidx.compose.foundation.text.BasicText(
                        highlight(name, hit?.ranges?.get("course").orEmpty(), inks.a),
                        style = RisoType.title.copy(color = inks.text),
                        maxLines = 2,
                    )
                    InkText(parts.first().courseCode, style = RisoType.small)
                    // Theory and lab can have different teachers; the same one is shown once.
                    parts.groupBy { facultyKey(it.faculty) }.values.forEach { same ->
                        val who = same.first().faculty
                        val f = details[facultyKey(who)]
                        Spacer(Modifier.height(10.dp))
                        Hairline()
                        Spacer(Modifier.height(8.dp))
                        InkText(
                            same.joinToString(" + ") { if (isLabType(it.courseType)) "Lab" else if ("theory" in it.courseType.lowercase() || it.courseType.isBlank()) "Theory" else it.courseType } +
                                " · " + same.joinToString(", ") { it.slot },
                            label = true,
                        )
                        Spacer(Modifier.height(4.dp))
                        androidx.compose.foundation.text.BasicText(
                            highlight(titleCase(who.ifBlank { "Not assigned yet" }), hit?.ranges?.get("faculty").orEmpty().takeIf { parts.size == 1 }.orEmpty(), inks.a),
                            style = RisoType.body.copy(fontWeight = FontWeight.SemiBold, color = inks.text),
                        )
                        if (f != null) {
                            listOfNotNull(f.designation.ifBlank { null }, listOf(f.department, f.school).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null })
                                .forEach { InkText(it, style = RisoType.small, maxLines = 2) }
                        }
                        if (who.isNotBlank()) FacultyRatingLink(f?.empId, who, Modifier.padding(top = 8.dp))
                        if (f?.cabin?.isNotBlank() == true || f?.email?.isNotBlank() == true) {
                            Spacer(Modifier.height(8.dp))
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (f.cabin.isNotBlank()) me.larpvit.ui.map.MapChip(f.cabin, label = "Cabin ${f.cabin}")
                                if (f.email.isNotBlank()) {
                                    Box(Modifier.feltClickable(role = Role.Button) {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", f.email, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    }) { InkChip(f.email, solid = true) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    VtopFacultySearch(query)

    // The people to go to about attendance, leave and debarment.
    if (query.isBlank() && (campus.proctor != null || campus.hodDean.isNotEmpty())) {
        SectionTitle("Your proctor")
        campus.proctor?.let {
            PersonCard(it, 0)
            Spacer(Modifier.height(10.dp))
        }
        if (campus.hodDean.isNotEmpty()) {
            Box(Modifier.sharedCard(Route.People.sharedKey).feltClickable(role = Role.Button) { nav.go(Route.People) }.padding(bottom = 14.dp)) {
                InkChip("HOD and dean: " + campus.hodDean.joinToString(", ") { titleCase(it.name.removePrefix("Dr. ")) }, solid = true)
            }
        }
    }
    if (snapshot.faculty.isEmpty() && courses.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        InkText("Designations, cabins and emails arrive with the next sync.", style = RisoType.small)
    }
}

// ---- grades ------------------------------------------------------------------------

@Composable
private fun GradesSegment(snapshot: Snapshot, scenario: GradeScenario) {
    val g = snapshot.grades
    val heroSize = with(LocalDensity.current) { 56.dp.toSp() }
    InkCard(Modifier.fillMaxWidth(), kind = me.larpvit.design.Kind.Exams) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                InkText("CGPA", label = true)
                Spacer(Modifier.height(8.dp))
                g?.creditsEarned?.let { InkText("${fmt(it)} credits earned", style = RisoType.small) }
            }
            // Two decimals, cut not rounded: 8.996 must not read as 9.00.
            me.larpvit.design.Figure(g?.cgpa?.let { "%.2f".format(Locale.ENGLISH, Math.floor(it * 100) / 100) } ?: "–", heroSize)
        }
    }
    val nav = LocalNav.current
    Spacer(Modifier.height(12.dp))
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        InkCard(Modifier.weight(1f).fillMaxHeight().sharedCard(Route.SemesterGrades.sharedKey), onClick = { nav.go(Route.SemesterGrades) }, kind = me.larpvit.design.Kind.Exams, plateOffset = 4.dp) {
            InkText("Semester GPA", style = RisoType.title.copy(fontSize = 17.sp))
            InkText("Each term", style = RisoType.small)
        }
        InkCard(Modifier.weight(1f).fillMaxHeight().sharedCard(Route.Curriculum.sharedKey), onClick = { nav.go(Route.Curriculum) }, kind = me.larpvit.design.Kind.Classes, plateOffset = 4.dp) {
            InkText("Curriculum", style = RisoType.title.copy(fontSize = 17.sp))
            InkText("Syllabus PDFs", style = RisoType.small)
        }
    }
    if (g?.curriculum?.isNotEmpty() == true) {
        SectionTitle("Credits")
        InkCard(Modifier.fillMaxWidth(), kind = me.larpvit.design.Kind.Exams, plateOffset = 3.dp) {
            g.curriculum.forEachIndexed { i, d ->
                if (i > 0) Spacer(Modifier.height(12.dp))
                Row {
                    InkText(d.name, style = RisoType.body.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f), maxLines = 1)
                    InkText("${fmt(d.earned)} / ${fmt(d.required)}", style = RisoType.small)
                }
                Spacer(Modifier.height(4.dp))
                HalftoneBar(if (d.required > 0) (d.earned / d.required).toFloat().coerceIn(0f, 1f) else 1f, height = 8.dp)
            }
        }
    }

    val byGrade = g?.entries.orEmpty().filter { it.grade != null && it.credits > 0 }.groupBy { it.grade!!.uppercase() }
    if (byGrade.isNotEmpty()) {
        SectionTitle("Credits by grade")
        InkCard(Modifier.fillMaxWidth(), kind = me.larpvit.design.Kind.Exams, plateOffset = 3.dp) {
            val most = byGrade.values.maxOf { l -> l.sumOf { it.credits } }
            (GradePoints.map { it.first } + byGrade.keys.filter { k -> GradePoints.none { it.first == k } }).forEach { grade ->
                val credits = byGrade[grade]?.sumOf { it.credits } ?: return@forEach
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    InkText(grade, style = RisoType.title, modifier = Modifier.width(32.dp))
                    Box(Modifier.weight(1f)) { HalftoneBar((credits / most).toFloat(), height = 10.dp) }
                    InkText(fmt(credits), style = RisoType.small, modifier = Modifier.padding(start = 10.dp).width(36.dp))
                }
            }
        }
    }

    PlannerCard(snapshot, scenario)

    val graded = g?.entries.orEmpty().mergedByCourse()
    if (graded.isEmpty()) {
        Spacer(Modifier.height(16.dp))
        InkText(if (g == null) "Grades arrive with the next sync." else "No grades yet. They appear after your first semester's results.")
        return
    }
    graded.groupBy { it.examMonth }.entries.reversed().forEach { (month, list) ->
        SectionTitle(month.ifBlank { "Courses" })
        InkCard(Modifier.fillMaxWidth(), kind = me.larpvit.design.Kind.Exams, plateOffset = 3.dp) {
            list.forEachIndexed { i, e ->
                if (i > 0) Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        InkText(e.courseTitle, style = RisoType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
                        InkText("${e.courseCode} · ${fmt(e.credits)} credits", style = RisoType.small)
                    }
                    Spacer(Modifier.width(10.dp))
                    InkChip(e.grade ?: "–", solid = e.grade != null)
                }
            }
        }
    }
}

/**
 * "Plan this semester": a grade per current course gives the CGPA it would lead to, and
 * the average needed for 9, which lifts the 75% attendance rule. A course can be left out
 * while its grade isn't known.
 */
private class GradeScenario(snapshot: Snapshot) {
    val courses = snapshot.gradedCourses()
    val picks = mutableStateListOf(*Array(courses.size) { 1 })
    val out = mutableStateListOf(*Array(courses.size) { false })
    val counted get() = courses.indices.filter { !out[it] }
}

@Composable
private fun Projection(snapshot: Snapshot, scenario: GradeScenario) {
    val planned = scenario.counted.map { scenario.courses[it].credits to GradePoints[scenario.picks[it]].second }
    fun truncate(n: Double) = Math.floor(n * 100).toInt()
    val current = snapshot.grades?.cgpa?.let(::truncate)
    val projected = projectCgpa(snapshot.grades, planned)?.let(::truncate)
    fun display(n: Int?) = n?.let { "%.2f".format(Locale.ENGLISH, it / 100.0) } ?: "–"
    val change = if (current != null && projected != null) "  %+.2f".format(Locale.ENGLISH, (projected - current) / 100.0) else ""
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Mono("CGPA · Now → Projected")
            Figure("${display(current)} → ${display(projected)}$change", 20.sp, maxLines = 2)
        }
        InkButton("Reset", {
            scenario.courses.indices.forEach { scenario.out[it] = false; scenario.picks[it] = 1 }
        }, quiet = true)
    }
}

@Composable
private fun PlannerCard(snapshot: Snapshot, scenario: GradeScenario) {
    val courses = scenario.courses
    if (courses.isEmpty()) return
    val out = scenario.out
    val picks = scenario.picks
    val counted = scenario.counted
    val needed = neededAverage(snapshot.grades, counted.sumOf { courses[it].credits })


    SectionTitle("Plan this semester")
    InkCard(Modifier.fillMaxWidth(), kind = me.larpvit.design.Kind.Exams) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                InkText("Target CGPA · 9", label = true)
                Spacer(Modifier.height(8.dp))
                InkText(
                    when {
                        needed == null -> ""
                        needed <= 0 -> "You're above 9 whatever happens."
                        needed > 10 -> "9 is out of reach this semester."
                        else -> "Needs an average of ${"%.2f".format(Locale.ENGLISH, needed)} for 9."
                    },
                    style = RisoType.small,
                )
                val left = courses.size - counted.size
                if (left > 0) InkText("$left course${if (left == 1) "" else "s"} left out", style = RisoType.small.copy(fontWeight = FontWeight.SemiBold))
            }
        }
        Spacer(Modifier.height(12.dp))
        Rule()
        courses.forEachIndexed { i, c ->
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).alpha(if (out[i]) 0.5f else 1f)) {
                    InkText(c.name, style = RisoType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
                    InkText("${c.code} · ${c.parts.joinToString(" + ")} · ${fmt(c.credits)} credit${if (c.credits == 1.0) "" else "s"}", style = RisoType.small)
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.feltClickable(role = Role.Switch) { out[i] = !out[i] }) { InkChip(if (out[i]) "Count it" else "Leave out", solid = out[i]) }
            }
            if (out[i]) InkText("Left out of the estimate until you count it again.", style = RisoType.small, modifier = Modifier.padding(top = 2.dp))
            else ChoiceRow(GradePoints.map { it.first }, picks[i]) { picks[i] = it }
        }
    }
}

/** "12.3", "15", never "15.0". */
private fun fmt(v: Double): String =
    if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(Locale.ENGLISH, v).trimEnd('0').trimEnd('.')

// ---- the segment bar ---------------------------------------------------------------

/** Study's sections, in [StudyTab] order. */
private val StudySegments = listOf("Notes", "Marks", "Tasks", "Exams", "Grades", "Files", "Faculty")

/** The sections as a row of mono buttons, 40 high: the open one printed solid, a count after Tasks. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SegmentBar(items: List<String>, selected: Int, counts: Map<Int, Int>, onSelect: (Int) -> Unit) {
    val inks = LocalInks.current
    val scroll = androidx.compose.foundation.rememberScrollState()
    var menu by remember { mutableStateOf(false) }
    val requests = remember(items) { items.map { BringIntoViewRequester() } }
    var width by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    LaunchedEffect(selected, width, density) { requests[selected].bringIntoView() }
    if (menu) PaperSheet({ menu = false }) {
        items.forEachIndexed { i, name ->
            LinkRow(name, if (i == selected) "Open" else null) { menu = false; onSelect(i) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).onSizeChanged { width = it.width }) {
            Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEachIndexed { i, label ->
                    val on = i == selected
                    val text = label.uppercase() + (counts[i]?.takeIf { it > 0 }?.let { " $it" } ?: "")
                    Box(
                        Modifier
                            .bringIntoViewRequester(requests[i])
                            .padding(end = if (on) 12.dp else 0.dp)
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(me.larpvit.design.TileShape)
                            .background(if (on) inks.text else inks.surface)
                            .then(if (on) Modifier else Modifier.border(1.dp, inks.rule, me.larpvit.design.TileShape))
                            .feltClickable(role = Role.Tab) { onSelect(i) }
                            .semantics {
                                contentDescription = label + (counts[i]?.takeIf { it > 0 }?.let { ", $it" } ?: "")
                                this.selected = on
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.foundation.text.BasicText(text, maxLines = 1, softWrap = false, style = RisoType.button.copy(color = if (on) inks.paper else inks.text))
                    }
                }
            }
            if (scroll.canScrollForward && selected != items.lastIndex) Box(Modifier.align(Alignment.CenterEnd).width(15.dp).height(40.dp)
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, inks.paper))))
        }
        InkButton("All", { menu = true }, quiet = true, modifier = Modifier.padding(start = 5.dp))
    }
}

@Composable
internal fun CourseOverview(route: Route.Overview) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val state by repo.state.collectAsState()
    val s = state.snapshot ?: return
    val code = route.code
    val campus by repo.campus.state.collectAsState()
    val courses = s.timetable.filter { it.courseCode == code }
    val name = courses.firstOrNull()?.courseName ?: s.attendance.firstOrNull { it.courseCode == code }?.courseName ?: code
    val now = currentMinute()
    val upcoming = remember(s, code, now) {
        val week = me.larpvit.data.weekOf(s)
        val cal = s.effectiveCalendar()
        (0L..30L).firstNotNullOfOrNull { offset ->
            val date = now.toLocalDate().plusDays(offset)
            me.larpvit.data.classesOn(week, date, cal).firstOrNull { it.course.courseCode == code &&
                (offset > 0 || it.meeting.start >= now.hour * 60 + now.minute) }?.let { date to it }
        }
    }
    RouteScreen(route, name, code) {
        upcoming?.let { (date, slot) ->
            LinkRow("Next · ${date.format(DayLong)}", me.larpvit.data.clock(slot.meeting.start), preview = slot.course.venue) {
                nav.go(Route.ClassPage(code, date.toString(), slot.meeting.start))
            }
        }
        courses.forEach { c ->
            LinkRow(c.faculty.ifBlank { "Faculty" }, c.slot, preview = c.venue) {
                repo.facultyFocus.value = c.faculty; repo.academicsFocus.value = StudyTab.Faculty; nav.tab(Tab.Study)
            }
        }
        s.attendance.filter { it.courseCode == code }.forEach { r ->
            LinkRow("Attendance · ${r.classType}", r.shown, preview = "${r.attended} of ${r.total}") {
                repo.attendanceFocus.value = r.key; nav.tab(Tab.Attendance)
            }
        }
        LinkRow("Notes and attachments", "All term") { nav.go(Route.Revision(code, "", now.toLocalDate().toString(), "")) }
        val files = campus.courses.filter { it.semesterId == s.semester.id && it.code == code }
        if (files.isEmpty()) LinkRow("Course materials", "Browse") { repo.academicsFocus.value = StudyTab.Files; nav.tab(Tab.Study) }
        files.forEach { c -> LinkRow("Materials", c.type) { nav.go(Route.Course(c.key)) } }
        PastPapers(code)
        s.assignments.filter { it.courseCode == code }.forEach { c ->
            c.items.forEach { a ->
                LinkRow(a.title, if (a.hasSubmission) "Submitted" else a.due) { nav.go(Route.Assignment(c.classId, a.code)) }
            }
        }
        s.exams.filter { it.courseCode == code }.forEach { ExamCard(it, now.toLocalDate()) }
        s.marks.filter { it.courseCode == code }.forEach { CourseMarksCard(it) }
    }
}
