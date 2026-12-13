package me.larpvit.data

import java.time.LocalDate
import java.time.LocalDateTime
import me.larpvit.vtop.Exam
import me.larpvit.vtop.Meeting

internal data class RevisionBlock(val day: LocalDate, val start: Int, val exam: Exam)

/** One morning and one afternoon/evening session. Keep exam days clear even without times. */
internal fun revisionPlan(
    now: LocalDateTime,
    exams: List<Pair<Exam, LocalDate>>,
    meetings: (LocalDate) -> List<Meeting>,
): List<RevisionBlock> = buildList {
    val today = now.toLocalDate()
    val ordered = exams.sortedBy { it.second }
    val counts = mutableMapOf<String, Int>()
    for (offset in 0L..6L) {
        val day = today.plusDays(offset)
        if (ordered.any { it.second == day }) continue
        val busy = meetings(day)
        val used = mutableSetOf<String>()
        for (window in listOf(540..735 step 15, 840..1215 step 15)) {
            val start = window.firstOrNull { t ->
                (offset > 0 || t >= now.hour * 60 + now.minute + 5) &&
                    busy.none { t < it.end + 10 && t + 55 > it.start }
            } ?: continue
            // Prioritise tomorrow, then rotate courses, breaking ties by exam date.
            val (exam, _) = ordered.filter { (e, date) ->
                date > day && e.courseCode.isNotBlank() && e.courseCode !in used
            }.minWithOrNull(compareBy<Pair<Exam, LocalDate>>(
                { it.second != day.plusDays(1) }, { counts[it.first.courseCode] ?: 0 }
            )) ?: break
            add(RevisionBlock(day, start, exam))
            used.add(exam.courseCode)
            counts[exam.courseCode] = (counts[exam.courseCode] ?: 0) + 1
        }
    }
}
