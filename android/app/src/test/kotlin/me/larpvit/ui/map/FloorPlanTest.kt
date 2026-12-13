package me.larpvit.ui.map

import androidx.compose.ui.geometry.Rect
import me.larpvit.map.Indoor
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FloorPlanTest {
    @Test fun labelsStayInsidePhoneAndTapsRoundTripInBothViews() {
        var rooms = 0
        for (building in listOf("tt", "prp", "sjt")) {
            val data = File("src/main/assets/indoor/$building.json").readText()
            for (floor in Indoor.parseBuilding(data).floors) {
                rooms += floor.rooms.size
                val (lo, hi) = floor.bounds
                for (raised in listOf(false, true)) {
                    val view = fit(328f, 460f, lo, hi, raised)
                    val safe = Rect(2f, 2f, 326f, 458f)
                    val labels = mutableListOf<Pair<Rect, String>>()
                    val anchors = floor.rooms.map { view.toScreen(it.centre) }
                    for (room in floor.rooms) {
                        val anchor = view.toScreen(room.centre)
                        assertEquals(room.centre.x, view.toPlan(anchor).x, .00001)
                        assertEquals(room.centre.y, view.toPlan(anchor).y, .00001)
                        val width = 4f + 7f * room.id.length
                        val ring = room.rings.first()
                        val span = (ring.maxOf { it.x } - ring.minOf { it.x }) * view.s
                        val box = roomLabelBox(anchor, width, 15f, safe, labels, anchors, span < width - 2f)
                        assertNotNull("$building $room", box)
                        if (box != null) {
                            assertTrue(box.left >= safe.left && box.right <= safe.right)
                            assertTrue(box.top >= safe.top && box.bottom <= safe.bottom)
                            assertFalse(labels.any { it.first.overlaps(box) })
                            labels.add(box to room.id)
                        }
                    }
                }
            }
        }
        assertEquals(1015, rooms)
    }
}
