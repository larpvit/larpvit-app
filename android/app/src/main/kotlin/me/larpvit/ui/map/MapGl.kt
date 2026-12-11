package me.larpvit.ui.map

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.GLES30.*
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.view.TextureView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.opengl.GLUtils
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import me.larpvit.design.Inks
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Whether the phone has OpenGL ES 3, which the GPU map needs; without it the map is drawn the old way. */
fun glMapSupported(context: Context): Boolean =
    (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.deviceConfigurationInfo?.reqGlEsVersion?.let { it >= 0x30000 } == true

/**
 * The campus on the GPU. Everything that stays put (ground, roads, trees, walls and roofs) sits
 * in buffers from the start; a frame only sets the camera, so turning, leaning and zooming all
 * cost the same and the buildings stay upright at every angle. Pins, labels and you are drawn
 * over it on an ordinary canvas ([MapPainter.drawLive]).
 *
 * A TextureView with its own GL thread, not a GLSurfaceView: [render] is called from the
 * overlay's draw and waits for the frame, so the map and the pins over it reach the screen
 * together. A SurfaceView shows its frames on their own clock, a frame ahead of the pins, and
 * the names slid off their buildings while you dragged.
 */
@SuppressLint("ViewConstructor")
class MapGlView(context: Context, mesh: MapMesh, painter: MapPainter, inks: Inks, density: Float) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private val r = MapRenderer(mesh, painter, inks, density)
    // Lives as long as the surface does: started when it appears, ended after it's gone.
    private var thread: HandlerThread? = null
    private var gl: Handler? = null

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

    @Volatile private var ready = false
    private var shown: Any? = null

    init {
        isOpaque = true
        surfaceTextureListener = this
    }

    /**
     * Draws [cam] now and returns once the frame is queued, so it shows in the same screen
     * frame as whatever the caller draws next. Skips the work when nothing changed; never
     * holds the caller more than a frame.
     */
    fun render(cam: Camera, o: Overlay) {
        val gl = gl
        if (!ready || gl == null) {
            r.next = cam to o
            return
        }
        val key = listOf(cam, o.selectedBuilding, o.selectedPrp, o.selectedPoi, o.route?.contentHashCode())
        if (key == shown) return
        shown = key
        r.next = cam to o
        val done = CountDownLatch(1)
        gl.post {
            try {
                frame()
            } finally {
                done.countDown()
            }
        }
        done.await(24, TimeUnit.MILLISECONDS)
    }

    private fun frame() {
        if (surface == EGL14.EGL_NO_SURFACE || r.next == null) return
        r.onDrawFrame(null)
        EGL14.eglSwapBuffers(display, surface)
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        val t = HandlerThread("map-gl").apply { start() }
        thread = t
        gl = Handler(t.looper).apply { post {
            try {
                start(st, width, height)
                ready = true
                shown = null
                frame()
            } catch (e: Exception) {
                Log.w("larpVIT", "map GL failed to start", e)
            }
        } }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        gl?.post {
            r.onSurfaceChanged(null, width, height)
            shown = null
            frame()
        }
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        ready = false
        val gl = gl ?: return true
        // Finish with the surface before Android releases it.
        val done = CountDownLatch(1)
        gl.post {
            stop()
            done.countDown()
        }
        done.await(500, TimeUnit.MILLISECONDS)
        thread?.quitSafely()
        thread = null
        this.gl = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    private fun start(st: SurfaceTexture, width: Int, height: Int) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
        val config = chooseConfig(display)
        eglContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
        surface = EGL14.eglCreateWindowSurface(display, config, st, intArrayOf(EGL14.EGL_NONE), 0)
        check(surface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface" }
        check(EGL14.eglMakeCurrent(display, surface, surface, eglContext)) { "eglMakeCurrent" }
        // Mailbox: a newer frame replaces one not shown yet, so the screen always takes the latest.
        EGL14.eglSwapInterval(display, 0)
        r.onSurfaceCreated(null, null)
        r.onSurfaceChanged(null, width, height)
    }

    private fun stop() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
        EGL14.eglTerminate(display)
        surface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
    }

    /** RGBA 8888, 24-bit depth, 8-bit stencil; 4× multisampling first, then without. */
    private fun chooseConfig(display: EGLDisplay): EGLConfig {
        for (samples in intArrayOf(4, 0)) {
            val spec = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 24, EGL14.EGL_STENCIL_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL14.EGL_SAMPLES, samples,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val n = IntArray(1)
            if (EGL14.eglChooseConfig(display, spec, 0, configs, 0, 1, n, 0) && n[0] > 0) configs[0]?.let { return it }
        }
        throw IllegalStateException("No GLES3 config")
    }
}

private class MapRenderer(private val mesh: MapMesh, private val painter: MapPainter, private val inks: Inks, private val density: Float) {
    @Volatile var next: Pair<Camera, Overlay>? = null

