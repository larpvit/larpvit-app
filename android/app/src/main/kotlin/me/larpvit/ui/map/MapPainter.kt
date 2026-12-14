package me.larpvit.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import me.larpvit.design.Inks
import me.larpvit.map.Passage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the map looks from: centre in scene metres, pixels per metre, turn (radians), and how far it leans (0 flat, 1 full 2.5D). */
data class Camera(val x: Float, val y: Float, val scale: Float, val rot: Float, val tilt: Float)

/** What to draw on top of the campus this frame. */
data class Overlay(
    val selectedBuilding: Int? = null,
    val selectedPrp: String? = null,
    val selectedPoi: String? = null,
    /** Route points in scene metres, x0 y0 x1 y1… */
    val route: FloatArray? = null,
    /** Moves the route's dashes along, 0..1. */
    val routePhase: Float = 0f,
    /** You: x, y and accuracy in metres. */
    val me: FloatArray? = null,
    val mePulse: Float = 0f,
    /** Categories whose pins show; null = the map's own "pin" categories. */
    val pinCats: Set<String>? = null,
)

/**
 * Draws the campus in two inks on paper, in a 2.5D oblique view: the ground plane tilted
 * back and squashed, buildings raised straight up the screen by their storeys, painted
 * from the back to the front so nearer ones cover farther ones.
 */
class MapPainter(context: Context, private val scene: Scene, private val inks: Inks, private val density: Float) {
    private fun dp(v: Float) = v * density
    private fun argb(c: Color, alpha: Float = 1f) = c.copy(alpha = c.alpha * alpha).toArgb()

    private val typeface: Typeface = runCatching {
        ResourcesCompat.getFont(context, me.larpvit.design.R.font.syne_mono)
    }.getOrNull() ?: Typeface.MONOSPACE

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotMatrix = Matrix()
    private val label = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val path2 = Path()
    private val path3 = Path()
    private val archPath = Path()

    /** The route on screen at ground level, built once a frame and reused by the archways. */
    private val routePath = Path()
    private var routeOn = false

    // A model of the campus in the theme you read it in. At night the ground goes dark and the
    // windows light up; by day it is printed on cream. On top, the Riso hand: halftone in the
    // shade of every wall and over the water, the accent kept for where you are going.
    internal val night = inks.dark
    private fun c(n: Long, d: Long) = Color(if (night) n else d)
    internal val outside = c(0xFF0A0A0B, 0xFFDCD3C1)
    internal val land = c(0xFF191817, 0xFFEFE8DA)
    internal val grass = c(0xFF293329, 0xFFD3D9B4)
    internal val woodGround = c(0xFF20291E, 0xFFBCC89B)
    internal val water = c(0xFF24484A, 0xFF72BAC4)
    internal val shore = c(0xFF45706B, 0xFF5E8890)
    internal val road = c(0xFF484440, 0xFFFBF7EE)
    internal val casing = c(0xFF100F0F, 0xFFC9BFA9)
    internal val footway = c(0xFF917E6B, 0xFFB98670)
    internal val railInk = c(0xFF514B47, 0xFF8C8A82)
    // Real materials, not a colour code: weathered concrete slabs, the hostels' cream paint.
    internal val roof = c(0xFF342F2B, 0xFFE6E2DA)
    internal val roofClass = c(0xFF403A34, 0xFFDCD7CD)
    internal val paint = c(0xFF3A352C, 0xFFDCCDB0)
    internal val wallLit = c(0xFF443F3B, 0xFFE6E0D3)
    internal val wallShade = c(0xFF242120, 0xFFB9B2A3)
    internal val windowInk = c(0xFFF0C674, 0xFF57554F)
    internal val edge = c(0xFF59534E, 0xFF8F8A7E)
    internal val crown = c(0xFF32412E, 0xFF528064)
    internal val crownLit = c(0xFF536948, 0xFF92B975)
    internal val shadowInk = c(0xFF000000, 0xFF2F3528)
    internal val shadowAlpha = if (night) 0.5f else 0.2f
    internal val screens = !inks.contrast

    // Not every window is lit at night: a broken run, irregular enough to read as rooms.
    private val windowDash = DashPathEffect(if (night) floatArrayOf(dp(2.4f), dp(1.6f), dp(2.4f), dp(4.5f), dp(2.4f), dp(1.6f), dp(2.4f), dp(7f)) else floatArrayOf(dp(3f), dp(2.2f)), 0f)
    private val rippleDash = DashPathEffect(floatArrayOf(dp(10f), dp(14f)), 0f)
    private val treeOrder = ArrayList<Int>()

