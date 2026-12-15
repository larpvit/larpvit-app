package me.larpvit.data

import me.larpvit.vtop.AttendanceDay
import me.larpvit.vtop.AttendanceDay.Status.Absent
import me.larpvit.vtop.AttendanceDay.Status.Present
import me.larpvit.vtop.AttendanceRow
import me.larpvit.vtop.Semester
import me.larpvit.vtop.SimpleTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Corrections, shared weeks and the timetable planner. The slot times come from the bundled
 * table: A1 is Monday 8:00 and Wednesday 9:00, D1 Monday 10:00 and Thursday 8:00, L1+L2 Monday
 * 8:00 to 9:40, L31+L32 Monday 14:00 to 15:40.
 */
class PlanningTest {
    private val row = AttendanceRow("BLAB101", "Lab Course", "Embedded Lab", 10, 12, null, "")

    private fun snap(vararg days: AttendanceDay) = Snapshot(
        semester = Semester("S", "Sem"), semesters = emptyList(), attendance = listOf(row), timetable = emptyList(),
        syncedAt = 0, changes = emptyList(), history = mapOf(row.key to days.toList()),
    )

    @Test
    fun compactHomeRestoresTheDefaultAndKeepsCustomOrder() {
        val split = Look.fromJson("""{"home":["tiles","attendance","courses","deadlines","next","pinned"]}""")
        org.junit.Assert.assertEquals(listOf("attendance", "courses", "tiles", "pinned", "classes", "reminders"), split.home)
        val custom = Look.fromJson("""{"home":["attendance","pinned","tiles","deadlines","courses","next"],"hidden":["tiles","deadlines"]}""")
        org.junit.Assert.assertEquals(listOf("attendance", "pinned", "classes", "reminders", "tiles", "courses"), custom.home)
        org.junit.Assert.assertEquals(setOf("tiles"), custom.hidden)
        org.junit.Assert.assertEquals(custom, Look.fromJson(custom.toJson()))
    }

    @Test
    fun oldHomeDropsTheSecondClassWithoutReorderingPins() {
        val look = Look.fromJson("""{"home":["attendance","courses","tiles","next","pinned"],"hidden":["next"]}""")
        assertEquals(listOf("attendance", "courses", "tiles", "pinned", "classes", "reminders"), look.blocks.map { it.id })
        assertEquals(Look(), look)
    }

    @Test
    fun examBudgetChangesAtCatsAndLabsIgnoreCats() {
        val monday = java.time.LocalDate.of(2026, 12, 14)
        val calendar = AcademicCalendar("S", monday, monday.plusWeeks(8), monday.plusWeeks(7), listOf(
            CalDay(monday.plusWeeks(2), "CAT-1", 0, null),
            CalDay(monday.plusWeeks(4), "CAT-2", 0, null),
        ))
        fun budget(lab: Boolean, day: Long, hour: Int = 7): ExamBudget? {
            val att = row.copy(classType = if (lab) "Lab" else "Theory", attended = 0, total = 0)
            val course = me.larpvit.vtop.TimetableCourse("1", att.courseCode, att.courseName, att.classType,
                1.0, if (lab) "L1+L2" else "A1", "", "")
            val snapshot = snap().copy(attendance = listOf(att), timetable = listOf(course), calendar = calendar)
            return snapshot.examBudget(weekOf(snapshot).getValue(1).first(), monday.plusDays(day).atTime(hour, 0))
        }
        assertEquals(ExamBudget("CAT 1", 1, true), budget(false, 0))
        assertEquals(ExamBudget("CAT 1", 0, true), budget(false, 0, 9))
        assertEquals("CAT 2", budget(false, 15)?.exam)
        assertEquals("FAT", budget(false, 29)?.exam)
        assertEquals(ExamBudget("Lab FAT", 1, true), budget(true, 0))
        assertNull(budget(true, 60))
    }

