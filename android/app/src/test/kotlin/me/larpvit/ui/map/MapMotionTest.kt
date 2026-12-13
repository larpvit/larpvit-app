package me.larpvit.ui.map

import me.larpvit.map.CampusMapParser
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class MapMotionTest {
    @Test fun cullingKeepsVisibleSceneryAndRejectsDistantInstances() {
        val assets = File("src/main/assets/campus-map")
        val scenery = assets.resolve("scenery.bin").inputStream().use { Scenery.read(it) }
        val matrix = FloatArray(16)
        for (batch in scenery.batches) {
            val output = java.nio.FloatBuffer.allocate(batch.count * 15)
            matrix[12] = 0f
            assertEquals(batch.count, batch.visible(matrix, output))
            matrix[12] = 5f
            assertEquals(0, batch.visible(matrix, output))
        }
    }

    @Test fun packagedSceneUsesPreviewInstancesAndSeparateWings() {
        val assets = File("src/main/assets/campus-map")
        fun json(name: String) = assets.resolve("$name.json").readText()
        val scene = Scene(CampusMapParser.parse(json("campus"), json("geo"), json("graph")))
        val models = assets.resolve("structures.bin").inputStream().use { CampusModels.read(it, scene.buildings.size) }
        val scenery = assets.resolve("scenery.bin").inputStream().use { Scenery.read(it) }
        val mesh = MapMesh(scene, 2f, models, scenery)
        assertSame(scenery.shadows, mesh.trees)
        assertEquals(0, mesh.roofEdge.count)
        assertEquals(scene.prpBlocks.size, mesh.prpRings.size)
        assertTrue(mesh.prpRings.size > 1)
        for (ring in mesh.prpRings.values) assertTrue(ring.size / 2 in 3..24)
        val trunks = scenery.batches[2]
        for (i in 0 until trunks.count) {
            val offset = i * 15
            assertEquals(mesh.trees[i * 3], trunks.instances[offset + 3], .01f)
            assertEquals(mesh.trees[i * 3 + 1], trunks.instances[offset + 7], .01f)
            assertTrue(mesh.trees[i * 3 + 2] > 0f)
        }
    }
}
