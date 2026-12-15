package me.larpvit.ui

import me.larpvit.ui.map.showOnMap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.key
import me.larpvit.data.percent
import me.larpvit.data.spoken
import me.larpvit.data.shown
import me.larpvit.design.IconGlyph
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.RisoType
import me.larpvit.design.RuledRow
import me.larpvit.design.Words
import java.time.LocalDate

/** A screen Find can open, with other words it goes by. */
private data class Place(
    val title: String,
    val words: String,
    val icon: RisoIcon,
    val open: (Nav, me.larpvit.data.Repo) -> Unit,
    val on: (me.larpvit.vtop.Campus) -> Boolean = { true },
)

private fun go(r: Route): (Nav, me.larpvit.data.Repo) -> Unit = { nav, _ -> nav.go(r) }

private val Places: List<Place> = AllPins.map { Place(it.label, it.id, it.icon, it.open, it.on) } + listOf(
    Place("Timetable", "week schedule", RisoIcon.Grid, { nav, _ -> nav.tab(Tab.Week) }),
    Place("Find a room", "venue map", RisoIcon.Map, go(Route.Map)) { it.hasMap },
    Place("Scan to PDF", "scanner camera", RisoIcon.Note, { nav, repo ->
        nav.back()
        repo.scanner.open(me.larpvit.scan.ScanTarget())
    }),
    Place("Plan a leave", "skip bunk what if", RisoIcon.Leave, go(Route.LeavePlanner)),
    Place("Marked wrong", "attendance correction", RisoIcon.Flag, go(Route.Corrections)),
    Place("Exam board", "seat room venue", RisoIcon.Exams, go(Route.ExamBoard)),
    Place("FFCS result", "registered next semester", RisoIcon.Grid, go(Route.FfcsResult)),
    Place("Course allocation", "next semester", RisoIcon.Grid, go(Route.Allocation)),
    Place("Curriculum", "credits syllabus", RisoIcon.Book, go(Route.Curriculum)),
    Place("Semester GPA", "cgpa results grades", RisoIcon.Grades, go(Route.SemesterGrades)),
    Place("Circulars", "notices pdf", RisoIcon.Megaphone, go(Route.Circulars)),
    Place("What's open", "windows registration", RisoIcon.Gate, go(Route.Windows)),
    Place("Spot-light", "notices", RisoIcon.Megaphone, go(Route.Spotlight)),
    Place("All clubs", "chapters", RisoIcon.Flag, go(Route.ClubDirectory)),
    Place("Sports and gym", "fees", RisoIcon.Sport, go(Route.Sports)),
    Place("Faculty reviews", "no8am ratings teacher", RisoIcon.Faculty, go(Route.FacultyReviews)),
    Place("Library", "books catalogue shelf call number", RisoIcon.Book, go(Route.Library)) { it.library != null },
    Place("Proctor, HOD, dean", "people contact", RisoIcon.People, go(Route.People)),
    Place("Faculty projects", "research", RisoIcon.Faculty, go(Route.Projects)),
    Place("Bonafide", "certificate request", RisoIcon.Certificate, go(Route.Bonafide)),
    Place("Paper seeing", "re-evaluation", RisoIcon.Marks, go(Route.PaperSeeing)),
    Place("Receipts and dues", "fees money payment", RisoIcon.Receipt, go(Route.Money)),
    Place("Gate log", "biometric in out", RisoIcon.Gate, go(Route.Gate)),
    Place("Certificates", "gravitas", RisoIcon.Certificate, go(Route.Certificates)),
    Place("Activities and QCM", "co-curricular", RisoIcon.Trophy, go(Route.Activities)),
    Place("Sign-in activity", "login ip", RisoIcon.Lock, go(Route.SignIns)),
    Place("Rules and FAQ", "regulations malpractice", RisoIcon.Book, go(Route.Rules)),
    Place("Course names & colors", "rename alias short code subject colour", RisoIcon.Pencil, go(Route.CourseNames)),
    Place("Look", "accent colour theme dark night text size contrast motion", RisoIcon.Palette, go(Route.Look)),
    Place("Edit Home", "picture photo blocks pins", RisoIcon.Home, go(Route.EditHome)),
    Place("Backup", "save restore drive file", RisoIcon.Cloud, go(Route.Backup)),
    Place("Trash", "deleted removed", RisoIcon.Trash, go(Route.Trash)),
    Place("Notifications", "alerts reminders", RisoIcon.Bell, go(Route.Notifications)),
    Place("Sync and semester", "refresh", RisoIcon.Sync, go(Route.SettingsPage("sync"))),
    Place("On this phone", "lock storage sign out", RisoIcon.Lock, go(Route.SettingsPage("phone"))),
    Place("About larpVIT", "version update help", RisoIcon.Info, go(Route.SettingsPage("about"))),
)

private fun String.has(q: String) = contains(q, ignoreCase = true)

