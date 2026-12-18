package me.larpvit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import me.larpvit.data.Attachment
import me.larpvit.data.ClassMeeting
import me.larpvit.data.Point
import me.larpvit.data.PointsBook
import me.larpvit.data.Snapshot
import me.larpvit.data.UiState
import me.larpvit.data.codeFor
import me.larpvit.data.shareMeetings
import me.larpvit.design.Caption
import me.larpvit.design.Figure
import me.larpvit.design.HeavyRule
import me.larpvit.design.IconBox
import me.larpvit.design.IconGlyph
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.RisoType
import me.larpvit.design.RuledRow
import me.larpvit.design.TileShape
import me.larpvit.design.Words
import java.time.LocalDate
import java.time.temporal.IsoFields

/** A class meeting in the library, with everything it holds. */
internal data class Kept(val course: String, val date: String, val start: Int, val points: List<Point>, val files: List<Attachment>) {
    val day: LocalDate get() = LocalDate.parse(date)
    val key: String get() = "$course|$date|$start"
}

internal fun PointsBook.meetings(): List<Kept> {
    val p = livePoints.groupBy { Triple(it.course, it.date, it.start) }
    val f = liveFiles.groupBy { Triple(it.course, it.date, it.start) }
    return (p.keys + f.keys).map { k -> Kept(k.first, k.second, k.third, p[k].orEmpty(), f[k].orEmpty()) }
        .sortedWith(compareByDescending<Kept> { it.date }.thenByDescending { it.start })
}

internal fun LocalDate.isoWeek(): Int = get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)

/** A course's short code, for chips: your own, or the suggestion from its name. */
internal fun UiState.chipCode(snapshot: Snapshot, course: String): String {
    val t = snapshot.timetable.firstOrNull { it.courseCode == course && !me.larpvit.data.isLabType(it.courseType) }
        ?: snapshot.timetable.firstOrNull { it.courseCode == course }
    return if (t == null) course.take(4) else codeFor(course, t.courseType, t.courseName).removeSuffix("·L")
}

internal fun Snapshot.courseTitle(course: String): String =
    timetable.firstOrNull { it.courseCode == course }?.courseName ?: course

/** "2 photos · 1 PDF". */
internal fun filesText(files: List<Attachment>): String {
    val photos = files.count { it.image }
    val pdfs = files.count { it.mime == "application/pdf" }
    val other = files.size - photos - pdfs
    return listOfNotNull(
        photos.takeIf { it > 0 }?.let { "$it photo${if (it == 1) "" else "s"}" },
        pdfs.takeIf { it > 0 }?.let { "$it PDF${if (it == 1) "" else "s"}" },
        other.takeIf { it > 0 }?.let { "$it file${if (it == 1) "" else "s"}" },
    ).joinToString(" · ")
}

/**
 * Study › Notes: every class that holds something, by week. Filter by course and weeks,
 * select some to share, open one to add more. With [only], one course between [from] and
 * [until] and no filters: an exam's revision.
 */
