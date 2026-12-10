package me.larpvit.data

import me.larpvit.design.Accent
import me.larpvit.design.Larp
import me.larpvit.design.contrast
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Riso inks: every accent, day and night, plain and high contrast, still reads. */
class InksTest {
    @Test
    fun textAndAccentReadOnEveryPaper() {
        for (accent in Accent.entries) for (dark in listOf(false, true)) for (high in listOf(false, true)) {
            val i = Larp.inks(dark, accent, high)
            val name = "${accent.name} dark=$dark contrast=$high"
            assertTrue("$name text", i.text.contrast(i.paper) >= 7f)
            assertTrue("$name muted", i.muted.contrast(i.paper) >= 3f)
            assertTrue("$name accent", i.a.contrast(i.paper) >= 2.5f)
            assertTrue("$name on accent", i.on.contrast(i.a) >= 2.5f)
        }
    }

    @Test
    fun paperIsNeverWhite() {
        for (accent in Accent.entries) {
            val day = Larp.inks(false, accent)
            assertTrue(day.paper.red < 0.99f || day.paper.green < 0.99f || day.paper.blue < 0.99f)
        }
    }

    @Test
    fun theSecondInkComesFromTheAccent() {
        for (accent in Accent.entries) for (dark in listOf(false, true)) {
            val i = Larp.inks(dark, accent)
            // Between the accent and the muted grey, so nothing is a fixed blue any more.
            assertTrue(i.second != i.a && i.second != i.muted)
        }
    }
}