    /**
     * The woods: each tree a soft shadow on the ground, a crown on a short trunk and a lit side
     * towards the sun, back to front. Far away they are dots; off the screen, nothing.
     */
    private fun drawTrees(canvas: Canvas) {
        val t = scene.trees
        if (t.isEmpty()) return
        treeOrder.clear()
        val margin = dp(30f)
        var i = 0
        while (i < t.size) {
            val px = sx(t[i], t[i + 1])
            val py = sy(t[i], t[i + 1])
            if (px > -margin && px < w + margin && py > -margin && py < h + margin) treeOrder += i
            i += 3
        }
        treeOrder.sortByDescending { depth(t[it], t[it + 1]) }
        val trunk = 4.5f
        for (k in treeOrder) {
            val x = t[k]
            val y = t[k + 1]
            val r = t[k + 2] * s
            val gx = sx(x, y)
            val gy = sy(x, y)
            val cy = sy(x, y, trunk)
            if (r < dp(1.4f)) {
                fill.color = argb(crown)
                canvas.drawCircle(gx, cy, max(r, dp(1f)), fill)
                continue
            }
            if (lift > 0.05f) {
                fill.color = argb(shadowInk, shadowAlpha)
                canvas.drawOval(RectF(gx - r * 0.4f, gy - r * 0.45f * squash, gx + r * 1.5f, gy + r * 0.75f * squash), fill)
            }
            fill.color = argb(crown)
            canvas.drawCircle(gx, cy, r, fill)
            fill.color = argb(crownLit)
            canvas.drawCircle(gx - r * 0.28f, cy - r * 0.3f, r * 0.55f, fill)
        }
    }

    private val dashPath = DashPathEffect(floatArrayOf(dp(5f), dp(4f)), 0f)
    private val dashSteps = DashPathEffect(floatArrayOf(dp(1.6f), dp(2.2f)), 0f)

    init {
        // One dot per cell, repeated: the halftone screen, in the text ink.
        val cell = max(4, dp(5.5f).toInt())
        val tile = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
        Canvas(tile).drawCircle(cell / 2f, cell / 2f, cell * 0.3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(inks.text) })
        dots.shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    // ---- the view -------------------------------------------------------------------------

    private var w = 0f
    private var h = 0f
    private var cx = 0f
    private var cy = 0f
    private var s = 1f
    private var cosR = 1f
    private var sinR = 0f
    private var squash = 1f
    private var lift = 0f

    private fun setView(width: Float, height: Float, c: Camera) {
        w = width
        h = height
        cx = c.x
        cy = c.y
        s = c.scale
        cosR = cos(c.rot)
        sinR = sin(c.rot)
        squash = 1f - 0.4f * c.tilt
        lift = 0.85f * c.tilt
    }

    fun sx(x: Float, y: Float) = w / 2 + ((x - cx) * cosR - (y - cy) * sinR) * s
    fun sy(x: Float, y: Float, z: Float = 0f) = h / 2 - ((x - cx) * sinR + (y - cy) * cosR) * s * squash - z * s * lift

    /** How far back a ground point is: larger is farther. */
    private fun depth(x: Float, y: Float) = (x - cx) * sinR + (y - cy) * cosR

    /** Ground point under a screen point, ignoring heights. */
    fun ground(px: Float, py: Float, c: Camera, width: Float, height: Float): Pair<Float, Float> {
        setView(width, height, c)
        val rx = (px - w / 2) / s
        val ry = -(py - h / 2) / (s * squash)
        return (cx + cosR * rx + sinR * ry) to (cy - sinR * rx + cosR * ry)
    }

    private fun ring(p: Path, sh: Shape, z: Float = 0f, close: Boolean = true) {
        if (sh.size == 0) return
        p.moveTo(sx(sh.x[0], sh.y[0]), sy(sh.x[0], sh.y[0], z))
        for (i in 1 until sh.size) p.lineTo(sx(sh.x[i], sh.y[i]), sy(sh.x[i], sh.y[i], z))
        if (close) p.close()
    }

    private fun shadeDots(alpha: Float) {
        dotMatrix.setTranslate(sx(0f, 0f), sy(0f, 0f))
        dots.shader.setLocalMatrix(dotMatrix)
        dots.alpha = (alpha * 255).toInt().coerceIn(0, 255)
    }

    // ---- drawing ----------------------------------------------------------------------------

    /** Everything at once, as the mini map and a first frame want it. */
    fun draw(canvas: Canvas, width: Float, height: Float, cam: Camera, o: Overlay) {
        drawStatic(canvas, width, height, cam, o)
        drawLive(canvas, width, height, cam, o)
    }

