package me.larpvit.map

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ChennaiPreviewTest {
    @Test fun loadsPreviewWithoutRouting() {
        val dir = File("../app/src/main/assets/campus-chennai")
        val map = CampusMapParser.parse(File(dir, "campus.json").readText(), File(dir, "geo.json").readText(), null)
        assertEquals("VIT Chennai", map.meta.name)
        assertEquals(29, map.buildings.size)
        assertEquals(54, map.pois.size)
        assertEquals(46, map.roads.size)
        assertEquals(3, map.paths.size)
        assertEquals(7, map.buildings.single { it.name == "Academic Block 2" }.levels)
        assertNull(map.graph)
    }
}
