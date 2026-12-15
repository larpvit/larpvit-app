package me.larpvit.vtop

/**
 * VIT's slot timetable: which weekday and time each slot code meets. Bundled in
 * `slot_times.txt`, which isn't in the repository (see README); without it the week is empty. Theory slots are single codes (A1, TA1);
 * labs are consecutive pairs (L31+L32), so a registered "L31+L32+L45+L46" is two pairs.
 * Each campus has its own table: lines above any `[campus]` header are Vellore's. A campus
 * the file doesn't cover reads its times from the grid on your timetable page ([learn]).
 */
object SlotTimes {
    private val tables: Map<String, Map<String, List<Meeting>>> by lazy { load() }

    /** Whose timetable [meetings] reads; the app sets it from your campus. */
    @Volatile
    var campus: Campus = Campus.Vellore
        set(value) {
            field = value
            merged = null
        }

    /** The slots read from your own timetable page's grid ([SlotGrid]), under the bundled table. */
    @Volatile
    private var learned: Map<String, List<Meeting>> = emptyMap()

    @Volatile
    private var lastGrid = ""

    /** Your campus's table: the bundled one where it has the slot, the grid VTOP showed you otherwise. */
    @Volatile
    private var merged: Map<String, List<Meeting>>? = null

    /** Takes in [SlotGrid] lines from your timetable page; blank leaves the bundled table alone. */
    fun learn(grid: String) {
        if (grid == lastGrid) return
        lastGrid = grid
        learned = if (grid.isBlank()) emptyMap() else parse("[x]\n$grid")["x"].orEmpty()
        merged = null
    }

    /** Whether any slot times are known for your campus, bundled or read from VTOP. */
    val known: Boolean get() = table().isNotEmpty()

    private fun table(): Map<String, List<Meeting>> = merged ?: (learned + tables[campus.id].orEmpty()).also { merged = it }

    /** Every weekly meeting for a registered slot string such as "A1+TA1". */
    fun meetings(slot: String): List<Meeting> = meetings(slot, table())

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
            // A malformed token (bad shape, day, hour or minute, or end not after start)
            // is skipped, so bad server or stored grid data cannot crash the timetable.
            val meetings = fields.drop(1).mapNotNull { f ->
                val parts = Regex("^(\\d+):(\\d{4})-(\\d{4})$").matchEntire(f) ?: return@mapNotNull null
                val day = parts.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val start = toMinutes(parts.groupValues[2]) ?: return@mapNotNull null
                val end = toMinutes(parts.groupValues[3]) ?: return@mapNotNull null
                if (day !in 1..7 || end <= start) null else Meeting(day, start, end, slot)
            }
            if (meetings.isNotEmpty()) tables.getOrPut(section) { mutableMapOf() }[slot] = meetings
        }
        return tables
    }

    private fun toMinutes(hhmm: String): Int? {
        val h = hhmm.substring(0, 2).toIntOrNull() ?: return null
        val min = hhmm.substring(2).toIntOrNull() ?: return null
        return if (h in 0..23 && min in 0..59) h * 60 + min else null
    }
}
