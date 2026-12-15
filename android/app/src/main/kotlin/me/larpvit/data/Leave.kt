package me.larpvit.data

import me.larpvit.vtop.AttendanceRow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/** Where a course stands after a planned leave. */
enum class LeaveVerdict {
    /** Still at or above 75% right after. */
    Safe,

    /** Below 75% after, but there are enough classes left to climb back. */
    Recoverable,

    /** Below 75% after, and not enough classes left this semester to get back. */
    OutOfReach,

    /** CGPA 9 or more: the 75% rule doesn't apply. */
    Exempt,
}

/**
 * One course after the leave: [missed] of its classes fall on the days you picked, the
 * [between] ones before your last leave day are taken as attended, and [after] is the
 * row as it would stand then. [left] is how many of its classes remain after that.
 */
data class LeaveImpact(
    val row: AttendanceRow,
    val missed: Int,
    val between: Int,
    val after: AttendanceRow,
    val left: Int?,
    val verdict: LeaveVerdict,
    /** False when the course has no slot in the timetable, so its classes can't be counted. */
    val inTimetable: Boolean,
    /** The row the evening before each CAT still ahead ("CAT 1" to the row then), leave included. */
    val beforeCats: List<Pair<String, AttendanceRow>> = emptyList(),
)

private val vtopDay = DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("dd-MMM-yyyy").toFormatter(Locale.ENGLISH)

/**
 * The first day of each CAT after [today]: from the academic calendar, or else from the
 * exam schedule once VTOP has put one up. "CAT 1" and "CAT 2", in order.
 */
fun Snapshot.catStarts(today: LocalDate): List<Pair<String, LocalDate>> {
    val fromCal = effectiveCalendar()?.examWindows().orEmpty()
        .filter { it.first.startsWith("CAT", ignoreCase = true) }
        .groupBy { if (it.first.endsWith("2")) "CAT 2" else "CAT 1" }
        .mapValues { (_, w) -> w.minOf { it.second } }
    val fromExams = exams.mapNotNull { e ->
        val t = e.type.uppercase().replace(Regex("[^A-Z0-9]"), "")
        val name = when (t) { "CAT1", "CATI" -> "CAT 1"; "CAT2", "CATII" -> "CAT 2"; else -> return@mapNotNull null }
        runCatching { LocalDate.parse(e.date.trim(), vtopDay) }.getOrNull()?.let { name to it }
    }.groupBy({ it.first }, { it.second }).mapValues { (_, d) -> d.min() }
    return listOf("CAT 1", "CAT 2").mapNotNull { n -> (fromCal[n]?.takeIf { it > today } ?: fromExams[n])?.let { n to it } }
        .filter { it.second.isAfter(today) }
}

/**
 * Every course after missing [dates] (past ones are ignored: VTOP already has them),
 * assuming every other class until the last of them is attended. Day orders, holidays,
 * exam days and each course's last teaching day come from the calendar, and the 75%
 * line is checked in integer arithmetic on the percentage rounded up, as VIT counts it.
 */
fun Snapshot.afterLeave(
    dates: Set<LocalDate>,
    at: LocalDateTime,
    // Each exception flips the all-subjects choice for this course and date.
    exceptions: Map<String, Set<LocalDate>> = emptyMap(),
): List<LeaveImpact> {
    val week = weekOf(this)
    val cal = effectiveCalendar()
    val today = at.toLocalDate()
    val common = dates.filter { !it.isBefore(today) }.toSet()
    // Compare all courses on the same evening, including subject-only leave.
    val last = (common + exceptions.values.flatten()).filter { !it.isBefore(today) }.maxOrNull()
    val cats = catStarts(today)
    return attendance.map { row ->
        val flips = exceptions[row.key].orEmpty().filter { !it.isBefore(today) }.toSet()
        val chosen = (common - flips) + (flips - common)
        val meetings = meetingsFor(row, week)
        val end = cal?.endFor(isLabType(row.classType))
        fun counted(d: LocalDate) = if (end != null && d.isAfter(end)) 0 else countOn(meetings, cal, d, at)
        val missed = chosen.sumOf(::counted)
        var between = 0
        if (last != null) {
            var d = today
            while (!d.isAfter(last)) {
                if (d !in chosen) between += counted(d)
                d = d.plusDays(1)
            }
        }
        val after = row.copy(attended = row.attended + between, total = row.total + between + missed)
        val left = remainingFor(row, at)?.let { (it - missed - between).coerceAtLeast(0) }
        val verdict = when {
            attendanceExempt -> LeaveVerdict.Exempt
            !after.atRisk -> LeaveVerdict.Safe
            left == null || after.skipTillEnd(left) >= 0 -> LeaveVerdict.Recoverable
            else -> LeaveVerdict.OutOfReach
        }
        // Up to the evening before each CAT: the picked days missed, every other class attended.
        val beforeCats = cats.map { (name, start) ->
            var went = 0
            var gone = 0
            var d = today
            while (d.isBefore(start)) {
                if (d in chosen) gone += counted(d) else went += counted(d)
                d = d.plusDays(1)
            }
            name to row.copy(attended = row.attended + went, total = row.total + went + gone)
        }
        LeaveImpact(row, missed, between, after, left, verdict, meetings.isNotEmpty(), beforeCats)
    }.sortedWith(compareBy({ it.missed == 0 }, { it.verdict == LeaveVerdict.Safe }, { it.after.percent }))
}
