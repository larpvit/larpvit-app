package me.larpvit.widget

import android.content.Context
import android.content.res.Configuration
import androidx.glance.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Alignment
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.ColorFilter
import androidx.glance.text.FontFamily
import android.content.Intent
import me.larpvit.R
import me.larpvit.ui.Capture
import me.larpvit.ui.chipCode
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import me.larpvit.LarpApp
import me.larpvit.MainActivity
import me.larpvit.data.UiState
import me.larpvit.data.atRisk
import me.larpvit.data.clock
import me.larpvit.data.hint
import me.larpvit.data.overallPercent
import me.larpvit.data.percent
import me.larpvit.data.shown
import me.larpvit.data.planFor
import me.larpvit.data.remainingFor
import me.larpvit.data.vtopDate
import me.larpvit.data.weekOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

/**
 * Home-screen widget: the class on now (or next) with its time big, what follows, and Snap:
 * the camera straight into that class. Redrawn after every sync and every 30 minutes.
 */
class NowWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = (context.applicationContext as LarpApp).repo.state.value
        provideContent { Content(state, LocalDateTime.now()) }
    }

    companion object {
        /** Redraws every placed widget, both kinds; safe to call from anywhere. */
        fun refresh(context: Context) {
            CoroutineScope(Dispatchers.Default).launch {
                runCatching { NowWidget().updateAll(context.applicationContext) }
                runCatching { AttendanceWidget().updateAll(context.applicationContext) }
            }
        }
    }
}

class NowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowWidget()
}

@Composable
private fun Content(s: UiState, now: LocalDateTime) {
    val context = LocalContext.current
    val systemNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val inks = s.look.inks(s.theme == 2 || (s.theme == 0 && systemNight))
    val snap = s.snapshot
    val plan = snap?.let { planFor(weekOf(it), now, it.calendar) }
    val slot = plan?.now ?: plan?.next
    Row(
        GlanceModifier
            .fillMaxSize()
            .cornerRadius(22.dp)
            .background(inks.paper)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(GlanceModifier.defaultWeight().fillMaxHeight().clickable(actionStartActivity<MainActivity>()), verticalAlignment = Alignment.CenterVertically) {
            when {
                !s.signedIn -> Text("larpVIT", style = style(inks.text, 22.sp, bold = true))
                snap == null || plan == null -> Text("…", style = style(inks.muted, 22.sp, bold = true))
                slot == null -> {
                    Text("FREE", style = mono(inks.a))
                    Text(footer(s, now), style = style(inks.text, 13.sp, bold = true), maxLines = 2)
                }
                else -> {
                    val m = slot.meeting
                    val day = when {
                        plan.now != null -> "NOW"
                        plan.nextInDays == 0 -> "NEXT"
                        plan.nextInDays == 1 -> "TOMORROW"
                        else -> (plan.nextDate?.dayOfWeek ?: DayOfWeek.of(m.day)).getDisplayName(JavaTextStyle.SHORT, Locale.ENGLISH).uppercase()
                    }
                    Text(listOf(day, slot.course.venue).filter { it.isNotBlank() }.joinToString(" · "), style = mono(inks.a), maxLines = 1)
                    Spacer(GlanceModifier.height(4.dp))
                    Text(clock(m.start), style = style(inks.text, 32.sp, bold = true), maxLines = 1)
                    Text(slot.course.courseName, style = style(inks.text, 14.sp, bold = true), maxLines = 1)
                    Spacer(GlanceModifier.height(4.dp))
                    // After this one: the class that follows, or how this course stands.
                    val after = plan.next?.takeIf { plan.now != null }
                    val line = after?.let { "NEXT ${clock(it.meeting.start)} ${s.chipCode(snap, it.course.courseCode)}" }
                        ?: slot.attendance?.let { "${it.shown} · ${it.hint(snap.remainingFor(it, now))}" }
                    line?.let {
                        val risky = after == null && slot.attendance?.atRisk == true && !snap.attendanceExempt
                        Text(it, style = mono(if (risky) inks.a else inks.muted), maxLines = 1)
                    }
                }
            }
        }
        Spacer(GlanceModifier.width(10.dp))
        // Snap: the camera, straight into the class on now (or the one just over).
        Column(
            GlanceModifier
                .width(96.dp)
                .fillMaxHeight()
                .cornerRadius(14.dp)
                .background(inks.a)
                .clickable(androidx.glance.appwidget.action.actionStartActivity(Intent(context, MainActivity::class.java).setAction(Capture.Snap).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(ImageProvider(R.drawable.ic_tile_snap), "Snap the board", GlanceModifier.size(28.dp), colorFilter = ColorFilter.tint(ColorProvider(inks.on)))
            Spacer(GlanceModifier.height(6.dp))
            Text("SNAP", style = mono(inks.on))
        }
    }
}

internal fun mono(color: Color) = TextStyle(color = ColorProvider(color), fontSize = 11.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace)

/** The nearest unsubmitted assignment within two weeks, else overall attendance. */
private fun footer(s: UiState, now: LocalDateTime): String {
    val snap = s.snapshot ?: return ""
    val today = now.toLocalDate()
    val due = snap.assignments.flatMap { it.items }
        .filter { it.updated == null }
        .mapNotNull { a -> vtopDate(a.due)?.let { a to it } }
        .filter { (_, d) -> !d.isBefore(today) && d.toEpochDay() - today.toEpochDay() <= 14 }
        .minByOrNull { it.second }
    if (due != null) {
        val days = due.second.toEpochDay() - today.toEpochDay()
        val whenText = when (days) {
            0L -> "today"
            1L -> "tomorrow"
            else -> "in $days days"
        }
        return "Due $whenText · ${due.first.title}"
    }
    val att = snap.attendance
    val risky = if (snap.attendanceExempt) 0 else att.count { it.atRisk }
    return (overallPercent(att)?.let { "$it% overall · " } ?: "") + "$risky at risk"
}

internal fun ago(at: Long): String {
    val min = (System.currentTimeMillis() - at) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 48 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} d ago"
    }
}

internal fun style(color: Color, size: TextUnit, bold: Boolean = false) =
    TextStyle(color = ColorProvider(color), fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
