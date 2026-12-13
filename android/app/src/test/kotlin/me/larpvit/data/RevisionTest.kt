package me.larpvit.data

import java.time.LocalDate
import me.larpvit.vtop.Exam
import me.larpvit.vtop.Meeting
import org.junit.Assert.*
import org.junit.Test

class RevisionTest {
    private val today = LocalDate.of(2026, 12, 14)
    private fun paper(code: String, days: Long) =
        Exam("", code, code, "CAT", "", "", "", "", "") to today.plusDays(days)

    @Test fun respectsClassesAndExamDays() {
        val exams = listOf(paper("B", 4), paper("A", 1), paper("C", 4))
        val plan = revisionPlan(today.atTime(9, 30), exams) {
            listOf(Meeting(1, 540, 600, "A1"), Meeting(1, 660, 705, "B1"))
        }
        assertEquals(720, plan.first().start) // First quarter-hour after 11:45 + ten minutes.
        assertEquals("A", plan.first().exam.courseCode)
        assertTrue(plan.none { it.day == today.plusDays(1) || it.day >= today.plusDays(4) })
        assertTrue(plan.all { it.start + 45 <= 1260 })
    }

    @Test fun rotatesAndBoundsSessions() {
        val plan = revisionPlan(today.atTime(8, 0), listOf(paper("A", 9), paper("B", 10), paper("C", 11))) { emptyList() }
        assertEquals(14, plan.size)
        assertEquals(listOf("A", "B", "C"), plan.take(3).map { it.exam.courseCode })
        assertEquals(14, plan.distinctBy { it.day to it.exam.courseCode }.size)
        assertTrue(revisionPlan(today.atTime(21, 0), listOf(paper("A", 1))) { emptyList() }.isEmpty())
    }
}
