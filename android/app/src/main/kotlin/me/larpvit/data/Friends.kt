package me.larpvit.data

import me.larpvit.vtop.SlotTimes
import me.larpvit.vtop.TimetableCourse
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder

/** One class in a shared week: its slot ("A1+TA1", "L31+L32") and the block it's in ("SJT"). */
data class SharedClass(val slot: String, val block: String)

/**
 * A friend's week, from the code they showed or sent you. Only slots and blocks travel: no
 * registration number, courses or faculty. Kept encrypted on this phone, nowhere else.
 */
data class Friend(val id: Long, val name: String, val classes: List<SharedClass>,
    val groups: Set<String> = emptySet(), val updated: Long = 0, val plan: Boolean = false,
)

/**
 * The code a week travels as, in a QR code or a message:
 * `LARPVIT1:<name>:<slot>@<block>,<slot>@<block>…`, the name URL-encoded.
 */
object WeekCode {
    private const val PREFIX = "LARPVIT1:"

    fun encode(name: String, classes: List<SharedClass>): String =
        PREFIX + URLEncoder.encode(name.trim().take(30), "UTF-8") + ":" +
            classes.distinct().joinToString(",") { "${it.slot}@${it.block}" }

    /** The name and classes in [text], which may be a whole message with the code inside; null if there's none. */
    fun decode(text: String): Pair<String, List<SharedClass>>? {
        val at = text.indexOf(PREFIX)
        if (at < 0) return null
        // A real week is well under this; the cap stops a pasted wall of text from
        // becoming thousands of stored classes that every screen then walks.
        val body = text.substring(at + PREFIX.length).trim().substringBefore(' ').substringBefore('\n').take(4096)
        val name = runCatching { URLDecoder.decode(body.substringBefore(':'), "UTF-8") }.getOrNull()?.trim().orEmpty().take(30)
        val classes = body.substringAfter(':', "").split(',').take(200).mapNotNull { c ->
            val slot = c.substringBefore('@').trim().uppercase()
            if (slot.isEmpty() || slot.length > 24 || !Regex("[A-Z0-9+]+").matches(slot)) null else SharedClass(slot, c.substringAfter('@', "").trim().uppercase().take(8))
        }.distinct()
        return if (name.isEmpty() && classes.isEmpty()) null else name.ifEmpty { "Friend" } to classes
    }
}

/** Your own week as it's shared: each class's slot and the block of its room. */
fun List<TimetableCourse>.shared(): List<SharedClass> = map { SharedClass(it.slot.replace(" ", "").uppercase(), blockOf(it.venue)) }.distinct()

/** "SJT-401" → "SJT", "PRP231" → "PRP", "MB-210" → "MB". */
fun blockOf(venue: String): String = venue.trim().takeWhile { it.isLetter() }.uppercase()

/** A stretch everyone is free on [day], and where each of them comes from (their class just before, if any). */
data class FreeWindow(val day: Int, val start: Int, val end: Int, val comingFrom: Map<String, String>)

/** College hours the windows are looked for in: 8:00 to 19:30. */
private const val DAY_START = 8 * 60
private const val DAY_END = 19 * 60 + 30

/**
 * When all of [people] (name → week) are out of class on [day], for at least [minutes]:
 * the gaps between everyone's classes put together, within college hours.
 */
fun freeTogether(people: Map<String, List<SharedClass>>, day: Int, minutes: Int = 30): List<FreeWindow> {
    val busy = people.mapValues { (_, classes) ->
        classes.flatMap { c -> SlotTimes.meetings(c.slot).filter { it.day == day }.map { Triple(it.start, it.end, c.block) } }
    }
    val all = busy.values.flatten().sortedBy { it.first }
    val windows = mutableListOf<Pair<Int, Int>>()
    var free = DAY_START
    all.forEach { (start, end) ->
        if (start - free >= minutes) windows += free to minOf(start, DAY_END)
        free = maxOf(free, end)
    }
    if (DAY_END - free >= minutes) windows += free to DAY_END
    return windows.filter { it.second - it.first >= minutes }.map { (s, e) ->
        FreeWindow(day, s, e, busy.mapNotNull { (who, list) -> list.filter { it.second <= s }.maxByOrNull { it.second }?.let { who to it.third } }.toMap())
    }
}

/** The weekdays anyone has classes on (Monday 1 … Saturday 6), at least Monday to Friday. */
fun teachingDays(people: Collection<List<SharedClass>>): List<Int> =
    ((1..5) + people.flatten().flatMap { c -> SlotTimes.meetings(c.slot).map { it.day } }).filter { it in 1..6 }.distinct().sorted()

internal fun friendsToJson(list: List<Friend>): String = JSONArray(list.map { f ->
    JSONObject().put("groups", JSONArray(f.groups)).put("updated", f.updated).put("plan", f.plan).put("id", f.id).put("name", f.name).put("week", WeekCode.encode(f.name, f.classes))
}).toString()

internal fun friendsFromJson(text: String?): List<Friend> = runCatching {
    val a = JSONArray(text ?: return emptyList())
    List(a.length()) { a.getJSONObject(it) }.mapNotNull { o ->
        WeekCode.decode(o.getString("week"))?.let { (_, classes) -> Friend(o.getLong("id"), o.getString("name"), classes,
            o.optJSONArray("groups")?.let { a -> List(a.length()) { a.getString(it) }.toSet() }.orEmpty(),
            o.optLong("updated"), o.optBoolean("plan", o.getString("name").endsWith(" · plan"))) }
    }
}.getOrDefault(emptyList())

/** Actual overlaps, including multiple separate breaks for the same person. */
data class BreakMatch(val friend: Friend, val windows: List<FreeWindow>, val next: String?)

fun breakMatches(friends: List<Friend>, day: Int, start: Int, end: Int): List<BreakMatch> =
    friends.filter { !it.plan && it.classes.isNotEmpty() }.mapNotNull { f ->
        val windows = freeTogether(mapOf(f.name to f.classes), day).mapNotNull {
            it.copy(start = maxOf(start, it.start), end = minOf(end, it.end)).takeIf { w -> w.end - w.start >= 30 }
        }
        if (windows.isEmpty()) null else BreakMatch(f, windows, f.classes.flatMap { c ->
            SlotTimes.meetings(c.slot).filter { it.day == day && it.start >= windows.first().end }.map { it.start to c.block }
        }.minByOrNull { it.first }?.second)
    }.sortedByDescending { m -> m.windows.maxOf { it.end - it.start } }

data class SharedBreak(val date: java.time.LocalDate, val start: Int, val end: Int, val members: List<Friend>)

/** Every maximal common interval starts at our gap boundary or somebody's class end. */
fun sharedBreaks(date: java.time.LocalDate, matches: List<BreakMatch>): List<SharedBreak> {
    val spans = matches.flatMap { m -> m.windows.map { m.friend to it } }
    return spans.map { it.second.start }.distinct().flatMap { start ->
        val active = spans.filter { it.second.start <= start && it.second.end >= start + 30 }
        active.map { it.second.end }.distinct().map { end ->
            SharedBreak(date, start, end, active.filter { it.second.end >= end }.map { it.first })
        }
    }.groupBy { it.members.map(Friend::id) }.values.map { choices -> choices.maxBy { it.end - it.start } }
}