    private var w = 1
    private var h = 1
    private val m = FloatArray(16)

    private var fillProg = 0
    private var wallProg = 0
    private var lineProg = 0
    private var treeProg = 0
    private var texProg = 0

    private var fillVao = 0
    private var wallVao = 0
    private var lineVao = 0
    private var treeVao = 0
    private var signVao = 0
    private var routeVao = 0
    private var routeVbo = 0
    private var routeIbo = 0
    private var routeCount = 0
    private var routeKey: FloatArray? = null
    private var signTex = 0
    private var treeCount = 0
    private var stencilRef = 0

    // ---- colours, worked out once from the painter's palette ------------------------------------

    private fun rgba(c: Color, alpha: Float = 1f) = floatArrayOf(c.red, c.green, c.blue, c.alpha * alpha)

    // ---- set-up -------------------------------------------------------------------------------

    fun onSurfaceCreated(gl: Any?, config: Any?) {
        fillProg = program(FILL_VS, FILL_FS)
        wallProg = program(WALL_VS, WALL_FS)
        lineProg = program(LINE_VS, LINE_FS)
        treeProg = program(TREE_VS, TREE_FS)
        texProg = program(TEX_VS, TEX_FS)

        fillVao = vao(mesh.fill, mesh.fillIdx, MapMesh.FILL_STRIDE, intArrayOf(3, 2))
        wallVao = vao(mesh.wall, mesh.wallIdx, MapMesh.WALL_STRIDE, intArrayOf(3, 2, 2, 4, 4, 1))
        lineVao = vao(mesh.line, mesh.lineIdx, MapMesh.LINE_STRIDE, intArrayOf(3, 3, 2, 4, 2))

        // Trees: one quad, drawn once per tree with the tree's x, y and crown radius.
        treeCount = mesh.trees.size / 3
        val ids = IntArray(3)
        glGenVertexArrays(1, ids, 0)
        treeVao = ids[0]
        glBindVertexArray(treeVao)
        glGenBuffers(2, ids, 0)
        glBindBuffer(GL_ARRAY_BUFFER, ids[0])
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
        glBufferData(GL_ARRAY_BUFFER, quad.size * 4, floats(quad), GL_STATIC_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, 0)
        glBindBuffer(GL_ARRAY_BUFFER, ids[1])
        glBufferData(GL_ARRAY_BUFFER, max(1, mesh.trees.size) * 4, floats(if (mesh.trees.isEmpty()) floatArrayOf(0f) else mesh.trees), GL_STATIC_DRAW)
        glEnableVertexAttribArray(1)
        glVertexAttribPointer(1, 3, GL_FLOAT, false, 12, 0)
        glVertexAttribDivisor(1, 1)
        glBindVertexArray(0)

        // The route changes as you walk: its own buffers, refilled when it does.
        glGenVertexArrays(1, ids, 0)
        routeVao = ids[0]
        glGenBuffers(2, ids, 0)
        routeVbo = ids[0]
        routeIbo = ids[1]
        glBindVertexArray(routeVao)
        glBindBuffer(GL_ARRAY_BUFFER, routeVbo)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, routeIbo)
        attribs(MapMesh.LINE_STRIDE, intArrayOf(3, 3, 2, 4, 2))
        glBindVertexArray(0)
        routeKey = null
        routeCount = 0