@Composable
internal fun NotesPane(state: UiState, snapshot: Snapshot, only: String? = null, from: LocalDate? = null, until: LocalDate? = null) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SecureWhile(state.look.hideNotes)
    val book by repo.points.book.collectAsState()
    val all = remember(book) { book.meetings() }
    val courses = remember(snapshot) { snapshot.timetable.map { it.courseCode }.distinct() }
    var course by rememberSaveable { mutableStateOf(only) }
    var weeks by rememberSaveable { mutableStateOf(0) } // 0 all, else the last n weeks
    var pickingWeeks by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    BackHandler(enabled = selecting) { selecting = false; selected.clear() }

    if (only == null && all.isEmpty()) {
        val now = java.time.LocalDateTime.now()
        val plan = me.larpvit.data.planFor(me.larpvit.data.weekOf(snapshot), now, snapshot.calendar)
        val slot = plan.now ?: plan.next
        val date = (if (plan.now != null) now.toLocalDate() else plan.nextDate ?: now.toLocalDate()).toString()
        me.larpvit.design.Tile(Modifier.fillMaxWidth(), fill = inks.raised) {
            Mono(if (slot == null) "Start your notes" else if (plan.now != null) "In class now" else "Next class", color = inks.a)
            Spacer(Modifier.height(8.dp))
            Figure(slot?.course?.courseName ?: "Choose a class", 24.sp, maxLines = 2)
            if (slot != null) {
                val code = slot.course.courseCode
                val start = slot.meeting.start
                Words("$date · ${me.larpvit.data.clock(start)} · ${slot.course.venue}", size = 14.sp)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    InkButton("Add a point", { nav.go(Route.ClassPage(code, date, start, "write")) }, Modifier.weight(1f), fillWidth = true)
                    InkButton("Scan a page", { nav.go(Route.ClassPage(code, date, start, "scan")) }, Modifier.weight(1f), quiet = true, fillWidth = true)
                }
            }
        }
        LinkRow(if (slot == null) "Open timetable" else "Pick another class", "Week →") { nav.tab(Tab.Week) }
        return
    }
    val since = if (weeks == 0) null else LocalDate.now().minusWeeks(weeks.toLong() - 1).with(java.time.DayOfWeek.MONDAY)
    val shown = all.filter {
        (course == null || it.course == course) && (since == null || !it.day.isBefore(since)) &&
            (from == null || !it.day.isBefore(from)) && (until == null || !it.day.isAfter(until))
    }

    if (selecting) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconBox(RisoIcon.Close, "Cancel selection", { selecting = false; selected.clear() })
            Figure("${selected.size} selected", 22.sp, Modifier.weight(1f))
            Box(Modifier.combinedClickableSafe { selected.clear(); selected.addAll(shown.map { it.key }) }.padding(8.dp)) { Mono("All") }
            Box(Modifier.combinedClickableSafe { selected.clear() }.padding(8.dp)) { Mono("None") }
        }
    } else if (only != null) {
        if (shown.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { InkButton("Select", { selecting = true }, quiet = true) }
    } else {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SmallChip("All", course == null) { course = null }
            courses.forEach { c -> SmallChip(state.chipCode(snapshot, c), course == c, description = snapshot.courseTitle(c)) { course = c } }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(TileShape)
                    .background(inks.surface)
                    .border(1.dp, inks.rule, TileShape)
                    .combinedClickableSafe { pickingWeeks = true }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText("WEEKS", style = RisoType.button.copy(color = inks.text))
                Spacer(Modifier.weight(1f))
                BasicText(if (weeks == 0) "ALL" else if (weeks == 1) "THIS" else "LAST $weeks", style = RisoType.button.copy(color = inks.muted))
                Spacer(Modifier.width(6.dp))
                IconGlyph(RisoIcon.Filter, inks.muted, Modifier.size(16.dp))
            }
            InkButton("Select", { selecting = true }, Modifier.fillMaxHeight(), quiet = true, enabled = shown.isNotEmpty())
        }
    }

    if (shown.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconGlyph(RisoIcon.Note, inks.muted, Modifier.size(28.dp))
            Spacer(Modifier.height(10.dp))
            Mono(if (all.isEmpty()) "Open a class to keep a point" else "Nothing here", align = TextAlign.Center)
        }
    }

    shown.groupBy { it.day.isoWeek() to it.day.year }.forEach { (wk, list) ->
        val photos = list.sumOf { it.files.size }
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.Bottom) {
            Figure("Week ${wk.first}", 18.sp, Modifier.weight(1f))
            Mono(listOfNotNull("${list.size} class${if (list.size == 1) "" else "es"}", filesText(list.flatMap { it.files }).takeIf { photos > 0 }).joinToString(" · "))
        }
        Spacer(Modifier.height(6.dp))
        HeavyRule()
        list.forEach { k ->
            androidx.compose.runtime.key(k.key) {
                KeptRow(
                    k, state, snapshot, showCourse = course == null,
                    selecting = selecting, checked = k.key in selected,
                    onClick = {
                        if (selecting) {
                            if (k.key in selected) selected.remove(k.key) else selected.add(k.key)
                        } else nav.go(Route.ClassPage(k.course, k.date, k.start))
                    },
                    // Hold any class to start picking, with that one picked.
                    onHold = {
                        selecting = true
                        if (k.key !in selected) selected.add(k.key)
                    },
                )
            }
        }
    }

    if (!selecting) {
        val trashed = book.points.count { it.trashedAt != null } + book.files.count { it.trashedAt != null }
        if (trashed > 0) {
            Spacer(Modifier.height(18.dp))
            me.larpvit.design.SettingRow("Trash", caption = "$trashed kept for 30 days", icon = RisoIcon.Trash, onClick = { nav.go(Route.Trash) }) {
                IconGlyph(RisoIcon.Next, inks.muted)
            }
        }
    } else {
        Spacer(Modifier.height(16.dp))
        InkButton("Share ${selected.size}", { sharing = true }, accent = true, enabled = selected.isNotEmpty(), fillWidth = true, modifier = Modifier.fillMaxWidth())
    }

    if (pickingWeeks) {
        PaperSheet({ pickingWeeks = false }) {
            Mono("Weeks")
            Spacer(Modifier.height(4.dp))
            listOf(0 to "All weeks", 1 to "This week", 2 to "Last 2 weeks", 4 to "Last 4 weeks", 8 to "Last 8 weeks").forEach { (n, label) ->
                RuledRow(onClick = { weeks = n; pickingWeeks = false }, padding = 12.dp) {
                    Radio(weeks == n)
                    Words(label, Modifier.weight(1f), size = 15.sp, medium = true)
                }
            }
        }
    }
    if (sharing) {
        ShareSheet({ sharing = false }) { how ->
            sharing = false
            val picked = shown.filter { it.key in selected }.sortedWith(compareBy<Kept> { it.date }.thenBy { it.start })
            scope.launch {
                shareMeetings(
                    context, repo.points,
                    picked.map { ClassMeeting(it.course, snapshot.courseTitle(it.course), it.date, it.start, it.points, it.files) },
                    how,
                    course?.let { snapshot.courseTitle(it) } ?: "Points",
                )
                selecting = false
                selected.clear()
            }
        }
    }
}

