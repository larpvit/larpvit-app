package me.larpvit.ui.map

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** VIT3. Local vertices in units of 1/160 m, then RGB + glazing mask.
 * Each detail level is a prefix of the next, so zoom never uploads another buffer. */
class CampusModels private constructor(val parts: List<Part>, val vertices: ByteBuffer) {
    data class Part(
        val id: Int, val first: Int, val count: Int, val coarse: Int,
        val x: Float, val y: Float, val radius: Float, val height: Float,
        val medium: Int, val fine: Int, val offsetX: Float, val offsetY: Float,
        val halfWidth: Float, val halfDepth: Float,
    ) {
        fun vertexCount(zoom: Float, selected: Boolean): Int = when {
            selected || zoom >= 1.9f -> count
            zoom >= 1.15f -> fine
            zoom >= 0.60f || coarse < 12 -> medium
            else -> coarse
        }
    }

    companion object {
        const val STRIDE = 10

        fun read(input: InputStream, expected: Int): CampusModels {
            val stream = java.io.DataInputStream(input)
            fun header(size: Int) = ByteBuffer.wrap(ByteArray(size).also { stream.readFully(it) }).order(ByteOrder.LITTLE_ENDIAN)
            val head = header(8)
            require(head.int == 0x33544956 && head.int == expected && expected in 1..1024)
            val table = header(expected * 56)
            var size = 0
            val parts = List(expected) {
                val p = Part(table.int, table.int, table.int, table.int, table.float, table.float, table.float, table.float,
                    table.int, table.int, table.float, table.float, table.float, table.float)
                require(p.medium in p.coarse..p.fine && p.fine <= p.count && p.fine % 3 == 0 && p.medium % 3 == 0)
                require(p.offsetX.isFinite() && p.offsetY.isFinite() && p.halfWidth > 0f && p.halfDepth > 0f)
                require(p.id in 0 until expected && p.first == size && p.count in 3..6000000 - size)
                require(p.count % 3 == 0 && p.coarse in 0..p.count && p.coarse % 3 == 0)
                require(p.x.isFinite() && p.y.isFinite() && p.radius > 0f && p.height > 0f)
                size += p.count
                p
            }
            require(parts.map { it.id }.distinct().size == expected)
            val buffer = ByteBuffer.allocateDirect(size * STRIDE).order(ByteOrder.nativeOrder())
            val chunk = ByteArray(65536)
            while (buffer.hasRemaining()) {
                val n = minOf(buffer.remaining(), chunk.size)
                stream.readFully(chunk, 0, n)
                buffer.put(chunk, 0, n)
            }
            require(stream.read() == -1)
            buffer.position(0)
            return CampusModels(parts, buffer)
        }
    }
}
