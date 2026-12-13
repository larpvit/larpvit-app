package me.larpvit.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * A tiled dot brush: one antialiased dot per [cell], repeated both ways. [dotRatio] is the
 * dot's radius over the cell (1.1 / 5 on the accent, 1.05 / 5 in blue).
 */
@Composable
fun rememberHalftoneBrush(color: Color, cell: Dp = 5.dp, dotRatio: Float = 0.21f): ShaderBrush {
    val cellPx = with(LocalDensity.current) { cell.toPx().roundToInt().coerceAtLeast(2) }
    return remember(color, cellPx, dotRatio) { halftoneBrush(color, cellPx, dotRatio) }
}

fun halftoneBrush(color: Color, cellPx: Int, dotRatio: Float): ShaderBrush {
    val tile = ImageBitmap(cellPx, cellPx)
    val paint = Paint().apply {
        this.color = color
        isAntiAlias = true
    }
    Canvas(tile).drawCircle(Offset(cellPx / 2f, cellPx / 2f), cellPx * dotRatio, paint)
    return ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

/** Fills the element with dots. Only where no text sits; nothing with higher contrast. */
@Composable
fun Modifier.halftone(color: Color = LocalInks.current.second, cell: Dp = 5.dp, alpha: Float = 1f): Modifier {
    if (!LocalInks.current.dots) return this
    val brush = rememberHalftoneBrush(color, cell)
    return drawBehind { drawRect(brush, alpha = alpha) }
}

/**
 * A bar against a line (attendance against 75): a 12 dp track, filled in the text ink, or
 * the accent when under the line; what's left is blue dots; a 2 dp tick marks [threshold]
 * and stands proud of the bar. The fill springs to new values.
 */
@Composable
fun HalftoneBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    threshold: Float? = null,
    atRisk: Boolean = threshold != null && fraction < threshold,
    height: Dp = 12.dp,
) {
    val inks = LocalInks.current
    val motion = rememberMotionEnabled()
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), if (motion) RisoMotion.quick() else snap(), label = "bar")
    val dots = rememberHalftoneBrush(inks.second, cell = 5.dp, dotRatio = 0.21f)
    val showDots = inks.dots
    Box(
        modifier
            .fillMaxWidth()
            .height(height + 4.dp)
            .drawBehind {
                val top = 2.dp.toPx()
                val h = (size.height - 2 * top).coerceAtLeast(0f)
                val fill = size.width * shown
                drawRect(inks.surface, Offset(0f, top), Size(size.width, h))
                drawRect(if (atRisk) inks.a else inks.text, Offset(0f, top), Size(fill, h))
                if (showDots) drawRect(dots, Offset(fill, top), Size(size.width - fill, h), alpha = 0.5f)
                if (threshold != null) {
                    val x = size.width * threshold
                    drawRect(inks.text, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
                }
            },
    )
}
