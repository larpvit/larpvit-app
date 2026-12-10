package me.larpvit.map

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.PriorityQueue
import kotlin.math.hypot

/** A point on a floor plan, in the plan's own units (each building has its own frame). */
data class Pt(val x: Double, val y: Double)

/** A room: its number on the door, what it is ("Classroom", "Lab"…, may be empty), and its outline. */
data class IndoorRoom(val id: String, val name: String, val rings: List<List<Pt>>) {
    /** Where its label goes: the middle of its outline's bounds. */
    val centre: Pt
        get() {
            val all = rings.firstOrNull().orEmpty()
            if (all.isEmpty()) return Pt(0.0, 0.0)
            return Pt((all.minOf { it.x } + all.maxOf { it.x }) / 2, (all.minOf { it.y } + all.maxOf { it.y }) / 2)
        }
}

data class IndoorDoor(val to: String, val at: Pt)

data class IndoorFloor(
    val level: Int,
    val label: String,
    val rooms: List<IndoorRoom>,
    val walls: List<List<Pt>>,
    val doors: List<IndoorDoor>,
    /** Corridors as polylines; consecutive points are walkable. */
    val paths: List<List<Pt>>,
) {
    fun room(id: String): IndoorRoom? = rooms.firstOrNull { Indoor.same(it.id, id) }

    /** Every point drawn on this floor, for fitting it to the screen. */
    val bounds: Pair<Pt, Pt>
        get() {
            val pts = rooms.flatMap { it.rings.flatten() } + walls.flatten()
            if (pts.isEmpty()) return Pt(0.0, 0.0) to Pt(1.0, 1.0)
            return Pt(pts.minOf { it.x }, pts.minOf { it.y }) to Pt(pts.maxOf { it.x }, pts.maxOf { it.y })
        }
}

data class IndoorBuilding(val id: String, val name: String, val short: String, val floors: List<IndoorFloor>) {
    fun floor(label: String): IndoorFloor? = floors.firstOrNull { it.label.equals(label, ignoreCase = true) }
}

/** One building as the index lists it: its floors and every room with the floor it's on. */
data class IndoorEntry(val id: String, val name: String, val short: String, val floors: List<String>, val rooms: Map<String, String>)

/** Where a venue is inside: building, floor and room. */
data class IndoorSpot(val building: String, val short: String, val floor: String, val room: String)

/**
 * Indoor floor plans for TT, SJT and PRP, as vit-map serves them from Atlas by VinnovateIT:
 * an index of buildings and rooms, and one file per building with each floor's rooms, walls,
 * doors and corridors.
 */
object Indoor {
    const val Credit = "Floor plans: Atlas by VinnovateIT"

    private val json = Json { ignoreUnknownKeys = true }

    fun parseIndex(text: String): List<IndoorEntry> {
        val root = json.parseToJsonElement(text).jsonObject
        return (root["buildings"] as? JsonArray).orEmpty().mapNotNull { b ->
            val o = b as? JsonObject ?: return@mapNotNull null
            val rooms = (o["places"] as? JsonArray).orEmpty().mapNotNull { p ->
                val a = p as? JsonArray ?: return@mapNotNull null
                val id = a.getOrNull(0)?.str() ?: return@mapNotNull null
                val floor = a.getOrNull(1)?.str() ?: return@mapNotNull null
                id to floor
            }.toMap()
            IndoorEntry(
                o.str("id"), o.str("name"), o.str("short"),
                (o["floors"] as? JsonArray).orEmpty().mapNotNull { it.str() },
                rooms,
            )
        }
    }

    fun parseBuilding(text: String): IndoorBuilding {
        val o = json.parseToJsonElement(text).jsonObject
        val floors = (o["floors"] as? JsonArray).orEmpty().mapNotNull { f ->
            val fo = f as? JsonObject ?: return@mapNotNull null
            IndoorFloor(
                level = fo["level"]?.jsonPrimitive?.intOrNull ?: 0,
                label = fo.str("label"),
                rooms = (fo["rooms"] as? JsonArray).orEmpty().mapNotNull { r ->
                    val ro = r as? JsonObject ?: return@mapNotNull null
                    IndoorRoom(ro.str("id"), ro.str("name"), rings(ro["poly"]))
                },
                walls = (fo["walls"] as? JsonArray).orEmpty().flatMap { w -> rings((w as? JsonObject)?.get("poly")) },
                doors = (fo["doors"] as? JsonArray).orEmpty().mapNotNull { d ->
                    val dobj = d as? JsonObject ?: return@mapNotNull null
                    val at = pt(dobj["at"]) ?: return@mapNotNull null
                    IndoorDoor(dobj.str("to"), at)
                },
                paths = (fo["paths"] as? JsonArray).orEmpty().mapNotNull { line -> (line as? JsonArray)?.mapNotNull(::pt)?.takeIf { it.size >= 2 } },
            )
        }.sortedBy { it.level }
        return IndoorBuilding(o.str("id"), o.str("name"), o.str("short"), floors)
    }