    /**
     * What stays put while you move: the ground, roads, trees, buildings and the route lying
     * under them. The GPU map ([MapGlView]) does this itself; here for the mini map and phones without OpenGL ES 3.
     */
    fun drawStatic(canvas: Canvas, width: Float, height: Float, cam: Camera, o: Overlay) {
        setView(width, height, cam)
        val night = inks.dark

        // The ground, like a printed street map: flat tints, no screens. Outside the campus a
        // step darker, so the campus reads as the sheet.
        canvas.drawColor(argb(outside))
        path.reset()
        scene.boundary.forEach { ring(path, it) }
        fill.color = argb(land)
        canvas.drawPath(path, fill)

        // Grass and gardens: a soft green. Water: its own blue with a firmer shore.
        path.reset()
        path2.reset()
        scene.green.forEachIndexed { i, g -> ring(if (scene.greenKinds[i].let { it == "wood" || it == "forest" || it == "scrub" }) path2 else path, g) }
        fill.color = argb(grass)
        canvas.drawPath(path, fill)
        fill.color = argb(woodGround)
        canvas.drawPath(path2, fill)
        path.reset()
        scene.water.forEach { ring(path, it) }
        fill.color = argb(water)
        canvas.drawPath(path, fill)
        if (screens) {
            // A screen of dots on the water, and ripples drawn across it.
            canvas.save()
            canvas.clipPath(path)
            shadeDots(if (night) 0.16f else 0.12f)
            canvas.drawPath(path, dots)
            stroke.color = argb(shore, 0.55f)
            stroke.strokeWidth = dp(1f)
            stroke.pathEffect = rippleDash
            for (wp in scene.water) {
                val y0 = wp.y.min(); val y1 = wp.y.max(); val x0 = wp.x.min() - 20f; val x1 = wp.x.max() + 20f
                var yy = y0 + 6f
                while (yy < y1) {
                    canvas.drawLine(sx(x0, yy), sy(x0, yy), sx(x1, yy), sy(x1, yy), stroke)
                    yy += 9f
                }
            }
            stroke.pathEffect = null
            canvas.restore()
        }
        stroke.color = argb(shore)
        stroke.strokeWidth = dp(1.2f)
        canvas.drawPath(path, stroke)

        // Roads: lighter than the ground in a thin casing, casings first so junctions merge.
        val roadW = { kind: String -> (when (kind) { "residential", "unclassified", "tertiary", "secondary" -> 5.6f; "service" -> 3.8f; else -> 4.6f } * s).coerceIn(dp(1.6f), dp(24f)) }
        stroke.color = argb(casing)
        for (r in scene.roads) {
            path.reset()
            ring(path, r.shape, close = false)
            stroke.strokeWidth = roadW(r.kind) + dp(0.9f)
            canvas.drawPath(path, stroke)
        }
        stroke.color = argb(road)
        for (r in scene.roads) {
            path.reset()
            ring(path, r.shape, close = false)
            stroke.strokeWidth = roadW(r.kind)
            canvas.drawPath(path, stroke)
        }
        // Footpaths dashed; steps in short ticks.
        if (s / density > 0.13f) {
            stroke.color = argb(footway, 0.75f)
            stroke.strokeWidth = dp(1.2f)
            for (p in scene.paths) {
                path.reset()
                ring(path, p.shape, close = false)
                stroke.pathEffect = if (p.kind == "steps") dashSteps else dashPath
                if (p.kind == "steps") stroke.strokeWidth = dp(2.6f)
                canvas.drawPath(path, stroke)
                stroke.strokeWidth = dp(1.2f)
            }
        }
        stroke.pathEffect = null
        // Walls as a thin grey line; the railway as a track with its sleepers showing.
        for (wl in scene.walls) {
            path.reset()
            ring(path, wl.shape, close = false)
            if (wl.kind == "rail") {
                stroke.color = argb(railInk)
                stroke.strokeWidth = max(dp(2.4f), 3.2f * s)
                canvas.drawPath(path, stroke)
                stroke.color = argb(land, 0.85f)
                stroke.strokeWidth = max(dp(1f), 1.2f * s)
                stroke.pathEffect = dashSteps
                canvas.drawPath(path, stroke)
                stroke.pathEffect = null
            } else {
                stroke.color = argb(wallShade, 0.7f)
                stroke.strokeWidth = dp(1f)
                canvas.drawPath(path, stroke)
            }
        }
        // The campus edge, a quiet solid rule.
        stroke.pathEffect = null
        stroke.color = argb(edge, 0.42f)
        stroke.strokeWidth = dp(1.2f)
        path.reset()
        scene.boundary.forEach { ring(path, it) }
        canvas.drawPath(path, stroke)
        stroke.pathEffect = null

        // Buildings and PRP blocks together, far to near.
        val prpOn = scene.prpBlocks.isNotEmpty()
        data class Solid(
            val shape: Shape,
            val holes: List<Shape>,
            val height: Float,
            val tone: Int,
            val selected: Boolean,
            val letter: String?,
            val arches: List<Passage> = emptyList(),
        )
        val solids = ArrayList<Solid>(scene.buildings.size + scene.prpBlocks.size)
        for (b in scene.buildings) {
            if (prpOn && b.cat == "prp") continue
            val tone = when (markOf(b.cat)) { Mark.Block -> 1; Mark.Hostel -> 2; Mark.Food -> 4; else -> 0 }
            solids += Solid(b.shape, b.holes, b.height, tone, b.index == o.selectedBuilding, null, b.arches)
        }
        for ((p, sh, height) in scene.prpBlocks) solids += Solid(sh, emptyList(), height, 3, p.id == o.selectedPrp, p.letter)
        // Far to near by each footprint's nearest corner: tall blocks next to big, odd-shaped ones
        // overlap right, where the middle of a footprint would put an L-shaped block in front.
        solids.sortByDescending { b ->
            var near = Float.MAX_VALUE
            for (k in 0 until b.shape.size) near = min(near, depth(b.shape.x[k], b.shape.y[k]))
            near
        }

        // Shadows first, all of them, so no shadow falls across a nearer building's walls.
        if (lift > 0.01f) {
            path.reset()
            for (b in solids) {
                val off = b.height * 0.55f * (lift / 0.85f)
                // Thrown away from a light low in the south-west.
                val ox = off * 0.7f
                val oy = off * 0.7f
                path.moveTo(sx(b.shape.x[0] + ox, b.shape.y[0] + oy), sy(b.shape.x[0] + ox, b.shape.y[0] + oy))
                for (i in 1 until b.shape.size) path.lineTo(sx(b.shape.x[i] + ox, b.shape.y[i] + oy), sy(b.shape.x[i] + ox, b.shape.y[i] + oy))
                path.close()
            }
            fill.color = argb(shadowInk, shadowAlpha)
            canvas.drawPath(path, fill)
        }

        drawTrees(canvas)

        // The route lies on the ground: printed before the buildings, so they stand on it and
        // it shows through their archways, then ghosted over them so it's never lost behind one.
        val r = o.route?.takeIf { it.size >= 4 }
        routeOn = r != null
        if (r != null) {
            routePath.reset()
            routePath.moveTo(sx(r[0], r[1]), sy(r[0], r[1]))
            var i = 2
            while (i + 1 < r.size) {
                routePath.lineTo(sx(r[i], r[i + 1]), sy(r[i], r[i + 1]))
                i += 2
            }
            drawRoute(canvas, 0f, ghost = false, dashes = false)
        }

        val edgeW = dp(1.1f)
        for (b in solids) drawSolid(canvas, b.shape, b.holes, b.height, b.tone, b.selected, b.letter, edgeW, b.arches)
    }

