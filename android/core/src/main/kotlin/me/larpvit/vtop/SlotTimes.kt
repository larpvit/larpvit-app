package me.larpvit.vtop

/**
 * VIT's slot timetable: which weekday and time each slot code meets. Bundled in
 * `slot_times.txt`, which isn't in the repository (see README); without it the week is empty. Theory slots are single codes (A1, TA1);
 * labs are consecutive pairs (L31+L32), so a registered "L31+L32+L45+L46" is two pairs.
 * Each campus has its own table: lines above any `[campus]` header are Vellore's.
 */
object SlotTimes {
    private val tables: Map<String, Map<String, List<Meeting>>> by lazy { load() }

    /** Whose timetable [meetings] reads; the app sets it from your campus. */
    @Volatile
    var campus: Campus = Campus.Vellore

    /** Every weekly meeting for a registered slot string such as "A1+TA1". */
    fun meetings(slot: String): List<Meeting> = meetings(slot, tables[campus.id].orEmpty())

    internal fun meetings(slot: String, map: Map<String, List<Meeting>>): List<Meeting> =
        // A lab pair the table doesn't list as one (L17+L18 a break apart) falls back to its halves.
        splitSlots(slot).flatMap { s -> map[s] ?: s.split('+').flatMap { map[it].orEmpty() } }

    /** "A1+TA1" → [A1, TA1]; "L31+L32+L45+L46" → [L31+L32, L45+L46]. */
    fun splitSlots(slot: String): List<String> {
        val parts = slot.split('+').map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        if (parts.isEmpty() || !parts.all { it.startsWith("L") }) return parts
        return parts.chunked(2).map { it.joinToString("+") }
    }

    private fun load(): Map<String, Map<String, List<Meeting>>> {
        val text = SlotTimes::class.java.getResourceAsStream("/me/larpvit/vtop/slot_times.txt")
            ?.bufferedReader()?.use { it.readText() }
            ?: return emptyMap()
        return parse(text)
    }

    /** Campus id → slot → meetings, from `SLOT day:HHMM-HHMM ...` lines under `[campus]` headers. */
    internal fun parse(text: String): Map<String, Map<String, List<Meeting>>> {
        val tables = mutableMapOf<String, MutableMap<String, List<Meeting>>>()
        var section = Campus.Vellore.id
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
                continue
            }
            val fields = line.split(' ').filter { it.isNotEmpty() }
            val slot = fields[0]
            tables.getOrPut(section) { mutableMapOf() }[slot] = fields.drop(1).map { f ->
                val (day, range) = f.split(':')
                val (start, end) = range.split('-')
                Meeting(day.toInt(), toMinutes(start), toMinutes(end), slot)
            }
        }
        return tables
    }

    private fun toMinutes(hhmm: String) = hhmm.substring(0, 2).toInt() * 60 + hhmm.substring(2).toInt()
}
