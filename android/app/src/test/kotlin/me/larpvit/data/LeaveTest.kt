package me.larpvit.data

import me.larpvit.vtop.AttendanceRow
import me.larpvit.vtop.GradeHistory
import me.larpvit.vtop.Semester
import me.larpvit.vtop.TimetableCourse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class LeaveTest {
    private val sem = Semester("VL1", "Fall Semester 2026-27")

    // Mon 26 Oct to Tue 3 Nov: Sat 31 runs Wednesday's order, Wed 4 Nov is a holiday,
    // labs end Fri 30 Oct, theory Tue 3 Nov.
    private val cal = AcademicCalendar(
        "VL1", LocalDate.of(2026, 7, 6), LocalDate.of(2026, 11, 3), LocalDate.of(2026, 10, 30),
        (26..31).map { d -> LocalDate.of(2026, 10, d) }.map { d ->
            if (d.dayOfMonth == 31) CalDay(d, "Instructional", 3, null)
            else CalDay(d, "Instructional", d.dayOfWeek.value, null)
        } + listOf(
            CalDay(LocalDate.of(2026, 11, 1), "Holiday", 0, null),
            CalDay(LocalDate.of(2026, 11, 2), "Instructional", 1, null),
            CalDay(LocalDate.of(2026, 11, 3), "Instructional", 2, null),
            CalDay(LocalDate.of(2026, 11, 4), "Holiday", 0, "Deepavali"),
        ),
    )

    // A1 meets Monday 08:00 and Wednesday 09:00; the lab pair L31+L32 is one Monday afternoon session.
    private val theory = TimetableCourse("VL1A", "BXYZ101", "Applied Science", "Embedded Theory", 3.0, "A1", "SJT-401", "F")
    private val lab = TimetableCourse("VL1L", "BXYZ101", "Applied Science", "Embedded Lab", 1.0, "L31+L32", "SJT-210", "F")

    private fun snap(theoryRow: AttendanceRow, cgpa: Double? = null) = Snapshot(
        sem, listOf(sem), listOf(theoryRow, labRow), listOf(theory, lab), 0, emptyList(),
        grades = cgpa?.let { GradeHistory(it, null, emptyList()) },
        calendar = cal,
    )

    private fun row(a: Int, t: Int) = AttendanceRow("BXYZ101", "Applied Science", "Embedded Theory", a, t, null, "VL1A")
    private val labRow = AttendanceRow("BXYZ101", "Applied Science", "Embedded Lab", 10, 10, null, "VL1L")

    private val monday = LocalDateTime.of(2026, 10, 26, 7, 0)

    @Test fun subjectCalendarCanAttendOnLeaveAndSkipAnotherDay() {
        val theory = row(30, 40)
        val mon = monday.toLocalDate()
        val wed = mon.plusDays(2)
        val plan = me.larpvit.ui.SubjectLeave()
        plan.toggle(mon)
        plan.subject = theory.key
        plan.toggle(mon)
        plan.toggle(wed)
        assertFalse(plan.selected(mon))
        assertTrue(plan.selected(wed))
        val s = snap(theory)
        val result = s.afterLeave(plan.common, monday, plan.exceptions)
        val t = result.single { it.row.key == theory.key }
        assertEquals(1, t.missed)
        assertEquals(31, t.after.attended)
        assertEquals(42, t.after.total)
        assertEquals(1, result.single { it.row.key == labRow.key }.missed)
        plan.subject = ""
        plan.toggle(mon)
        assertEquals(setOf(wed), plan.days)
        val only = s.afterLeave(plan.common, monday, plan.exceptions)
        assertEquals(0, only.single { it.row.key == labRow.key }.missed)
        assertEquals(1, only.single { it.row.key == theory.key }.missed)
        plan.clear()
        assertTrue(plan.days.isEmpty())
    }

    @Test
    fun aSaturdayOnWednesdaysOrderMissesWednesdaysClass() {
        val i = snap(row(30, 39)).afterLeave(setOf(LocalDate.of(2026, 10, 31)), monday).first { it.row.classId == "VL1A" }
        assertEquals(1, i.missed)
        // Mon 26 and Wed 28 before it are taken as attended.
        assertEquals(2, i.between)
        assertEquals(32, i.after.attended)
        assertEquals(42, i.after.total)
    }

    @Test
    fun holidaysCostNothingAndALabSessionCountsOnce() {
        val s = snap(row(30, 40))
        val holiday = s.afterLeave(setOf(LocalDate.of(2026, 11, 4)), monday)
        assertTrue(holiday.all { it.missed == 0 })
        val mon = s.afterLeave(setOf(LocalDate.of(2026, 10, 26)), monday).first { it.row.classId == "VL1L" }
        assertEquals(1, mon.missed)
        // Labs end on the 30th, so a lab Monday after that isn't a lab day.
        assertEquals(0, s.afterLeave(setOf(LocalDate.of(2026, 11, 2)), monday).first { it.row.classId == "VL1L" }.missed)
    }

    @Test
    fun theLineIsThePercentRoundedUp() {
        // Leave on Monday the 26th only (no classes before it): 30/39 → 30/40 is exactly 75%, still in.
        val one = snap(row(30, 39)).afterLeave(setOf(LocalDate.of(2026, 10, 26)), monday).first { it.row.classId == "VL1A" }
        assertEquals(30, one.after.attended)
        assertEquals(40, one.after.total)
        assertEquals(LeaveVerdict.Safe, one.verdict)
        // 28/39 → 28/40 is 70%: below, and with few classes left this semester, out of reach.
        val two = snap(row(28, 39)).afterLeave(setOf(LocalDate.of(2026, 10, 26)), monday).first { it.row.classId == "VL1A" }
        assertTrue(two.after.atRisk)
        assertEquals(LeaveVerdict.OutOfReach, two.verdict)
    }

    @Test
    fun todaysEarlierClassesAndPastDaysDontCount() {
        val afterTen = LocalDateTime.of(2026, 10, 26, 10, 0)
        val s = snap(row(30, 40))
        assertEquals(0, s.afterLeave(setOf(LocalDate.of(2026, 10, 26)), afterTen).first { it.row.classId == "VL1A" }.missed)
        assertEquals(0, s.afterLeave(setOf(LocalDate.of(2026, 10, 20)), afterTen).sumOf { it.missed })
    }

    @Test
    fun twoDaysApartCountEveryClassBetweenOnceAndHolidaysNothing() {
        // Skip Mon 26 Oct and Mon 2 Nov: Wed 28 and Sat 31 (Wednesday's order) are attended,
        // Sun 1 Nov is a holiday and adds nothing, and neither skipped day is counted twice.
        val i = snap(row(30, 40)).afterLeave(setOf(LocalDate.of(2026, 10, 26), LocalDate.of(2026, 11, 2)), monday).first { it.row.classId == "VL1A" }
        assertEquals(2, i.missed)
        assertEquals(2, i.between)
        assertEquals(32, i.after.attended)
        assertEquals(44, i.after.total)
    }

    @Test
    fun cgpaNineIsExempt() {
        val i = snap(row(10, 40), cgpa = 9.1).afterLeave(setOf(LocalDate.of(2026, 10, 26)), monday).first { it.row.classId == "VL1A" }
        assertEquals(LeaveVerdict.Exempt, i.verdict)
        assertFalse(i.verdict == LeaveVerdict.OutOfReach)
    }

    @Test
    fun remainingForStillCountsTheSameWay() {
        // Mon 26 (A1), Wed 28 (A1), Sat 31 on Wednesday's order (A1), Mon 2 Nov (A1): 4 to the end of theory.
        assertEquals(4, snap(row(30, 40)).remainingFor(row(30, 40), monday))
    }

    @Test
    fun eachCourseShowsWhereItStandsTheEveningBeforeEachCat() {
        // CAT-1 on Mon 2 Nov, CAT-2 on Tue 3 Nov. Skip Wed 28 Oct: before CAT-1, Mon 26 and
        // Sat 31 (Wednesday's order) are attended and Wed 28 missed; CAT-1's own day has no class.
        val cats = cal.copy(days = cal.days.map {
            when (it.date) {
                LocalDate.of(2026, 11, 2) -> CalDay(it.date, "CAT-1", 0, null)
                LocalDate.of(2026, 11, 3) -> CalDay(it.date, "CAT-2", 0, null)
                else -> it
            }
        })
        val s = snap(row(30, 39)).copy(calendar = cats)
        assertEquals(listOf("CAT 1" to LocalDate.of(2026, 11, 2), "CAT 2" to LocalDate.of(2026, 11, 3)), s.catStarts(monday.toLocalDate()))
        val i = s.afterLeave(setOf(LocalDate.of(2026, 10, 28)), monday).first { it.row.classId == "VL1A" }
        assertEquals(listOf("CAT 1", "CAT 2"), i.beforeCats.map { it.first })
        assertEquals(32 to 42, i.beforeCats[0].second.let { it.attended to it.total })
        assertEquals(32 to 42, i.beforeCats[1].second.let { it.attended to it.total })
    }

    @Test
    fun withoutCatsInTheCalendarTheExamScheduleSaysWhen() {
        val exams = listOf(
            me.larpvit.vtop.Exam("VL1A", "BXYZ101", "Applied Science", "CAT1", "02-Nov-2026", "FN", "09:00", "SJT", "1"),
            me.larpvit.vtop.Exam("VL1A", "BXYZ101", "Applied Science", "CAT2", "20-Oct-2026", "FN", "09:00", "SJT", "1"),
        )
        // CAT-2's date is already past on 26 Oct, so only CAT-1 is ahead.
        assertEquals(listOf("CAT 1" to LocalDate.of(2026, 11, 2)), snap(row(30, 39)).copy(exams = exams).catStarts(monday.toLocalDate()))
    }

    @Test
    fun chennaisLaundryRotaFindsYourDay() {
        val prefs = AlertPrefs()
        val a = me.larpvit.vtop.HostelInfo("A Block", "A-1012", "1", "")
        assertEquals(java.time.DayOfWeek.THURSDAY, Laundry.dayFor(prefs, me.larpvit.vtop.Campus.Chennai, a, "Male"))
        assertEquals(java.time.DayOfWeek.MONDAY, Laundry.dayFor(prefs.copy(laundryDay = 1), me.larpvit.vtop.Campus.Chennai, a, "Male"))
        assertEquals(null, Laundry.dayFor(prefs, me.larpvit.vtop.Campus.Vellore, a, "Male"))
        assertEquals("D1", Laundry.blockOf("D-1 Block"))
        assertEquals("C", Laundry.blockOf("Ladies Hostel C"))
        // C block is shared: ladies' and men's rotas differ.
        val c = me.larpvit.vtop.HostelInfo("C Block", "1502", "1", "")
        assertEquals(java.time.DayOfWeek.SATURDAY, Laundry.lookup(me.larpvit.vtop.Campus.Chennai, c, "Female")?.first)
        assertEquals(java.time.DayOfWeek.MONDAY, Laundry.lookup(me.larpvit.vtop.Campus.Chennai, c, "Male")?.first)
        // Reminders land at 8 PM the evening before.
        val r = Laundry.reminders(java.time.DayOfWeek.THURSDAY, LocalDateTime.of(2026, 12, 9, 21, 0))
        assertEquals(LocalDateTime.of(2026, 12, 16, 20, 0), r.first().at)
    }
}
