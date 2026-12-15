package me.larpvit.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AlertChannel(val id: String, val title: String) {
    Attendance("attendance", "Attendance"),
    Marks("marks", "New marks"),
    Deadlines("deadlines", "Deadlines and exams"),
    Notices("notices", "Registration and VTOP notices"),
    Classes("classes", "Before class"),
    Meals("meals", "Mess and laundry"),
    Points("points", "Your points"),
}

/** One notification. [key] identifies the event, so it's only ever posted once. */
data class Alert(val channel: AlertChannel, val key: String, val title: String, val text: String)

private val vtopDays = listOf(
    DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH),
    DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ENGLISH),
)

/** VTOP's "15-Oct-2026" or "15-10-2026" (sometimes followed by a time); null for "-" or anything else. */
fun vtopDate(text: String): LocalDate? {
    val t = text.trim().substringBefore(' ')
    return vtopDays.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(t, f) }.getOrNull() }
}

/** New circulars, new projects in the areas you follow, and anything that has just opened on VTOP. */
internal fun watchAlerts(old: HomeFeeds, new: HomeFeeds, today: LocalDate, prefs: AlertPrefs): List<Alert> {
    val out = mutableListOf<Alert>()
    if (old.circulars.isNotEmpty()) {
        val seen = old.circulars.map { it.id }.toSet()
        out += few(new.circulars.filter { it.id !in seen }, "circulars", { "circ:${it.id}" }, { "New circular" to it.title }) { list ->
            "${list.size} new circulars" to "${list.first().title} +${list.size - 1} more"
        }
    }
    if (old.projects.isNotEmpty() && prefs.projectAreas.isNotEmpty()) {
        val seen = old.projects.map { it.id }.toSet()
        val fresh = new.projects.filter { it.id !in seen && it.area in prefs.projectAreas }
        out += few(fresh, "projects", { "proj:${it.id}" }, { "New project · ${it.area}" to it.title }) { list ->
            "${list.size} new projects" to list.map { it.area }.distinct().joinToString(" · ")
        }
    }
    val before = old.windows.associateBy { it.id }
    for (w in new.windows) {
        if (w.open && before[w.id]?.open == false) {
            out += Alert(AlertChannel.Notices, "win:${w.id}|$today", "${w.title} open", "Apply on VTOP")
        }
    }
    return out
}

/** One alert each for up to three, or a single one for the lot, so a busy day doesn't fill the shade. */
private fun <T> few(
    items: List<T>,
    name: String,
    key: (T) -> String,
    one: (T) -> Pair<String, String>,
    many: (List<T>) -> Pair<String, String>,
): List<Alert> = if (items.size <= 3) {
    items.map { i -> one(i).let { (title, text) -> Alert(AlertChannel.Notices, key(i), title, text) } }
} else {
    many(items).let { (title, text) -> listOf(Alert(AlertChannel.Notices, "$name:" + items.joinToString("|", transform = key).hashCode(), title, text)) }
}

/**
 * What a background sync should tell you, from the snapshot before it and after it.
 * Nothing on a first sync ([old] null), so signing in doesn't fire a flood.
 */
