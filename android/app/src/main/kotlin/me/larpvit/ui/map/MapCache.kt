package me.larpvit.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The campus drawn once, off the main thread, into a picture a little bigger than the screen;
 * each frame only moves that picture. Panning and zooming are one transform of it, exact: the
 * view is affine in the ground for a fixed turn and lean. Turning and leaning are not: the
 * buildings stand up the screen whichever way the ground turns, so a turned picture tips them
 * over until the next one lands, and they wobble. While the map turns or leans the campus is
 * drawn live instead, and a fresh picture is made once it holds still.
 */
class MapCache(private val painter: MapPainter, private val onReady: () -> Unit) {
    private class Baked(val bitmap: Bitmap, val cam: Camera, val width: Int, val height: Int, val key: Int)

    private val lock = Any()
    @Volatile private var shown: Baked? = null
    private var previous: Baked? = null
    private val spare = ArrayDeque<Bitmap>()
    private val busy = AtomicBoolean(false)
    @Volatile private var closed = false
    private val main = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "map-cache").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** How much bigger than the screen the picture is, each side: room to pan before an edge shows. */
    private val margin = 0.3f

    private var lastRot = Float.NaN
    private var lastTilt = Float.NaN
    // Fingers up mid-turn draw no more frames: one more, a moment later, asks for the picture.
    private val settle = Runnable { if (!closed) onReady() }

    /**
     * Draws the cached campus for [cam], and asks for a fresh one when it no longer matches.
     * False when there is none yet, or the map is turning or leaning; draw the static layer directly then.
     */
    fun draw(canvas: Canvas, width: Float, height: Float, cam: Camera, o: Overlay): Boolean {
        val key = keyOf(o)
        val b = shown
        val bw = (width * (1 + 2 * margin)).roundToInt()
        val bh = (height * (1 + 2 * margin)).roundToInt()
        val turning = cam.rot != lastRot || cam.tilt != lastTilt
        lastRot = cam.rot
        lastTilt = cam.tilt
        if (b == null || b.key != key || b.width != bw || b.height != bh || !same(b.cam, cam)) {
            // Mid-turn a picture is stale before it lands: wait for the map to hold still.
            if (turning && b != null) {
                main.removeCallbacks(settle)
                main.postDelayed(settle, 120)
            } else {
                request(bw, bh, cam, o, key)
            }
        }
        if (b == null || b.width != bw || b.height != bh) return false
        if (abs(b.cam.rot - cam.rot) > 0.001f || abs(b.cam.tilt - cam.tilt) > 0.002f) return false
        place(b, width, height, cam)
        canvas.drawBitmap(b.bitmap, matrix, paint)
        return true
    }

    /** Lets go of the thread and the pictures. */
    fun close() {
        closed = true
        main.removeCallbacks(settle)
        worker.shutdownNow()
    }

    private fun keyOf(o: Overlay): Int {
        var k = (o.selectedBuilding ?: -1) * 31 + (o.selectedPrp?.hashCode() ?: 0)
        k = k * 31 + (o.route?.let { java.util.Arrays.hashCode(it) } ?: 0)
        return k
    }

    private fun same(a: Camera, b: Camera) =
        abs(a.x - b.x) < 0.05f && abs(a.y - b.y) < 0.05f && abs(a.scale / b.scale - 1f) < 0.002f && abs(a.rot - b.rot) < 0.001f && abs(a.tilt - b.tilt) < 0.002f

    private fun request(bw: Int, bh: Int, cam: Camera, o: Overlay, key: Int) {
        if (closed || !busy.compareAndSet(false, true)) return
        worker.execute {
            try {
                val bitmap = synchronized(lock) {
                    spare.removeFirstOrNull()?.takeIf { it.width == bw && it.height == bh }
                } ?: Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565)
                painter.drawStatic(Canvas(bitmap), bw.toFloat(), bh.toFloat(), cam, o)
                val baked = Baked(bitmap, cam, bw, bh, key)
                main.post {
                    if (closed) return@post
                    synchronized(lock) {
                        // Two pictures stay out of the pool: the one on screen and the one before,
                        // which the renderer may still be reading.
                        previous?.let { if (spare.size < 2) spare.addLast(it.bitmap) }
                        previous = shown
                        shown = baked
                    }
                    busy.set(false)
                    onReady()
                }
            } catch (t: Throwable) {
                busy.set(false)
            }
        }
    }

    /**
     * The picture's pixels onto the screen for [cam]: for ground point p, the picture has
     * B = Cb + s0·Q0·(p − c0) and the screen wants S = Cs + s·Q·(p − c), so
     * S = M·B + (Cs + s·Q·(c0 − c) − M·Cb) with M = (s/s0)·Q·Q0⁻¹.
     */
    private fun place(b: Baked, width: Float, height: Float, cam: Camera) {
        val c0 = b.cam
        val sq0 = 1f - 0.4f * c0.tilt
        val sq = 1f - 0.4f * cam.tilt
        val cos0 = cos(c0.rot); val sin0 = sin(c0.rot)
        val cos1 = cos(cam.rot); val sin1 = sin(cam.rot)
        // Q = [[cos, −sin], [−sq·sin, −sq·cos]]; Q⁻¹ = [[cos, −sin/sq], [−sin, −cos/sq]].
        val qa = cos1; val qb = -sin1; val qc = -sq * sin1; val qd = -sq * cos1
        val ia = cos0; val ib = -sin0 / sq0; val ic = -sin0; val id = -cos0 / sq0
        val k = cam.scale / c0.scale
        val ma = k * (qa * ia + qb * ic)
        val mb = k * (qa * ib + qb * id)
        val mc = k * (qc * ia + qd * ic)
        val md = k * (qc * ib + qd * id)
        val dx = c0.x - cam.x
        val dy = c0.y - cam.y
        val cbx = b.width / 2f
        val cby = b.height / 2f
        val tx = width / 2f + cam.scale * (qa * dx + qb * dy) - (ma * cbx + mb * cby)
        val ty = height / 2f + cam.scale * (qc * dx + qd * dy) - (mc * cbx + md * cby)
        matrix.setValues(floatArrayOf(ma, mb, tx, mc, md, ty, 0f, 0f, 1f))
    }
}
