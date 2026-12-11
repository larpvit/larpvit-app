package me.larpvit.ui

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.larpvit.design.feltClickable
import me.larpvit.design.rememberMotionEnabled
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import me.larpvit.design.Inks
import me.larpvit.design.LocalInks
import kotlin.random.Random

/*
 * Your mascot: a face cut from paper and printed in the app's inks. Every part comes from
 * assets/mascot/parts.json (shared with the desktop app, so the same code draws the same face on
 * both), in a 100 × 100 box. A layer fills or strokes one path in a role (skin, hair, a…); the
 * role's colour is your pick, and the first four colours follow the theme, so a mascot dressed in
 * "Ink A" changes with your accent.
 */

/** One path of a part, in a role's colour. [dots] is a halftone screen instead of a path. */
class MascotLayer(
    val d: String?, val fill: String?, val stroke: String?, val width: Float, val alpha: Float,
    val base: Boolean, val clip: Boolean, val dots: String?,
)

class MascotPart(val name: String, val layers: List<MascotLayer>, val back: List<MascotLayer>, val front: List<MascotLayer>)

class MascotParts(
    val skins: List<Pair<String, Color>>,
    /** Name and either "#RRGGBB" or "theme:a|b|text|raised". */
    val colors: List<Pair<String, String>>,
    val prints: List<String>,
    private val parts: Map<String, List<MascotPart>>,
) {
    operator fun get(kind: String): List<MascotPart> = parts[kind].orEmpty()

    companion object {
        @Volatile private var cached: MascotParts? = null

        fun load(context: Context): MascotParts = cached ?: synchronized(this) {
            cached ?: parse(context.assets.open("mascot/parts.json").bufferedReader().use { it.readText() }).also { cached = it }
        }

        fun parse(text: String): MascotParts {
            val o = Json.parseToJsonElement(text) as JsonObject
            fun str(e: Any?) = (e as? JsonPrimitive)?.content.orEmpty()
            fun layers(e: Any?): List<MascotLayer> = (e as? JsonArray).orEmpty().mapNotNull { l ->
                val m = l as? JsonObject ?: return@mapNotNull null
                MascotLayer(
                    d = (m["d"] as? JsonPrimitive)?.content,
                    fill = (m["fill"] as? JsonPrimitive)?.content,
                    stroke = (m["stroke"] as? JsonPrimitive)?.content,
                    width = (m["w"] as? JsonPrimitive)?.floatOrNull ?: 2.2f,
                    alpha = (m["a"] as? JsonPrimitive)?.floatOrNull ?: 1f,
                    base = (m["base"] as? JsonPrimitive)?.booleanOrNull ?: false,
                    clip = (m["clip"] as? JsonPrimitive)?.booleanOrNull ?: false,
                    dots = (m["dots"] as? JsonPrimitive)?.content,
                )
            }
            val pairs = { k: String -> (o[k] as? JsonArray).orEmpty().map { p -> (p as JsonArray).let { str(it[0]) to str(it[1]) } } }
            return MascotParts(
                skins = pairs("skins").map { (n, hex) -> n to hexColor(hex) },
                colors = pairs("colors"),
                prints = (o["prints"] as? JsonArray).orEmpty().map(::str),
                parts = (o["parts"] as JsonObject).mapValues { (_, v) ->
                    (v as JsonArray).map { p ->
                        val m = p as JsonObject
                        MascotPart(str(m["name"]), layers(m["layers"]), layers(m["back"]), layers(m["front"]))
                    }
                },
            )
        }

        fun hexColor(hex: String): Color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Gray)
    }
}

@Composable
fun rememberMascotParts(): MascotParts {
    val context = LocalContext.current
    return remember { MascotParts.load(context) }
}

/**
 * The choices, each an index into its list. [tilt] is degrees, −8..8. Written as "v1:" and the
 * numbers joined by dots, in this order; a field a newer version added is simply left at its
 * default by an older code, and an index past the end falls back to the first option.
 */