    // GL owns a separate set of mutable paints, paths and collision buffers.
    internal fun forRenderer(context: Context) = MapPainter(context, scene, inks, density)

    internal fun drawTags(atlas: MapTags, width: Int, height: Int, cam: Camera, overlay: Overlay) {
        setView(width.toFloat(), height.toFloat(), cam)
        if (s / density > .34f) {
            label.textSize = dp(13f)
            for ((p, sh, hgt) in scene.prpBlocks) {
                label.color = argb(if (p.id == overlay.selectedPrp) inks.paper else inks.text)
                val x = sx(sh.cx, sh.cy)
                val y = sy(sh.cx, sh.cy, hgt) + dp(4.5f)
                atlas.stamp("wing:" + p.letter + label.color, x, y, dp(10f), dp(15f), dp(5f)) {
                    it.drawText(p.letter, x, y, label)
                }
            }
        }
        drawPins(null, overlay, atlas)
        drawLabels(null, overlay, atlas)
    }

    /** What moves every frame on top of the campus: the route's dashes, pins, labels and you. Cheap. */
    fun drawLive(canvas: Canvas, width: Float, height: Float, cam: Camera, o: Overlay, tags: Boolean = true) {
        setView(width, height, cam)
        val r = o.route?.takeIf { it.size >= 4 }
        routeOn = r != null
        if (r != null) {
            routePath.reset()
            routePath.moveTo(sx(r[0], r[1]), sy(r[0], r[1]))
            var i = 2
            while (i + 1 < r.size) {
                routePath.lineTo(sx(r[i], r[i + 1]), sy(r[i], r[i + 1]))
                i += 2
            }
            drawRoute(canvas, o.routePhase, ghost = true)
            // Start: a ring.
            stroke.color = argb(inks.text)
            stroke.strokeWidth = dp(2.5f)
            fill.color = argb(inks.paper)
            canvas.drawCircle(sx(r[0], r[1]), sy(r[0], r[1]), dp(6f), fill)
            canvas.drawCircle(sx(r[0], r[1]), sy(r[0], r[1]), dp(6f), stroke)
        }

        if (tags) {
            drawPins(canvas, o)
            drawLabels(canvas, o)
        }

        // You.
        o.me?.let { m ->
            val px = sx(m[0], m[1])
            val py = sy(m[0], m[1])
            val acc = (m[2] * s).coerceAtLeast(dp(10f))
            fill.color = argb(inks.second, 0.14f)
            canvas.drawOval(RectF(px - acc, py - acc * squash, px + acc, py + acc * squash), fill)
            if (o.mePulse > 0f) {
                stroke.color = argb(inks.second, (1f - o.mePulse) * 0.7f)
                stroke.strokeWidth = dp(2f)
                canvas.drawCircle(px, py, dp(8f) + dp(18f) * o.mePulse, stroke)
            }
            fill.color = argb(inks.paper)
            canvas.drawCircle(px, py, dp(9f), fill)
            fill.color = argb(inks.second)
            canvas.drawCircle(px, py, dp(6.5f), fill)
        }
    }

    /** The route in ink A over an ink edge with paper dashes running to the end; [ghost] is the faint copy over buildings. */
    private fun drawRoute(canvas: Canvas, phase: Float, ghost: Boolean, dashes: Boolean = true) {
        if (!ghost) {
            stroke.color = argb(inks.text, 0.85f)
            stroke.strokeWidth = dp(8f)
            canvas.drawPath(routePath, stroke)
        }
        stroke.color = argb(inks.a, if (ghost) 0.38f else 1f)
        stroke.strokeWidth = dp(5.5f)
        canvas.drawPath(routePath, stroke)
        if (!dashes) return
        stroke.color = argb(inks.paper, 0.9f)
        stroke.strokeWidth = dp(1.8f)
        stroke.pathEffect = DashPathEffect(floatArrayOf(dp(3f), dp(9f)), -phase * dp(12f))
        canvas.drawPath(routePath, stroke)
        stroke.pathEffect = null
    }