    /** Room numbers match without case, spaces or dashes, and with or without leading zeros. */
    fun same(a: String, b: String): Boolean {
        val x = norm(a)
        val y = norm(b)
        return x == y || x.trimStart('0') == y.trimStart('0') && x.trimStart('0').isNotEmpty()
    }

    private fun norm(s: String) = s.uppercase().filter { it.isLetterOrDigit() }

    /**
     * Finds a VTOP venue ("SJT-401", "PRP 327", "TT112", "SJTG14") in the index: the building
     * by its short name, then the room. Null for buildings without plans (MB, SMV…).
     */
    fun find(index: List<IndoorEntry>, venue: String): IndoorSpot? {
        val v = norm(venue)
        val b = index.sortedByDescending { it.short.length }.firstOrNull { it.short.isNotEmpty() && v.startsWith(norm(it.short)) } ?: return null
        val room = v.removePrefix(norm(b.short))
        if (room.isEmpty()) return null
        val hit = b.rooms.entries.firstOrNull { same(it.key, room) } ?: return null
        return IndoorSpot(b.id, b.short, hit.value, hit.key)
    }

    /**
     * The walk between two rooms on one floor: out of [from]'s door, along the corridors, in at
     * [to]'s. Null when either has no door or the corridors don't join them.
     */
    fun route(floor: IndoorFloor, from: String, to: String): List<Pt>? {
        val a = floor.doors.firstOrNull { same(it.to, from) }?.at ?: return null
        val b = floor.doors.firstOrNull { same(it.to, to) }?.at ?: return null
        // Corridor points are shared between polylines; key them so lines join up.
        val key = { p: Pt -> "%.7f,%.7f".format(java.util.Locale.ROOT, p.x, p.y) }
        val nodes = LinkedHashMap<String, Pt>()
        val edges = HashMap<String, MutableList<String>>()
        fun link(p: Pt, q: Pt) {
            val kp = key(p)
            val kq = key(q)
            if (kp == kq) return
            nodes[kp] = p
            nodes[kq] = q
            edges.getOrPut(kp) { mutableListOf() }.add(kq)
            edges.getOrPut(kq) { mutableListOf() }.add(kp)
        }
        floor.paths.forEach { line -> line.zipWithNext { p, q -> link(p, q) } }
        if (nodes.isEmpty()) return null
        fun nearest(p: Pt) = nodes.entries.minByOrNull { hypot(it.value.x - p.x, it.value.y - p.y) }!!.key
        val start = nearest(a)
        val goal = nearest(b)
        val dist = HashMap<String, Double>().apply { put(start, 0.0) }
        val prev = HashMap<String, String>()
        val queue = PriorityQueue<Pair<String, Double>>(compareBy { it.second }).apply { add(start to 0.0) }
        while (queue.isNotEmpty()) {
            val (k, d) = queue.poll()
            if (k == goal) break
            if (d > (dist[k] ?: Double.MAX_VALUE)) continue
            val p = nodes.getValue(k)
            edges[k].orEmpty().forEach { n ->
                val q = nodes.getValue(n)
                val nd = d + hypot(q.x - p.x, q.y - p.y)
                if (nd < (dist[n] ?: Double.MAX_VALUE)) {
                    dist[n] = nd
                    prev[n] = k
                    queue.add(n to nd)
                }
            }
        }
        if (goal != start && goal !in prev) return null
        val walk = generateSequence(goal) { prev[it] }.map { nodes.getValue(it) }.toList().asReversed()
        return listOf(a) + walk + b
    }

    /** Polygons as vit-map writes them: [[[ [x, y], … ]]] (polygons of rings), flattened to rings. */
    private fun rings(e: kotlinx.serialization.json.JsonElement?): List<List<Pt>> {
        val polys = e as? JsonArray ?: return emptyList()
        return polys.flatMap { poly ->
            (poly as? JsonArray).orEmpty().mapNotNull { ring -> (ring as? JsonArray)?.mapNotNull(::pt)?.takeIf { it.size >= 3 } }
        }
    }

    private fun pt(e: kotlinx.serialization.json.JsonElement?): Pt? {
        val a = e as? JsonArray ?: return null
        val x = (a.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: return null
        val y = (a.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: return null
        return Pt(x, y)
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun kotlinx.serialization.json.JsonElement.str(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
}