data class Mascot(
    val head: Int = 0,
    val ears: Int = 0,
    val skin: Int = 1,
    val eyes: Int = 0,
    val brows: Int = 2,
    val mouth: Int = 0,
    val cheeks: Int = 1,
    val hair: Int = 8,
    val hairColor: Int = 4,
    val hat: Int = 0,
    val hatColor: Int = 0,
    val face: Int = 0,
    val outfit: Int = 1,
    val outfitColor: Int = 0,
    val outfit2Color: Int = 9,
    val bg: Int = 1,
    val bgColor: Int = 3,
    val bg2Color: Int = 1,
    val print: Int = 1,
    val tilt: Int = 0,
    val grain: Boolean = true,
) {
    fun encode(): String = "v1:" + listOf(
        head, ears, skin, eyes, brows, mouth, cheeks, hair, hairColor, hat, hatColor, face,
        outfit, outfitColor, outfit2Color, bg, bgColor, bg2Color, print, tilt + 8, if (grain) 1 else 0,
    ).joinToString(".")

    /** Every index inside its list, so a code from anywhere draws. */
    fun fit(p: MascotParts): Mascot {
        fun Int.of(n: Int) = if (n <= 0 || this !in 0 until n) 0 else this
        val c = p.colors.size
        return copy(
            head = head.of(p["head"].size), ears = ears.of(p["ears"].size), skin = skin.of(p.skins.size),
            eyes = eyes.of(p["eyes"].size), brows = brows.of(p["brows"].size), mouth = mouth.of(p["mouth"].size),
            cheeks = cheeks.of(p["cheeks"].size), hair = hair.of(p["hair"].size), hairColor = hairColor.of(c),
            hat = hat.of(p["hat"].size), hatColor = hatColor.of(c), face = face.of(p["face"].size),
            outfit = outfit.of(p["outfit"].size), outfitColor = outfitColor.of(c), outfit2Color = outfit2Color.of(c),
            bg = bg.of(p["bg"].size), bgColor = bgColor.of(c), bg2Color = bg2Color.of(c),
            print = print.of(p.prints.size), tilt = tilt.coerceIn(-8, 8),
        )
    }

    companion object {
        val Default = Mascot()

        fun parse(code: String?): Mascot {
            if (code == null || !code.startsWith("v1:")) return Default
            val n = code.removePrefix("v1:").split('.').map { it.toIntOrNull() }
            val d = Default
            fun at(i: Int, fallback: Int) = n.getOrNull(i) ?: fallback
            return Mascot(
                at(0, d.head), at(1, d.ears), at(2, d.skin), at(3, d.eyes), at(4, d.brows), at(5, d.mouth),
                at(6, d.cheeks), at(7, d.hair), at(8, d.hairColor), at(9, d.hat), at(10, d.hatColor), at(11, d.face),
                at(12, d.outfit), at(13, d.outfitColor), at(14, d.outfit2Color), at(15, d.bg), at(16, d.bgColor),
                at(17, d.bg2Color), at(18, d.print), at(19, d.tilt + 8) - 8, at(20, 1) == 1,
            )
        }

        /**
         * A new face that still looks put together: the rarer pieces (hats, face extras, ears)
         * come up less often than not, and the background never takes the outfit's colour.
         */
        fun shuffle(p: MascotParts, r: Random = Random.Default): Mascot {
            val c = p.colors.size
            fun pick(n: Int) = if (n <= 0) 0 else r.nextInt(n)
            fun sometimes(n: Int, chance: Float) = if (r.nextFloat() < chance) pick(n) else 0
            val outfitColor = pick(c)
            var bgColor = pick(c)
            if (bgColor == outfitColor) bgColor = (bgColor + 3) % c
            return Mascot(
                head = pick(p["head"].size), ears = sometimes(p["ears"].size, 0.35f), skin = pick(p.skins.size),
                eyes = pick(p["eyes"].size), brows = pick(p["brows"].size), mouth = pick(p["mouth"].size),
                cheeks = pick(p["cheeks"].size), hair = pick(p["hair"].size), hairColor = pick(c),
                hat = sometimes(p["hat"].size, 0.4f), hatColor = pick(c), face = sometimes(p["face"].size, 0.35f),
                outfit = pick(p["outfit"].size), outfitColor = outfitColor, outfit2Color = pick(c),
                bg = pick(p["bg"].size), bgColor = bgColor, bg2Color = pick(c),
                print = pick(p.prints.size), tilt = r.nextInt(-5, 6), grain = r.nextBoolean(),
            )
        }
    }
}

