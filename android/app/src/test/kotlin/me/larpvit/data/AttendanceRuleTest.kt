package me.larpvit.data

import me.larpvit.vtop.AttendanceRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 75% rule on the percentage rounded up, as VIT counts it: 74.01% is 75% and in,
 * exactly 74% is out.
 */
class AttendanceRuleTest {
    private fun row(attended: Int, total: Int, vtop: Int? = null) =
        AttendanceRow("X", "Course", "Theory", attended, total, vtop, "")

    /** The rule written the slow way: the ceiling of the exact percentage is at least 75. */
    private fun inLine(attended: Int, total: Int) =
        total == 0 || Math.ceil(attended.toBigDecimal().multiply(100.toBigDecimal())
            .divide(total.toBigDecimal(), 10, java.math.RoundingMode.UP).toDouble()) >= 75

    @Test
    fun homeRecoveryMatchesSemesterBudget() {
        val r = row(17, 25)
        assertEquals(6, r.mustAttend)
        assertEquals("75% out of reach · 5 left", r.summary(5))
        assertTrue(r.hint(5).contains("can't be reached"))
        for (left in listOf(6, 7)) {
            assertEquals("Attend next 6", r.summary(left))
            assertTrue(r.hint(left).contains("next 6"))
        }
        assertEquals("No classes left", r.summary(0))
    }

    @Test
    fun exactlySeventyFiveIsIn() {
        val r = row(30, 40)
        assertFalse(r.atRisk)
        assertEquals(75, r.percent)
        assertEquals(0, r.canSkipNow)
        assertEquals(0, r.mustAttend)
    }

    @Test
    fun seventyFourPointFiveRoundsUpAndIsIn() {
        val r = row(149, 200, vtop = 75)
        assertFalse(r.atRisk)
        assertEquals(75, r.percent)
        assertEquals(0, r.mustAttend)
        // 149/201 is 74.13%, still 75 rounded up; 149/202 is 73.76%.
        assertEquals(1, r.canSkipNow)
        assertFalse(row(149, 201).atRisk)
        assertTrue(row(149, 202).atRisk)
    }

    @Test
    fun seventyFourPointZeroOneIsInButExactlySeventyFourIsOut() {
        assertFalse(row(7401, 10000).atRisk)
        assertEquals(75, row(7401, 10000).percent)
        assertTrue(row(37, 50).atRisk)
        assertEquals(74, row(37, 50).percent)
        // 38/51 is 74.5%.
        assertEquals(1, row(37, 50).mustAttend)
    }

    @Test
    fun skipBudgetLandsExactlyOnTheLine() {
        val r = row(34, 40)
        assertEquals(5, r.canSkipNow)
        assertFalse(row(34, 40 + r.canSkipNow).atRisk)
        assertTrue(row(34, 41 + r.canSkipNow).atRisk)
    }

    @Test
    fun everyHelperAgreesWithTheRule() {
        for (total in 0..120) for (attended in 0..total) {
            val r = row(attended, total)
            val at = "$attended/$total"
            assertEquals(at, !inLine(attended, total), r.atRisk)
            // Before the first class it counts as 0 but isn't at risk: there's nothing to miss yet.
            if (total > 0) assertEquals("$at shows ${r.percent}%", r.atRisk, r.percent < 75)
            assertEquals(at, r.atRisk, below(r, 75))
            // canSkipNow is the longest run of misses that stays in.
            val k = r.canSkipNow
            if (!r.atRisk) {
                assertTrue(at, inLine(attended, total + k))
                assertFalse(at, inLine(attended, total + k + 1))
            } else assertEquals(at, 0, k)
            // mustAttend is the shortest run of classes that gets back in.
            val m = r.mustAttend
            if (r.atRisk) {
                assertTrue(at, inLine(attended + m, total + m))
                assertFalse(at, inLine(attended + m - 1, total + m - 1))
            } else assertEquals(at, 0, m)
            for (n in 0..5) {
                assertEquals(at, !inLine(attended, total + n), r.belowAfterMissing(n))
                assertEquals(at, row(attended, total + n).percent, r.afterMissing(n))
            }
            // skipTillEnd: the most of the remaining classes you can miss and still finish in.
            for (left in 0..30) {
                val best = (left downTo 0).firstOrNull { inLine(attended + left - it, total + left) } ?: -1
                assertEquals("$at with $left left", best, r.skipTillEnd(left).coerceAtMost(left).coerceAtLeast(-1))
            }
        }
    }

    @Test
    fun noClassesYetCountsAsZeroAndShowsADash() {
        val r = row(0, 0)
        assertEquals(0, r.percent)
        assertEquals("—", r.shown)
        assertEquals("—", r.figure)
        assertEquals("no classes yet", r.spoken)
        assertFalse(r.atRisk)
        assertEquals(0, r.afterMissing(0))
        assertEquals("80%", row(4, 5).shown)
    }
}
