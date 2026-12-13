package me.larpvit.ui.map

import me.larpvit.map.Passage
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The campus as triangles, built once off the main thread and handed to the GPU ([MapGl]):
 * ground and roofs as filled polygons, walls as quads that know their own length and height
 * (so windows, archways and edges are worked out per pixel), and every line as a run of
 * segments the shader widens on the screen. Nothing here depends on the camera or the theme.
 */
class MapMesh(scene: Scene, private val density: Float, val models: CampusModels? = null, val scenery: Scenery? = null) {
    class Range(val first: Int, val count: Int)

    private class Floats(cap: Int = 4096) {
        var a = FloatArray(cap)
        var n = 0
        fun add(v: Float) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
        fun out() = a.copyOf(n)
    }

    private class Ints(cap: Int = 4096) {
        var a = IntArray(cap)
        var n = 0
        fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
        fun out() = a.copyOf(n)
    }

    private fun dp(v: Float) = v * density

    // ---- fills: x, y, z, id, tone ----------------------------------------------------------
    private val fv = Floats()
    private val fi = Ints()
    private var fillVerts = 0

    private fun polygon(outer: Shape, holes: List<Shape>, z: Float, id: Float, tone: Float) {
        if (outer.size < 3) return
        val rings = listOf(outer) + holes.filter { it.size >= 3 }
        val total = rings.sumOf { it.size }
        val data = DoubleArray(total * 2)
        val starts = IntArray(rings.size - 1)
        var k = 0
        rings.forEachIndexed { r, sh ->
            if (r > 0) starts[r - 1] = k
            for (i in 0 until sh.size) { data[k * 2] = sh.x[i].toDouble(); data[k * 2 + 1] = sh.y[i].toDouble(); k++ }
        }
        val tris = runCatching { Earcut.triangulate(data, starts) }.getOrDefault(IntArray(0))
        if (tris.isEmpty()) return
        val base = fillVerts
        for (r in rings) for (i in 0 until r.size) { fv.add(r.x[i]); fv.add(r.y[i]); fv.add(z); fv.add(id); fv.add(tone); fillVerts++ }
        for (t in tris) fi.add(base + t)
    }

    private inline fun fillRange(block: () -> Unit): Range {
        val first = fi.n
        block()
        return Range(first, fi.n - first)
    }

    // ---- walls: x y z, normal, u v, len height id tone, arch (centre, half width, top, rise), seed ----
    private val wv = Floats(16384)
    private val wi = Ints(8192)
    private var wallVerts = 0

    private fun walls(sh: Shape, height: Float, id: Float, tone: Int, inner: Boolean, arches: List<Passage>, open: Boolean = false) {
        val n = sh.size
        if (n < (if (open) 2 else 3) || height <= 0f) return
        // Away from the solid: outwards for the outline, into the hole for a courtyard.
        val ccw = (sh.turn > 0) != inner
        val ends = if (open) n - 1 else n
        for (i in 0 until ends) {
            val k = (i + 1) % n
            val ex = sh.x[k] - sh.x[i]
            val ey = sh.y[k] - sh.y[i]
            val len = sqrt(ex * ex + ey * ey)
            if (len < 1e-3f) continue
            val nx = (if (ccw) ey else -ey) / len
            val ny = (if (ccw) -ex else ex) / len
            var ac = 0f; var ahw = 0f; var atop = 0f; var arise = 0f
            if (!inner) arches.firstOrNull { it.edge == i && len >= 2f * it.halfWidth + 0.6f }?.let { a ->
                val hw = min(a.halfWidth.toFloat(), len / 2 - 0.3f)
                val top = min(if (a.halfWidth > 2.5) 5.2f else 3.8f, height * 0.75f)
                if (hw >= 0.8f && top >= 1.8f) {
                    ac = len * a.at.toFloat(); ahw = hw; atop = top; arise = min(hw, top * 0.45f)
                }
            }
            val t = tone + if (inner) 8 else 0
            val base = wallVerts
            for (c in 0 until 4) {
                val end = c == 1 || c == 2
                val up = c >= 2
                wv.add(if (end) sh.x[k] else sh.x[i]); wv.add(if (end) sh.y[k] else sh.y[i]); wv.add(if (up) height else 0f)
                wv.add(nx); wv.add(ny)
                wv.add(if (end) len else 0f); wv.add(if (up) height else 0f)
                wv.add(len); wv.add(height); wv.add(id); wv.add(t.toFloat())
                wv.add(ac); wv.add(ahw); wv.add(atop); wv.add(arise)
                wv.add(i.toFloat())
                wallVerts++
            }
            wi.add(base); wi.add(base + 1); wi.add(base + 2)
            wi.add(base); wi.add(base + 2); wi.add(base + 3)
        }
    }