        makeSignature()
    }

    fun onSurfaceChanged(gl: Any?, width: Int, height: Int) {
        w = max(1, width)
        h = max(1, height)
        glViewport(0, 0, w, h)
    }

    // ---- a frame ------------------------------------------------------------------------------

    fun onDrawFrame(gl: Any?) {
        val (cam, o) = next ?: return
        val p = painter
        val night = p.night
        val s = cam.scale
        val cosR = cos(cam.rot)
        val sinR = sin(cam.rot)
        val squash = 1f - 0.4f * cam.tilt
        val lift = 0.85f * cam.tilt
        matrix(cam, cosR, sinR, squash, lift)

        val bg = p.outside
        glClearColor(bg.red, bg.green, bg.blue, 1f)
        glClearDepthf(1f)
        glClearStencil(0)
        glDepthMask(true)
        glStencilMask(0xFF)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT or GL_STENCIL_BUFFER_BIT)
        stencilRef = 0
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glDisable(GL_DEPTH_TEST)
        glDepthMask(false)
        glDisable(GL_CULL_FACE)

        // Where the halftone screen sits: pinned to the ground, so it moves with the map.
        val ox = w / 2f + (-cam.x * cosR + cam.y * sinR) * s
        val oyDown = h / 2f - (cam.x * sinR + cam.y * cosR) * -s * squash
        val dotCell = max(4, (5.5f * density).toInt()).toFloat()
        val dots = floatArrayOf(dotCell, ox, h - oyDown)
        val screens = p.screens
        val selB = o.selectedBuilding?.toFloat() ?: -9f
        val selP = o.selectedPrp?.let { mesh.prpIds[it] } ?: -9f

        // The ground.
        glUseProgram(fillProg)
        glBindVertexArray(fillVao)
        u4(fillProg, "uM", m)
        u1(fillProg, "uShadow", 0f)
        ui(fillProg, "uMode", 0)
        fill(mesh.land, rgba(p.land))
        fill(mesh.grass, rgba(p.grass))
        fill(mesh.wood, rgba(p.woodGround))
        ui(fillProg, "uMode", 2)
        uv3(fillProg, "uDots", dots)
        uv4(fillProg, "uDotInk", rgba(inks.text, if (!screens) 0f else if (night) 0.16f else 0.12f))
        uv4(fillProg, "uRipple", rgba(p.shore, if (screens) 0.55f else 0f))
        u1(fillProg, "uS", s)
        u1(fillProg, "uDp", density)
        fill(mesh.water, rgba(p.water))
        ui(fillProg, "uMode", 0)

        // Lines on the ground: shore, roads in their casings, paths, fences and the railway.
        glUseProgram(lineProg)
        glBindVertexArray(lineVao)
        lineSetup(s, 0f)
        lines(mesh.shore, rgba(p.shore))
        lines(mesh.casing, rgba(p.casing))
        lines(mesh.road, rgba(p.road))
        if (s / density > 0.13f) {
            lines(mesh.footway, rgba(p.footway, 0.75f), 5f, 4f)
            lines(mesh.steps, rgba(p.footway, 0.75f), 1.6f, 2.2f)
        }
        lines(mesh.fences, rgba(p.wallShade, 0.7f))
        lines(mesh.rail, rgba(p.railInk))
        lines(mesh.sleepers, rgba(p.land, 0.85f), 1.6f, 2.2f)
        lines(mesh.edge, rgba(p.edge, 0.55f), 7f, 5f)

        // Shadows thrown from a light low in the south-west, each pixel shaded once.
        if (lift > 0.01f) {
            glUseProgram(fillProg)
            glBindVertexArray(fillVao)
            u1(fillProg, "uShadow", 0.55f * 0.7f * (lift / 0.85f))
            once { fill(mesh.shadows, rgba(p.shadowInk, p.shadowAlpha)) }
            u1(fillProg, "uShadow", 0f)
        }

        // Jeman's signature, lettered on the ground.
        drawSignature()

        // Tree shadows.
        glUseProgram(treeProg)
        glBindVertexArray(treeVao)
        u4(treeProg, "uM", m)
        uv2(treeProg, "uView", floatArrayOf(w.toFloat(), h.toFloat()))
        u1(treeProg, "uS", s)
        u1(treeProg, "uSquash", squash)
        u1(treeProg, "uDp", density)
        if (lift > 0.05f && treeCount > 0) {
            ui(treeProg, "uMode", 0)
            uv4(treeProg, "uCrown", rgba(p.shadowInk, p.shadowAlpha))
            glDrawArraysInstanced(GL_TRIANGLES, 0, 6, treeCount)
        }

        // The route on the ground, under the buildings and through their archways' gaps.
        val route = o.route?.takeIf { it.size >= 4 }
        if (route != null) {
            if (route !== routeKey) {
                val (v, ix) = mesh.route(route)
                glBindVertexArray(routeVao)
                glBindBuffer(GL_ARRAY_BUFFER, routeVbo)
                glBufferData(GL_ARRAY_BUFFER, v.size * 4, floats(v), GL_DYNAMIC_DRAW)
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, routeIbo)
                glBufferData(GL_ELEMENT_ARRAY_BUFFER, ix.size * 4, ints(ix), GL_DYNAMIC_DRAW)
                routeCount = ix.size
                routeKey = route
            }
            glUseProgram(lineProg)
            glBindVertexArray(routeVao)
            lineSetup(s, 0f)
            uv4(lineProg, "uColor", rgba(inks.text, 0.85f))
            uv4(lineProg, "uSelColor", rgba(inks.a))
            u1(lineProg, "uSelId", 1f)
            u1(lineProg, "uSelId2", -9f)
            uv2(lineProg, "uDash", floatArrayOf(0f, 0f))
            glDrawElements(GL_TRIANGLES, routeCount, GL_UNSIGNED_INT, 0)
        }

        // Buildings and trees, nearest in front, by depth.
        glEnable(GL_DEPTH_TEST)
        glDepthFunc(GL_LESS)
        glDepthMask(true)

        glUseProgram(wallProg)
        glBindVertexArray(wallVao)
        u4(wallProg, "uM", m)
        uv2(wallProg, "uRot", floatArrayOf(cosR, sinR))
        uv4(wallProg, "uShade", rgba(p.wallShade))
        uv4(wallProg, "uLitC", rgba(p.wallLit))
        uv4(wallProg, "uPaint", rgba(p.paint))
        uv4(wallProg, "uPaper", rgba(inks.paper))
        uv4(wallProg, "uSel", rgba(inks.a))
        uv4(wallProg, "uEdge", rgba(p.edge))
        uv4(wallProg, "uWin", rgba(p.windowInk))
        uv4(wallProg, "uArchInk", if (night) rgba(Color.Black, 0.72f) else rgba(inks.text, 0.74f))
        uv4(wallProg, "uDotInk", rgba(inks.text, if (!screens) 0f else if (night) 0.22f else 0.5f))
        uv3(wallProg, "uDots", dots)
        u1(wallProg, "uSelId", selB)
        u1(wallProg, "uSelId2", selP)
        u1(wallProg, "uWindows", if (s / density > (if (night) 0.45f else 0.8f) && lift > 0.15f) 1f else 0f)
        u1(wallProg, "uNight", if (night) 1f else 0f)
        u1(wallProg, "uEdgeW", 1.1f * density * 0.8f)
        if (lift > 0.001f) glDrawElements(GL_TRIANGLES, mesh.wallIdx.size, GL_UNSIGNED_INT, 0)

        glUseProgram(fillProg)
        glBindVertexArray(fillVao)
        ui(fillProg, "uMode", 1)
        val tones = rgba(p.roof) + rgba(p.roofClass) + rgba(lerp(p.roof, p.paint, 0.35f)) + rgba(p.roofClass) + rgba(p.roof)
        glUniform4fv(glGetUniformLocation(fillProg, "uTones"), 5, tones, 0)
        uv4(fillProg, "uSelColor", rgba(inks.a))
        u1(fillProg, "uSelId", selB)
        u1(fillProg, "uSelId2", selP)
        fill(mesh.roofs, rgba(p.roof))
        ui(fillProg, "uMode", 0)

        if (treeCount > 0) {
            glUseProgram(treeProg)
            glBindVertexArray(treeVao)
            ui(treeProg, "uMode", 1)
            uv4(treeProg, "uCrown", rgba(p.crown))
            uv4(treeProg, "uLit", rgba(p.crownLit))
            glDrawArraysInstanced(GL_TRIANGLES, 0, 6, treeCount)
        }

        // Roof outlines, just in front of their roofs.
        glDepthFunc(GL_LEQUAL)
        glDepthMask(false)
        glUseProgram(lineProg)
        glBindVertexArray(lineVao)
        lineSetup(s, 2e-5f)
        uv4(lineProg, "uSelColor", rgba(inks.text, 0.8f))
        u1(lineProg, "uSelId", selB)
        u1(lineProg, "uSelId2", selP)
        lines(mesh.roofEdge, rgba(p.edge, 0.7f), keepSel = true)
        glDisable(GL_DEPTH_TEST)
        glBindVertexArray(0)
    }

    // ---- drawing helpers ---------------------------------------------------------------------

    private fun fill(r: MapMesh.Range, color: FloatArray) {
        if (r.count == 0) return
        uv4(fillProg, "uColor", color)
        glDrawElements(GL_TRIANGLES, r.count, GL_UNSIGNED_INT, r.first * 4)
    }

    private fun lineSetup(s: Float, bias: Float) {
        u4(lineProg, "uM", m)
        uv2(lineProg, "uView", floatArrayOf(w.toFloat(), h.toFloat()))
        u1(lineProg, "uS", s)
        u1(lineProg, "uBias", bias)
        u1(lineProg, "uSelId", -9f)
        u1(lineProg, "uSelId2", -9f)
    }

    /** One batch of lines in one colour, dashed when [on] > 0 (dp); where segments overlap, drawn once. */
    private fun lines(r: MapMesh.Range, color: FloatArray, on: Float = 0f, off: Float = 0f, keepSel: Boolean = false) {
        if (r.count == 0) return
        uv4(lineProg, "uColor", color)
        if (!keepSel) uv4(lineProg, "uSelColor", color)
        uv2(lineProg, "uDash", floatArrayOf(on * density, off * density))
        once { glDrawElements(GL_TRIANGLES, r.count, GL_UNSIGNED_INT, r.first * 4) }
    }

    /** Each pixel at most once inside [block], so overlapping translucent pieces don't darken. */
    private inline fun once(block: () -> Unit) {
        if (stencilRef >= 255) {
            glStencilMask(0xFF)
            glClear(GL_STENCIL_BUFFER_BIT)
            stencilRef = 0
        }
        stencilRef++
        glEnable(GL_STENCIL_TEST)
        glStencilMask(0xFF)
        glStencilFunc(GL_NOTEQUAL, stencilRef, 0xFF)
        glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE)
        block()
        glDisable(GL_STENCIL_TEST)
    }

    /**
     * Scene metres to clip space, the same view [MapPainter] draws: the ground turned and
     * squashed, heights straight up the screen. Depth runs along the line of sight, so a nearer
     * wall hides a farther roof whatever the angle.
     */
    private fun matrix(c: Camera, cosR: Float, sinR: Float, squash: Float, lift: Float) {
        val s = c.scale
        val ax = 2 * s / w * cosR
        val ay = -2 * s / w * sinR
        val bx = 2 * s / h * sinR * squash
        val by = 2 * s / h * cosR * squash
        val bz = 2 * s / h * lift
        val k = 1f / 4000f
        val zx = k * sinR * lift
        val zy = k * cosR * lift
        val zz = -k * squash
        // Column-major.
        m[0] = ax; m[1] = bx; m[2] = zx; m[3] = 0f
        m[4] = ay; m[5] = by; m[6] = zy; m[7] = 0f
        m[8] = 0f; m[9] = bz; m[10] = zz; m[11] = 0f
        m[12] = -(ax * c.x + ay * c.y); m[13] = -(bx * c.x + by * c.y); m[14] = -(zx * c.x + zy * c.y); m[15] = 1f
    }

    // ---- the signature: a texture lying on the ground --------------------------------------------

    private val signBox = floatArrayOf(-90f, -52f, 90f, 16f) // text space, metres: left, top, right, bottom
    private val signPx = 6f

    private fun makeSignature() {
        val bw = ((signBox[2] - signBox[0]) * signPx).toInt()
        val bh = ((signBox[3] - signBox[1]) * signPx).toInt()
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(signPx, signPx)
        c.translate(-signBox[0], -signBox[1])
        val sign = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        sign.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        sign.textSize = 46f
        sign.color = inks.b.copy(alpha = inks.b.alpha * 0.22f).toArgb()
        c.drawText("jeman", 1.3f, 1.3f, sign)
        sign.color = inks.a.copy(alpha = inks.a.alpha * 0.36f).toArgb()
        c.drawText("jeman", 0f, 0f, sign)
        sign.style = Paint.Style.STROKE
        sign.strokeWidth = 0.55f
        sign.color = inks.a.copy(alpha = inks.a.alpha * 0.75f).toArgb()
        c.drawText("jeman", 0f, 0f, sign)
        sign.style = Paint.Style.FILL
        sign.typeface = painter.typefaceMono
        sign.textSize = 8.5f
        sign.color = inks.text.copy(alpha = inks.text.alpha * 0.6f).toArgb()
        c.drawText("campus map by", 0f, -39f, sign)

        val ids = IntArray(1)
        glGenTextures(1, ids, 0)
        signTex = ids[0]
        glBindTexture(GL_TEXTURE_2D, signTex)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0)
        glGenerateMipmap(GL_TEXTURE_2D)
        bmp.recycle()

        // Text space (x east, y down the page) lies on the ground as (east, north) = (x, −y).
        val (gx, gy) = painter.signAt
        val l = signBox[0]; val t = signBox[1]; val rr = signBox[2]; val b = signBox[3]
        val quad = floatArrayOf(
            gx + l, gy - t, 0f, 0f,
            gx + rr, gy - t, 1f, 0f,
            gx + rr, gy - b, 1f, 1f,
            gx + l, gy - t, 0f, 0f,
            gx + rr, gy - b, 1f, 1f,
            gx + l, gy - b, 0f, 1f,
        )
        glGenVertexArrays(1, ids, 0)
        signVao = ids[0]
        glBindVertexArray(signVao)
        glGenBuffers(1, ids, 0)
        glBindBuffer(GL_ARRAY_BUFFER, ids[0])
        glBufferData(GL_ARRAY_BUFFER, quad.size * 4, floats(quad), GL_STATIC_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 16, 0)
        glEnableVertexAttribArray(1)
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 16, 8)
        glBindVertexArray(0)
    }

    private fun drawSignature() {
        glUseProgram(texProg)
        glBindVertexArray(signVao)
        u4(texProg, "uM", m)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, signTex)
        glUniform1i(glGetUniformLocation(texProg, "uTex"), 0)
        glDrawArrays(GL_TRIANGLES, 0, 6)
    }

    // ---- GL plumbing ------------------------------------------------------------------------------

    private fun floats(a: FloatArray) = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(a).also { it.position(0) }
    private fun ints(a: IntArray) = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().put(a).also { it.position(0) }

    private fun vao(v: FloatArray, ix: IntArray, stride: Int, sizes: IntArray): Int {
        val ids = IntArray(2)
        glGenVertexArrays(1, ids, 0)
        val vao = ids[0]
        glBindVertexArray(vao)
        glGenBuffers(2, ids, 0)
        glBindBuffer(GL_ARRAY_BUFFER, ids[0])
        glBufferData(GL_ARRAY_BUFFER, max(1, v.size) * 4, floats(if (v.isEmpty()) floatArrayOf(0f) else v), GL_STATIC_DRAW)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ids[1])
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, max(1, ix.size) * 4, ints(if (ix.isEmpty()) intArrayOf(0) else ix), GL_STATIC_DRAW)
        attribs(stride, sizes)
        glBindVertexArray(0)
        return vao
    }

    private fun attribs(stride: Int, sizes: IntArray) {
        var off = 0
        sizes.forEachIndexed { i, n ->
            glEnableVertexAttribArray(i)
            glVertexAttribPointer(i, n, GL_FLOAT, false, stride * 4, off * 4)
            off += n
        }
    }

    private fun program(vs: String, fs: String): Int {
        fun shader(type: Int, src: String): Int {
            val sh = glCreateShader(type)
            glShaderSource(sh, src)
            glCompileShader(sh)
            val ok = IntArray(1)
            glGetShaderiv(sh, GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) Log.e("MapGl", "shader: " + glGetShaderInfoLog(sh))
            return sh
        }
        val p = glCreateProgram()
        glAttachShader(p, shader(GL_VERTEX_SHADER, vs))
        glAttachShader(p, shader(GL_FRAGMENT_SHADER, fs))
        glLinkProgram(p)
        val ok = IntArray(1)
        glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) Log.e("MapGl", "link: " + glGetProgramInfoLog(p))
        return p
    }

    private val locs = HashMap<Long, Int>()
    private fun loc(p: Int, name: String): Int = locs.getOrPut((p.toLong() shl 32) or name.hashCode().toLong().and(0xffffffffL)) { glGetUniformLocation(p, name) }
    private fun u1(p: Int, n: String, v: Float) = glUniform1f(loc(p, n), v)
    private fun ui(p: Int, n: String, v: Int) = glUniform1i(loc(p, n), v)
    private fun uv2(p: Int, n: String, v: FloatArray) = glUniform2fv(loc(p, n), 1, v, 0)
    private fun uv3(p: Int, n: String, v: FloatArray) = glUniform3fv(loc(p, n), 1, v, 0)
    private fun uv4(p: Int, n: String, v: FloatArray) = glUniform4fv(loc(p, n), 1, v, 0)
    private fun u4(p: Int, n: String, v: FloatArray) = glUniformMatrix4fv(loc(p, n), 1, false, v, 0)
}

