package me.larpvit.vtop

import org.jsoup.Jsoup

/**
 * The slot grid under VTOP's timetable: a THEORY and a LAB row of start and end times, then
 * each weekday's slot codes in the same columns. It's how a campus without a bundled slot
 * table (VIT-AP, Bhopal) gets its class times, and it fills any slot a bundled table lacks.
 */
object SlotGrid {
    private val days = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
    private val slotCode = Regex("^[A-Z]{1,4}\\d{0,3}$")

    /** The grid as `slot_times.txt` lines (`A1 2:0900-0950 …`, lab pairs as `L1+L2`); empty without one. */
    fun parse(html: String): String {
        val doc = Jsoup.parse(html)
        val table = doc.getElementById("timeTableStyle")
            ?: doc.select("table").firstOrNull { t -> t.select("tr").firstOrNull()?.select("td,th")?.take(2)?.map { it.text().trim().uppercase() } == listOf("THEORY", "START") }
            ?: return ""
        val rows = table.select("tr").map { tr -> tr.select("td,th").map { it.text().trim() } }
        return lines(rows)
    }

    /** The same from the grid's rows of cell texts, so it can be tested without HTML. */
    internal fun lines(rows: List<List<String>>): String {
        fun startEnd(kind: String): Pair<List<String>, List<String>>? {
            val i = rows.indexOfFirst { it.size > 2 && it[0].equals(kind, true) && it[1].equals("Start", true) }
            if (i < 0 || i + 1 >= rows.size || !rows[i + 1].firstOrNull().orEmpty().equals("End", true)) return null
            return rows[i].drop(2) to rows[i + 1].drop(1)
        }
        val theory = startEnd("THEORY") ?: return ""
        val lab = startEnd("LAB")
        val out = linkedMapOf<String, MutableList<Meeting>>()
        val labByDay = mutableMapOf<Int, MutableList<Meeting>>()
        for ((i, row) in rows.withIndex()) {
            val day = days.indexOf(row.firstOrNull().orEmpty().uppercase()) + 1
            if (day == 0 || row.getOrNull(1)?.equals("THEORY", true) != true) continue
            add(row.drop(2), theory, day, out, null)
            val next = rows.getOrNull(i + 1)
            if (lab != null && next != null && next.firstOrNull()?.equals("LAB", true) == true) {
                add(next.drop(1), lab, day, out, labByDay.getOrPut(day) { mutableListOf() })
            }
        }
        // A lab is booked in pairs (L1+L2): one meeting from the first's start to the second's end.
        for ((day, labs) in labByDay) {
            for (m in labs) {
                val n = m.slot.drop(1).toIntOrNull() ?: continue
                if (n % 2 == 0) continue
                val second = labs.firstOrNull { it.slot == "L${n + 1}" && it.start >= m.end } ?: continue
                out.getOrPut("${m.slot}+${second.slot}") { mutableListOf() } += Meeting(day, m.start, second.end, "${m.slot}+${second.slot}")
            }
        }
        return out.entries.joinToString("\n") { (slot, ms) ->
            slot + " " + ms.sortedWith(compareBy({ it.day }, { it.start })).joinToString(" ") { "${it.day}:${hhmm(it.start)}-${hhmm(it.end)}" }
        }
    }

    private fun add(cells: List<String>, times: Pair<List<String>, List<String>>, day: Int, out: MutableMap<String, MutableList<Meeting>>, labs: MutableList<Meeting>?) {
        cells.forEachIndexed { j, cell ->
            val slot = cell.substringBefore('-').trim().uppercase()
            if (!slotCode.matches(slot) || slot == "LUNCH") return@forEachIndexed
            val start = minutes(times.first.getOrNull(j)) ?: return@forEachIndexed
            val end = minutes(times.second.getOrNull(j)) ?: return@forEachIndexed
            if (end <= start) return@forEachIndexed
            val m = Meeting(day, start, end, slot)
            val list = out.getOrPut(slot) { mutableListOf() }
            if (list.none { it.day == day && it.start == start }) list += m
            labs?.add(m)
        }
    }

    /** "08:00", "8.00", "2:00 PM" → minutes; a bare hour before 8 is afternoon. Null when out of range. */
    internal fun minutes(text: String?): Int? {
        val m = Regex("^(\\d{1,2})[:.](\\d{2})\\s*([AP]M)?$", RegexOption.IGNORE_CASE).find(text?.trim().orEmpty()) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        val ap = m.groupValues[3].uppercase()
        if (min !in 0..59) return null
        if (ap.isNotEmpty()) {
            if (h !in 1..12) return null
        } else if (h !in 0..23) return null
        if (ap == "PM" && h < 12) h += 12 else if (ap == "AM" && h == 12) h = 0 else if (ap.isEmpty() && h in 1..7) h += 12
        return h * 60 + min
    }

    private fun hhmm(m: Int) = "%02d%02d".format(m / 60, m % 60)
}