    @Test
    fun labBudgetIsConservativeWhenAttendanceMayCountPeriods() {
        val periods = row.copy(attended = 44, total = 56)
        assertEquals(2, periods.skipsInSessions(4, true))
        assertEquals(2, row.copy(attended = 22, total = 28).skipsInSessions(4, false))
        assertEquals(3, periods.skipsInSessions(4, false))
    }

    @Test
    fun examBudgetClampsFarFutureCutoffsAndRejectsBadCounts() {
        val monday = java.time.LocalDate.of(2026, 12, 14)
        val max = java.time.LocalDate.MAX
        fun budget(attended: Int, total: Int, calendar: AcademicCalendar): ExamBudget? {
            val att = row.copy(classType = "Theory", attended = attended, total = total)
            val course = me.larpvit.vtop.TimetableCourse("1", att.courseCode, att.courseName, att.classType,
                1.0, "A1", "", "")
            val snapshot = snap().copy(attendance = listOf(att), timetable = listOf(course), calendar = calendar)
            return snapshot.examBudget(weekOf(snapshot).getValue(1).first(), monday.atTime(7, 0))
        }
        val farEnd = AcademicCalendar("S", monday, max, max, emptyList())
        assertEquals(ExamBudget("FAT", 29, true), budget(0, 0, farEnd))
        val farCat = farEnd.copy(days = listOf(CalDay(max, "CAT-1", 0, null)))
        assertEquals(ExamBudget("CAT 1", 29, true), budget(0, 0, farCat))
        assertNull(budget(-1, 0, farEnd))
        assertNull(budget(0, -1, farEnd))
        assertNull(budget(1, 0, farEnd))
        assertNull(budget(5, 4, farEnd))
        assertEquals(ExamBudget("FAT", 115, true), budget(Int.MAX_VALUE, Int.MAX_VALUE, farEnd))
    }

    @Test
    fun namesKeepExtensionsAndColorsSurviveSettingsRestore() {
        val file = Attachment("a", "CS", "2026-12-14", 0, "file", "a.pdf", "one.two.pdf", "application/pdf", 0)
        assertEquals("one.two", file.stem)
        assertEquals("Chapter 1.pdf", file.renamed(" Chapter 1.pdf "))
        assertEquals("Notes.jpg", file.copy(file = "a.jpg", name = "photo.jpg").renamed("Notes"))
        assertNull(file.renamed("   "))
        assertNull(file.renamed("../test"))
        val look = Look(courseColors = mapOf("CS" to 0xffb63445.toInt()))
        assertEquals(look, Look.fromJson(look.toJson()))
    }

    @Test
    fun renameTakesItsExtensionFromTheStoredFile() {
        val file = Attachment(
            "a", "CS", "2026-12-14", 0, "file", "a.pdf", "one.two.pdf", "application/pdf", 0,
        )
        assertEquals("evil.pdf", file.renamed("evil"))
        assertNull(file.renamed("evil.apk"))
        assertEquals("Notes.pdf", file.copy(name = "photo.jpg").renamed("Notes"))
        assertNull(file.renamed("evil.apk.pdf"))
        assertEquals("notes.pdf", file.renamed("notes.pdf.pdf"))
        assertEquals("Chapter 1.pdf", file.renamed("Chapter 1.PDF"))
        assertEquals("one.two.pdf", file.renamed("one.two"))
        assertEquals("Lecture 1.5.pdf", file.renamed("Lecture 1.5"))
        val bare = file.copy(file = "a", name = "notes")
        assertEquals("evil", bare.renamed("evil"))
        assertNull(bare.renamed("evil.apk"))
        assertNull(file.renamed("evil\u202Efdp"))
        assertNull(file.renamed("evil\u2066fdp"))
        assertNull(file.renamed("evil\u2069fdp"))
        assertNull(file.renamed("evil\u0007"))
        assertNull(file.renamed("a/b"))
        assertEquals("a".repeat(116) + ".pdf", file.renamed("a".repeat(116)))
        assertNull(file.renamed("a".repeat(117)))
    }

