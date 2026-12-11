package me.larpvit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.atRisk
import me.larpvit.data.isLabType
import me.larpvit.data.percent
import me.larpvit.data.spoken
import me.larpvit.data.shown
import me.larpvit.design.Caption
import me.larpvit.design.Figure
import me.larpvit.design.IconBox
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.Words
import me.larpvit.vtop.AttendanceRow
import kotlin.math.cos
import kotlin.math.sin

/**
 * The calculator: add classes you'll attend and classes you'll miss, and the ring shows where
 * the course lands. Attended in the text ink, missed on the grey step, the ones you add in the
 * accent's two shades, with a tick at the 75 line.
 */
@Composable
internal fun AttendanceCalculator(row: AttendanceRow, onDismiss: () -> Unit) {
    val inks = LocalInks.current
    var attend by remember { mutableIntStateOf(0) }
    var miss by remember { mutableIntStateOf(0) }
    val after = row.copy(attended = row.attended + attend, total = row.total + attend + miss)
    val risky = after.atRisk
    val total = after.total.coerceAtLeast(1).toFloat()
    val sweepNow by animateFloatAsState(row.attended / total, spring(dampingRatio = 0.85f, stiffness = 300f), label = "now")
    val sweepAttend by animateFloatAsState(attend / total, spring(dampingRatio = 0.85f, stiffness = 300f), label = "attend")
    val sweepMissNow by animateFloatAsState((row.total - row.attended) / total, spring(dampingRatio = 0.85f, stiffness = 300f), label = "missNow")
    PaperSheet(onDismiss) {
        Mono(if (isLabType(row.classType)) "Calculator · lab" else "Calculator · theory")
        Spacer(Modifier.height(4.dp))
        Words(row.courseName, size = 17.sp, bold = true, maxLines = 2)
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(150.dp).semantics { contentDescription = "${after.spoken}, ${after.attended} of ${after.total}" }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(150.dp)) {
                    val stroke = 22.dp.toPx()
                    val inset = stroke / 2
                    val box = Size(size.width - stroke, size.height - stroke)
                    val at = Offset(inset, inset)
                    fun arc(from: Float, sweep: Float, color: androidx.compose.ui.graphics.Color) {
                        if (sweep > 0.0005f) drawArc(color, -90f + from * 360f, sweep * 360f, false, at, box, style = Stroke(stroke, cap = StrokeCap.Butt))
                    }
                    // The ring's ground is the missing you add, so whatever's left over reads as missed.
                    drawArc(inks.a.copy(alpha = 0.45f), 0f, 360f, false, at, box, style = Stroke(stroke))
                    arc(0f, sweepNow, inks.text)
                    arc(sweepNow, sweepAttend, inks.a)
                    arc(sweepNow + sweepAttend, sweepMissNow, inks.raised)
                    // The 75 line: a tick across the ring.
                    val angle = Math.toRadians((-90.0 + 0.75 * 360.0))
                    val r1 = size.minDimension / 2 - stroke - 3.dp.toPx()
                    val r2 = size.minDimension / 2 + 1.dp.toPx()
                    val c = center
                    drawLine(inks.paper, Offset(c.x + r1 * cos(angle).toFloat(), c.y + r1 * sin(angle).toFloat()), Offset(c.x + r2 * cos(angle).toFloat(), c.y + r2 * sin(angle).toFloat()), 4.dp.toPx())
                    drawLine(inks.text, Offset(c.x + r1 * cos(angle).toFloat(), c.y + r1 * sin(angle).toFloat()), Offset(c.x + r2 * cos(angle).toFloat(), c.y + r2 * sin(angle).toFloat()), 1.5.dp.toPx())
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Figure("${after.shown}", 30.sp, color = if (risky) inks.a else inks.text)
                    Mono("${after.attended}/${after.total}")
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Words(if (risky) "Below the line." else "On the line or above.", size = 15.sp, bold = true, color = if (risky) inks.a else inks.text)
                Spacer(Modifier.height(4.dp))
                Caption("Now ${row.attended} of ${row.total} · ${row.shown}", maxLines = 1)
                Spacer(Modifier.height(10.dp))
                Legend(inks.text, "Attended")
                Legend(inks.a, "You'll attend")
                Legend(inks.raised, "Missed")
                Legend(inks.a.copy(alpha = 0.45f), "You'll miss")
            }
        }
        Spacer(Modifier.height(18.dp))
        Stepper("Attend", attend, { attend = (attend - 1).coerceAtLeast(0) }, { attend = (attend + 1).coerceAtMost(200) })
        Stepper("Miss", miss, { miss = (miss - 1).coerceAtLeast(0) }, { miss = (miss + 1).coerceAtMost(200) })
    }
}

@Composable
private fun Legend(color: androidx.compose.ui.graphics.Color, text: String) {
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp)) { drawRect(color) }
        Spacer(Modifier.width(8.dp))
        Caption(text, maxLines = 1)
    }
}

@Composable
private fun Stepper(label: String, value: Int, onMinus: () -> Unit, onPlus: () -> Unit) {
    val inks = LocalInks.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Words(label, Modifier.weight(1f), size = 16.sp, medium = true)
        IconBox(RisoIcon.Minus, "$label one fewer", onMinus, size = 48.dp, tint = if (value > 0) inks.text else inks.rule)
        Figure("$value", 24.sp, Modifier.width(56.dp), maxLines = 1)
        IconBox(RisoIcon.Plus, "$label one more", onPlus, size = 48.dp)
    }
}