    /**
     * An archway in wall [i]: a round-topped opening from the ground, a storey high (taller
     * for a road), in shadow, with the route showing through it when it runs that way.
     */
    private fun drawArch(canvas: Canvas, sh: Shape, i: Int, a: Passage, height: Float, edgeW: Float) {
        val j = (i + 1) % sh.size
        val ex = sh.x[j] - sh.x[i]
        val ey = sh.y[j] - sh.y[i]
        val len = sqrt(ex * ex + ey * ey)
        val hw = min(a.halfWidth.toFloat(), len / 2 - 0.3f)
        if (hw < 0.8f || hw * s < dp(1.2f)) return
        val top = min(if (a.halfWidth > 2.5) 5.2f else 3.8f, height * 0.75f)
        if (top < 1.8f) return
        val ux = ex / len
        val uy = ey / len
        val mx = sh.x[i] + ex * a.at.toFloat()
        val my = sh.y[i] + ey * a.at.toFloat()
        // A semicircle on two straight sides; flattened when the opening is wider than it is tall.
        val rise = min(hw, top * 0.45f)
        val spring = top - rise
        archPath.reset()
        archPath.moveTo(sx(mx - ux * hw, my - uy * hw), sy(mx - ux * hw, my - uy * hw))
        for (k in 0..14) {
            val ang = PI.toFloat() * (1f - k / 14f)
            val u = hw * cos(ang)
            val z = spring + rise * sin(ang)
            archPath.lineTo(sx(mx + ux * u, my + uy * u), sy(mx + ux * u, my + uy * u, z))
        }
        archPath.lineTo(sx(mx + ux * hw, my + uy * hw), sy(mx + ux * hw, my + uy * hw))
        archPath.close()
        fill.color = if (inks.dark) argb(Color.Black, 0.72f) else argb(inks.text, 0.74f)
        canvas.drawPath(archPath, fill)
        if (routeOn) {
            canvas.save()
            canvas.clipPath(archPath)
            stroke.color = argb(inks.a)
            stroke.strokeWidth = dp(5.5f)
            canvas.drawPath(routePath, stroke)
            canvas.restore()
        }
        stroke.color = argb(inks.text, 0.9f)
        stroke.strokeWidth = edgeW
        canvas.drawPath(archPath, stroke)
    }

    private fun drawSolid(canvas: Canvas, sh: Shape, holes: List<Shape>, height: Float, tone: Int, selected: Boolean, letter: String?, edgeW: Float, arches: List<Passage>) {
        val n = sh.size
        if (n < 3) return
        // Off the screen: nothing to draw.
        val px = sx(sh.cx, sh.cy)
        val py = sy(sh.cx, sh.cy, height / 2)
        val reach = (sqrt(abs(sh.turn)) + height) * s + dp(20f)
        if (px < -reach || px > w + reach || py < -reach || py > h + reach) return
        val windows = s / density > (if (night) 0.45f else 0.8f) && lift > 0.15f
        val raise = height * s * lift
        if (raise >= 1f) {
            drawWalls(canvas, sh, height, tone, selected, edgeW, windows, inner = false, arches)
            // Courtyards and light wells: their own walls, seen through the hole in the roof, so a
            // courtyard reads as a well with a floor instead of a hole cut through the building.
            for (hole in holes) {
                if (hole.size < 3) continue
                path3.reset()
                ring(path3, hole, height)
                canvas.save()
                canvas.clipPath(path3)
                drawWalls(canvas, hole, height, tone, selected, edgeW, windows, inner = true, emptyList())
                canvas.restore()
            }
        }
        // The roof.
        path2.reset()
        ring(path2, sh, height)
        holes.forEach { ring(path2, it, height) }
        path2.fillType = Path.FillType.EVEN_ODD
        fill.color = argb(inks.paper)
        canvas.drawPath(path2, fill)
        fill.color = when {
            selected -> argb(inks.a)
            tone == 1 || tone == 3 -> argb(roofClass)
            tone == 2 -> argb(lerp(roof, paint, 0.35f))
            else -> argb(roof)
        }
        canvas.drawPath(path2, fill)
        stroke.color = argb(if (selected) inks.text else edge, if (selected) 0.8f else 0.7f)
        stroke.strokeWidth = edgeW
        canvas.drawPath(path2, stroke)
        path2.fillType = Path.FillType.WINDING
        if (letter != null && s / density > 0.34f) {
            label.color = argb(if (selected) inks.paper else inks.text)
            label.textSize = dp(13f)
            canvas.drawText(letter, sx(sh.cx, sh.cy), sy(sh.cx, sh.cy, height) + dp(4.5f), label)
        }
    }

    private val wallOrder = ArrayList<Int>()
    private val wallDepth = FloatArray(4096)