// ---- shaders ----------------------------------------------------------------------------------

private const val DOTS = """
uniform vec3 uDots; // cell (px), origin x, origin y
float dotMask() {
    vec2 c = mod(gl_FragCoord.xy - uDots.yz, uDots.x) - uDots.x * 0.5;
    return 1.0 - smoothstep(uDots.x * 0.3 - 0.6, uDots.x * 0.3 + 0.6, length(c));
}
"""

private const val FILL_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aMeta;
uniform mat4 uM;
uniform float uShadow;
out vec2 vGround;
flat out float vId;
flat out float vTone;
void main() {
    vec3 p = aPos;
    if (uShadow > 0.0) { p.xy += vec2(p.z * uShadow); p.z = 0.0; }
    vGround = p.xy;
    vId = aMeta.x;
    vTone = aMeta.y;
    gl_Position = uM * vec4(p, 1.0);
}
"""

private const val FILL_FS = """#version 300 es
precision highp float;
precision highp int;
in vec2 vGround;
flat in float vId;
flat in float vTone;
uniform vec4 uColor;
uniform int uMode;
uniform vec4 uTones[5];
uniform vec4 uSelColor;
uniform float uSelId;
uniform float uSelId2;
uniform vec4 uDotInk;
uniform vec4 uRipple;
uniform float uS;
uniform float uDp;
out vec4 o;
""" + DOTS + """
void main() {
    vec4 c = uColor;
    if (uMode == 1) {
        c = uTones[int(clamp(vTone + 0.5, 0.0, 4.0))];
        if (abs(vId - uSelId) < 0.5 || abs(vId - uSelId2) < 0.5) c = uSelColor;
    } else if (uMode == 2) {
        c.rgb = mix(c.rgb, uDotInk.rgb, uDotInk.a * dotMask());
        if (uRipple.a > 0.0) {
            // Ripples: a dashed rule every nine metres across the water.
            float d = abs(fract((vGround.y - 6.0) / 9.0 + 0.5) - 0.5) * 9.0;
            float mpp = max(length(vec2(dFdx(vGround.y), dFdy(vGround.y))), 1e-5);
            float line = 1.0 - smoothstep(0.5 * uDp - 0.5, 0.5 * uDp + 0.5, d / mpp);
            float dash = step(mod(vGround.x * uS, 24.0 * uDp), 10.0 * uDp);
            c.rgb = mix(c.rgb, uRipple.rgb, uRipple.a * line * dash);
        }
    }
    o = c;
}
"""

private const val WALL_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aNormal;
layout(location = 2) in vec2 aUV;
layout(location = 3) in vec4 aWall;
layout(location = 4) in vec4 aArch;
layout(location = 5) in float aSeed;
uniform mat4 uM;
uniform vec2 uRot;
out vec2 vUV;
flat out vec4 vWall;
flat out vec4 vArch;
flat out float vSeed;
flat out float vLit;
void main() {
    // Lit from the lower left of the screen, whichever way the map is turned.
    float vx = aNormal.x * uRot.x - aNormal.y * uRot.y;
    float vy = aNormal.x * uRot.y + aNormal.y * uRot.x;
    vLit = clamp(-0.6 * vx - 0.8 * vy, 0.0, 1.0) * (aWall.w > 7.5 ? 0.7 : 1.0);
    vUV = aUV;
    vWall = aWall;
    vArch = aArch;
    vSeed = aSeed;
    gl_Position = uM * vec4(aPos, 1.0);
}
"""

