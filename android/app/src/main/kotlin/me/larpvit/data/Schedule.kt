package me.larpvit.data

import me.larpvit.vtop.AttendanceRow
import me.larpvit.vtop.FacultyInfo
import me.larpvit.vtop.Meeting
import me.larpvit.vtop.SlotTimes
import me.larpvit.vtop.TimetableCourse
import java.math.BigInteger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

const val THRESHOLD = 0.75

/** One class in the week, with its attendance row when we can match it. */
data class ClassSlot(val course: TimetableCourse, val meeting: Meeting, val attendance: AttendanceRow?) {
    val isLab: Boolean get() = isLabType(course.courseType) || meeting.slot.startsWith("L")
}

fun isLabType(type: String) = "lab" in type.lowercase()

/** Identifies a course's attendance row across syncs: theory and lab of one course differ. */
val AttendanceRow.key: String get() = "$courseCode|$classType"

/*
 * The 75% rule (with CGPA under 9) is on the percentage rounded *up*: 74.01% counts as 75%
 * and is in, exactly 74% is out. So the shown percentage is the ceiling (a "75%" on screen
 * always means you're in), and every check below is integer arithmetic on attended/total,
 * with "in" as 100·attended > 74·total, so no floating-point edge can tip a borderline
 * course either way.
 */

/** attended/total as a whole percentage, rounded up. No classes yet counts as 0. */
val AttendanceRow.percent: Int
    get() = if (total == 0) 0 else ceilDiv(attended * 100, total)

/** The percentage as shown: "80%", or a dash before the first class. */
val AttendanceRow.shown: String
    get() = if (total == 0) "—" else "$percent%"

/** The figure without its sign, for chips: "80", or a dash. */
val AttendanceRow.figure: String
    get() = if (total == 0) "—" else "$percent"

/** The percentage as a screen reader says it. */
val AttendanceRow.spoken: String
    get() = if (total == 0) "no classes yet" else "$percent percent"

/** a/b rounded up, for a ≥ 0 and b > 0. */
private fun ceilDiv(a: Int, b: Int) = (a + b - 1) / b

/** At or above 75% once rounded up: more than 74% on the exact fraction. */
private fun inLine(attended: Int, total: Int) = total == 0 || 100 * attended > 74 * total

/**
 * The mean of every course's exact attended/total, rounded up once at the end; each
 * course counts the same however many classes it has. Exact (a common denominator) so
 * the ceiling can't slip; null when no course has held a class.
 */
fun overallPercent(rows: List<AttendanceRow>): Int? {
    val held = rows.filter { it.total > 0 }
    if (held.isEmpty()) return null
    var num = BigInteger.ZERO
    var den = BigInteger.ONE
    for (r in held) {
        val t = r.total.toBigInteger()
        num = num * t + r.attended.toBigInteger() * den
        den *= t
    }
    val d = den * held.size.toBigInteger()
    return ((num * 100.toBigInteger() + d - BigInteger.ONE) / d).toInt()
}

val AttendanceRow.atRisk: Boolean get() = !inLine(attended, total)

/** Classes you can miss in a row from now and still sit at or above 75%. */
val AttendanceRow.canSkipNow: Int
    get() = if (atRisk) 0 else Math.floorDiv(100 * attended - 74 * total - 1, 74).coerceAtLeast(0)

/** Classes to attend in a row to climb back to 75%. */
val AttendanceRow.mustAttend: Int
    get() = if (atRisk) (74 * total - 100 * attended) / 26 + 1 else 0

/** Whether missing the next [n] classes takes this course below 75%. */
fun AttendanceRow.belowAfterMissing(n: Int): Boolean = !inLine(attended, total + n)

/** The percentage (rounded up) after missing the next [n] classes. */
fun AttendanceRow.afterMissing(n: Int): Int =
    if (total + n == 0) 0 else ceilDiv(attended * 100, total + n)