    // ---- lines: p0 xyz, p1 xyz, end side, width (metres, min px, max px, add px), cumulative metres, id ----
    private val lv = Floats(65536)
    private val li = Ints(16384)
    private var lineVerts = 0

    private fun line(sh: Shape, closed: Boolean, z: Float, w: FloatArray, id: Float = -1f) =
        segments(lv, li, sh.x, sh.y, sh.size, closed, z, w, id).also { lineVerts = it }

    private fun segments(v: Floats, ix: Ints, xs: FloatArray, ys: FloatArray, n: Int, closed: Boolean, z: Float, w: FloatArray, id: Float): Int {
        var verts = v.n / LINE_STRIDE
        if (n < 2) return verts
        var cum = 0f
        val segs = if (closed) n else n - 1
        for (s in 0 until segs) {
            val a = s
            val b = (s + 1) % n
            val dx = xs[b] - xs[a]
            val dy = ys[b] - ys[a]
            val base = verts
            for (c in 0 until 4) {
                v.add(xs[a]); v.add(ys[a]); v.add(z)
                v.add(xs[b]); v.add(ys[b]); v.add(z)
                v.add(if (c == 1 || c == 2) 1f else 0f); v.add(if (c >= 2) 1f else -1f)
                v.add(w[0]); v.add(w[1]); v.add(w[2]); v.add(w[3])
                v.add(cum); v.add(id)
                verts++
            }
            ix.add(base); ix.add(base + 1); ix.add(base + 2)
            ix.add(base); ix.add(base + 2); ix.add(base + 3)
            cum += sqrt(dx * dx + dy * dy)
        }
        return verts
    }

    private inline fun lineRange(block: () -> Unit): Range {
        val first = li.n
        block()
        return Range(first, li.n - first)
    }

    private fun w(metres: Float, minPx: Float, maxPx: Float, addPx: Float = 0f) = floatArrayOf(metres, minPx, maxPx, addPx)
    private fun px(v: Float) = w(0f, dp(v), dp(v))

    // ---- the campus ---------------------------------------------------------------------------

    val land: Range
    val grass: Range
    val wood: Range
    val dryGround: Range
    val water: Range
    val roofs: Range
    val shadows: Range
    val shore: Range
    val casing: Range
    val road: Range
    val footway: Range
    val steps: Range
    val fences: Range
    val rail: Range
    val sleepers: Range
    val edge: Range
    val roofEdge: Range

    val fill: FloatArray
    val fillIdx: IntArray
    val wall: FloatArray
    val wallIdx: IntArray
    val line: FloatArray
    val lineIdx: IntArray
    val trees: FloatArray = scenery?.shadows ?: scene.trees

    /** A PRP block's id in the shaders: after every building's index. */
    val prpRings = scene.prpBlocks.associate { (block, sh) ->
        block.id to FloatArray(2 * sh.size) { if (it % 2 == 0) sh.x[it / 2] else sh.y[it / 2] }
    }
    val prpIds: Map<String, Float> = scene.prpBlocks.mapIndexed { i, p -> p.first.id to (PRP_BASE + i).toFloat() }.toMap()