/** A mono chip, 40 high: printed solid when chosen. */
@Composable
internal fun SmallChip(text: String, on: Boolean, description: String? = null, onClick: () -> Unit) {
    val inks = LocalInks.current
    Box(
        Modifier
            .defaultMinSize(minHeight = 40.dp, minWidth = 44.dp)
            .clip(TileShape)
            .background(if (on) inks.text else inks.surface)
            .then(if (on) Modifier else Modifier.border(1.dp, inks.rule, TileShape))
            .combinedClickableSafe(onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text.uppercase(), style = RisoType.label.copy(fontSize = 11.sp, color = if (on) inks.paper else inks.text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
    }
}

@Composable
private fun KeptRow(k: Kept, state: UiState, snapshot: Snapshot, showCourse: Boolean, selecting: Boolean, checked: Boolean, onClick: () -> Unit, onHold: () -> Unit) {
    val inks = LocalInks.current
    val open = k.points.filter { !it.done }
    val top = (open.firstOrNull { it.remindAt != null } ?: open.firstOrNull { it.pinned } ?: open.firstOrNull() ?: k.points.firstOrNull())
    val title = top?.text ?: k.files.firstOrNull()?.name?.substringBeforeLast('.') ?: ""
    val more = k.points.size - (if (top != null) 1 else 0)
    RuledRow(
        Modifier.then(if (checked) Modifier.background(inks.a.copy(alpha = 0.12f)) else Modifier),
        onClick = onClick, onLongClick = onHold, padding = 12.dp,
        description = (if (selecting) (if (checked) "Selected. " else "Not selected. ") else "") +
            "${snapshot.courseTitle(k.course)}, ${k.day.format(DayLong)}. $title",
    ) {
        if (selecting) CheckBox(checked)
        Column(Modifier.width(38.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Mono(k.day.dayOfWeek.name.take(2).lowercase().replaceFirstChar { it.uppercase() })
            Spacer(Modifier.height(2.dp))
            Figure(k.day.dayOfMonth.toString(), 22.sp)
        }
        Column(Modifier.weight(1f)) {
            if (showCourse) {
                Mono(state.chipCode(snapshot, k.course), color = inks.a)
                Spacer(Modifier.height(3.dp))
            }
            Words(title, size = 14.sp, bold = true, maxLines = 2)
            if (more > 0) Caption("+ $more point${if (more == 1) "" else "s"}", Modifier.padding(top = 3.dp))
            val bell = top?.remindAt
            val tags = filesText(k.files)
            if (bell != null || top?.pinned == true || tags.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        bell != null && top.done.not() -> Chip(RisoIcon.Bell, bellText(bell), solid = true)
                        top?.pinned == true -> Row(verticalAlignment = Alignment.CenterVertically) {
                            IconGlyph(RisoIcon.Pin, inks.muted, Modifier.size(12.dp))
                            Spacer(Modifier.width(3.dp))
                            Mono("Keep")
                        }
                    }
                    if (tags.isNotEmpty()) Mono(tags)
                }
            }
        }
        k.files.firstOrNull { it.image }?.let { a -> Thumb(a, Modifier.size(44.dp)) }
    }
}

/** Removed points and files, for 30 days: bring one back, or let it go now. */
@Composable
internal fun TrashScreen(route: Route) {
    val repo = LocalRepo.current
    val inks = LocalInks.current
    val state by repo.state.collectAsState()
    val book by repo.points.book.collectAsState()
    val points = book.points.filter { it.trashedAt != null }.sortedByDescending { it.trashedAt }
    val files = book.files.filter { it.trashedAt != null }.sortedByDescending { it.trashedAt }
    var emptying by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { repo.points.purgeOld() }
    RouteScreen(route, "Trash", "Kept 30 days, then gone.", actions = {
        if (points.isNotEmpty() || files.isNotEmpty()) InkButton("Empty", { emptying = true }, quiet = true)
    }) {
        if (points.isEmpty() && files.isEmpty()) {
            Spacer(Modifier.height(20.dp))
            Mono("Empty", Modifier.fillMaxWidth(), align = TextAlign.Center)
            return@RouteScreen
        }
        HeavyRule()
        fun left(at: Long) = (30 - ((System.currentTimeMillis() - at) / 86_400_000L)).coerceAtLeast(0)
        points.forEach { p ->
            RuledRow(padding = 12.dp) {
                Column(Modifier.weight(1f)) {
                    Words(p.text, size = 15.sp, medium = true, maxLines = 2)
                    Mono("${state.snapshot?.let { state.chipCode(it, p.course) } ?: p.course} · ${LocalDate.parse(p.date).format(DayShort)} · ${left(p.trashedAt!!)} d left", Modifier.padding(top = 4.dp))
                }
                IconBox(RisoIcon.Undo, "Restore", { repo.points.restore(listOf(p.id)) })
            }
        }
        files.forEach { a ->
            RuledRow(padding = 12.dp) {
                Thumb(a, Modifier.size(44.dp))
                Column(Modifier.weight(1f)) {
                    Words(a.name, size = 15.sp, medium = true, maxLines = 1)
                    Mono("${LocalDate.parse(a.date).format(DayShort)} · ${left(a.trashedAt!!)} d left", Modifier.padding(top = 4.dp))
                }
                IconBox(RisoIcon.Undo, "Restore", { repo.points.restore(listOf(a.id)) })
            }
        }
    }
    if (emptying) {
        PaperSheet({ emptying = false }) {
            Figure("Empty the trash?", 22.sp)
            Spacer(Modifier.height(8.dp))
            Words("${points.size + files.size} items go for good. This can't be undone.", size = 14.sp, color = inks.muted)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InkButton("Keep", { emptying = false }, quiet = true, fillWidth = true, modifier = Modifier.weight(1f))
                InkButton("Empty", {
                    repo.points.purge(points.map { it.id } + files.map { it.id })
                    emptying = false
                }, accent = true, fillWidth = true, modifier = Modifier.weight(1f))
            }
        }
    }
}
