package me.larpvit.ui.map

import me.larpvit.map.CampusMapParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every block on the bundled map stands up, and the unmapped ones get a sensible height. */
class StoreysTest {
    private fun asset(name: String) = File("src/main/assets/campus-map/$name.json").readText()
    private val map = CampusMapParser.parse(asset("campus"), asset("geo"), asset("graph"))

    @Test
    fun noBlockIsFlat() {
        assertEquals(154, map.buildings.size)
        for (b in map.buildings) assertTrue("${b.name} is flat", b.shownLevels >= 1)
        // Written out so the desktop's numbers can be checked against these.
        File("build/storeys.tsv").writeText(
            map.buildings.filter { it.cat != "prp" }.joinToString("\n", postfix = "\n") { "${it.name.ifEmpty { "(unnamed)" }}\t${it.cat.ifEmpty { "-" }}\t${it.shownLevels}" },
        )
    }

    @Test
    fun hostelBlocksStandTall() {
        for (name in listOf("T Block", "S Block", "Mother Teresa Block")) {
            val b = map.buildings.single { it.name == name }
            assertTrue("$name: ${b.shownLevels}", b.shownLevels >= 6)
        }
        val sjt = map.buildings.single { it.name == "Silver Jubilee Tower" }
        assertEquals(9, sjt.shownLevels)
    }
}
