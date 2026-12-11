package me.larpvit.ui.map

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Polygons into triangles for the GPU: ear clipping with holes bridged in, after Mapbox's earcut
 * (ISC licence). The campus has a few hundred points a polygon at most, so no spatial index.
 */
object Earcut {
    private class Node(val i: Int, val x: Double, val y: Double) {
        lateinit var prev: Node
        lateinit var next: Node
        var steiner = false
    }

    /** [data] is x, y pairs; [holes] the point index each hole starts at. Returns point indices, three a triangle. */
    fun triangulate(data: DoubleArray, holes: IntArray = IntArray(0)): IntArray {
        val out = IntArrayList()
        val outerLen = if (holes.isNotEmpty()) holes[0] * 2 else data.size
        var outer = linkedList(data, 0, outerLen, true) ?: return IntArray(0)
        if (outer.next === outer.prev) return IntArray(0)
        if (holes.isNotEmpty()) outer = eliminateHoles(data, holes, outer)
        earcutLinked(outer, out, 0)
        return out.toArray()
    }

    private class IntArrayList {
        var a = IntArray(64)
        var n = 0
        fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
        fun toArray() = a.copyOf(n)
    }

    private fun linkedList(data: DoubleArray, start: Int, end: Int, clockwise: Boolean): Node? {
        var last: Node? = null
        if (clockwise == (signedArea(data, start, end) > 0)) {
            var i = start
            while (i < end) { last = insert(i, data[i], data[i + 1], last); i += 2 }
        } else {
            var i = end - 2
            while (i >= start) { last = insert(i, data[i], data[i + 1], last); i -= 2 }
        }
        if (last != null && equal(last, last.next)) { remove(last); last = last.next }
        return last
    }

    private fun filterPoints(start: Node?, endIn: Node? = null): Node? {
        if (start == null) return null
        var end = endIn ?: start
        var p: Node = start
        var again: Boolean
        do {
            again = false
            if (!p.steiner && (equal(p, p.next) || area(p.prev, p, p.next) == 0.0)) {
                remove(p)
                p = p.prev
                end = p
                if (p === p.next) break
                again = true
            } else {
                p = p.next
            }
        } while (again || p !== end)
        return end
    }

    private fun earcutLinked(start: Node?, out: IntArrayList, pass: Int) {
        var ear = start ?: return
        var stop = ear
        while (ear.prev !== ear.next) {
            val prev = ear.prev
            val next = ear.next
            if (isEar(ear)) {
                out.add(prev.i / 2); out.add(ear.i / 2); out.add(next.i / 2)
                remove(ear)
                ear = next.next
                stop = next.next
                continue
            }
            ear = next
            if (ear === stop) {
                when (pass) {
                    0 -> earcutLinked(filterPoints(ear), out, 1)
                    1 -> earcutLinked(cureLocalIntersections(filterPoints(ear), out), out, 2)
                    else -> splitEarcut(ear, out)
                }
                break
            }
        }
    }

    private fun isEar(ear: Node): Boolean {
        val a = ear.prev
        val b = ear
        val c = ear.next
        if (area(a, b, c) >= 0) return false
        val x0 = min(a.x, min(b.x, c.x)); val y0 = min(a.y, min(b.y, c.y))
        val x1 = max(a.x, max(b.x, c.x)); val y1 = max(a.y, max(b.y, c.y))
        var p = c.next
        while (p !== a) {
            if (p.x >= x0 && p.x <= x1 && p.y >= y0 && p.y <= y1 &&
                inTriangle(a.x, a.y, b.x, b.y, c.x, c.y, p.x, p.y) && area(p.prev, p, p.next) >= 0
            ) return false
            p = p.next
        }
        return true
    }

