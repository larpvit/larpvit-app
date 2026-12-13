package me.larpvit.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.opengl.GLES30.*
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil

/** One reusable atlas of Android-painted markers and names. The same GL swap
 * presents the buildings, their labels and pins, including during rotation. */
internal class MapTags(private val program: Int, density: Float) {
    private val side = if (density > 1.75f) 2048 else 1024
    private val texture = IntArray(1)
    private val vao = IntArray(1)
    private val vbo = IntArray(1)
    private val vertices = ByteBuffer.allocateDirect(512 * 6 * 16).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private class Tile(val x: Int, val y: Int, val w: Int, val h: Int)
    private val tiles = HashMap<String, Tile>()
    private var left = 0
    private var top = 0
    private var row = 0
    private var dx = 0f
    private var dy = 0f

    init {
        glGenTextures(1, texture, 0)
        glBindTexture(GL_TEXTURE_2D, texture[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, side, side, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        glGenVertexArrays(1, vao, 0)
        glBindVertexArray(vao[0])
        glGenBuffers(1, vbo, 0)
        glBindBuffer(GL_ARRAY_BUFFER, vbo[0])
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 4, GL_FLOAT, false, 16, 0)
        glBindVertexArray(0)
    }

    fun draw(painter: MapPainter, camera: Camera, overlay: Overlay, width: Int, height: Int) {
        dx = 2f / width
        dy = 2f / height
        glBindTexture(GL_TEXTURE_2D, texture[0])
        glUseProgram(program)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        glBindVertexArray(vao[0])
        glBindBuffer(GL_ARRAY_BUFFER, vbo[0])
        painter.drawTags(this, width, height, camera, overlay)
        flush()
        glBindVertexArray(0)
    }

    private fun flush() {
        val floats = vertices.position()
        if (floats == 0) return
        vertices.flip()
        glBufferData(GL_ARRAY_BUFFER, floats * 4, vertices, GL_STREAM_DRAW)
        glDrawArrays(GL_TRIANGLES, 0, floats / 4)
        vertices.clear()
    }

    fun stamp(key: String, x: Float, y: Float, halfWidth: Float, above: Float, below: Float, paint: (Canvas) -> Unit) {
        val ox = ceil(halfWidth) + 2f
        val oy = ceil(above) + 2f
        val tile = tiles[key] ?: run {
            val w = (2 * ox).toInt().coerceAtMost(side)
            val h = (oy + ceil(below) + 2).toInt()
            if (left + w > side) {
                top += row
                left = 0
                row = 0
            }
            if (top + h > side) {
                flush()
                tiles.clear()
                left = 0
                top = 0
                row = 0
            }
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(ox - x, oy - y)
            paint(canvas)
            GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, left, top, bitmap)
            bitmap.recycle()
            val entry = Tile(left, top, w, h)
            tiles[key] = entry
            left += w
            row = maxOf(row, h)
            entry
        }
        if (vertices.remaining() < 24) flush()
        val l = (kotlin.math.round(x) - ox) * dx - 1f
        val t = 1f - (kotlin.math.round(y) - oy) * dy
        val r = l + tile.w * dx
        val b = t - tile.h * dy
        val u = tile.x.toFloat() / side
        val v = tile.y.toFloat() / side
        val end = (tile.x + tile.w).toFloat() / side
        val bottom = (tile.y + tile.h).toFloat() / side
        vertices.put(l).put(t).put(u).put(v)
        vertices.put(l).put(b).put(u).put(bottom)
        vertices.put(r).put(b).put(end).put(bottom)
        vertices.put(r).put(b).put(end).put(bottom)
        vertices.put(r).put(t).put(end).put(v)
        vertices.put(l).put(t).put(u).put(v)
    }

    companion object {
        const val VERTEX = """#version 300 es
            layout(location=0) in vec4 vertex;
            out vec2 uv;
            void main() {
                uv = vertex.zw;
                gl_Position = vec4(vertex.xy, 0.0, 1.0);
            }
        """
        const val FRAGMENT = """#version 300 es
            precision highp float;
            in vec2 uv;
            uniform sampler2D tags;
            out vec4 color;
            void main() { color = texture(tags, uv); }
        """
    }
}