private const val WALL_FS = """#version 300 es
precision highp float;
precision highp int;
in vec2 vUV;
flat in vec4 vWall;
flat in vec4 vArch;
flat in float vSeed;
flat in float vLit;
uniform vec4 uShade;
uniform vec4 uLitC;
uniform vec4 uPaint;
uniform vec4 uPaper;
uniform vec4 uSel;
uniform vec4 uEdge;
uniform vec4 uWin;
uniform vec4 uArchInk;
uniform vec4 uDotInk;
uniform float uSelId;
uniform float uSelId2;
uniform float uWindows;
uniform float uNight;
uniform float uEdgeW;
out vec4 o;
""" + DOTS + """
void main() {
    float len = vWall.x;
    float H = vWall.y;
    float tone = mod(vWall.w, 8.0);
    bool sel = abs(vWall.z - uSelId) < 0.5 || abs(vWall.z - uSelId2) < 0.5;
    float lit = vLit;
    vec3 c;
    if (sel) c = mix(uPaper.rgb, uSel.rgb, 0.95 - 0.35 * lit);
    else if (abs(tone - 2.0) < 0.5) c = mix(mix(uShade.rgb, uLitC.rgb, lit), uPaint.rgb, 0.18);
    else c = mix(uShade.rgb, uLitC.rgb, lit);
    // The Riso hand: a halftone screen in the shade, thicker the darker the wall.
    if (!sel && lit < 0.5) c = mix(c, uDotInk.rgb, (0.5 - lit) * uDotInk.a * dotMask());
    float u = vUV.x;
    float v = vUV.y;
    // A row of windows a storey, a few rooms dark at night.
    if (uWindows > 0.5 && H > 3.0) {
        float bays = floor(len / 3.2);
        if (bays >= 1.0) {
            float pad = (len - bays * 3.2) / 2.0 + 0.7;
            float b = floor((u - pad) / 3.2);
            float inBay = u - pad - b * 3.2;
            float fl = floor((v - 1.9) / 3.3 + 0.5);
            float zc = 1.9 + fl * 3.3;
            if (b >= 0.0 && b < bays && fl >= 0.0 && zc < H - 0.8 && inBay <= 1.8 && abs(v - zc) <= 0.55) {
                bool dark = uNight > 0.5 && mod(vSeed * 31.0 + fl * 17.0 + b * 7.0, 5.0) < 0.5;
                if (!dark) c = mix(c, uWin.rgb, uNight > 0.5 ? 0.62 : 0.42 - 0.15 * lit);
            }
        }
    }
    // An archway where a way runs through: round-topped, a storey high, in shadow.
    float mu = max(length(vec2(dFdx(u), dFdy(u))), 1e-5);
    float mv = max(length(vec2(dFdx(v), dFdy(v))), 1e-5);
    if (vArch.y > 0.0) {
        float du = u - vArch.x;
        if (abs(du) < vArch.y) {
            float q = du / vArch.y;
            float top = vArch.z - vArch.w + vArch.w * sqrt(max(0.0, 1.0 - q * q));
            if (v < top) c = mix(c, uArchInk.rgb, uArchInk.a);
            if (abs(v - top) / mv < uEdgeW || (vArch.y - abs(du)) / mu < uEdgeW) c = mix(c, uEdge.rgb, 0.5);
        }
    }
    // The wall's own edges.
    float e = min(min(u, len - u) / mu, min(v, H - v) / mv);
    if (e < uEdgeW * 0.5) c = mix(c, uEdge.rgb, 0.45);
    o = vec4(c, 1.0);
}
"""

