package me.larpvit.data

import me.larpvit.vtop.Assignment
import me.larpvit.vtop.AttendanceRow
import me.larpvit.vtop.CourseAssignments
import me.larpvit.vtop.CourseMarks
import me.larpvit.vtop.Exam
import me.larpvit.vtop.GradeHistory
import me.larpvit.vtop.MarkItem
import me.larpvit.vtop.Semester
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AlertsTest {
    @Test
    fun aChangeOfSemesterDoesNotMakeEveryMarkNew() {
        val before = snap(marks = listOf(course(mark("CAT1", null)))).copy(semester = Semester("VL2", "Winter"))
        val after = snap(marks = listOf(course(mark("CAT1", 9.0), mark("CAT2", 8.0))))
        assertTrue(alertsFor(before, after, today).none { it.channel == AlertChannel.Marks })
        assertEquals(2, alertsFor(snap(marks = listOf(course(mark("CAT1", null)))), after, today).count { it.channel == AlertChannel.Marks })
    }

    private val today = LocalDate.of(2026, 10, 28)
    private val sem = Semester("VL1", "Fall")

    private fun att(a: Int, t: Int) = AttendanceRow("BACHY105", "Applied Chemistry", "Theory", a, t, null, "VL1")
    private fun snap(
        attendance: List<AttendanceRow> = emptyList(),
        marks: List<CourseMarks> = emptyList(),
        assignments: List<CourseAssignments> = emptyList(),
        exams: List<Exam> = emptyList(),
        cgpa: Double? = null,
    ) = Snapshot(sem, listOf(sem), attendance, emptyList(), 0, emptyList(), marks, exams, cgpa?.let { GradeHistory(it, null, emptyList()) }, assignments)

    private fun mark(title: String, scored: Double?) = MarkItem(title, 10.0, 10.0, "Present", scored, scored, "")
    private fun course(vararg items: MarkItem) = CourseMarks("VL1", "BACHY105", "Applied Chemistry", "ETH", items.toList())

    @Test
    fun firstSyncIsSilent() {
        assertTrue(alertsFor(null, snap(listOf(att(1, 4))), today).isEmpty())
    }

    @Test
    fun droppingBelowSeventyFiveAlertsOnce() {
        val alerts = alertsFor(snap(listOf(att(30, 40))), snap(listOf(att(30, 41))), today)
        assertEquals(listOf("Applied Chemistry is below 75%"), alerts.map { it.title })
        assertEquals("74% (30/41). Attend the next 2 to get back.", alerts[0].text)
    }

    @Test
    fun landingOnSeventyFiveWarnsNoSkipsLeft() {
        // 30/39 could skip 1; 30/40 can skip none.
        val alerts = alertsFor(snap(listOf(att(30, 39))), snap(listOf(att(30, 40))), today)
        assertEquals(listOf("No skips left in Applied Chemistry"), alerts.map { it.title })
    }

    @Test
    fun cgpaNineIsExemptFromAttendanceAlerts() {
        val alerts = alertsFor(snap(listOf(att(30, 40)), cgpa = 9.0), snap(listOf(att(30, 41)), cgpa = 9.0), today)
        assertTrue(alerts.isEmpty())
    }

    @Test
    fun newMarksAlertButNotOnTheFirstMarksFetch() {
        val before = snap(marks = listOf(course(mark("Quiz 1", 8.0), mark("Quiz 2", null))))
        val after = snap(marks = listOf(course(mark("Quiz 1", 8.0), mark("Quiz 2", 9.5))))
        assertEquals(listOf("Quiz 2: 9.5/10"), alertsFor(before, after, today).map { it.text })
        assertTrue(alertsFor(snap(), after, today).isEmpty())
    }

    @Test
    fun deadlinesTodayAndTomorrowOnlyWhenNotSubmitted() {
        val items = listOf(
            Assignment("DA 1", 10.0, 10.0, "29-Oct-2026", null),
            Assignment("DA 2", 10.0, 10.0, "29-Oct-2026", "27-Oct-2026 09:00 PM"),
            Assignment("DA 3", 10.0, 10.0, "28-Oct-2026", null),
            Assignment("DA 4", 10.0, 10.0, "05-Nov-2026", null),
        )
        val s = snap(assignments = listOf(CourseAssignments("VL1", "BACHY105", "Applied Chemistry", "ETH", items)))
        assertEquals(listOf("Due tomorrow: DA 1", "Due today: DA 3"), alertsFor(s, s, today).map { it.title })
    }

    @Test
    fun examTomorrow() {
        val exam = Exam("VL1", "BACHY105", "Applied Chemistry", "CAT1", "29-Oct-2026", "FN", "09:30 AM - 11:00 AM", "SJT-401", "14 (R2)")
        val alerts = alertsFor(snap(), snap(exams = listOf(exam)), today)
        assertEquals("CAT1 tomorrow: Applied Chemistry", alerts.single().title)
        assertEquals("09:30 AM - 11:00 AM · SJT-401 · Seat 14 (R2)", alerts.single().text)
    }
}

class ReminderAlertsTest {
    @Test
    fun remindersAlertTodayAndTomorrow() {
        val sem = me.larpvit.vtop.Semester("VL1", "Fall")
        val s = Snapshot(sem, listOf(sem), emptyList(), emptyList(), 0, emptyList())
        val today = LocalDate.of(2026, 10, 28)
        val reminders = listOf(
            Reminder(1, "Fee payment", today),
            Reminder(2, "Lab record", today.plusDays(1)),
            Reminder(3, "Later", today.plusDays(5)),
        )
        assertEquals(listOf("Today: Fee payment", "Tomorrow: Lab record"), alertsFor(s, s, today, reminders).map { it.title })
    }
}