fun AttendanceRow.hint(): String =
    if (atRisk) "go to the next $mustAttend to get back to 75%"
    else "can skip $canSkipNow and stay at 75%"

/** Matches a timetable course to its attendance row: class id first, then code + theory/lab. */
fun matchAttendance(course: TimetableCourse, rows: List<AttendanceRow>): AttendanceRow? =
    rows.firstOrNull { it.classId.isNotEmpty() && it.classId == course.classId }
        ?: rows.firstOrNull { it.courseCode == course.courseCode && isLabType(it.classType) == isLabType(course.courseType) }
        ?: rows.firstOrNull { it.courseCode == course.courseCode }

/** Every class of the week, by weekday (1 = Monday), in time order. */
fun weekOf(snapshot: Snapshot): Map<Int, List<ClassSlot>> =
    snapshot.timetable
        .flatMap { course ->
            val att = matchAttendance(course, snapshot.attendance)
            SlotTimes.meetings(course.slot).map { ClassSlot(course, it, att) }
        }
        .groupBy { it.meeting.day }
        .mapValues { (_, v) -> v.sortedBy { it.meeting.start } }

data class TodayPlan(
    val today: List<ClassSlot>,
    val now: ClassSlot?,
    /** The next class, today or on a later day. */
    val next: ClassSlot?,
    /** Days from today to [next] (0 = today). */
    val nextInDays: Int,
    val done: Int,
    /** The date [next] falls on (its weekday can differ from the slot's when a day order swaps it). */
    val nextDate: LocalDate? = null,
    /** Today's calendar entry, when the calendar knows it (a holiday, an exam day…). */
    val calendarDay: CalDay? = null,
)

/**
 * Now and next. With a [calendar], holidays and exam days have no classes and a
 * substituted day (a Saturday running Monday's order) uses that weekday's timetable.
 */
fun planFor(week: Map<Int, List<ClassSlot>>, at: LocalDateTime, calendar: AcademicCalendar? = null): TodayPlan {
    val date = at.toLocalDate()
    fun classesOn(d: LocalDate) = classesOn(week, d, calendar)
    val minute = at.hour * 60 + at.minute
    val today = classesOn(date)
    val now = today.firstOrNull { minute >= it.meeting.start && minute < it.meeting.end }
    var next = today.firstOrNull { it.meeting.start > minute }
    var inDays = 0
    if (next == null) {
        for (d in 1..21) {
            val first = classesOn(date.plusDays(d.toLong())).firstOrNull()
            if (first != null) {
                next = first
                inDays = d
                break
            }
        }
    }
    return TodayPlan(
        today, now, next, inDays, today.count { it.meeting.end <= minute },
        next?.let { date.plusDays(inDays.toLong()) }, calendar?.day(date),
    )
}

/**
 * The classes on [date]: the timetable of the weekday the calendar says it runs (a
 * Saturday on Wednesday's order gets Wednesday's classes); none on holidays and exam days.
 */
fun classesOn(week: Map<Int, List<ClassSlot>>, date: LocalDate, calendar: AcademicCalendar?): List<ClassSlot> {
    val wd = if (calendar != null) calendar.timetableDay(date) else date.dayOfWeek.value
    return wd?.let { week[it] }.orEmpty()
}

/** The dates the Week tab shows: Monday to Sunday of this week, or of the coming one on a Sunday. */
fun weekDates(today: LocalDate): List<LocalDate> {
    val monday = if (today.dayOfWeek == DayOfWeek.SUNDAY) today.plusDays(1) else today.with(DayOfWeek.MONDAY)
    return (0..6).map { monday.plusDays(it.toLong()) }
}

/**
 * What the calendar changes about [date], in a few words ("Runs Wednesday's timetable",
 * "Holiday: Deepavali", "CAT-2: no regular classes"); null for an ordinary day.
 */
