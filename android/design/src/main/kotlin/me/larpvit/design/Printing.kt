package me.larpvit.design

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * List entrance: the [index]th item rises in after a short stagger. Only on first
 * composition; with less motion it's simply there.
 */
fun Modifier.printIn(index: Int): Modifier = composed {
    val motion = rememberMotionEnabled()
    val t = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!motion) return@LaunchedEffect
        delay(index.coerceIn(0, 10) * 30L)
        t.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 420f))
    }
    graphicsLayer {
        val v = t.value
        alpha = v.coerceIn(0f, 1f)
        translationY = (1f - v) * 10.dp.toPx()
    }
}

/**
 * Haptics through the view, so they follow the phone's own touch-feedback setting, unless
 * you turned them off in the app ([enabled] false).
 */
class Haptics(private val view: View, private val enabled: Boolean? = null) {
    private fun buzz(kind: Int) {
        if (enabled == false) return
        view.performHapticFeedback(kind)
    }

    /** Light: a tab, a chip, a toggle. */
    fun tick() = buzz(if (Build.VERSION.SDK_INT >= 27) HapticFeedbackConstants.KEYBOARD_RELEASE else HapticFeedbackConstants.VIRTUAL_KEY)

    /** Something went through: saved, downloaded, applied. */
    fun confirm() = buzz(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)

    /** VTOP said no, or a check failed. */
    fun reject() = buzz(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)

    /** A weighty press: a long-press that opens editing, a pull that syncs. */
    fun heavy() = buzz(HapticFeedbackConstants.LONG_PRESS)
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    val on = LocalHapticsOn.current
    return remember(view, on) { Haptics(view, on) }
}

/**
 * Pull to sync: an accent rule that grows from the middle as you pull, and while syncing
 * runs a block across the top like a progress bar. [pull] is 0 at rest, 1 at the trigger.
 */
@Composable
fun DrumIndicator(pull: Float, refreshing: Boolean, modifier: Modifier = Modifier) {
    val inks = LocalInks.current
    val motion = rememberMotionEnabled()
    val run = loop(motion && refreshing, 1200, "run")
    val shown = if (refreshing) 1f else pull.coerceIn(0f, 1f)
    if (shown <= 0.01f && !refreshing) return
    Canvas(modifier.fillMaxWidth().height(4.dp)) {
        val h = size.height
        if (refreshing) {
            drawRect(inks.rule, size = Size(size.width, h))
            val seg = size.width * 0.3f
            val x = -seg + (size.width + seg) * (if (motion) run.value else 0.5f)
            drawRect(inks.a, Offset(x, 0f), Size(seg, h))
        } else {
            val w = size.width * shown
            drawRect(if (shown >= 1f) inks.a else inks.text, Offset((size.width - w) / 2, 0f), Size(w, h))
        }
    }
}

/** Loading: tiles where the words will be, with a band of blue dots passing over. */
@Composable
fun LoadingPlate(modifier: Modifier = Modifier, lines: Int = 3) {
    val inks = LocalInks.current
    val motion = rememberMotionEnabled()
    val dots = rememberHalftoneBrush(inks.second, cell = 5.dp, dotRatio = 0.21f)
    val wave = loop(motion, 1100, "wave")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(lines) { i ->
            val width = listOf(1f, 0.72f, 0.86f, 0.6f)[i % 4]
            Box(
                Modifier
                    .fillMaxWidth(width)
                    .height(14.dp)
                    .drawBehind {
                        drawRect(inks.surface)
                        if (!inks.dots) return@drawBehind
                        val phase = (wave.value + i * 0.18f) % 1f
                        val band = size.width * 0.35f
                        drawRect(dots, Offset(-band + (size.width + band) * phase, 0f), Size(band, size.height), alpha = 0.6f)
                    },
            )
        }
    }
}

/** The first sync's stages: done ones ticked in the accent, the one under way pulsing. */
@Composable
fun PrintingSheet(stages: List<String>, current: Int, modifier: Modifier = Modifier) {
    val inks = LocalInks.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        stages.forEachIndexed { i, stage ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    when {
                        i < current -> DoneTick()
                        i == current -> LoadingDot()
                        else -> Canvas(Modifier.size(12.dp)) { drawRect(inks.rule, style = Stroke(1.5.dp.toPx())) }
                    }
                }
                Spacer(Modifier.width(12.dp))
                if (i <= current) {
                    Box(Modifier.printIn(0)) {
                        InkText(stage, style = RisoType.body.copy(fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal))
                    }
                } else {
                    InkText(stage, style = RisoType.body.copy(color = inks.muted))
                }
            }
        }
    }
}

@Composable
private fun DoneTick() {
    val inks = LocalInks.current
    val motion = rememberMotionEnabled()
    val s = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { if (motion) s.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 420f)) }
    Canvas(Modifier.size(18.dp).graphicsLayer { scaleX = s.value; scaleY = s.value }) {
        drawRect(inks.a)
        val p = Path().apply {
            moveTo(size.width * 0.26f, size.height * 0.52f)
            lineTo(size.width * 0.44f, size.height * 0.70f)
            lineTo(size.width * 0.76f, size.height * 0.32f)
        }
        drawPath(p, inks.on, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun LoadingDot() {
    val inks = LocalInks.current
    val pulse = loop(rememberMotionEnabled(), 1040, "dot")
    Canvas(Modifier.size(14.dp)) {
        val p = 0.55f + 0.45f * (1f - kotlin.math.abs(pulse.value * 2f - 1f))
        val side = size.minDimension * p
        drawRect(inks.a, Offset((size.width - side) / 2, (size.height - side) / 2), Size(side, side))
    }
}

/**
 * 0 → 1, over and over, every [millis] while [on]; a still 0.5 otherwise, so nothing
 * redraws with less motion. Read `.value` in a draw step to skip recomposition.
 */
@Composable
fun loop(on: Boolean, millis: Int, label: String): androidx.compose.runtime.State<Float> {
    if (!on) return remember { androidx.compose.runtime.mutableFloatStateOf(0.5f) }
    val t = rememberInfiniteTransition(label = label)
    return t.animateFloat(0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing), RepeatMode.Restart), label = label)
}
