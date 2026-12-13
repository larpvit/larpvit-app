package me.larpvit.ui.map

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Templates exported from the preview. Each instance has three affine rows and linear RGB. */
class Scenery private constructor(val batches: List<Batch>, val shadows: FloatArray) {
    class Batch(val vertices: FloatBuffer, val instances: FloatBuffer) {
        val count get() = instances.capacity() / 15
        // Conservative world-space bounds. Account for rotation and non-uniform
        // scale so a long wall crossing the screen survives even with its centre outside.
        private val rows = FloatArray(instances.capacity()).also { instances.duplicate().get(it) }
        private val radius = FloatArray(count)
        init {
            var extent = 0f
            for (i in 0 until vertices.capacity() step 6) {
                for (j in 0..2) extent = maxOf(extent, kotlin.math.abs(vertices[i + j]))
            }
            for (i in radius.indices) {
                var squared = 0f
                for (j in 0..2) {
                    val k = i * 15 + 4 * j
                    val half = kotlin.math.abs(rows[k]) + kotlin.math.abs(rows[k+1]) + kotlin.math.abs(rows[k+2])
                    squared += half * half
                }
                radius[i] = extent * kotlin.math.sqrt(squared)
            }
        }

        fun visible(m: FloatArray, output: FloatBuffer): Int {
            val rx = kotlin.math.sqrt(m[0]*m[0] + m[4]*m[4])
            val ry = kotlin.math.sqrt(m[1]*m[1] + m[5]*m[5] + m[9]*m[9])
            output.clear()
            for (i in radius.indices) {
                val k = i * 15
                val x = rows[k + 3]
                val y = rows[k + 7]
                if (kotlin.math.abs(x*m[0] + y*m[4] + m[12]) > 1f + radius[i]*rx) continue
                if (kotlin.math.abs(x*m[1] + y*m[5] + rows[k+11]*m[9] + m[13]) > 1f + radius[i]*ry) continue
                output.put(rows, k, 15)
            }
            output.flip()
            return output.remaining() / 15
        }
    }

    companion object {
        fun read(input: InputStream): Scenery {
            val bytes = input.readBytes()
            val data = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.LITTLE_ENDIAN)
            data.put(bytes).rewind()
            fun floats(size: Int): FloatBuffer {
                val result = data.slice().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                result.limit(size)
                data.position(data.position() + size * 4)
                return result.slice()
            }
            val batches = List(4) {
                val vertices = data.float.toInt()
                val count = data.float.toInt()
                require(vertices in 3..1024 && vertices % 3 == 0 && count in 1..10000)
                Batch(floats(vertices * 6), floats(count * 15))
            }
            val crowns = batches.first()
            require(!data.hasRemaining() && batches.take(3).all { it.count == crowns.count })
            val shadows = FloatArray(crowns.count * 3)
            for (i in 0 until crowns.count) {
                shadows[i * 3] = crowns.instances[i * 15 + 3]
                shadows[i * 3 + 1] = crowns.instances[i * 15 + 7]
                shadows[i * 3 + 2] = -crowns.instances[i * 15 + 6] / .87f
            }
            return Scenery(batches, shadows)
        }
    }
}