    /**
     * The walls of one ring that face you, back ones first. [inner] is a courtyard's ring: its
     * walls face into the hole, so their normals turn the other way.
     */
    private fun drawWalls(canvas: Canvas, sh: Shape, height: Float, tone: Int, selected: Boolean, edgeW: Float, windows: Boolean, inner: Boolean, arches: List<Passage>) {
        val n = sh.size
        // Outward normals depend on which way the ring turns; a courtyard's point the other way.
        val ccw = (sh.turn > 0) != inner
        wallOrder.clear()
        for (i in 0 until n) {
            val k = (i + 1) % n
            val ex = sh.x[k] - sh.x[i]
            val ey = sh.y[k] - sh.y[i]
            val nx = if (ccw) ey else -ey
            val ny = if (ccw) -ex else ex
            // Its normal, turned into the view: facing you when it points down the screen.
            if (nx * sinR + ny * cosR < 0f) {
                if (i < wallDepth.size) wallDepth[i] = depth((sh.x[i] + sh.x[k]) / 2, (sh.y[i] + sh.y[k]) / 2)
                wallOrder += i
            }
        }
        wallOrder.sortByDescending { if (it < wallDepth.size) wallDepth[it] else 0f }
        for (i in wallOrder) {
            val k = (i + 1) % n
            val ex = sh.x[k] - sh.x[i]
            val ey = sh.y[k] - sh.y[i]
            val len = max(1e-3f, sqrt(ex * ex + ey * ey))
            val nx = (if (ccw) ey else -ey) / len
            val ny = (if (ccw) -ex else ex) / len
            // Light from the south-west of the view: walls turned to it print lighter.
            val vx = nx * cosR - ny * sinR
            val vy = nx * sinR + ny * cosR
            val lit = (-0.6f * vx - 0.8f * vy).coerceIn(0f, 1f) * if (inner) 0.7f else 1f
            path.reset()
            path.moveTo(sx(sh.x[i], sh.y[i]), sy(sh.x[i], sh.y[i]))
            path.lineTo(sx(sh.x[k], sh.y[k]), sy(sh.x[k], sh.y[k]))
            path.lineTo(sx(sh.x[k], sh.y[k]), sy(sh.x[k], sh.y[k], height))
            path.lineTo(sx(sh.x[i], sh.y[i]), sy(sh.x[i], sh.y[i], height))
            path.close()
            fill.color = when {
                selected -> argb(lerp(inks.paper, inks.a, 0.95f - 0.35f * lit))
                tone == 2 -> argb(lerp(lerp(wallShade, wallLit, lit), paint, 0.18f))
                else -> argb(lerp(wallShade, wallLit, lit))
            }
            canvas.drawPath(path, fill)
            // The Riso hand: a halftone screen in the shade, thicker the darker the wall.
            if (screens && lit < 0.5f && !selected) {
                shadeDots((0.5f - lit) * if (night) 0.22f else 0.5f)
                canvas.drawPath(path, dots)
            }
            stroke.color = argb(edge, 0.45f)
            stroke.strokeWidth = edgeW * 0.8f
            canvas.drawPath(path, stroke)
            // A row of windows a storey, when you are close enough to see them: short marks laid
            // along the wall, a few left dark at night, never a dashed stroke (slow to draw).
            if (windows && height > 3f) drawWindows(canvas, sh.x[i], sh.y[i], sh.x[k], sh.y[k], len, height, lit, i)
            for (a in arches) if (a.edge == i && len >= 2f * a.halfWidth + 0.6f) drawArch(canvas, sh, i, a, height, edgeW)
        }
    }

    private var windowPts = FloatArray(1024)

    private fun drawWindows(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, len: Float, height: Float, lit: Float, seed: Int) {
        val bay = 3.2f
        val bays = (len / bay).toInt()
        if (bays < 1) return
        val wx = (x1 - x0) / len
        val wy = (y1 - y0) / len
        val pad = (len - bays * bay) / 2 + 0.7f
        var count = 0
        var z = 1.9f
        var floor = 0
        while (z < height - 0.8f) {
            for (b in 0 until bays) {
                // At night some rooms are dark: a fixed pattern per wall, floor and bay.
                if (night && ((seed * 31 + floor * 17 + b * 7) % 5 == 0)) continue
                val a = pad + b * bay
                val ax = x0 + wx * a
                val ay = y0 + wy * a
                val bx = ax + wx * 1.8f
                val by = ay + wy * 1.8f
                if (count + 4 > windowPts.size) windowPts = windowPts.copyOf(windowPts.size * 2)
                windowPts[count++] = sx(ax, ay); windowPts[count++] = sy(ax, ay, z)
                windowPts[count++] = sx(bx, by); windowPts[count++] = sy(bx, by, z)
            }
            z += 3.3f
            floor++
        }
        if (count == 0) return
        stroke.color = argb(windowInk, if (night) 0.62f else 0.42f - 0.15f * lit)
        stroke.strokeWidth = 1.1f * s * lift
        stroke.strokeCap = Paint.Cap.BUTT
        canvas.drawLines(windowPts, 0, count, stroke)
        stroke.strokeCap = Paint.Cap.ROUND
    }

    /** Which places get a pin first when pins crowd: the ones people look for most, and a building before the offices inside it. */
    private val pinOrder: List<ScenePoi> = scene.pois.filter { !it.poi.unnamed }.sortedWith(compareBy<ScenePoi>({ p ->
        when (p.poi.cat) {
            "gate" -> 0
            "mess" -> 1
            "canteen" -> 2
            "atm", "bank" -> 3
            "health" -> 4
            "print" -> 5
            "academic", "lecture", "admin", "library" -> 6
            "laundry" -> 7
            "shop" -> 8
            else -> 9
        }
    }, { p -> if (p.poi.near.isBlank() && p.poi.anchor.isBlank()) 0 else 1 }))

    /** The pins drawn last time, so a tap only ever finds a pin you can see. */
    private val shown = ArrayList<ScenePoi>()
    private val pinDepthOrder = ArrayList<ScenePoi>()
    private val placed = FloatArray(pinOrder.size * 2)
    private val named = scene.buildings.filter { it.name.isNotBlank() }.sortedByDescending { it.footprint }