class AlertPrefsTest {
    private val today = LocalDate.of(2026, 10, 28)
    private val sem = Semester("VL1", "Fall")
    private fun att(a: Int, t: Int) = AttendanceRow("BACHY105", "Applied Chemistry", "Theory", a, t, null, "VL1")
    private fun snap(vararg rows: AttendanceRow, marks: List<CourseMarks> = emptyList()) =
        Snapshot(sem, listOf(sem), rows.toList(), emptyList(), 0, emptyList(), marks)

    @Test
    fun yourOwnLineWarnsAboveSeventyFive() {
        val p = AlertPrefs(warnBelow = 80)
        // 40/50 is 80%; 40/51 is 78.4%, 79 rounded up: below 80, still above 75 with three skips.
        val alerts = alertsFor(snap(att(40, 50)), snap(att(40, 51)), today, prefs = p)
        assertEquals(listOf("Applied Chemistry is below 80%"), alerts.map { it.title })
        assertEquals("79% (40/51). Still above 75%: 3 skips left.", alerts.single().text)
        // At the default line, nothing.
        assertTrue(alertsFor(snap(att(40, 50)), snap(att(40, 51)), today).isEmpty())
    }

    @Test
    fun skipsLeftWarnsAtYourMargin() {
        // 33/41 can skip 3; 33/42 can skip 2.
        val alerts = alertsFor(snap(att(33, 41)), snap(att(33, 42)), today, prefs = AlertPrefs(skipsLeft = 2))
        assertEquals(listOf("2 skips left in Applied Chemistry"), alerts.map { it.title })
        assertEquals("33/42. Miss 3 more and you're below 75%.", alerts.single().text)
        assertTrue(alertsFor(snap(att(33, 41)), snap(att(33, 42)), today).isEmpty())
        assertTrue(alertsFor(snap(att(30, 39)), snap(att(30, 40)), today, prefs = AlertPrefs(skipsLeft = -1)).isEmpty())
    }

    @Test
    fun mutedCoursesAndOffSwitchesStayQuiet() {
        val muted = AlertPrefs(muted = setOf(courseKey("BACHY105", "Theory")))
        assertTrue(alertsFor(snap(att(30, 40)), snap(att(30, 41)), today, prefs = muted).isEmpty())
        assertTrue(alertsFor(snap(att(30, 40)), snap(att(30, 41)), today, prefs = AlertPrefs(attendance = false)).isEmpty())
        val c = CourseMarks("VL1", "BACHY105", "Applied Chemistry", "ETH", listOf(MarkItem("Quiz 1", 10.0, 10.0, "Present", null, null, "")))
        val scored = CourseMarks("VL1", "BACHY105", "Applied Chemistry", "ETH", listOf(MarkItem("Quiz 1", 10.0, 10.0, "Present", 9.0, 9.0, "")))
        assertTrue(alertsFor(snap(marks = listOf(c)), snap(marks = listOf(scored)), today, prefs = AlertPrefs(marks = false)).isEmpty())
    }

    @Test
    fun settingsSurviveARoundTrip() {
        val p = AlertPrefs(warnBelow = 85, skipsLeft = 3, muted = setOf("A|lab", "B|theory"), beforeClass = 10, beforeClassNearLine = false, exams = false)
        assertEquals(p, AlertPrefs.fromJson(p.toJson()))
        assertEquals(AlertPrefs(), AlertPrefs.fromJson("not json"))
        assertEquals(75, AlertPrefs.fromJson("""{"warnBelow": 77}""").warnBelow)
    }
}

class ClassRemindersTest {
    private val sem = Semester("VL1", "Fall")
    private val course = me.larpvit.vtop.TimetableCourse("VL1", "BACHY105", "Applied Chemistry", "ETH", 4.0, "A1", "SJT-401", "F")
    private fun row(a: Int, t: Int) = AttendanceRow("BACHY105", "Applied Chemistry", "Theory", a, t, null, "VL1")
    private fun week(r: AttendanceRow?) = mapOf(1 to listOf(ClassSlot(course, me.larpvit.vtop.Meeting(1, 540, 590, "A1"), r)))
    private val snap = Snapshot(sem, listOf(sem), emptyList(), emptyList(), 0, emptyList())
    // Monday 26 October 2026, 8 am.
    private val monday = java.time.LocalDateTime.of(2026, 10, 26, 8, 0)

    @Test
    fun remindsBeforeAClassNearTheLine() {
        val r = classReminders(snap, AlertPrefs(beforeClass = 10), monday, week = week(row(30, 40))).single()
        assertEquals(java.time.LocalDateTime.of(2026, 10, 26, 8, 50), r.at)
        assertEquals("Applied Chemistry at 09:00 · SJT-401", r.alert.title)
        assertEquals("75% now. Miss this one and you drop to 74%, below 75.", r.alert.text)
    }

    @Test
    fun nearTheLineSkipsSafeCoursesUnlessAskedForEveryClass() {
        val safe = week(row(40, 45))
        assertTrue(classReminders(snap, AlertPrefs(beforeClass = 10), monday, week = safe).isEmpty())
        val every = classReminders(snap, AlertPrefs(beforeClass = 10, beforeClassNearLine = false), monday, week = safe)
        assertEquals("89% · 9 skips left.", every.single().alert.text)
        // Off, or the class already started: nothing.
        assertTrue(classReminders(snap, AlertPrefs(beforeClass = 0), monday, week = safe).isEmpty())
        assertTrue(classReminders(snap, AlertPrefs(beforeClass = 10, beforeClassNearLine = false), monday.withHour(9).withMinute(30), hours = 12, week = safe).isEmpty())
    }
}
