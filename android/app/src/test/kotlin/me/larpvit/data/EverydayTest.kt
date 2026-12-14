package me.larpvit.data

import java.time.LocalDate
import me.larpvit.vtop.*
import org.junit.Assert.*
import org.junit.Test

class EverydayTest {
    private val monday = LocalDate.of(2026, 12, 14)
    private val c = TimetableCourse("id", "MA", "Math", "TH", 3.0, "A1", "SJT101", "Anne")
    private val row = AttendanceRow("MA", "Math", "Theory", 2, 3, null, "id")
    private val exam = Exam("id", "MA", "Math", "CAT", "18-Dec-2026", "", "", "", "")
    private val snapshot = Snapshot(Semester("S", "Sem"), emptyList(), listOf(row), listOf(c), 0, emptyList(),
        exams = listOf(exam), calendar = AcademicCalendar("S", monday, monday.plusDays(10), null,
            listOf(CalDay(monday, "Holiday", 0, null))))

    @Test fun recoverySkipsHolidaysAndStopsAtTermEnd() {
        assertEquals(monday.plusDays(2), snapshot.recoveryDate(row, monday.atStartOfDay()))
        assertNull(snapshot.recoveryDate(row, monday.plusDays(12).atStartOfDay()))
        assertNull(snapshot.copy(calendar = null).recoveryDate(row, monday.atStartOfDay()))
    }

    @Test fun matchedRecordsAndTermBoundary() {
        val next = snapshot.copy(timetable = listOf(c.copy(venue = "TT", faculty = "Jay", slot = "B1")),
            exams = listOf(exam.copy(seat = "25")))
        assertEquals(4, scheduleChanges(snapshot, next).size)
        assertTrue(scheduleChanges(snapshot, next.copy(semester = Semester("B", "Sem"))).isEmpty())
        assertTrue(scheduleChanges(null, next).isEmpty())
        assertTrue(scheduleChanges(next, next).isEmpty())
    }

    @Test fun sameNamesAreDistinctAndPlansExcluded() {
        val a = Friend(1, "Sam", listOf(SharedClass("A1", "TT")))
        val b = Friend(2, "Sam", listOf(SharedClass("D1", "SJT")))
        val friends = listOf(a, b, a.copy(id = 3, plan = true))
        val matches = breakMatches(friends, 1, 480, 650)
        assertEquals(2, matches.size)
        val both = sharedBreaks(monday, matches).single { it.members.size == 2 }
        assertEquals(600, both.end)
        assertEquals(1, breakMatches(friends, 1, 480, 510).size)
        assertTrue(breakMatches(friends, 1, 480, 509).isEmpty())
    }

    @Test fun movedSessionSurvivesSourceDayAndYieldsToNewClasses() {
        val source = RevisionBlock(monday, 540, exam)
        val tuesday = monday.plusDays(1)
        val exams = listOf(exam to monday.plusDays(4))
        val saved = mapOf(source.key to "$tuesday/585")
        val now = tuesday.atTime(8, 0)
        assertEquals(tuesday, revisedBlocks(emptyList(), saved, now, exams) { emptyList() }[source.key]?.day)
        assertTrue(revisedBlocks(emptyList(), saved, now, exams) { listOf(Meeting(2, 600, 650, "B1")) }.isEmpty())
    }

    @Test fun crowdedListPreservesEveryIdentity() {
        val friends = List(18) { Friend(it.toLong(), "Friend $it", listOf(SharedClass("A1", "TT")), setOf("Lab"), 1234L) }
        val windows = sharedBreaks(monday, breakMatches(friends, 1, 600, 690))
        assertEquals(friends, windows.single().members)
        assertEquals(friends, friendsFromJson(friendsToJson(friends)))
    }

    @Test fun stableDailyStartAndBulkReschedule() {
        val start = monday.atTime(8, 0)
        val now = monday.atTime(11, 0)
        assertEquals(start, revisionAnchor(start.toString(), now))
        assertEquals(now, revisionAnchor(start.minusDays(1).toString(), now))
        val exams = listOf(exam to monday.plusDays(4), exam.copy(courseCode = "B") to monday.plusDays(4))
        val blocks = revisionPlan(start, exams) { emptyList() }.associateBy { it.key }
        val keys = blocks.keys.take(2)
        val skipped = keys.associate { "status|$it" to "Skip" }
        val result = redistributeSkipped(blocks, skipped, now, exams) { emptyList() }
        assertEquals(keys.toSet(), result.keys)
        assertEquals(2, result.values.distinct().size)
        assertEquals(skipped, redistributeSkipped(blocks, skipped, now, exams) { listOf(Meeting(1, 0, 1440, "A1")) })
    }

    @Test fun alternativeHonoursExamsBuffersAndReservations() {
        val now = monday.atTime(8, 0)
        val exams = listOf(exam to monday.plusDays(4), exam.copy(courseCode = "B") to monday.plusDays(1))
        val base = RevisionBlock(monday, 540, exam)
        val choices = alternatives(base, now, exams, listOf(base)) { emptyList() }
        assertEquals(585, choices.first().start)
        assertTrue(choices.none { it.day == monday.plusDays(1) || it.day >= monday.plusDays(4) })
        assertEquals(choices.first(), revisedBlocks(listOf(base), mapOf(base.key to "$monday/585"), now, exams) { emptyList() }[base.key])
    }
}
