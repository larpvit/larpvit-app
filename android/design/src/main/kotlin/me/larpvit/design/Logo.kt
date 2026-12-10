package me.larpvit.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The mark: paper cut. Three strips laid by hand, a little off square, make an L: a tall
 * one in the text ink, a foot in the accent, a square of the second ink at the top right, on a raised
 * ground with paper dots and grain. Drawn in a 96-unit box with 22-unit corners; it takes
 * your accent. The launcher icons and the desktop icon are made from the same numbers.
 */
@Composable
fun Logo(modifier: Modifier = Modifier, size: Dp = 44.dp, description: String? = "larpVIT") {
    val inks = LocalInks.current
    Canvas(modifier.size(size).semantics { if (description != null) contentDescription = description }) {
        scale(this.size.minDimension / 96f, pivot = Offset.Zero) {
            drawPaperCut(inks.raised, inks.paper, inks.text, inks.a, inks.second, fine = size >= 32.dp)
        }
    }
}

/** The mark in 96 units. [fine] adds the dots and grain, which only show at some size. */
fun DrawScope.drawPaperCut(ground: Color, paper: Color, text: Color, accent: Color, blue: Color, fine: Boolean = true) {
    val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, 96f, 96f, CornerRadius(22f))) }
    clipPath(clip) {
        drawRect(ground, size = Size(96f, 96f))
        if (fine) halftone(paper, step = 6f, r = 0.55f) { _, _ -> true }
        rotate(-4f, Offset(33f, 43f)) { drawRect(text, Offset(22f, 10f), Size(22f, 66f)) }
        rotate(3f, Offset(52f, 71f)) { drawRect(accent, Offset(24f, 60f), Size(56f, 22f)) }
        rotate(9f, Offset(63f, 29f)) { drawRect(blue, Offset(50f, 16f), Size(26f, 26f)) }
        if (fine) {
            halftone(paper, step = 4f, r = 0.9f) { x, y -> x > 50 && x < 76 && y > 16 && y < 42 }
            for (i in Grain.indices step 3) drawCircle(paper.copy(alpha = paper.alpha * 0.4f), Grain[i + 2], Offset(Grain[i], Grain[i + 1]))
        }
    }
}

/** A staggered dot grid, as the logo generator laid it: every other row shifted half a step. */
private inline fun DrawScope.halftone(color: Color, step: Float, r: Float, inside: (Float, Float) -> Boolean) {
    var y = step / 2
    while (y < 96f) {
        var x = step / 2 + ((y / step).roundToInt() % 2) * step / 2
        while (x < 96f) {
            if (inside(x, y)) drawCircle(color, r, Offset(x, y))
            x += step
        }
        y += step
    }
}

