package me.larpvit.data

import me.larpvit.vtop.FacultyInfo
import me.larpvit.vtop.Semester
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FacultySyncTest {
    private val week = 7 * 24 * 3_600_000L
    private val now = 1800000000000L

    private fun card(name: String, cabin: String) =
        FacultyInfo(name, name, "Assistant Professor", "Dept", "School", "a@example.edu", cabin)

    @Test
    fun attemptStampSpacesRefreshesEvenWithoutCompleteSuccess() {
        assertTrue(facultyRefreshDue(0, 0, now))
        assertFalse(facultyRefreshDue(0, now, now))
        assertFalse(facultyRefreshDue(0, now - week, now))
        assertTrue(facultyRefreshDue(0, now - week - 1, now))
        assertFalse(facultyRefreshDue(now, 0, now))
        assertFalse(facultyRefreshDue(now - week, 0, now))
        assertTrue(facultyRefreshDue(now - week - 1, 0, now))
        assertFalse(facultyRefreshDue(now - week - 1, now, now))
        assertFalse(facultyRefreshDue(now, now - week - 1, now))
        assertTrue(facultyRefreshDue(now - week - 1, now - week - 1, now))
    }

    @Test
    fun staleCardsArePrunedAndFreshCardsWin() {
        val kept = pruneFacultyCards(
            fresh = listOf(card("ASHA RAMAN", "SJT2")),
            cached = listOf(
                card("Dr. Asha Raman", "SJT1"),
                card("MEERA NAIR", "SJT3"),
                card("VIKRAM SETH", "SJT4"),
            ),
            presentNames = listOf("ASHA RAMAN", "Dr. Meera Nair"),
        )
        assertEquals(
            listOf("ASHA RAMAN", "MEERA NAIR"),
            kept.map { it.name },
        )
        assertEquals("SJT2", kept.first().cabin)
    }

    @Test
    fun freshCardWithDirectorySpellingIsKept() {
        val kept = pruneFacultyCards(
            fresh = listOf(card("ASHA RAMAN K", "SJT2")),
            cached = listOf(
                card("VIKRAM SETH", "SJT4"),
            ),
            presentNames = listOf("ASHA RAMAN"),
        )
        assertEquals(listOf("ASHA RAMAN K"), kept.map { it.name })
        assertEquals("SJT2", kept.single().cabin)
    }

    @Test
    fun attemptStampSurvivesSnapshotJsonAndOldCachesDefaultToZero() {
        val snapshot = Snapshot(
            semester = Semester("S", "Sem"),
            semesters = emptyList(),
            attendance = emptyList(),
            timetable = emptyList(),
            syncedAt = 0,
            changes = emptyList(),
            facultyAt = 111,
            facultyTriedAt = 222,
        )
        val restored = Snapshot.fromJson(snapshot.toJson())
        assertEquals(111L, restored?.facultyAt)
        assertEquals(222L, restored?.facultyTriedAt)
        val old = JSONObject(snapshot.toJson())
        old.remove("facultyTriedAt")
        val fromOld = Snapshot.fromJson(old.toString())
        assertEquals(111L, fromOld?.facultyAt)
        assertEquals(0L, fromOld?.facultyTriedAt)
    }
}