fun AcademicCalendar.dayNote(date: LocalDate): String? {
    val d = day(date) ?: return null
    return when {
        d.instructional -> d.dayOrder.takeIf { it in 1..7 && it != date.dayOfWeek.value }
            ?.let { "Runs ${DayOfWeek.of(it).getDisplayName(TextStyle.FULL, Locale.ENGLISH)}'s timetable" }
        d.exam -> "${d.type}: no regular classes"
        d.type.equals("Holiday", ignoreCase = true) -> d.note?.let { "Holiday: $it" }
        d.type.equals("None", ignoreCase = true) -> null
        else -> d.note ?: d.type
    }
}

/**
 * Which weekday's timetable each past date actually followed, read off your attendance
 * history: a class in slot A1 (which meets on Monday) on a Saturday means that Saturday
 * ran Monday's order. Only dates whose slots agree on one weekday are kept.
 */
fun Snapshot.observedDayOrders(): Map<LocalDate, Int> =
    history.values.flatten()
        .mapNotNull { d ->
            // VTOP's Day/Time column says the order outright; the slot is the fallback.
            val days = d.dayOrder?.let { setOf(it) } ?: SlotTimes.meetings(d.slot).map { m -> m.day }.toSet()
            vtopDate(d.date)?.let { it to days }
        }
        .filter { (_, days) -> days.isNotEmpty() }
        .groupBy({ it.first }, { it.second })
        .mapNotNull { (date, sets) ->
            // Every class that day must fit one weekday; a lab pair and a theory slot can both point to it.
            sets.reduce { a, b -> a intersect b }.singleOrNull()?.let { date to it }
        }
        .toMap()

/** The calendar, corrected wherever your attendance shows a past day followed another order. */
fun Snapshot.effectiveCalendar(): AcademicCalendar? {
    val cal = calendar ?: return null
    val seen = observedDayOrders()
    if (seen.isEmpty()) return cal
    return cal.copy(days = cal.days.map { d ->
        val actual = seen[d.date] ?: return@map d
        if (d.instructional && d.dayOrder == actual) d else d.copy(type = "Instructional", dayOrder = actual)
    })
}

/**
 * Classes of [row]'s course still to come this semester, from [at] to the last theory
 * (or lab) day. Null without a calendar, since the end date is unknown.
 */
fun Snapshot.remainingFor(row: AttendanceRow, at: LocalDateTime): Int? {
    val cal = effectiveCalendar() ?: return null
    val meetings = meetingsFor(row)
    if (meetings.isEmpty()) return null
    val end = cal.endFor(isLabType(row.classType)) ?: return null
    if (java.time.temporal.ChronoUnit.DAYS.between(at.toLocalDate(), end) > 400) return null
    var count = 0
    var d = at.toLocalDate()
    while (!d.isAfter(end)) {
        count += countOn(meetings, cal, d, at)
        if (d == end) break
        d = d.plusDays(1)
    }
    return count
}

/** The weekly meetings of [row]'s course (a lab session is one meeting, as VTOP counts it). */
fun Snapshot.meetingsFor(row: AttendanceRow, week: Map<Int, List<ClassSlot>> = weekOf(this)): List<Meeting> =
    week.values.flatten().filter { it.attendance?.key == row.key }.map { it.meeting }

/** The last teaching day for labs, or for theory. */
fun AcademicCalendar.endFor(lab: Boolean): LocalDate? = if (lab) lastLab else lastTheory

/**
 * How many of [meetings] are held on [d]: by the calendar's day order (none on a holiday
 * or exam day), or the date's own weekday without a calendar. On [at]'s day, only the
 * ones that haven't started yet.
 */
fun countOn(meetings: List<Meeting>, cal: AcademicCalendar?, d: LocalDate, at: LocalDateTime): Int {
    val wd = (if (cal != null) cal.timetableDay(d) else d.dayOfWeek.value) ?: return 0
    val minute = at.hour * 60 + at.minute
    return meetings.count { it.day == wd && (d != at.toLocalDate() || it.start > minute) }
}

