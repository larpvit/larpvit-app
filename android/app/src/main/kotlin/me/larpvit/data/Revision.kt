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

internal val RevisionBlock.key: String get() = "$day|${exam.courseCode}|${exam.type}|${exam.date}|${start < 840}"

/** Free alternatives before this exam. Offer the first fit in each half day. */
internal fun alternatives(
    block: RevisionBlock, now: LocalDateTime, exams: List<Pair<Exam, LocalDate>>,
    occupied: List<RevisionBlock>, meetings: (LocalDate) -> List<Meeting>,
): List<RevisionBlock> = buildList {
    val until = exams.firstOrNull { it.first == block.exam }?.second ?: return@buildList
    for (offset in 0L..6L) {
        val date = now.toLocalDate().plusDays(offset)
        if (date >= until || exams.any { it.second == date }) continue
        val busy = meetings(date)
        for (window in listOf(540..735 step 15, 840..1215 step 15)) {
            val t = window.firstOrNull { t ->
                (offset > 0 || t >= now.hour * 60 + now.minute + 5) &&
                    (date != block.day || t != block.start) &&
                    busy.none { t < it.end + 10 && t + 55 > it.start } &&
                    occupied.none { it.day == date && t < it.start + 45 && it.start < t + 45 }
            } ?: continue
            add(block.copy(day = date, start = t))
        }
    }
}

internal fun revisedBlocks(
    base: List<RevisionBlock>, actions: Map<String, String>, now: LocalDateTime,
    exams: List<Pair<Exam, LocalDate>>, meetings: (LocalDate) -> List<Meeting>,
): Map<String, RevisionBlock> {
    // Rebuild a moved session from its exam even when the source day has passed.
    // A new auto-generated suggestion must never displace a student's saved time.
    val result = linkedMapOf<String, RevisionBlock>()
    for ((key, saved) in actions) {
        val parts = key.split('|')
        if (parts.size != 5 || '/' !in saved) continue
        val (exam, until) = exams.firstOrNull { (e, _) ->
            e.courseCode == parts[1] && e.type == parts[2] && e.date == parts[3]
        } ?: continue
        val day = runCatching { LocalDate.parse(saved.substringBefore('/')) }.getOrNull() ?: continue
        val start = saved.substringAfter('/').toIntOrNull() ?: continue
        if (day < now.toLocalDate() || day >= until || exams.any { it.second == day }) continue
        if (meetings(day).any { start < it.end + 10 && start + 55 > it.start }) continue
        result[key] = RevisionBlock(day, start, exam)
    }
    for (b in base) {
        if (b.key in result || result.values.any { it.day == b.day && b.start < it.start + 45 && b.start + 45 > it.start }) continue
        result[b.key] = b
    }
    return result
}

internal fun revisionAnchor(saved: String?, now: LocalDateTime): LocalDateTime =
    saved?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        ?.takeIf { it.toLocalDate() == now.toLocalDate() && it <= now } ?: now

/** Keep unchanged blocks and existing reservations intact, even when some moves won't fit. */
internal fun redistributeSkipped(
    blocks: Map<String, RevisionBlock>, actions: Map<String, String>, now: LocalDateTime,
    exams: List<Pair<Exam, LocalDate>>, meetings: (LocalDate) -> List<Meeting>,
): Map<String, String> {
    val reserved = blocks.values.toMutableList()
    val result = actions.toMutableMap()
    for ((key, block) in blocks.entries.sortedWith(compareBy({ it.value.day }, { it.value.start }))) {
        if (actions["status|$key"] != "Skip") continue
        val next = alternatives(block, now, exams, reserved, meetings).firstOrNull {
            it.day > block.day || (it.day == block.day && it.start > block.start)
        } ?: continue
        reserved.add(next)
        result.remove("status|$key")
        result[key] = "${next.day}/${next.start}"
    }
    return result
}
