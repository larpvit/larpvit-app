package me.larpvit.ui.map

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs

class EarcutTest {
    /** The triangles' area, which must equal the polygon's for nothing to be missing or doubled. */
    private fun area(d: DoubleArray, t: IntArray): Double {
        var a = 0.0
        for (k in t.indices step 3) {
            val (i, j, l) = Triple(t[k] * 2, t[k + 1] * 2, t[k + 2] * 2)
            a += abs((d[j] - d[i]) * (d[l + 1] - d[i + 1]) - (d[l] - d[i]) * (d[j + 1] - d[i + 1])) / 2
        }
        return a
    }

    @Test
    fun anLShapedRoofIsCoveredExactly() {
        val l = doubleArrayOf(0.0, 0.0, 30.0, 0.0, 30.0, 10.0, 10.0, 10.0, 10.0, 40.0, 0.0, 40.0)
        val t = Earcut.triangulate(l)
        assertEquals(4 * 3, t.size)
        assertEquals(30.0 * 10 + 10.0 * 30, area(l, t), 1e-6)
    }

    @Test
    fun aCourtyardStaysOpen() {
        val d = doubleArrayOf(0.0, 0.0, 50.0, 0.0, 50.0, 50.0, 0.0, 50.0, 10.0, 10.0, 10.0, 40.0, 40.0, 40.0, 40.0, 10.0)
        val t = Earcut.triangulate(d, intArrayOf(4))
        assertEquals(50.0 * 50 - 30.0 * 30, area(d, t), 1e-6)
    }

    /** Every roof, lawn and pond on the bundled map comes out whole, so the GPU map has no holes. */
    @Test
    fun theWholeCampusTriangulates() {
        fun asset(name: String) = java.io.File("src/main/assets/campus-map/$name.json").readText()
        val scene = Scene(me.larpvit.map.CampusMapParser.parse(asset("campus"), asset("geo"), asset("graph")))
        fun check(what: String, outer: Shape, holes: List<Shape>) {
            if (outer.size < 3) return
            val rings = listOf(outer) + holes.filter { it.size >= 3 }
            val d = rings.flatMap { r -> (0 until r.size).flatMap { listOf(r.x[it].toDouble(), r.y[it].toDouble()) } }.toDoubleArray()
            val starts = rings.drop(1).runningFold(outer.size) { a, r -> a + r.size }.dropLast(1).toIntArray()
            val want = abs(outer.turn.toDouble()) / 2 - holes.filter { it.size >= 3 }.sumOf { abs(it.turn.toDouble()) / 2 }
            val got = area(d, Earcut.triangulate(d, starts))
            assertEquals("$what: area", want, got, want * 0.01 + 1.0)
        }
        for (b in scene.buildings) check(b.name.ifEmpty { "building ${b.index}" }, b.shape, b.holes)
        for ((p, sh, _) in scene.prpBlocks) check(p.name, sh, emptyList())
        scene.green.forEachIndexed { i, g -> check("green $i", g, emptyList()) }
        scene.water.forEachIndexed { i, w -> check("water $i", w, emptyList()) }
        scene.boundary.forEachIndexed { i, b -> check("boundary $i", b, emptyList()) }
    }

    @Test
    fun eitherWindingWorks() {
        val cw = doubleArrayOf(0.0, 0.0, 0.0, 20.0, 20.0, 20.0, 20.0, 0.0)
        assertEquals(400.0, area(cw, Earcut.triangulate(cw)), 1e-6)
    }
}
