package me.larpvit.ui.map

import java.io.File
import java.io.EOFException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusModelsTest {
    private val payload = File("src/main/assets/campus-map/structures.bin")

    @Test fun allPartsBoundTheirVertices() {
        val models = payload.inputStream().use { CampusModels.read(it, 179) }
        val data = models.vertices
        assertEquals(models.parts.sumOf { it.count } * CampusModels.STRIDE, data.remaining())
        for (part in models.parts) {
            assertEquals(part.count, part.vertexCount(0.1f, true))
            assertEquals(part.count, part.vertexCount(2f, false))
            assertTrue(part.coarse <= part.medium && part.medium <= part.fine && part.fine <= part.count)
            assertTrue(part.height in 0.01f..160f)
            assertTrue(part.radius.isFinite())
            repeat(part.count) {
                val x = data.short / 160f
                val y = data.short / 160f
                assertTrue(kotlin.math.abs(x * 1.00001f - part.offsetX) <= part.halfWidth)
                assertTrue(kotlin.math.abs(y * 0.99348f - part.offsetY) <= part.halfDepth)
                val z = data.short / 160f
                assertTrue(z in -1f..part.height + 1f)
                assertTrue(x*x + y*y <= part.radius * part.radius)
                data.position(data.position() + 4)
            }
        }
    }

    @Test(expected = EOFException::class)
    fun truncatedFileIsRejected() {
        CampusModels.read(payload.inputStream().use { it.readBytes().copyOf(5600) }.inputStream(), 179)
    }

    @Test(expected = IllegalArgumentException::class)
    fun staleGeometryIsRejected() {
        payload.inputStream().use { CampusModels.read(it, 154) }
    }
}