private const val LINE_VS = """#version 300 es
layout(location = 0) in vec3 aP0;
layout(location = 1) in vec3 aP1;
layout(location = 2) in vec2 aCorner;
layout(location = 3) in vec4 aW;
layout(location = 4) in vec2 aCumId;
uniform mat4 uM;
uniform vec2 uView;
uniform float uS;
uniform float uBias;
out vec2 vLocal;
flat out float vL;
flat out float vHw;
flat out float vCum;
flat out float vId;
void main() {
    vec4 c0 = uM * vec4(aP0, 1.0);
    vec4 c1 = uM * vec4(aP1, 1.0);
    vec2 s0 = (c0.xy * 0.5 + 0.5) * uView;
    vec2 s1 = (c1.xy * 0.5 + 0.5) * uView;
    vec2 d = s1 - s0;
    float L = length(d);
    vec2 dir = L > 1e-4 ? d / L : vec2(1.0, 0.0);
    vec2 n = vec2(-dir.y, dir.x);
    float hw = (clamp(aW.x * uS, aW.y, aW.z) + aW.w) * 0.5;
    // The long sides are the quad's own edges, so multisampling smooths them; only the caps are cut.
    vec2 pos = (aCorner.x < 0.5 ? s0 - dir * hw : s1 + dir * hw) + n * aCorner.y * hw;
    vLocal = vec2(dot(pos - s0, dir), dot(pos - s0, n));
    vL = L;
    vHw = hw;
    vCum = aCumId.x * uS;
    vId = aCumId.y;
    float z = aCorner.x < 0.5 ? c0.z : c1.z;
    gl_Position = vec4(pos / uView * 2.0 - 1.0, z - uBias, 1.0);
}
"""