    private fun pinned(p: ScenePoi, cats: Set<String>?): Boolean {
        val c = p.poi.cat
        return if (cats != null) c in cats else scene.map.categories[c]?.pin == true && c != "hostel" && c != "prp"
    }

    /**
     * Pins for the places in view, the selected one big and in ink A. Where pins would crowd,
     * the more useful place keeps its pin; zooming in brings the rest back.
     */
    private fun layoutPins(o: Overlay) {
        val cats = o.pinCats
        shown.clear()
        val gap = dp(if (cats != null) 9f else 12f)
        val gapSquared = gap * gap
        for (p in pinOrder) {
            if (p.poi.id != o.selectedPoi && !pinned(p, cats)) continue
            val px = sx(p.x, p.y)
            val py = sy(p.x, p.y)
            if (px < -dp(20f) || px > w + dp(20f) || py < -dp(20f) || py > h + dp(20f)) continue
            val sel = p.poi.id == o.selectedPoi
            var crowded = false
            if (!sel) for (i in shown.indices) {
                val dx = placed[2 * i] - px
                val dy = placed[2 * i + 1] - py
                if (dx * dx + dy * dy < gapSquared) {
                    crowded = true
                    break
                }
            }
            if (crowded) continue
            placed[shown.size * 2] = px
            placed[shown.size * 2 + 1] = py
            shown += p
        }
    }

    private fun drawPins(target: Canvas?, o: Overlay, atlas: MapTags? = null) {
        layoutPins(o)
        // Small from afar, a little bigger close up, so they never swamp the buildings.
        val pinR = dp(3.4f + 1.6f * ((s / density - 0.3f) / 1.2f).coerceIn(0f, 1f))
        // Drawn back to front, so nearer pins sit over farther ones.
        // Depth affects paint order only. Label collision priority stays fixed as the camera turns.
        pinDepthOrder.clear()
        pinDepthOrder.addAll(shown)
        pinDepthOrder.sortByDescending { depth(it.x, it.y) }
        for (p in pinDepthOrder) {
            val c = p.poi.cat
            val px = sx(p.x, p.y)
            val py = sy(p.x, p.y)
            val sel = p.poi.id == o.selectedPoi
            val r = if (sel) dp(9f) else if (atlas == null) pinR else kotlin.math.round(pinR * 2f) / 2f
            val m = markOf(c)
            fun paint(canvas: Canvas) {
                if (sel) {
                    // A stalk, so the pin stands up off the ground like the buildings.
                    stroke.color = argb(inks.text)
                    stroke.strokeWidth = dp(2f)
                    canvas.drawLine(px, py, px, py - dp(16f), stroke)
                    fill.color = argb(inks.text, 0.25f)
                    canvas.drawOval(RectF(px - dp(5f), py - dp(2f), px + dp(5f), py + dp(2f)), fill)
                }
                val top = if (sel) py - dp(16f) else py
                // A paper rim first, so the mark reads on any roof or road.
                mark(canvas, m, px, top, r + if (sel) dp(2f) else dp(1.6f), argb(inks.paper), null)
                mark(canvas, m, px, top, r, if (sel) argb(inks.a) else argb(inks.markInk(m)), if (m == Mark.Block && !sel) argb(inks.text) else null)
            }
            if (atlas == null) paint(checkNotNull(target))
            else atlas.stamp("mark:$m:$sel:$r", px, py, dp(15f), dp(if (sel) 32f else 10f), dp(10f), ::paint)
        }
    }

    /** A kind's mark: square, circle, diamond or triangle, centred on x, y with half-size r. */
    private fun mark(canvas: Canvas, m: Mark, x: Float, y: Float, r: Float, color: Int, edge: Int?) {
        path.reset()
        when (m) {
            Mark.Block, Mark.Hostel -> path.addRect(x - r * 0.9f, y - r * 0.9f, x + r * 0.9f, y + r * 0.9f, Path.Direction.CW)
            Mark.Food, Mark.Green, Mark.Plain -> path.addCircle(x, y, r, Path.Direction.CW)
            Mark.Service -> {
                path.moveTo(x, y - r * 1.15f); path.lineTo(x + r * 1.15f, y); path.lineTo(x, y + r * 1.15f); path.lineTo(x - r * 1.15f, y); path.close()
            }
            Mark.Gate -> {
                path.moveTo(x, y - r * 1.2f); path.lineTo(x + r * 1.15f, y + r * 0.85f); path.lineTo(x - r * 1.15f, y + r * 0.85f); path.close()
            }
        }
        fill.color = color
        canvas.drawPath(path, fill)
        if (edge != null) {
            stroke.color = edge
            stroke.strokeWidth = dp(1.2f)
            canvas.drawPath(path, stroke)
        }
    }

    // The text and font sizes are stable for the lifetime of this painter.
    private val widths = HashMap<String, FloatArray>()
    private val shortNames = (named.map { it.name } + pinOrder.map { it.poi.name }).associateWith(::shortName)
    private val taken = Array(named.size + pinOrder.size + 2) { RectF() }