    init {
        land = fillRange { scene.boundary.forEach { polygon(it, emptyList(), 0f, -1f, 0f) } }
        val isWood = { k: String -> k == "wood" || k == "forest" || k == "scrub" }
        grass = fillRange { scene.green.forEachIndexed { i, g -> if (scene.greenKinds[i] != "dry_ground" && !isWood(scene.greenKinds[i])) polygon(g, emptyList(), 0f, -1f, 0f) } }
        dryGround = fillRange { scene.green.forEachIndexed { i, g -> if (scene.greenKinds[i] == "dry_ground") polygon(g, emptyList(), 0f, -1f, 0f) } }
        wood = fillRange { scene.green.forEachIndexed { i, g -> if (isWood(scene.greenKinds[i])) polygon(g, emptyList(), 0f, -1f, 0f) } }
        water = fillRange { scene.water.forEach { polygon(it, emptyList(), 0f, -1f, 0f) } }

        class Solid(val shape: Shape, val holes: List<Shape>, val height: Float, val tone: Int, val id: Float, val arches: List<Passage>)
        val prpOn = scene.prpBlocks.isNotEmpty()
        val solids = ArrayList<Solid>()
        for (b in scene.buildings) {
            if ((prpOn && b.cat == "prp") || b.cat == "sport") continue
            val tone = when (markOf(b.cat)) { Mark.Block -> 1; Mark.Hostel -> 2; Mark.Food -> 4; else -> 0 }
            solids += Solid(b.shape, b.holes, b.height, tone, b.index.toFloat(), b.arches)
        }
        scene.prpBlocks.forEachIndexed { i, (_, sh, height) -> solids += Solid(sh, emptyList(), height, 3, (PRP_BASE + i).toFloat(), emptyList()) }

        if (scenery == null) for (fence in scene.walls) if (fence.kind == "wall") {
            walls(fence.shape, 2.55f, -100f, 0, false, emptyList(), open = true)
        }
        val exteriors = if (models == null) solids else emptyList()
        roofs = fillRange { for (s in exteriors) polygon(s.shape, s.holes, s.height, s.id, s.tone.toFloat()) }
        // Shadows from the outline alone, lifted to the roof: the shader throws them along the ground.
        shadows = fillRange {
            for (s in solids) {
                if (models != null && (s.id.toInt() in 165..176 || s.id.toInt() in 126..127)) continue
                polygon(s.shape, s.holes, s.height, s.id, 0f)
                // Connect the projected silhouette to the footprint, including courtyard walls.
                for (ring in listOf(s.shape) + s.holes) {
                    val base = fillVerts
                    for (i in 0 until ring.size) {
                        for (level in 0..1) {
                            fv.add(ring.x[i]); fv.add(ring.y[i]); fv.add(level * s.height)
                            fv.add(s.id); fv.add(0f); fillVerts++
                        }
                        val a = base + i * 2
                        val b = base + (i + 1) % ring.size * 2
                        fi.add(a); fi.add(b); fi.add(b + 1)
                        fi.add(a); fi.add(b + 1); fi.add(a + 1)
                    }
                }
            }
        }
        for (s in exteriors) {
            walls(s.shape, s.height, s.id, s.tone, inner = false, s.arches)
            for (h in s.holes) walls(h, s.height, s.id, s.tone, inner = true, emptyList())
        }

        val roadM = { kind: String -> when (kind) { "residential", "unclassified", "tertiary", "secondary" -> 5.6f; "service" -> 3.8f; else -> 4.6f } }
        shore = lineRange { scene.water.forEach { line(it, true, 0f, px(1.2f)) } }
        casing = lineRange { scene.roads.forEach { line(it.shape, false, 0f, w(roadM(it.kind), dp(1.6f), dp(24f), dp(0.9f))) } }
        road = lineRange { scene.roads.forEach { line(it.shape, false, 0f, w(roadM(it.kind), dp(1.6f), dp(24f))) } }
        footway = lineRange { scene.paths.forEach { if (it.kind != "steps") line(it.shape, false, 0f, w(1.85f, dp(1f), dp(10f))) } }
        steps = lineRange { scene.paths.forEach { if (it.kind == "steps") line(it.shape, false, 0f, px(2.6f)) } }
        fences = lineRange { scene.walls.forEach { if (it.kind != "rail") line(it.shape, false, 0f, px(1f)) } }
        rail = lineRange { scene.walls.forEach { if (it.kind == "rail") line(it.shape, false, 0f, w(3.2f, dp(2.4f), 1e5f)) } }
        sleepers = lineRange { scene.walls.forEach { if (it.kind == "rail") line(it.shape, false, 0f, w(1.2f, dp(1f), 1e5f)) } }
        edge = lineRange { scene.boundary.forEach { line(it, true, 0f, px(1.2f)) } }
        roofEdge = lineRange {
            for (s in exteriors) {
                line(s.shape, true, s.height, px(1.1f), s.id)
                for (h in s.holes) line(h, true, s.height, px(1.1f), s.id)
            }
        }

        fill = fv.out(); fillIdx = fi.out()
        wall = wv.out(); wallIdx = wi.out()
        line = lv.out(); lineIdx = li.out()
    }

    /** A route as line vertices and indices: its dark edge first, then the line in ink A. */
    fun route(pts: FloatArray): Pair<FloatArray, IntArray> {
        val v = Floats(1024)
        val ix = Ints(512)
        val n = pts.size / 2
        val xs = FloatArray(n) { pts[it * 2] }
        val ys = FloatArray(n) { pts[it * 2 + 1] }
        segments(v, ix, xs, ys, n, false, 0f, w(0f, dp(8f), dp(8f)), 0f)
        segments(v, ix, xs, ys, n, false, 0f, w(0f, dp(5.5f), dp(5.5f)), 1f)
        return v.out() to ix.out()
    }

    companion object {
        const val FILL_STRIDE = 5
        const val WALL_STRIDE = 16
        const val LINE_STRIDE = 14
        const val PRP_BASE = 100_000
    }
}
