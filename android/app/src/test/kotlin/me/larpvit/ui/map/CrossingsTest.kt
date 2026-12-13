package me.larpvit.ui.map

import me.larpvit.map.CampusMapParser
import me.larpvit.map.Passages
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CrossingsTest {
    @Test fun bothEndsOfThroughRoadsAreMapped() {
        fun data(file: String) = File("src/main/assets/campus-map/$file.json").readText()
        val map = CampusMapParser.parse(data("campus"), data("geo"), data("graph"))
        val openings = Passages.find(map).groupBy { it.building }
        for (id in listOf(8, 9, 32, 76, 84, 105, 127)) {
            assertTrue("Passage missing at index $id", openings[id].orEmpty().size >= 2)
        }
        assertTrue(map.walls.size >= 18)
    }
}
