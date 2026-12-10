package me.larpvit.data

import me.larpvit.vtop.AttendanceRow

/** Little words a short code or name skips. */
private val Skip = setOf("and", "of", "the", "for", "in", "to", "with", "on", "a", "an", "&", "-", "i", "ii", "iii", "iv", "lab", "laboratory", "theory", "embedded")

/**
 * A short code for a course, three or four letters for chips and tight rows: one word gives
 * its first three letters (Physics → PHY), two give the last one's (Technical English → ENG),
 * three or more give their initials (Data Structures and Algorithms → DSA).
 */
fun suggestCode(name: String): String {
    val words = name.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotBlank() && it.lowercase() !in Skip }
    return when {
        words.isEmpty() -> name.filter { it.isLetterOrDigit() }.take(3)
        words.size == 1 -> words[0].take(3)
        words.size == 2 -> words[1].take(3)
        else -> words.take(4).joinToString("") { it.take(1) }
    }.uppercase()
}

/** Openers and tails a course's everyday name drops. */
private val Drop = listOf(
    Regex("""^(introduction to|fundamentals of|principles of|basics of|foundations of|elements of)\s+""", RegexOption.IGNORE_CASE),
    Regex("""\s+(lab|laboratory|theory|embedded lab|embedded theory)$""", RegexOption.IGNORE_CASE),
    Regex("""\s+for\s+engineers?$""", RegexOption.IGNORE_CASE),
    Regex("""^engineering\s+(?=\S+$)""", RegexOption.IGNORE_CASE),
)

/** A shorter everyday name: "Engineering Physics" → "Physics", "Applied Sciences for Engineers Lab" → "Applied Sciences". */
fun suggestName(vtop: String): String {
    var n = vtop.trim()
    repeat(2) { Drop.forEach { r -> n = n.replace(r, "").trim() } }
    return n.ifBlank { vtop.trim() }
}

/** Your short code for a course (one for its theory and lab; a lab shows it with ·L), or the suggestion from [name]. */
fun UiState.codeFor(courseCode: String, classType: String, name: String): String =
    (codes[courseCode] ?: suggestCode(name)) + if (isLabType(classType)) "·L" else ""

fun UiState.codeFor(row: AttendanceRow): String = codeFor(row.courseCode, row.classType, row.courseName)
