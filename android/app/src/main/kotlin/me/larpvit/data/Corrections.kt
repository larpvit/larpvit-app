package me.larpvit.data

import me.larpvit.vtop.AttendanceDay
import org.json.JSONArray
import org.json.JSONObject

/**
 * A day VTOP has you absent for that you say you attended, or were on duty for. Kept on the
 * phone so you can show your faculty the list, and so larpVIT can tell you when VTOP fixes it.
 * [course] is the attendance row's key, [date] and [slot] as VTOP's day-by-day list writes them.
 */
data class Correction(val course: String, val date: String, val slot: String, val onDuty: Boolean, val at: Long) {
    val id: String get() = "$course|$date|$slot"
}

enum class CorrectionState {
    /** VTOP still has you absent. */
    Waiting,

    /** VTOP now has you present or on duty. */
    Fixed,

    /** VTOP no longer lists that class at all. */
    Gone,
}

/** Where [c] stands in [s]'s day-by-day attendance. */
fun Correction.stateIn(s: Snapshot): CorrectionState {
    val lines = s.history[course].orEmpty().filter { it.date == date && it.slot == slot }
    return when {
        lines.isEmpty() -> CorrectionState.Gone
        lines.all { it.status == AttendanceDay.Status.Present || it.status == AttendanceDay.Status.OnDuty } -> CorrectionState.Fixed
        else -> CorrectionState.Waiting
    }
}

/** The ones VTOP fixed between [old] and [new]: what to tell you about after a sync. */
fun fixedBetween(old: Snapshot?, new: Snapshot, list: List<Correction>): List<Correction> =
    if (old == null) emptyList()
    else list.filter { it.stateIn(old) == CorrectionState.Waiting && it.stateIn(new) == CorrectionState.Fixed }

/**
 * The still-open ones as a message for your faculty: course, date, slot and what you were,
 * course by course, ready to paste into an email. Faculty know a course by VTOP's name, so
 * [vtopNames] (by code) goes in rather than the name you gave it.
 */
fun correctionsMessage(list: List<Correction>, s: Snapshot, vtopNames: Map<String, String> = emptyMap()): String {
    val open = list.filter { it.stateIn(s) == CorrectionState.Waiting }
    if (open.isEmpty()) return ""
    val byCourse = open.groupBy { it.course }
    return buildString {
        append("VTOP shows me absent for these classes, but I was there:\n")
        byCourse.forEach { (key, days) ->
            val row = s.attendance.firstOrNull { it.key == key }
            append("\n").append(row?.let { "${it.courseCode} ${vtopNames[it.courseCode] ?: it.courseName} (${it.classType})" } ?: key).append("\n")
            days.sortedBy { vtopDate(it.date) }.forEach { c ->
                append("  ").append(c.date).append(" · ").append(c.slot).append(if (c.onDuty) " · on duty" else " · present").append("\n")
            }
        }
    }.trimEnd()
}

internal fun correctionsToJson(list: List<Correction>): String = JSONArray(list.map {
    JSONObject().put("course", it.course).put("date", it.date).put("slot", it.slot).put("od", it.onDuty).put("at", it.at)
}).toString()

internal fun correctionsFromJson(text: String?): List<Correction> = runCatching {
    val a = JSONArray(text ?: return emptyList())
    List(a.length()) { a.getJSONObject(it) }.map {
        Correction(it.getString("course"), it.getString("date"), it.getString("slot"), it.optBoolean("od"), it.optLong("at"))
    }
}.getOrDefault(emptyList())

/**
 * Attendance as it will stand once VTOP fixes what you marked: each class still absent on VTOP
 * that you say you attended or were on duty for counts as attended, here on the phone only.
 * Run after labs are counted in sessions; a lab still in VTOP's periods counts each session twice.
 */
fun Snapshot.withCorrections(list: List<Correction>): Snapshot {
    if (list.isEmpty() || history.isEmpty()) return this
    val open = list.filter { it.stateIn(this) == CorrectionState.Waiting }.groupBy { it.course }
    if (open.isEmpty()) return this
    val rows = attendance.map { row ->
        val mine = open[row.key] ?: return@map row
        val lines = history[row.key].orEmpty()
        val days = lines.groupBy { it.date }
        val double = isLabType(row.classType) && row.total == 2 * days.size && days.values.all { it.size == 1 }
        val add = mine.size * if (double) 2 else 1
        row.copy(attended = (row.attended + add).coerceAtMost(row.total))
    }
    return copy(attendance = rows)
}

/** How many of [key]'s classes you've marked that VTOP hasn't fixed yet. */
fun List<Correction>.openFor(key: String, s: Snapshot): Int = count { it.course == key && it.stateIn(s) == CorrectionState.Waiting }
