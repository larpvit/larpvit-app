package me.larpvit.ui

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import me.larpvit.data.Point
import me.larpvit.data.Reminder
import me.larpvit.vtop.Assignment
import me.larpvit.vtop.CourseAssignments
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeRemindersTest {
    private val now = LocalDateTime.of(2026, 10, 28, 9, 0)

    private fun millis(at: LocalDateTime): Long =
        at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun point(
        text: String,
        date: String = "2026-10-29",
        start: Int = 540,
        remindAt: Long? = millis(now.plusDays(1)),
        done: Boolean = false,
    ): Point = Point(
        id = text,
        course = "BXYZ101",
        date = date,
        start = start,
        text = text,
        created = 0,
        done = done,
        remindAt = remindAt,
    )

    private fun assignments(vararg items: Assignment): List<CourseAssignments> =
        listOf(CourseAssignments("class-1", "BXYZ101", "Course", "Theory", items.toList()))
    private fun assignment(title: String, due: String): Assignment =
        Assignment(title = title, max = null, weightage = null, due = due, updated = null)

    @Test
    fun capsAtTheFiftySoonest() {
        val reminders = (79 downTo 0).map { i ->
            Reminder(i.toLong(), "Reminder $i", now.toLocalDate().plusDays(i.toLong()))
        }
        val due = homeReminderDue(emptyList(), emptyList(), reminders, now)
        assertEquals(50, due.size)
        assertEquals((0..49).map { "Reminder $it" }, due.map { it.title })
    }

    @Test
    fun invalidAndExtremeEntriesAreDropped() {
        val due = homeReminderDue(
            assignments(assignment("Far assignment", "15-Oct-9999"), assignment("Due soon", "29-Oct-2026")),
            listOf(
                point("Bad date", date = "not-a-date"),
                point("Impossible date", date = "2026-02-30"),
                point("Bad start", start = 1440),
                point("Negative start", start = -1),
                point("Extreme bell", remindAt = Long.MAX_VALUE),
                point("Far bell", remindAt = millis(now.plusYears(6))),
                point("Past bell", remindAt = millis(now.minusMinutes(1))),
                point("Done bell", done = true),
                point("Point good"),
            ),
            listOf(Reminder(1, "Far reminder", LocalDate.of(9999, 10, 15)),
                Reminder(2, "Soon reminder", LocalDate.of(2026, 10, 29))),
            now,
        )
        assertEquals(listOf("Point good", "Due soon", "Soon reminder"), due.map { it.title })
        assertEquals(Route.ClassPage("BXYZ101", "2026-10-29", 540), due[0].route)
    }

    @Test
    fun recentEntriesAfterFiveHundredOldOnesAreStillShown() {
        val pastAssignments = assignments(*Array(500) { assignment("Past $it", "27-Oct-2026") },
            assignment("Unscanned assignment", "29-Oct-2026"))
        val pastPoints = List(500) { point("Past point $it", remindAt = millis(now.minusDays(1))) } +
            point("Unscanned point")
        val pastReminders = List(500) { Reminder(it.toLong(), "Past reminder $it", LocalDate.of(2026, 10, 27)) } +
            Reminder(500, "Unscanned reminder", LocalDate.of(2026, 10, 29))
        val due = homeReminderDue(pastAssignments, pastPoints, pastReminders, now)
        assertEquals(listOf("Unscanned point", "Unscanned assignment", "Unscanned reminder"), due.map { it.title })
    }
}