    @Test
    fun renameNeedsExactlyOneLiveAttachment() {
        val a = Attachment(
            "a", "CS", "2026-12-14", 0, "file", "a.pdf", "notes.pdf", "application/pdf", 0,
        )
        val b = a.copy(id = "b", file = "b.pdf", name = "other.pdf")
        val book = PointsBook(files = listOf(a, b))
        val renamed = book.withRenamedFile("a", "Chapter 1")
        assertEquals("Chapter 1.pdf", renamed?.files?.first()?.name)
        assertEquals("other.pdf", renamed?.files?.last()?.name)
        assertNull(book.withRenamedFile("gone", "Chapter 1"))
        assertNull(PointsBook(files = listOf(a, a.copy(name = "copy.pdf"))).withRenamedFile("a", "Chapter 1"))
        assertNull(PointsBook(files = listOf(a.copy(trashedAt = 1))).withRenamedFile("a", "Chapter 1"))
        assertNull(book.withRenamedFile("a", "evil.apk"))
    }

    @Test
    fun courseColorsOutsideThePaletteAreDropped() {
        val red = 0xffb63445.toInt()
        val teal = 0xff007575.toInt()
        // Transparent, white and any other colour outside the picker would hide the course.
        val look = Look(
            courseColors = mapOf(
                "CS" to red,
                "MA" to teal,
                "PH" to 0,
                "CH" to 0xffffffff.toInt(),
                "BI" to -12345,
                "" to red,
                " " to red,
                "CS 101" to red,
                ("CS" + 9.toChar() + "101") to red,
                "X".repeat(CoursePalette.MaxKeyLength + 1) to red,
            ),
        )
        val kept = mapOf("CS" to red, "MA" to teal)
        assertEquals(kept, look.sanitized().courseColors)
        assertEquals(kept, Look.fromJson(look.toJson()).courseColors)
        // Every colour the picker offers survives a round trip.
        val palette = CoursePalette.entries.mapNotNull { it.second }
        val every = Look(courseColors = palette.mapIndexed { i, color -> ("C" + i) to color }.toMap())
        assertEquals(every, Look.fromJson(every.toJson()))
    }

    @Test
    fun courseColorsAreCappedAndRestoredLookMigrates() {
        val many = (0..CoursePalette.MaxEntries).associate { ("C" + it) to 0xffb63445.toInt() }
        assertEquals(CoursePalette.MaxEntries, Look(courseColors = many).sanitized().courseColors.size)
        // A restored look gets the Home migration a loaded one gets, not just the palette.
        val restored = Look(
            home = listOf("tiles", "attendance", "courses", "deadlines", "next", "pinned"),
            hidden = setOf("deadlines", "next"),
            courseColors = mapOf("CS" to 0),
        ).sanitized()
        assertEquals(Look().home, restored.home)
        assertEquals(emptySet<String>(), restored.hidden)
        assertEquals(emptyMap<String, Int>(), restored.courseColors)
    }

    @Test
    fun aCorrectionWaitsThenTurnsFixed() {
        val c = Correction(row.key, "22-Oct-2026", "L19+L20", onDuty = false, at = 0)
        val before = snap(AttendanceDay("22-Oct-2026", "L19+L20", Absent))
        val after = snap(AttendanceDay("22-Oct-2026", "L19+L20", Present))
        assertEquals(CorrectionState.Waiting, c.stateIn(before))
        assertEquals(CorrectionState.Fixed, c.stateIn(after))
        assertEquals(listOf(c), fixedBetween(before, after, listOf(c)))
        // Already fixed before: nothing new to tell.
        assertEquals(emptyList<Correction>(), fixedBetween(after, after, listOf(c)))
        assertEquals(CorrectionState.Gone, c.stateIn(snap()))
    }

