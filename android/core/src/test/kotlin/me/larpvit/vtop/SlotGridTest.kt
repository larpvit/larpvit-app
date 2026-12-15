package me.larpvit.vtop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The slot grid under VTOP's timetable, shaped like VIT-AP's (Tuesday to Saturday, a lunch column). */
class SlotGridTest {
    private val html = """
        <table id="timeTableStyle">
        <tr><td>THEORY</td><td>Start</td><td>08:00</td><td>09:00</td><td>09:01</td><td>Lunch</td><td>14:00</td></tr>
        <tr><td>End</td><td>08:50</td><td>09:50</td><td>09:51</td><td>Lunch</td><td>14:50</td></tr>
        <tr><td>LAB</td><td>Start</td><td>08:00</td><td>08:50</td><td>08:51</td><td>Lunch</td><td>14:00</td></tr>
        <tr><td>End</td><td>08:50</td><td>09:40</td><td>09:41</td><td>Lunch</td><td>14:50</td></tr>
        <tr><td>TUE</td><td>THEORY</td><td>TFF1</td><td>A1-CSE3009-ETH-105-AB-ALL</td><td>-</td><td>Lunch</td><td>F2</td></tr>
        <tr><td>LAB</td><td>L1-CSE3009-ELA-409-CB-ALL</td><td>L2-CSE3009-ELA-409-CB-ALL</td><td>--</td><td>Lunch</td><td>L31</td></tr>
        <tr><td>WED</td><td>THEORY</td><td>TGG1</td><td>A1</td><td>-</td><td>Lunch</td><td>D2</td></tr>
        <tr><td>LAB</td><td>L7</td><td>L8</td><td>--</td><td>Lunch</td><td>L37</td></tr>
        </table>"""

    @Test
    fun readsEachSlotsDaysAndTimes() {
        val lines = SlotGrid.parse(html).lines().associate { it.substringBefore(' ') to it.substringAfter(' ') }
        assertEquals("2:0900-0950 3:0900-0950", lines["A1"])
        assertEquals("2:0800-0850", lines["TFF1"])
        assertEquals("2:1400-1450", lines["F2"])
        assertEquals("2:0800-0940", lines["L1+L2"])
        assertEquals("3:0800-0940", lines["L7+L8"])
        assertTrue("no lunch or dashes", lines.keys.none { it == "LUNCH" || it.startsWith("-") })
    }

    @Test
    fun aCampusWithoutATableTimesClassesByTheGrid() {
        val before = SlotTimes.campus
        try {
            SlotTimes.campus = Campus.Bhopal
            SlotTimes.learn(SlotGrid.parse(html))
            assertEquals(listOf(Meeting(2, 540, 590, "A1"), Meeting(3, 540, 590, "A1")), SlotTimes.meetings("A1"))
            assertEquals(1, SlotTimes.meetings("L1+L2").size)
        } finally {
            SlotTimes.learn("")
            SlotTimes.campus = before
        }
    }

    @Test
    fun noGridNoLines() {
        assertEquals("", SlotGrid.parse("<table><tr><td>Class Group</td></tr></table>"))
    }

    @Test
    fun twelveHourTimesAreAfternoon() {
        assertEquals(14 * 60, SlotGrid.minutes("02:00"))
        assertEquals(14 * 60, SlotGrid.minutes("2:00 PM"))
        assertEquals(8 * 60 + 30, SlotGrid.minutes("08:30"))
        assertEquals(0, SlotGrid.minutes("12:00 AM"))
        assertEquals(12 * 60, SlotGrid.minutes("12:00 PM"))
        assertEquals(23 * 60 + 59, SlotGrid.minutes("23:59"))
    }

    @Test
    fun outOfRangeGridTimesAreSkipped() {
        for (bad in listOf("24:00", "99:00", "08:60", "99:99", "13:00 PM", "00:30 PM")) {
            assertNull(bad, SlotGrid.minutes(bad))
        }
        val badGrid = """
            <table id="timeTableStyle">
            <tr><td>THEORY</td><td>Start</td><td>24:00</td><td>09:00</td><td>10:00</td></tr>
            <tr><td>End</td><td>24:50</td><td>09:50</td><td>09:00</td></tr>
            <tr><td>TUE</td><td>THEORY</td><td>A1</td><td>B1</td><td>C1</td></tr>
            </table>"""
        assertEquals("B1 2:0900-0950", SlotGrid.parse(badGrid))
    }

    @Test
    fun malformedSlotTimesAreSkipped() {
        val tables = SlotTimes.parse(
            "A1 garbage 0:0900-0950 8:0900-0950 1:2400-2450 1:0860-0950 1:0900-0900 " +
                "1:0950-0900 1:8-9 x:0900-0950 1:0900 1:0900-0950-1000 2:0900-0950\n" +
                "B1 nope\n",
        )
        assertEquals(listOf(Meeting(2, 540, 590, "A1")), SlotTimes.meetings("A1", tables.getValue("vellore")))
        assertTrue(SlotTimes.meetings("B1", tables.getValue("vellore")).isEmpty())
    }
}