    private fun cureLocalIntersections(startIn: Node?, out: IntArrayList): Node? {
        var start = startIn ?: return null
        var p = start
        do {
            val a = p.prev
            val b = p.next.next
            if (!equal(a, b) && intersects(a, p, p.next, b) && locallyInside(a, b) && locallyInside(b, a)) {
                out.add(a.i / 2); out.add(p.i / 2); out.add(b.i / 2)
                remove(p)
                remove(p.next)
                p = b
                start = b
            }
            p = p.next
        } while (p !== start)
        return filterPoints(p)
    }

    private fun splitEarcut(start: Node, out: IntArrayList) {
        var a = start
        do {
            var b = a.next.next
            while (b !== a.prev) {
                if (a.i != b.i && isValidDiagonal(a, b)) {
                    var c: Node? = split(a, b)
                    val a2 = filterPoints(a, a.next)
                    c = filterPoints(c, c!!.next)
                    earcutLinked(a2, out, 0)
                    earcutLinked(c, out, 0)
                    return
                }
                b = b.next
            }
            a = a.next
        } while (a !== start)
    }

    private fun eliminateHoles(data: DoubleArray, holes: IntArray, outerIn: Node): Node {
        var outer = outerIn
        val queue = ArrayList<Node>()
        for (k in holes.indices) {
            val start = holes[k] * 2
            val end = if (k < holes.size - 1) holes[k + 1] * 2 else data.size
            val list = linkedList(data, start, end, false) ?: continue
            if (list === list.next) list.steiner = true
            queue += leftmost(list)
        }
        queue.sortWith(compareBy({ it.x }, { it.y }))
        for (h in queue) outer = eliminateHole(h, outer)
        return outer
    }

    private fun eliminateHole(hole: Node, outer: Node): Node {
        val bridge = findHoleBridge(hole, outer) ?: return outer
        val reverse = split(bridge, hole)
        filterPoints(reverse, reverse.next)
        return filterPoints(bridge, bridge.next) ?: outer
    }

    private fun findHoleBridge(hole: Node, outer: Node): Node? {
        var p = outer
        val hx = hole.x
        val hy = hole.y
        var qx = Double.NEGATIVE_INFINITY
        var m: Node? = null
        do {
            if (hy <= p.y && hy >= p.next.y && p.next.y != p.y) {
                val x = p.x + (hy - p.y) * (p.next.x - p.x) / (p.next.y - p.y)
                if (x <= hx && x > qx) {
                    qx = x
                    m = if (p.x < p.next.x) p else p.next
                    if (x == hx) return m
                }
            }
            p = p.next
        } while (p !== outer)
        if (m == null) return null
        val stop: Node = m
        val mx = m.x
        val my = m.y
        var tanMin = Double.POSITIVE_INFINITY
        p = m
        do {
            if (hx >= p.x && p.x >= mx && hx != p.x &&
                inTriangle(if (hy < my) hx else qx, hy, mx, my, if (hy < my) qx else hx, hy, p.x, p.y)
            ) {
                val tan = abs(hy - p.y) / (hx - p.x)
                val mm: Node = m!!
                if (locallyInside(p, hole) && (tan < tanMin || (tan == tanMin && (p.x > mm.x || (p.x == mm.x && sectorContainsSector(mm, p)))))) {
                    m = p
                    tanMin = tan
                }
            }
            p = p.next
        } while (p !== stop)
        return m
    }

    private fun sectorContainsSector(m: Node, p: Node) = area(m.prev, m, p.prev) < 0 && area(p.next, m, m.next) < 0

    private fun leftmost(start: Node): Node {
        var p = start
        var best = start
        do {
            if (p.x < best.x || (p.x == best.x && p.y < best.y)) best = p
            p = p.next
        } while (p !== start)
        return best
    }

    private fun inTriangle(ax: Double, ay: Double, bx: Double, by: Double, cx: Double, cy: Double, px: Double, py: Double) =
        (cx - px) * (ay - py) >= (ax - px) * (cy - py) &&
            (ax - px) * (by - py) >= (bx - px) * (ay - py) &&
            (bx - px) * (cy - py) >= (cx - px) * (by - py)