fun alertsFor(
    old: Snapshot?,
    new: Snapshot,
    today: LocalDate,
    reminders: List<Reminder> = emptyList(),
    prefs: AlertPrefs = AlertPrefs(),
): List<Alert> {
    if (old == null) return emptyList()
    val out = mutableListOf<Alert>()

    // Your own reminders: today and tomorrow, like assignments.
    for (r in reminders) {
        if (!prefs.deadlines) break
        val days = r.date.toEpochDay() - today.toEpochDay()
        if (days == 0L || days == 1L) {
            out += Alert(AlertChannel.Deadlines, "rem:${r.id}|$days", r.title, if (days == 0L) "Today" else "Tomorrow")
        }
    }

    // Attendance, as you set it up: crossing below 75%, below your own line, or down to
    // your last few skips. Each once per change; muted courses stay quiet.
    if (prefs.attendance && !new.attendanceExempt && old.semester.id == new.semester.id) {
        val before = old.attendance.associateBy { it.courseCode + "|" + it.classType }
        for (row in new.attendance) {
            val prev = before[row.courseCode + "|" + row.classType] ?: continue
            if (prev.attended == row.attended && prev.total == row.total) continue
            if (prefs.mutes(row)) continue
            val tag = "${row.courseCode}|${row.classType}|${row.attended}/${row.total}"
            val line = prefs.warnBelow
            when {
                row.atRisk && !prev.atRisk -> out += Alert(
                    AlertChannel.Attendance, "risk:$tag",
                    "${row.courseName} · ${row.shown}",
                    "Below 75 · attend next ${row.mustAttend}",
                )
                line > 75 && !row.atRisk && below(row, line) && !below(prev, line) -> out += Alert(
                    AlertChannel.Attendance, "line$line:$tag",
                    "${row.courseName} · ${row.shown}",
                    "Below $line · " + skipsLeft(row.canSkipNow),
                )
                prefs.skipsLeft >= 0 && !row.atRisk && row.canSkipNow <= prefs.skipsLeft && prev.canSkipNow > prefs.skipsLeft -> out += Alert(
                    AlertChannel.Attendance, "edge:$tag",
                    "${row.courseName} · " + skipsLeft(row.canSkipNow),
                    "${row.shown} · ${row.attended}/${row.total}",
                )
            }
        }
    }

    // Attendance remarks: a course that turns Debarred or Revoked (or changes which exams it
    // covers). Not on the first remarks fetch: that state is on screen already.
    if (prefs.remarks && old.feeds.remarks.isNotEmpty()) {
        val before = old.feeds.remarks.associateBy { it.code + "|" + it.type }
        for (r in new.feeds.remarks) {
            if (!r.serious) continue
            val prev = before[r.code + "|" + r.type]
            if (prev != null && prev.remark == r.remark) continue
            out += Alert(
                AlertChannel.Attendance, "remark:${r.code}|${r.type}|${r.remark}",
                (if (r.debarred) "Debarred · " else "Revoked · ") + r.name.ifBlank { r.code },
                r.remark + (r.attendance?.let { " · ${num(it)}%" } ?: ""),
            )
        }
    }

    // Registration: a window VTOP has just announced.
    if (prefs.notices && old.feeds.dailyAt > 0) {
        val clock = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH)
        for (w in new.feeds.registration) {
            val start = w.start ?: continue
            if (start.toLocalDate().isBefore(today) || old.feeds.registration.any { it.start == start }) continue
            out += Alert(
                AlertChannel.Notices, "reg:$start",
                "${w.semester.ifBlank { "Course" }} registration",
                "Opens ${start.format(clock)}" + (w.end?.let { " · closes ${it.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))}" } ?: ""),
            )
        }
    }

    // Circulars, projects and registration windows, once there's an earlier reading to compare with.
    if (prefs.notices && old.feeds.watchAt > 0) out += watchAlerts(old.feeds, new.feeds, today, prefs)

    // Marks: an item that has a score now and didn't before. Not on the first marks fetch, nor
    // on a change of semester, where every mark would look new.
    if (prefs.marks && old.marks.isNotEmpty() && old.semester.id == new.semester.id) {
        val seen = old.marks.flatMap { c -> c.items.filter { it.scored != null }.map { c.classId + "|" + it.title } }.toSet()
        for (c in new.marks) for (m in c.items) {
            val scored = m.scored ?: continue
            if ((c.classId + "|" + m.title) in seen) continue
            val score = "${num(scored)}/${m.max?.let(::num) ?: "?"}"
            out += Alert(AlertChannel.Marks, "mark:${c.classId}|${m.title}", "${c.courseName} · ${m.title}", score)
        }
    }

    // Deadlines: unsubmitted assignments due today or tomorrow, exams tomorrow.
    for (c in new.assignments) for (a in c.items) {
        if (!prefs.deadlines) break
        if (a.updated != null) continue
        val due = vtopDate(a.due) ?: continue
        val days = due.toEpochDay() - today.toEpochDay()
        if (days == 0L || days == 1L) {
            out += Alert(
                AlertChannel.Deadlines, "due:${c.classId}|${a.title}|${a.due}|$days",
                (if (days == 0L) "Due today · " else "Due tomorrow · ") + a.title,
                c.courseName,
            )
        }
    }
    // Moodle's, the same: due today or tomorrow, by the phone's clock.
    for (m in new.moodle) {
        if (!prefs.deadlines) break
        val day = java.time.Instant.ofEpochSecond(m.due).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val days = day.toEpochDay() - today.toEpochDay()
        if (days == 0L || days == 1L) {
            out += Alert(AlertChannel.Deadlines, "moodle:${m.id}|${m.due}|$days", (if (days == 0L) "Due today · " else "Due tomorrow · ") + m.name, m.course.ifBlank { "Moodle" })
        }
    }
    for (e in new.exams) {
        if (!prefs.exams) break
        val day = vtopDate(e.date) ?: continue
        if (day.toEpochDay() - today.toEpochDay() != 1L) continue
        out += Alert(
            AlertChannel.Deadlines, "exam:${e.classId}|${e.type}|${e.date}",
            "${e.type.ifBlank { "Exam" }} tomorrow · ${e.courseName}",
            listOf(e.time, e.venue, e.seat.takeIf { it.isNotBlank() }?.let { "Seat $it" })
                .filter { !it.isNullOrBlank() }.joinToString(" · "),
        )
    }
    return out
}