    /** Building names on their roofs and place names by their pins, biggest first, never overlapping. */
    private fun drawLabels(target: Canvas?, o: Overlay, atlas: MapTags? = null) {
        var used = 0
        fun place(text: String, x: Float, y: Float, size: Float, strong: Boolean): Boolean {
            label.textSize = size
            if (y + dp(3f) < 0 || y - size > h) return false
            val index = if (strong) 2 else if (size == dp(9f)) 0 else 1
            val metrics = widths.getOrPut(text) { FloatArray(3) }
            if (metrics[index] == 0f) metrics[index] = label.measureText(text) / 2 + dp(2.5f)
            val half = metrics[index]
            if (x + half < 0 || x - half > w) return false
            if (scene.map.graph == null && (x < half || x > w - half)) return false
            val room = taken[used]
            room.set(x - half - dp(5f), y - size - dp(2f), x + half + dp(5f), y + dp(5f))
            for (i in 0 until used) if (RectF.intersects(taken[i], room)) return false
            used++
            // A paper tag under the name: lines behind never show through the gaps between words.
            halo.textSize = size
            halo.strokeWidth = dp(2.6f)
            halo.color = argb(land, 0.95f)
            label.color = argb(if (strong) inks.a else inks.text)
            fun paint(canvas: Canvas) {
                canvas.drawText(text, x, y, halo)
                canvas.drawText(text, x, y, label)
            }
            if (atlas == null) paint(checkNotNull(target))
            else atlas.stamp("text:$index:$text", x, y, half, size + dp(3f), dp(6f), ::paint)
            return true
        }
        // The selection always gets its name, once: a place named like its building isn't labelled twice.
        val picked = o.selectedPoi?.let { id -> scene.pois.firstOrNull { it.poi.id == id } }
        o.selectedBuilding?.let { i ->
            val b = scene.buildings.getOrNull(i) ?: return@let
            if (b.name.isNotBlank() && !b.name.equals(picked?.poi?.name, ignoreCase = true)) place(b.name, sx(b.shape.cx, b.shape.cy), sy(b.shape.cx, b.shape.cy, b.height) - dp(6f), dp(12f), true)
        }
        picked?.let { p ->
            place(p.poi.name, sx(p.x, p.y), sy(p.x, p.y) - dp(30f), dp(12f), true)
        }
        // Zoom in dp per metre, so the same view shows the same names on any screen.
        val zoom = s / density
        if (zoom < 0.18f) return
        for (b in named) {
            if (b.index == o.selectedBuilding) continue
            // Small footprints only when zoomed in enough to have room.
            if (b.footprint * s * s < dp(900f)) continue
            place(shortNames.getValue(b.name), sx(b.shape.cx, b.shape.cy), sy(b.shape.cx, b.shape.cy, b.height) + dp(4f), dp(9.5f), false)
        }
        if (zoom < 0.6f) return
        for (p in shown) {
            if (p.poi.id == o.selectedPoi) continue
            place(shortNames.getValue(p.poi.name), sx(p.x, p.y), sy(p.x, p.y) - dp(7f), dp(9f), false)
        }
    }

    /** Hit test: a pin within reach first, then the nearest building whose roof or walls are under the finger. */
    fun hit(px: Float, py: Float, cam: Camera, width: Float, height: Float, overlay: Overlay? = null): Any? {
        setView(width, height, cam)
        if (overlay != null) layoutPins(overlay)
        val reach = dp(22f)
        var best: ScenePoi? = null
        var bestD = reach
        for (p in shown) {
            val d = hypot(sx(p.x, p.y) - px, sy(p.x, p.y) - py)
            if (d < bestD) {
                bestD = d
                best = p
            }
        }
        if (best != null) return best
        // Nearest first: a tall building in front wins over the one behind it.
        val prpOn = scene.prpBlocks.isNotEmpty()
        val candidates = scene.buildings.filter { !(prpOn && it.cat == "prp") }.map { it as Any to it.shape } +
            scene.prpBlocks.map { it as Any to it.second }
        for ((item, sh) in candidates.sortedBy { depth(it.second.cx, it.second.cy) }) {
            val hgt = when (item) {
                is SceneBuilding -> item.height
                is Triple<*, *, *> -> item.third as Float
                else -> 0f
            }
            if (screenContains(sh, hgt, px, py) || screenContains(sh, 0f, px, py)) return item
        }
        return null
    }

    private fun screenContains(sh: Shape, z: Float, px: Float, py: Float): Boolean {
        var inside = false
        var j = sh.size - 1
        for (i in 0 until sh.size) {
            val xi = sx(sh.x[i], sh.y[i])
            val yi = sy(sh.x[i], sh.y[i], z)
            val xj = sx(sh.x[j], sh.y[j])
            val yj = sy(sh.x[j], sh.y[j], z)
            if ((yi > py) != (yj > py) && px < (xj - xi) * (py - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    companion object {
        /** Long names lose a trailing "Block" ("G.D Naidu Block" → "G.D Naidu"); "A Block" stays as it is. */
        fun shortName(n: String): String =
            n.replace("VIT Academic Block ", "AB").replace("Academic Block ", "AB").replace("VIT Chennai library Block", "Library")
                .replace("VIT Chennai Administrative Block", "Admin").replace("VIT Chennai Hostel Block ", "Hostel ")
                .replace("boys hostel block D1", "Hostel D1").replace("Mahatma Gandhi Block (MGB)", "MGB").let { if (it.length > 9) it.replace(" Block", "") else it }.trim()
    }
}