    private fun isValidDiagonal(a: Node, b: Node) =
        a.next.i != b.i && a.prev.i != b.i && !intersectsPolygon(a, b) &&
            ((locallyInside(a, b) && locallyInside(b, a) && middleInside(a, b) && (area(a.prev, a, b.prev) != 0.0 || area(a, b.prev, b) != 0.0)) ||
                (equal(a, b) && area(a.prev, a, a.next) > 0 && area(b.prev, b, b.next) > 0))

    private fun area(p: Node, q: Node, r: Node) = (q.y - p.y) * (r.x - q.x) - (q.x - p.x) * (r.y - q.y)

    private fun equal(a: Node, b: Node) = a.x == b.x && a.y == b.y

    private fun sign(v: Double) = if (v > 0) 1 else if (v < 0) -1 else 0

    private fun intersects(p1: Node, q1: Node, p2: Node, q2: Node): Boolean {
        val o1 = sign(area(p1, q1, p2))
        val o2 = sign(area(p1, q1, q2))
        val o3 = sign(area(p2, q2, p1))
        val o4 = sign(area(p2, q2, q1))
        if (o1 != o2 && o3 != o4) return true
        if (o1 == 0 && onSegment(p1, p2, q1)) return true
        if (o2 == 0 && onSegment(p1, q2, q1)) return true
        if (o3 == 0 && onSegment(p2, p1, q2)) return true
        if (o4 == 0 && onSegment(p2, q1, q2)) return true
        return false
    }

    private fun onSegment(p: Node, q: Node, r: Node) =
        q.x <= max(p.x, r.x) && q.x >= min(p.x, r.x) && q.y <= max(p.y, r.y) && q.y >= min(p.y, r.y)

    private fun intersectsPolygon(a: Node, b: Node): Boolean {
        var p = a
        do {
            if (p.i != a.i && p.next.i != a.i && p.i != b.i && p.next.i != b.i && intersects(p, p.next, a, b)) return true
            p = p.next
        } while (p !== a)
        return false
    }

    private fun locallyInside(a: Node, b: Node) =
        if (area(a.prev, a, a.next) < 0) area(a, b, a.next) >= 0 && area(a, a.prev, b) >= 0
        else area(a, b, a.prev) < 0 || area(a, a.next, b) < 0

    private fun middleInside(a: Node, b: Node): Boolean {
        var p = a
        var inside = false
        val px = (a.x + b.x) / 2
        val py = (a.y + b.y) / 2
        do {
            if ((p.y > py) != (p.next.y > py) && p.next.y != p.y && px < (p.next.x - p.x) * (py - p.y) / (p.next.y - p.y) + p.x) inside = !inside
            p = p.next
        } while (p !== a)
        return inside
    }

    private fun split(a: Node, b: Node): Node {
        val a2 = Node(a.i, a.x, a.y)
        val b2 = Node(b.i, b.x, b.y)
        val an = a.next
        val bp = b.prev
        a.next = b; b.prev = a
        a2.next = an; an.prev = a2
        b2.next = a2; a2.prev = b2
        bp.next = b2; b2.prev = bp
        return b2
    }

    private fun insert(i: Int, x: Double, y: Double, last: Node?): Node {
        val p = Node(i, x, y)
        if (last == null) {
            p.prev = p
            p.next = p
        } else {
            p.next = last.next
            p.prev = last
            last.next.prev = p
            last.next = p
        }
        return p
    }

    private fun remove(p: Node) {
        p.next.prev = p.prev
        p.prev.next = p.next
    }

    private fun signedArea(data: DoubleArray, start: Int, end: Int): Double {
        var sum = 0.0
        var j = end - 2
        var i = start
        while (i < end) {
            sum += (data[j] - data[i]) * (data[i + 1] + data[j + 1])
            j = i
            i += 2
        }
        return sum
    }
}