    @Test
    fun theFacultyMessageListsOnlyOpenOnes() {
        val open = Correction(row.key, "22-Oct-2026", "L19+L20", onDuty = true, at = 0)
        val fixed = Correction(row.key, "15-Oct-2026", "L19+L20", onDuty = false, at = 0)
        val s = snap(AttendanceDay("22-Oct-2026", "L19+L20", Absent), AttendanceDay("15-Oct-2026", "L19+L20", Present))
        val text = correctionsMessage(listOf(open, fixed), s)
        assertTrue("22-Oct-2026 · L19+L20 · on duty" in text)
        assertTrue("15-Oct-2026" !in text)
    }

    @Test
    fun aWeekCodeRoundTripsAndIsFoundInsideAMessage() {
        val classes = listOf(SharedClass("A1+TA1", "SJT"), SharedClass("L31+L32", "PRP"))
        val code = WeekCode.encode("Asha R", classes)
        assertEquals("Asha R" to classes, WeekCode.decode(code))
        assertEquals("Asha R" to classes, WeekCode.decode("Here's my week, paste it:\n\n$code"))
        assertNull(WeekCode.decode("just a message"))
    }

    @Test
    fun freeTimeIsTheGapsBetweenEveryonesClasses() {
        // Monday: you have A1 (8:00–8:50), they have D1 (10:00–10:50); both free 8:50–10:00 and after 10:50.
        val windows = freeTogether(mapOf("You" to listOf(SharedClass("A1", "SJT")), "Asha" to listOf(SharedClass("D1", "PRP"))), day = 1)
        assertEquals(listOf(8 * 60 + 50 to 10 * 60, 10 * 60 + 50 to 19 * 60 + 30), windows.map { it.start to it.end })
        assertEquals(mapOf("You" to "SJT"), windows[0].comingFrom)
        assertEquals(mapOf("You" to "SJT", "Asha" to "PRP"), windows[1].comingFrom)
    }

    @Test
    fun aLabAndATheorySlotAtTheSameTimeClash() {
        val theory = PlanPick("BXYZ201", "Data Structures", "A1+TA1", "SJT401", "ASHA", "ETH")
        val lab = PlanPick("BXYZ202", "Discrete Maths", "L1+L2", "PRP231", "RAMAN", "LO")
        val later = PlanPick("BXYZ203", "Physics", "L31+L32", "SJT210", "MEERA", "LO")
        val clashes = listOf(theory, lab, later).clashes()
        assertEquals(1, clashes.size)
        assertEquals(1 to 8 * 60, clashes[0].day to clashes[0].start)
        assertEquals(listOf(theory), lab.clashesIn(listOf(theory, later)))
    }

    @Test
    fun pickingAnotherClassOfTheSameTypeReplacesIt() {
        val a = PlanPick("BXYZ201", "Data Structures", "A1+TA1", "SJT401", "ASHA", "ETH")
        val b = a.copy(slot = "D1", faculty = "VIKRAM")
        val lab = a.copy(slot = "L31+L32", type = "ELA")
        assertEquals(listOf(lab, b), listOf(a, lab).with(b))
    }

    @Test
    fun savedPlansKeepTheirNamesAndClasses() {
        val a = PlanPick("BXYZ201", "Data Structures", "A1+TA1", "SJT401", "ASHA", "ETH")
        val list = listOf(SavedPlan(1, "Fridays off", "Winter 2026-27", listOf(a)))
        assertEquals(list, savedPlansFromJson(savedPlansToJson(list)))
        assertEquals("1 course · Tue, Thu off · 8:00 on 1 day", listOf(a).summary())
    }

    @Test
    fun allocationRowsBecomePicks() {
        val table = SimpleTable(listOf("Slot Detail", "Venue", "Faculty", "Course Type"), listOf(listOf("A1+TA1", "SJT401", "ASHA RAMAN", "ETH"), listOf("-", "", "", "")))
        assertEquals(listOf(PlanPick("BXYZ201", "Data Structures", "A1+TA1", "SJT401", "ASHA RAMAN", "ETH")), allocationOptions(table, "BXYZ201", "Data Structures"))
    }
}