/** Search across everything: screens, courses, points, files and assignments. */
@Composable
internal fun FindScreen(route: Route) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val state by repo.state.collectAsState()
    val book by repo.points.book.collectAsState()
    val snapshot = state.snapshot
    var q by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val query = q.trim()

    RouteScreen(route, "Find") {
        Box(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp)
                .drawBehind { drawRect(inks.text, Offset(0f, size.height - 2.dp.toPx()), Size(size.width, 2.dp.toPx())) },
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconGlyph(RisoIcon.Search, inks.muted)
                Spacer(Modifier.padding(start = 10.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Words("Courses, friends, rooms…", size = 17.sp, color = inks.muted)
                    BasicTextField(
                        q, { q = it }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search everything" },
                        textStyle = RisoType.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium, color = inks.text),
                        cursorBrush = SolidColor(inks.a), singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                }
            }
        }
        val available = Places.filter { it.on(state.campus) }
        fun open(p: Place) {
            nav.recordPlace(p.title)
            p.open(nav, repo)
        }
        if (query.length < 2) {
            val recent = nav.recentPlaces
            val suggestions = recent.ifEmpty { listOf("Timetable", "Find a room", "Scan to PDF") }
            val pins = homePins(state.look.pins, state.campus).map { it.label } - suggestions.toSet()
            listOf((if (recent.isEmpty()) "Quick actions" else "Recent") to suggestions, "Pinned" to pins).forEach { (heading, labels) ->
                val choices = labels.mapNotNull { name -> available.firstOrNull { it.title == name } }
                if (choices.isNotEmpty()) ListHead(null, heading)
                choices.forEach { p ->
                    RuledRow(onClick = { open(p) }, padding = 10.dp, description = p.title) {
                        IconGlyph(p.icon, inks.text)
                        Words(p.title, Modifier.weight(1f), size = 15.sp, medium = true)
                    }
                }
            }
            return@RouteScreen
        }
        var any = false

        val here = repo.state.value.campus
        val places = Places.filter { it.on(here) && (it.title.has(query) || it.words.has(query)) }.distinctBy { it.title }
        if (places.isNotEmpty()) {
            any = true
            ListHead(null, "Screens")
            places.take(8).forEach { p ->
                RuledRow(onClick = { open(p) }, padding = 12.dp, description = p.title) {
                    IconGlyph(p.icon, inks.text)
                    Words(p.title, Modifier.weight(1f), size = 15.sp, medium = true)
                }
            }
        }

        val friends = state.friends.filter { !it.plan && it.name.has(query) }
        if (friends.isNotEmpty()) {
            any = true
            ListHead(null, "Friends")
            friends.take(8).forEach { f -> LinkRow(f.name, "Free time") { nav.go(Route.FriendWeek(f.id)) } }
        }
        val timetable = snapshot?.timetable.orEmpty()
        val rooms = (timetable.map { it.venue } + snapshot?.exams.orEmpty().map { it.venue } +
            snapshot?.faculty.orEmpty().map { it.cabin }).distinct().filter {
            it.replace(Regex("[^a-zA-Z0-9]"), "").has(query.replace(Regex("[^a-zA-Z0-9]"), "").ifBlank { query })
        }
        if (rooms.isNotEmpty()) {
            any = true
            ListHead(null, "Rooms")
            rooms.take(8).forEach { room ->
                if (here.hasMap) LinkRow(room, "Map") { nav.showOnMap(repo, room) }
                else Words(room, size = 16.sp)
            }
        }
        val teachers = timetable.map { it.faculty }.distinct().filter { it.has(query) }
        if (teachers.isNotEmpty()) {
            any = true
            ListHead(null, "Faculty")
            teachers.take(8).forEach { teacher -> LinkRow(teacher, "Faculty") {
                repo.facultyFocus.value = teacher; repo.academicsFocus.value = StudyTab.Faculty; nav.tab(Tab.Study)
            } }
        }
        val courses = (timetable.map { it.courseCode to it.courseName } +
            snapshot?.attendance.orEmpty().map { it.courseCode to it.courseName } +
            snapshot?.marks.orEmpty().map { it.courseCode to it.courseName }).distinctBy { it.first }
            .filter { it.first.has(query) || it.second.has(query) }
        if (courses.isNotEmpty()) {
            any = true
            ListHead(null, "Courses")
            courses.forEach { (code, name) -> LinkRow(name, code) { nav.go(Route.Overview(code)) } }
        }

        val points = book.livePoints.filter { it.text.has(query) }.sortedByDescending { it.created }
        if (points.isNotEmpty()) {
            any = true
            ListHead(null, "Points")
            points.take(20).forEach { p ->
                RuledRow(onClick = { nav.go(Route.ClassPage(p.course, p.date, p.start)) }, padding = 12.dp, description = p.text) {
                    Column(Modifier.weight(1f)) {
                        Words(p.text, size = 15.sp, medium = true, maxLines = 2)
                        Mono("${snapshot?.let { state.chipCode(it, p.course) } ?: p.course} · ${LocalDate.parse(p.date).format(DayShort)}")
                    }
                    if (p.remindAt != null && !p.done) Chip(RisoIcon.Bell, bellText(p.remindAt), solid = true)
                }
            }
        }

        val files = book.liveFiles.filter { it.name.has(query) }
        if (files.isNotEmpty()) {
            any = true
            ListHead(null, "Files")
            files.take(12).forEach { a ->
                RuledRow(onClick = { nav.go(Route.ClassPage(a.course, a.date, a.start)) }, padding = 10.dp, description = a.name) {
                    Thumb(a, Modifier.padding(0.dp).height(40.dp).defaultMinSize(minWidth = 40.dp))
                    Words(a.name, Modifier.weight(1f), size = 14.sp, medium = true, maxLines = 1)
                }
            }
        }

        val tasks = snapshot?.assignments.orEmpty().flatMap { c -> c.items.filter { it.title.has(query) || c.courseName.has(query) && query.length > 3 }.map { c to it } }
        if (tasks.isNotEmpty()) {
            any = true
            ListHead(null, "Assignments")
            tasks.take(12).forEach { (c, a) ->
                RuledRow(onClick = { nav.go(Route.Assignment(c.classId, a.code)) }, padding = 12.dp, description = "${a.title}, ${c.courseName}") {
                    Column(Modifier.weight(1f)) {
                        Words(a.title, size = 15.sp, medium = true, maxLines = 2)
                        Mono(c.courseName, maxLines = 1)
                    }
                }
            }
        }

        if (!any) {
            Spacer(Modifier.height(24.dp))
            Mono("Nothing for \"$query\"", Modifier.fillMaxWidth(), align = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