/** Grain specks: x, y, radius, from the same seeded generator as the logo ideas. */
private val Grain = floatArrayOf(77.1f, 38.1f, 0.4f, 20.2f, 7.5f, 0.4f, 53.4f, 65.6f, 0.4f, 18f, 74.9f, 0.8f, 28.6f, 22.8f, 0.3f, 68.1f, 90.7f, 0.4f, 46.5f, 31.5f, 0.6f, 17f, 58.6f, 0.6f, 17.7f, 59.1f, 0.7f, 51.1f, 55.5f, 0.5f, 80.3f, 16.6f, 0.7f, 32.1f, 8.1f, 0.7f, 31.2f, 13.9f, 0.3f, 4.3f, 28.5f, 0.6f, 50.7f, 30.5f, 0.4f, 62.5f, 72.5f, 0.5f, 53.3f, 40.1f, 0.8f, 23.3f, 18f, 0.7f, 56.7f, 59.9f, 0.6f, 48.2f, 42f, 0.6f, 5.7f, 53.2f, 0.6f, 27.6f, 20.2f, 0.7f, 68.7f, 19f, 0.8f, 38f, 51.9f, 0.7f, 13.6f, 21.5f, 0.5f, 11.5f, 8f, 0.5f, 20.2f, 55.1f, 0.6f, 67.9f, 51.8f, 0.7f, 34.2f, 28.8f, 0.6f, 26.5f, 44.9f, 0.8f, 89.7f, 44.7f, 0.4f, 79f, 54.7f, 0.5f, 50.1f, 66.3f, 0.3f, 91.5f, 64.6f, 0.5f, 9.9f, 6.2f, 0.5f, 25.6f, 24.2f, 0.6f, 53f, 51.3f, 0.6f, 53.7f, 62.4f, 0.4f, 8f, 26.9f, 0.7f, 40.5f, 77.2f, 0.5f, 7f, 57.8f, 0.4f, 74.6f, 82.1f, 0.4f, 8.3f, 80.5f, 0.6f, 48.2f, 38.5f, 0.5f, 91.7f, 21.8f, 0.4f, 48.1f, 4.8f, 0.7f, 13.4f, 36.7f, 0.4f, 57.6f, 11.2f, 0.7f, 30.2f, 91.7f, 0.4f, 55.9f, 60.3f, 0.7f, 85f, 22.4f, 0.4f, 58.4f, 50.3f, 0.6f, 29.5f, 24.3f, 0.4f, 81.1f, 79.9f, 0.4f, 63.9f, 66.7f, 0.5f, 23.3f, 74f, 0.6f, 34.4f, 19.5f, 0.7f, 21.8f, 80f, 0.5f, 62.3f, 69.2f, 0.7f, 65.3f, 85.8f, 0.7f, 47.9f, 53.3f, 0.5f, 62.1f, 44.2f, 0.8f, 65.9f, 63.7f, 0.4f, 78.5f, 85.6f, 0.8f, 58.7f, 9f, 0.6f, 14f, 15.2f, 0.8f, 7.1f, 43.8f, 0.8f, 59.5f, 74.2f, 0.6f, 63.2f, 81.5f, 0.8f, 86.6f, 31.5f, 0.5f, 8.5f, 55.9f, 0.7f, 44.3f, 42.5f, 0.4f, 51.8f, 21.7f, 0.8f, 37.8f, 65.2f, 0.6f, 20.2f, 79.8f, 0.3f, 78.2f, 72.3f, 0.8f, 59.3f, 87.7f, 0.7f, 74.8f, 31.6f, 0.8f, 44.8f, 31.2f, 0.6f, 11.1f, 42.3f, 0.4f, 39.1f, 63.9f, 0.4f, 39.5f, 47.5f, 0.5f, 82.5f, 49.7f, 0.7f, 67.2f, 78.8f, 0.6f, 91.4f, 13.4f, 0.4f, 64.1f, 71.2f, 0.6f, 71.1f, 57.9f, 0.7f, 64.2f, 28.9f, 0.5f, 82.7f, 84.7f, 0.3f, 84.3f, 26.3f, 0.7f, 38.4f, 76.4f, 0.6f, 35.5f, 79.9f, 0.5f, 17.5f, 53.1f, 0.5f, 88.5f, 82.6f, 0.6f, 84.1f, 53f, 0.7f, 12.3f, 91.3f, 0.7f, 54.6f, 6.3f, 0.7f, 70.6f, 34.4f, 0.7f, 18f, 55.3f, 0.6f, 16.4f, 38.4f, 0.7f, 72.2f, 54.7f, 0.4f, 82.3f, 30.4f, 0.6f, 85.9f, 4.3f, 0.3f, 55.1f, 34.9f, 0.5f, 61.8f, 76.8f, 0.5f, 34.4f, 56.3f, 0.3f, 19.8f, 61.1f, 0.3f, 29.5f, 42.8f, 0.4f, 46.3f, 37.4f, 0.8f, 53.1f, 50.9f, 0.4f, 49.6f, 26.3f, 0.7f, 24.2f, 70.6f, 0.4f, 7.5f, 83.2f, 0.4f, 48.7f, 58.9f, 0.6f, 48.7f, 43.1f, 0.5f, 12.8f, 45.8f, 0.8f, 46.6f, 38f, 0.6f, 53.6f, 39.3f, 0.3f, 52.3f, 40.3f, 0.3f, 9.5f, 51.4f, 0.8f, 70.1f, 55.6f, 0.7f, 36.3f, 62.3f, 0.5f, 54.5f, 38.2f, 0.5f, 78.5f, 43f, 0.6f, 60f, 88.7f, 0.5f, 14.5f, 40.7f, 0.8f, 31.8f, 7.3f, 0.3f, 27.4f, 35.9f, 0.5f, 28.6f, 77.7f, 0.5f, 89.6f, 36.9f, 0.3f, 39.9f, 19.3f, 0.4f, 27.3f, 68.5f, 0.7f, 11.3f, 47.3f, 0.6f, 78.4f, 17.8f, 0.4f, 9f, 67.6f, 0.5f, 27.8f, 39.2f, 0.7f, 7.4f, 28.7f, 0.3f, 37.1f, 13.8f, 0.6f, 31.1f, 8.8f, 0.7f, 56.3f, 82.1f, 0.6f)