/** A reminder to post at [at]. */
data class ClassReminder(val at: LocalDateTime, val alert: Alert)

/**
 * Before-class reminders for the classes starting in the next [hours], [AlertPrefs.beforeClass]
 * minutes ahead: every class, or only the ones near the line. Each says the room and what
 * missing it would cost. Holidays and swapped day orders follow the calendar, as Today does.
 */
fun classReminders(
    snapshot: Snapshot,
    prefs: AlertPrefs,
    now: LocalDateTime,
    hours: Long = 36,
    week: Map<Int, List<ClassSlot>> = weekOf(snapshot),
): List<ClassReminder> {
    if (prefs.beforeClass <= 0) return emptyList()

    val end = now.plusHours(hours)
    val out = ArrayList<ClassReminder>()
    var day = now.toLocalDate()
    while (!day.atStartOfDay().isAfter(end)) {
        val order = snapshot.calendar?.timetableDay(day) ?: if (snapshot.calendar == null) day.dayOfWeek.value else null
        for (slot in order?.let { week[it] }.orEmpty()) {
            if (slot.meeting.start !in 0..1439) continue
            val start = day.atTime(slot.meeting.start / 60, slot.meeting.start % 60)
            val at = start.minusMinutes(prefs.beforeClass.toLong())
            if (!at.isAfter(now) || start.isAfter(end)) continue
            val row = slot.attendance?.takeIf { !snapshot.attendanceExempt && prefs.attendance && !prefs.mutes(it) }
            if (prefs.beforeClassNearLine && (row == null || !prefs.nearLine(row))) continue
            val title = "${slot.course.courseName} · ${clock(slot.meeting.start)}"
            val status = when {
                row == null -> if (slot.isLab) "Lab" else "Theory"
                row.atRisk -> "${row.shown} · attend next ${row.mustAttend}"
                row.canSkipNow == 0 -> "${row.shown} · don't skip"
                else -> "${row.shown} · " + skipsLeft(row.canSkipNow)
            }
            val text = listOfNotNull(slot.course.venue.ifBlank { null }, status).joinToString(" · ")
            out += ClassReminder(at, Alert(AlertChannel.Classes, "class:${slot.course.classId}|${slot.meeting.slot}|$start", title, text))
        }
        day = day.plusDays(1)
    }
    return out.sortedBy { it.at }
}

/** "no skips left", "1 skip left", "3 skips left". */
internal fun skipsLeft(n: Int): String = when (n) {
    0 -> "no skips left"
    1 -> "1 skip left"
    else -> "$n skips left"
}

/** "8.5", "10", never "10.0". */
internal fun num(v: Double): String =
    if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(Locale.ENGLISH, v).trimEnd('0').trimEnd('.')
