package me.larpvit.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PointsShareTest {
    @Test
    fun pointTallerThanAPageFlowsAcrossPages() {
        val pages = paginate(listOf(List(200) { 16f }), firstCapacity = 600f, pageCapacity = 746f)
        assertEquals(200, pages.sumOf { page -> page.sumOf { it.untilLine - it.fromLine } })
        assertEquals(0, pages.first().first().fromLine)
        assertEquals(200, pages.last().last().untilLine)
    }

    @Test
    fun longHeaderPushesPointsToNextPage() {
        val pages = paginate(listOf(listOf(16f)), firstCapacity = 0f, pageCapacity = 746f)
        assertEquals(2, pages.size)
        assertEquals(emptyList<PageSlice>(), pages.first())
        assertEquals(listOf(PageSlice(0, 0, 1)), pages.last())
    }

    @Test
    fun lineTallerThanAPageStillProgresses() {
        val pages = paginate(listOf(listOf(900f, 16f)), firstCapacity = 746f, pageCapacity = 746f)
        assertEquals(2, pages.sumOf { page -> page.sumOf { it.untilLine - it.fromLine } })
    }
}