/** How many of the [remaining] classes you can miss and still finish at or above 75%. Negative: out of reach. */
fun AttendanceRow.skipTillEnd(remaining: Int): Int =
    if (total.toLong() + remaining == 0L) 0
    else Math.floorDiv(100L * attended + 26L * remaining - 74L * total - 1, 100L)
        .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

/** Short form for the home card and collapsed rows, using the same rule as the full hint. */
fun AttendanceRow.summary(remaining: Int?): String = when {
    remaining == 0 -> "No classes left"
    atRisk && remaining != null && skipTillEnd(remaining) < 0 -> "75% out of reach · $remaining left"
    atRisk -> "Attend next $mustAttend"
    canSkipNow == 0 -> "At the limit"
    else -> "Can miss ${minOf(canSkipNow, remaining ?: canSkipNow)}"
}

/** The hint under a course: a semester budget when [remaining] is known, else the next-classes version. */
fun AttendanceRow.hint(remaining: Int?): String {
    if (remaining == null) return hint()
    val k = skipTillEnd(remaining)
    return when {
        remaining == 0 -> if (atRisk) "no classes left to reach 75%" else "no classes left"
        k < 0 -> "75% can't be reached with $remaining classes left"
        atRisk -> "go to the next $mustAttend to get back to 75% ($remaining left)"
        k >= remaining -> if (remaining == 1) "can skip the last one" else "can skip all $remaining left"
        else -> "can skip $k of the $remaining left"
    }
}

fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

private val FacultyTitle = Regex("""^(DR|PROF|MR|MRS|MS)\.?\s+""")
private val NotALetter = Regex("[^A-Z ]")
private val Spaces = Regex("\\s+")

/** "Dr. Asha  Raman" and "ASHA RAMAN" match: uppercase, titles and punctuation dropped. */
fun facultyKey(name: String): String =
    name.uppercase().replace(FacultyTitle, "").replace(NotALetter, " ").trim().replace(Spaces, " ")

/** A faculty refresh is due weekly from the last completed attempt, not only from a
 *  complete success. The success stamp counts too, for caches from before attempts. */
internal fun facultyRefreshDue(facultyAt: Long, facultyTriedAt: Long, now: Long): Boolean {
    val last = maxOf(facultyAt, facultyTriedAt)
    return last == 0L || now - last > 7 * 24 * 3_600_000L
}

/** Fresh cards plus cached cards for teachers still present, with fresh cards first
 *  so a directory spelling that differs from the timetable is kept. */
internal fun pruneFacultyCards(fresh: List<FacultyInfo>, cached: List<FacultyInfo>, presentNames: Collection<String>): List<FacultyInfo> {
    val present = presentNames.map(::facultyKey).toSet()
    return (fresh + cached.filter { facultyKey(it.name) in present }).distinctBy { facultyKey(it.name) }
}

/** Where a quick capture lands: one meeting of one course. */
data class CaptureAt(val code: String, val date: LocalDate, val start: Int, val name: String)

/**
 * The class a snap or a quick point belongs to: the one on now, else one that ended in the
 * last two hours (the board is still up, or you're writing it down after), else the next.
 */
fun captureTarget(week: Map<Int, List<ClassSlot>>, at: LocalDateTime, calendar: AcademicCalendar? = null): CaptureAt? {
    val plan = planFor(week, at, calendar)
    val minute = at.hour * 60 + at.minute
    val date = at.toLocalDate()
    plan.now?.let { return CaptureAt(it.course.courseCode, date, it.meeting.start, it.course.courseName) }
    plan.today.lastOrNull { it.meeting.end <= minute && minute - it.meeting.end <= 120 }
        ?.let { return CaptureAt(it.course.courseCode, date, it.meeting.start, it.course.courseName) }
    val next = plan.next ?: return null
    return CaptureAt(next.course.courseCode, plan.nextDate ?: date, next.meeting.start, next.course.courseName)
}