private const val LINE_FS = """#version 300 es
precision highp float;
precision highp int;
in vec2 vLocal;
flat in float vL;
flat in float vHw;
flat in float vCum;
flat in float vId;
uniform vec4 uColor;
uniform vec4 uSelColor;
uniform float uSelId;
uniform float uSelId2;
uniform vec2 uDash;
out vec4 o;
void main() {
    // A capsule round each segment: round caps and joins, nothing to stitch.
    float x = vLocal.x;
    float dx = x < 0.0 ? x : (x > vL ? x - vL : 0.0);
    if (length(vec2(dx, vLocal.y)) > vHw + 0.5) discard;
    if (uDash.x > 0.0 && mod(vCum + clamp(x, 0.0, vL), uDash.x + uDash.y) > uDash.x) discard;
    o = (abs(vId - uSelId) < 0.5 || abs(vId - uSelId2) < 0.5) ? uSelColor : uColor;
}
"""

private const val TREE_VS = """#version 300 es
layout(location = 0) in vec2 aCorner;
layout(location = 1) in vec3 aTree;
uniform mat4 uM;
uniform vec2 uView;
uniform float uS;
uniform float uSquash;
uniform float uDp;
uniform int uMode;
out vec2 vLocal;
flat out float vR;
void main() {
    float R = aTree.z * uS;
    vec4 c;
    vec2 centre;
    vec2 half_;
    if (uMode == 0) {
        // A soft shadow on the ground, thrown away from the light.
        c = uM * vec4(aTree.xy, 0.0, 1.0);
        vec2 g = (c.xy * 0.5 + 0.5) * uView;
        centre = g + vec2(0.55 * R, -0.15 * R * uSquash);
        half_ = vec2(0.95 * R, 0.6 * R * uSquash);
        if (R < 1.4 * uDp) half_ = vec2(0.0);
    } else {
        // The crown on a short trunk.
        c = uM * vec4(aTree.xy, 4.5, 1.0);
        centre = (c.xy * 0.5 + 0.5) * uView;
        R = max(R, uDp);
        half_ = vec2(R + 1.0);
    }
    vLocal = uMode == 0 ? aCorner : aCorner * half_;
    vR = R;
    vec2 pos = centre + aCorner * half_;
    gl_Position = vec4(pos / uView * 2.0 - 1.0, c.z, 1.0);
}
"""

