package me.larpvit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class MascotTest {
    private val parts = MascotParts.parse(File("src/main/assets/mascot/parts.json").readText())

    @Test
    fun codeRoundTrips() {
        val m = Mascot(head = 3, ears = 2, skin = 5, hair = 11, hairColor = 17, hat = 6, print = 3, tilt = -6, grain = false)
        assertEquals(m, Mascot.parse(m.encode()))
        assertEquals(Mascot.Default, Mascot.parse(Mascot.Default.encode()))
    }

    @Test
    fun anythingElseIsTheDefault() {
        assertEquals(Mascot.Default, Mascot.parse(""))
        assertEquals(Mascot.Default, Mascot.parse(null))
        assertEquals(Mascot.Default, Mascot.parse("1,0,0,0"))
    }

    @Test
    fun aShortCodeKeepsTheRestAtDefault() {
        val m = Mascot.parse("v1:4.1")
        assertEquals(4, m.head)
        assertEquals(1, m.ears)
        assertEquals(Mascot.Default.hair, m.hair)
        assertEquals(Mascot.Default.grain, m.grain)
    }

    @Test
    fun indicesPastTheEndFallBackToTheFirst() {
        val m = Mascot(head = 99, hair = -1, hairColor = 500, tilt = 40).fit(parts)
        assertEquals(0, m.head)
        assertEquals(0, m.hair)
        assertEquals(0, m.hairColor)
        assertEquals(8, m.tilt)
    }

    @Test
    fun shufflesStayInsideTheParts() {
        val r = Random(3)
        repeat(200) {
            val m = Mascot.shuffle(parts, r)
            assertEquals(m, m.fit(parts))
            assertTrue(m.bgColor != m.outfitColor)
        }
    }

    @Test
    fun everyPartHasPaths() {
        for (kind in listOf("head", "ears", "eyes", "brows", "mouth", "cheeks", "hair", "hat", "face", "outfit", "bg")) {
            assertTrue(kind, parts[kind].isNotEmpty())
        }
        assertEquals(12, parts.skins.size)
        assertEquals(20, parts.colors.size)
        assertEquals(4, parts.prints.size)
    }
}