private object PathCache {
    private val parser = PathParser()
    private val paths = HashMap<String, Path>()
    fun of(d: String): Path = synchronized(this) { paths.getOrPut(d) { parser.parsePathString(d).toPath() } }
}

/** The colours a mascot's roles take, for this theme. */
private class Palette(m: Mascot, private val p: MascotParts, private val inks: Inks) {
    private fun pick(i: Int): Color {
        val v = p.colors.getOrNull(i)?.second ?: return inks.text
        return when (v) {
            "theme:a" -> inks.a
            "theme:b" -> inks.b
            "theme:text" -> inks.text
            "theme:raised" -> inks.raised
            else -> MascotParts.hexColor(v)
        }
    }
    private fun shade(c: Color) = lerp(c, Color.Black, 0.16f)
    private val skin = p.skins.getOrNull(m.skin)?.second ?: Color(0xFFF1D9C0)
    private val hat = pick(m.hatColor)
    private val outfit = pick(m.outfitColor)
    private val roles: Map<String, Color> = mapOf(
        "skin" to skin, "skinShade" to shade(skin),
        // Features in the ink that reads on that skin.
        "ink" to if (skin.luminance() > 0.33f) Color(0xFF1C1C1F) else Color(0xFFF7F4EE),
        "paper" to Color(0xFFF7F4EE),
        "a" to inks.a, "b" to inks.b,
        "hair" to pick(m.hairColor), "hat" to hat, "hatShade" to shade(hat),
        "outfit" to outfit, "outfitShade" to shade(outfit), "outfit2" to pick(m.outfit2Color),
        "bg" to pick(m.bgColor), "bg2" to pick(m.bg2Color),
    )
    operator fun get(role: String?): Color = roles[role] ?: Color.Magenta
}

/**
 * Draws [mascot] into this scope, scaled to fill it. [view] is the part of the 100 × 100 box to
 * show (a close-up for face parts); [circle] cuts it round, as an avatar.
 */
fun DrawScope.drawMascot(mascot: Mascot, parts: MascotParts, inks: Inks, view: Rect = Rect(0f, 0f, 100f, 100f), circle: Boolean = false) {
    val m = mascot.fit(parts)
    val pal = Palette(m, parts, inks)
    val k = size.minDimension / view.width
    val round = Path().apply { addOval(Rect(Offset.Zero, size)) }
    val body: () -> Unit = {
        withTransform({ translate(-view.left * k, -view.top * k); scale(k, k, Offset.Zero) }) {
            // The background, square to the frame; the figure leans on it.
            parts["bg"].getOrNull(m.bg)?.layers?.forEach { drawLayer(it, pal, null) }
            val figure: DrawScope.(Color?) -> Unit = { over -> drawFigure(m, parts, pal, over) }
            rotate(m.tilt.toFloat(), Offset(50f, 70f)) {
                val print = m.print
                // Riso: the second ink's plate, a hair out of register behind the first.
                if (print == 2 || print == 3) translate(-2.2f, 1.4f) { figure(inks.b.copy(alpha = 0.75f)) }
                // Paper cut: each piece lifts off the page and casts a soft edge.
                if (print == 1 || print == 3) translate(1.6f, 2.2f) { figure(Color.Black.copy(alpha = 0.24f)) }
                figure(null)
            }
            if (m.grain) grain(pal["ink"])
        }
    }
    if (circle) clipPath(round) { body() } else body()
}