private const val TREE_FS = """#version 300 es
precision highp float;
precision highp int;
in vec2 vLocal;
flat in float vR;
uniform int uMode;
uniform vec4 uCrown;
uniform vec4 uLit;
uniform float uDp;
out vec4 o;
void main() {
    if (uMode == 0) {
        float e = length(vLocal);
        if (e > 1.0) discard;
        o = vec4(uCrown.rgb, uCrown.a * (1.0 - smoothstep(0.85, 1.0, e)));
        return;
    }
    float d = length(vLocal);
    if (d > vR + 0.5) discard;
    vec4 c = uCrown;
    if (vR >= 1.4 * uDp) {
        float l = length(vLocal - vec2(-0.28, 0.3) * vR) - 0.55 * vR;
        c = mix(uLit, uCrown, clamp(l + 0.5, 0.0, 1.0));
    }
    o = vec4(c.rgb, c.a * clamp(vR + 0.5 - d, 0.0, 1.0));
}
"""

private const val TEX_VS = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
uniform mat4 uM;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = uM * vec4(aPos, 0.0, 1.0);
}
"""

private const val TEX_FS = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTex;
out vec4 o;
void main() {
    vec4 t = texture(uTex, vUv);
    // The bitmap is premultiplied; undo it for the blend.
    o = t.a > 0.0 ? vec4(t.rgb / t.a, t.a) : vec4(0.0);
}
"""
