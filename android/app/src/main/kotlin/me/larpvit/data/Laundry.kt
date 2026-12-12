package me.larpvit.data

import me.larpvit.vtop.Campus
import me.larpvit.vtop.HostelInfo
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Chennai's hostel laundry rota: each block takes its rooms in turn, Monday to Saturday,
 * with nothing on Sunday. From the rota students put together in September 2025; a student whose day has
 * moved sets their own on the hostel screen. Vellore has no fixed days.
 */
object Laundry {
    /** Block and M or F to the room ranges for Monday to Saturday, in order. */
    private val chennai: Map<String, List<IntRange>> = mapOf(
        "A|M" to listOf(112..336, 337..542, 543..812, 813..1031, 1032..1243, 1244..1523),
        "B|F" to listOf(101..437, 438..714, 715..924, 925..1129, 1130..1340, 1341..1551),
        "C|F" to listOf(113..337, 338..535, 536..735, 736..936, 937..1135, 1136..9999),
        "C|M" to listOf(1502..1647, 101..402, 403..729, 730..944, 945..1220, 1221..1501),
        "D1|M" to listOf(116..405, 406..625, 626..908, 909..1129, 1130..1409, 1410..1629),
        "D2|M" to listOf(101..319, 320..602, 603..821, 822..1131, 1132..1414, 1415..1635),
        "E|M" to listOf(201..207, 208..215, 216..223, 224..232, 233..245, 246..353),
    )

    /** "A", "D1"… from VTOP's block name ("A Block", "D-1 Block", "Ladies Hostel B"). */
    internal fun blockOf(name: String): String? {
        val t = name.uppercase().replace(Regex("\\b(BLOCK|HOSTEL|LADIES|MENS?|MEN'S|WOMEN'?S?|BOYS|GIRLS)\\b"), " ")
        val m = Regex("\\b([A-E])\\s*-?\\s*([12])?\\b").find(t) ?: return null
        return m.groupValues[1] + m.groupValues[2]
    }

    /** The room's number ("A-1012" → 1012). */
    internal fun roomOf(text: String): Int? = Regex("\\d{3,4}").findAll(text).lastOrNull()?.value?.toIntOrNull()

    /** Where the rota puts this room, with the range it falls in; null off the rota. */
    fun lookup(campus: Campus, hostel: HostelInfo?, gender: String): Pair<DayOfWeek, IntRange>? {
        if (campus != Campus.Chennai || hostel == null) return null
        val block = blockOf(hostel.block) ?: return null
        val room = roomOf(hostel.room) ?: return null
        val g = if (gender.trim().uppercase().startsWith("F")) "F" else "M"
        val ranges = chennai["$block|$g"] ?: chennai.entries.singleOrNull { it.key.startsWith("$block|") }?.value ?: return null
        val i = ranges.indexOfFirst { room in it }.takeIf { it >= 0 } ?: return null
        return DayOfWeek.of(i + 1) to ranges[i]
    }

    /** Whether this campus has a rota at all, so the hostel screen offers to set a day. */
    fun hasRota(campus: Campus) = campus == Campus.Chennai

    /** Your day: the one you set, else the rota's. */
    fun dayFor(prefs: AlertPrefs, campus: Campus, hostel: HostelInfo?, gender: String): DayOfWeek? =
        if (!hasRota(campus)) null else prefs.laundryDay.takeIf { it in 1..6 }?.let(DayOfWeek::of) ?: lookup(campus, hostel, gender)?.first

    /** The next laundry days from [today], today included. */
    fun next(day: DayOfWeek, today: LocalDate): LocalDate {
        var d = today
        while (d.dayOfWeek != day) d = d.plusDays(1)
        return d
    }

    /** At 8 PM the evening before: the next few, soonest first. */
    fun reminders(day: DayOfWeek?, now: LocalDateTime): List<MealReminder> {
        if (day == null) return emptyList()
        return (0L..3L).map { next(day, now.toLocalDate().plusDays(1)).plusWeeks(it) }.mapNotNull { d ->
            val at = d.minusDays(1).atTime(LocalTime.of(20, 0))
            if (!at.isAfter(now)) return@mapNotNull null
            MealReminder(at, Alert(AlertChannel.Meals, "laundry:$d", "Laundry tomorrow", "Tomorrow is your room's laundry day."))
        }
    }
}