private fun DrawScope.drawFigure(m: Mascot, p: MascotParts, pal: Palette, over: Color?) {
    val hair = p["hair"].getOrNull(m.hair)
    val outfit = p["outfit"].getOrNull(m.outfit)
    hair?.back?.forEach { drawLayer(it, pal, over) }
    p["ears"].getOrNull(m.ears)?.layers?.forEach { drawLayer(it, pal, over) }
    drawLayer(Neck, pal, over)
    outfit?.layers?.let { layers ->
        val base = layers.firstOrNull { it.base }?.d?.let(PathCache::of)
        layers.forEach { l -> if (l.clip && base != null) clipPath(base) { drawLayer(l, pal, over) } else drawLayer(l, pal, over) }
    }
    p["head"].getOrNull(m.head)?.layers?.forEach { drawLayer(it, pal, over) }
    if (over == null) {
        for (kind in listOf("cheeks" to m.cheeks, "eyes" to m.eyes, "brows" to m.brows, "mouth" to m.mouth, "face" to m.face)) {
            p[kind.first].getOrNull(kind.second)?.layers?.forEach { drawLayer(it, pal, null) }
        }
    }
    hair?.front?.forEach { drawLayer(it, pal, over) }
    p["hat"].getOrNull(m.hat)?.layers?.forEach { drawLayer(it, pal, over) }
}

private val Neck = MascotLayer("M44 58h12v16h-12Z", "skinShade", null, 0f, 1f, false, false, null)

private fun DrawScope.drawLayer(l: MascotLayer, pal: Palette, over: Color?) {
    l.dots?.let { role ->
        if (over != null) return
        val c = pal[role].copy(alpha = l.alpha)
        var row = 0
        var y = 3f
        while (y < 100f) {
            var x = if (row % 2 == 0) 3f else 6f
            while (x < 100f) { drawCircle(c, 0.9f, Offset(x, y)); x += 6f }
            y += 5.2f; row++
        }
        return
    }
    val d = l.d ?: return
    val path = PathCache.of(d)
    if (l.fill != null) {
        val c = over ?: pal[l.fill].copy(alpha = l.alpha)
        drawPath(path, c)
    }
    if (l.stroke != null) {
        val c = over ?: pal[l.stroke].copy(alpha = l.alpha)
        drawPath(path, c, style = Stroke(l.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** A fixed speckle, so the print has a tooth; the same on every draw. */
private fun DrawScope.grain(ink: Color) {
    val r = Random(7)
    val c = ink.copy(alpha = 0.13f)
    repeat(140) { drawCircle(c, 0.25f + r.nextFloat() * 0.35f, Offset(r.nextFloat() * 100f, r.nextFloat() * 100f), blendMode = BlendMode.SrcOver) }
}

/** The mascot in a box, round when [circle]. */
@Composable
fun MascotView(mascot: Mascot, modifier: Modifier = Modifier, circle: Boolean = false, view: Rect = Rect(0f, 0f, 100f, 100f)) {
    val parts = rememberMascotParts()
    val inks = LocalInks.current
    Canvas(modifier) { drawMascot(mascot, parts, inks, view, circle) }
}

/** Head and shoulders, for a small round avatar and the head and print thumbnails. */
val BustView = Rect(12f, 6f, 88f, 82f)

/** The close-up for a face part's thumbnails. */
val FaceView = Rect(24f, 18f, 76f, 70f)


/** You, as a round mascot that opens [onClick]; it sinks a touch under the finger. */
@Composable
fun MascotAvatar(code: String, size: Dp, description: String = "You and settings", onClick: () -> Unit) {
    val inks = LocalInks.current
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateFloatAsState(if (pressed && motion) 0.9f else 1f, label = "sink")
    val mascot = remember(code) { Mascot.parse(code) }
    MascotView(
        mascot,
        Modifier
            .size(size)
            .graphicsLayer { scaleX = sink; scaleY = sink }
            .border(1.dp, inks.rule, CircleShape)
            .feltClickable(interaction, null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        circle = true,
        view = BustView,
    )
}