fun Snapshot.recoveryDate(row: AttendanceRow, at: LocalDateTime): LocalDate? {
    if (!row.atRisk || attendanceExempt) return null
    val cal = effectiveCalendar() ?: return null
    val end = cal.endFor(isLabType(row.classType)) ?: return null
    if (java.time.temporal.ChronoUnit.DAYS.between(at.toLocalDate(), end) > 400) return null
    val meetings = meetingsFor(row)
    var left = row.mustAttend
    var date = at.toLocalDate()
    while (date <= end) {
        left -= countOn(meetings, cal, date, at)
        if (left <= 0) return date
        if (date == end) break
        date = date.plusDays(1)
    }
    return null
}

internal data class ExamBudget(val exam: String, val skips: Int, val reachable: Boolean)

/** Furthest day [examBudget] counts to, so a far-future calendar date cannot spin the day loop. */
private const val EXAM_BUDGET_MAX_DAYS = 400L

/** Project the cumulative percentage at the next cutoff, attending every other meeting. */
internal fun Snapshot.examBudget(slot: ClassSlot, at: LocalDateTime): ExamBudget? {
    val row = slot.attendance ?: return null
    if (row.attended < 0 || row.total < 0 || row.attended > row.total) return null
    if (attendanceExempt) return null
    val today = at.toLocalDate()
    val cal = effectiveCalendar()
    val lab = slot.isLab
    val end = cal?.endFor(lab)
    val cat = if (lab) null else catStarts(today).minByOrNull { it.second }
    val finalName = if (lab) "Lab FAT" else "FAT"
    val finalStart = exams.filter {
        it.type.filter(Char::isLetter).equals(if (lab) "LabFAT" else "FAT", true) &&
            it.courseCode == row.courseCode
    }.mapNotNull { vtopDate(it.date) }.minOrNull()
    if (finalStart != null && finalStart <= today) return null
    val calendarFat = cal?.days?.filter { it.date > today && it.type.filter(Char::isLetter).equals(finalName.replace(" ", ""), true) }?.minOfOrNull { it.date }
    val finalDay = listOfNotNull(end, finalStart?.minusDays(1), calendarFat?.minusDays(1)).minOrNull()
    // Compare by stepping back from the CAT start: finalDay can be LocalDate.MAX, where
    // plusDays(1) would throw. The CAT start is after today, so minusDays(1) is safe.
    val cutoff = cat?.takeIf { finalDay == null || it.second.minusDays(1) <= finalDay }
    val rawThrough = cutoff?.second?.minusDays(1) ?: finalDay ?: return null
    if (rawThrough < today) return null
    val limit = if (today.isAfter(LocalDate.MAX.minusDays(EXAM_BUDGET_MAX_DAYS))) LocalDate.MAX
        else today.plusDays(EXAM_BUDGET_MAX_DAYS)
    val through = minOf(rawThrough, limit)
    val meetings = meetingsFor(row)
    if (meetings.isEmpty()) return null
    var remaining = 0L
    var date = today
    while (true) {
        remaining += countOn(meetings, cal, date, at)
        if (date == through) break
        date = date.plusDays(1)
    }
    val remainingCount = remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    // Complete day history proves the row is in sessions (including normalized rows).
    // Without it, budget for two periods per missed lab to avoid overstating skips.
    if (isLabType(row.classType) != lab) return null
    val uncertain = lab && row.total > 0 && history[row.key]?.distinctBy { it.date }?.size != row.total
    val possible = row.skipsInSessions(remainingCount, uncertain)
    return ExamBudget(cutoff?.first ?: finalName, possible.coerceIn(0, remainingCount), possible >= 0)
}

internal fun AttendanceRow.skipsInSessions(remaining: Int, mayCountPeriods: Boolean): Int {
    if (!mayCountPeriods) return skipTillEnd(remaining)
    val paired = Math.floorDiv(skipTillEnd(remaining.coerceAtMost(Int.MAX_VALUE / 2) * 2), 2)
    return minOf(skipTillEnd(remaining), paired)
}
