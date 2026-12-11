package me.larpvit.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.larpvit.design.Inks
import me.larpvit.design.LocalInks

/**
 * How a kind of place prints: its own shape and its own ink, and the inks differ in lightness
 * too, so kinds stay apart in sunlight and for colour-blind eyes. The accent is kept for where
 * you're going.
 */
enum class Mark { Block, Hostel, Food, Service, Gate, Green, Plain }

fun markOf(cat: String): Mark = when (cat) {
    "academic", "lecture", "admin", "library", "prp" -> Mark.Block
    "hostel" -> Mark.Hostel
    "mess", "canteen", "shop", "vending" -> Mark.Food
    "atm", "bank", "print", "laundry", "health", "toilet", "worship", "water" -> Mark.Service
    "gate", "transport", "subway" -> Mark.Gate
    "sports", "green" -> Mark.Green
    else -> Mark.Plain
}

fun Inks.markInk(m: Mark): Color = when (m) {
    // Classes: a grey block, lighter than the ground and clear of the checkbox look.
    Mark.Block -> androidx.compose.ui.graphics.lerp(raised, muted, 0.35f)
    Mark.Hostel -> hostel
    Mark.Food -> food
    Mark.Service -> service
    Mark.Gate -> text
    Mark.Green -> green
    Mark.Plain -> muted
}

/** A map layer: places you can show or hide, under the reason you'd want them. */
data class Layer(val id: String, val name: String, val cats: Set<String>, val on: Boolean = false) {
    val mark: Mark get() = markOf(cats.first())
}

val LayerGroups: List<Pair<String, List<Layer>>> = listOf(
    "Study" to listOf(
        Layer("academic", "Academic", setOf("academic", "lecture", "admin", "library"), on = true),
        Layer("prp", "PRP rooms", setOf("prp")),
    ),
    "Live" to listOf(
        Layer("hostel", "Hostels", setOf("hostel")),
        Layer("mess", "Messes", setOf("mess"), on = true),
        Layer("canteen", "Canteens", setOf("canteen", "shop", "vending"), on = true),
        Layer("laundry", "Laundry", setOf("laundry")),
        Layer("health", "Health", setOf("health", "toilet"), on = true),
        Layer("worship", "Worship", setOf("worship")),
    ),
    "Get around" to listOf(
        Layer("gate", "Gates", setOf("gate"), on = true),
        Layer("transport", "Shuttle", setOf("transport"), on = true),
        Layer("subway", "Subways", setOf("subway"), on = true),
        Layer("atm", "ATMs", setOf("atm", "bank"), on = true),
        Layer("print", "Print", setOf("print"), on = true),
        Layer("cycle", "Bike parking", setOf("cycle")),
        Layer("parking", "Car parking", setOf("parking")),
        Layer("sports", "Sports", setOf("sports", "green")),
    ),
)

val AllLayers: List<Layer> = LayerGroups.flatMap { it.second }

/** The swatch for a kind, drawn the way the map draws its pins: the sheet is also the legend. */
@Composable
fun MarkSwatch(m: Mark, size: Dp = 12.dp) {
    val inks = LocalInks.current
    Canvas(Modifier.size(size)) { drawMark(m, inks.markInk(m), inks.text, Offset(this.size.width / 2, this.size.height / 2), this.size.minDimension / 2) }
}

/** One kind's mark centred on [c] with half-size [r]: square, circle, diamond or triangle. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMark(m: Mark, ink: Color, edge: Color, c: Offset, r: Float) {
    when (m) {
        Mark.Block -> {
            drawRect(ink, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
            drawRect(edge, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(1.2.dp.toPx()))
        }
        Mark.Hostel -> drawRect(ink, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
        Mark.Food, Mark.Green, Mark.Plain -> drawCircle(ink, r, c)
        Mark.Service -> rotate(45f, c) {
            val k = r * 0.78f
            drawRect(ink, Offset(c.x - k, c.y - k), Size(2 * k, 2 * k))
        }
        Mark.Gate -> drawPath(Path().apply { moveTo(c.x, c.y - r); lineTo(c.x + r, c.y + r * 0.8f); lineTo(c.x - r, c.y + r * 0.8f); close() }, ink)
    }
}
