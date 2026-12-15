package me.larpvit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteTest {
    @Test
    fun aPdfRouteSurvivesItsId() {
        val route = Route.PdfView("cert:/events/x|2026|ABC", "/data/user/0/app/cache/previews/a b/Notes (1).pdf", "Module 3 | Trees & graphs")
        assertEquals(route, Route.parse(route.id))
    }

    @Test
    fun newPlainRoutesParse() {
        for (r in listOf(Route.Circulars, Route.Windows, Route.Projects, Route.Rules, Route.OtherExams, Route.Certificates, Route.Sports, Route.ClubDirectory, Route.SignIns)) {
            assertEquals(r, Route.parse(r.id))
        }
    }

    @Test
    fun classPageRouteNeedsARealDateAndStart() {
        assertEquals(
            Route.ClassPage("BXYZ101", "2026-10-28", 540),
            Route.parse("cls|BXYZ101|2026-10-28|540"),
        )
        assertEquals(
            Route.ClassPage("BXYZ101", "2000-01-01", 0),
            Route.parse("cls|BXYZ101|2000-01-01|0"),
        )
        assertEquals(
            Route.ClassPage("BXYZ101", "2100-12-31", 1439),
            Route.parse("cls|BXYZ101|2100-12-31|1439"),
        )
        listOf(
            "cls|BXYZ101|not-a-date|540",
            "cls|BXYZ101|2026-02-30|540",
            "cls|BXYZ101|1999-12-31|540",
            "cls|BXYZ101|2101-01-01|540",
            "cls|BXYZ101|+999999999-01-01|540",
            "cls|BXYZ101|2026-10-28|-1",
            "cls|BXYZ101|2026-10-28|1440",
            "cls|BXYZ101|2026-10-28|99999",
        ).forEach { assertNull(Route.parse(it)) }
    }
}
