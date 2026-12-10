package me.larpvit.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.larpvit.data.Correction
import me.larpvit.data.CorrectionState
import me.larpvit.data.Snapshot
import me.larpvit.data.correctionsMessage
import me.larpvit.data.isLabType
import me.larpvit.data.key
import me.larpvit.data.stateIn
import me.larpvit.data.vtopDate
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import me.larpvit.design.Caption
import me.larpvit.design.HeavyRule
import me.larpvit.design.InkButton
import me.larpvit.design.Mono
import me.larpvit.design.RuledRow
import me.larpvit.design.Words
import me.larpvit.vtop.AttendanceDay
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Days VTOP has you absent for that you attended or were on duty for: mark them from your
 * absences and your percentages count them straight away, here on the phone. Send the open
 * ones to your faculty, and see them settle as VTOP catches up.
 */
@Composable
internal fun CorrectionsScreen(route: Route) {
    val repo = LocalRepo.current
    val inks = me.larpvit.design.LocalInks.current
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    RouteScreen(route, "Marked wrong") {
        val s = state.snapshot
        if (s == null) {
            Words("Shows after the first sync.", color = inks.muted)
            return@RouteScreen
        }
        val flagged = state.corrections
        val byState = flagged.groupBy { it.stateIn(s) }
        val waiting = byState[CorrectionState.Waiting].orEmpty()

        if (waiting.isNotEmpty()) {
            me.larpvit.design.AccentBlock(Modifier.fillMaxWidth(), description = "${waiting.size} waiting on VTOP, already counted in your attendance") {
                me.larpvit.design.Figure("${waiting.size}", 34.sp, color = inks.on)
                Spacer(Modifier.height(4.dp))
                Mono("Waiting on VTOP · counted in", color = inks.on)
            }
            Spacer(Modifier.height(8.dp))
            InkButton("Send to faculty", { shareText(context, "Attendance corrections", correctionsMessage(flagged, s, repo.vtopCourses().toMap())) }, fillWidth = true, raised = true, modifier = Modifier.fillMaxWidth())
        }

        val done = byState[CorrectionState.Fixed].orEmpty() + byState[CorrectionState.Gone].orEmpty()
        if (done.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Mono("Settled")
            HeavyRule(Modifier.padding(top = 4.dp))
            done.forEach { c ->
                RuledRow(padding = 10.dp, onClick = { repo.toggleCorrection(c.course, c.date, c.slot, c.onDuty) }, description = "${courseLabel(s, c.course)}, ${dayLabel(c.date)}. Clear") {
                    Column(Modifier.weight(1f)) {
                        Words(courseLabel(s, c.course), size = 14.sp, bold = true, maxLines = 1)
                        Caption(dayLabel(c.date) + " · " + if (c.stateIn(s) == CorrectionState.Fixed) "fixed" else "gone from VTOP", maxLines = 1)
                    }
                    me.larpvit.design.IconGlyph(me.larpvit.design.RisoIcon.Close, inks.muted, Modifier.size(18.dp))
                }
            }
        }

        val rows = s.attendance.filter { r -> s.history[r.key].orEmpty().any { it.status == AttendanceDay.Status.Absent } }
        Spacer(Modifier.height(18.dp))
        Mono("Absent on VTOP")
        HeavyRule(Modifier.padding(top = 4.dp))
        if (rows.isEmpty()) {
            Spacer(Modifier.height(14.dp))
            Words(if (s.history.isEmpty()) "Shows after the next sync." else "Nothing absent.", color = inks.muted)
            return@RouteScreen
        }
        rows.forEach { row ->
            val absent = s.history[row.key].orEmpty().filter { it.status == AttendanceDay.Status.Absent }.sortedByDescending { vtopDate(it.date) }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Words(row.courseName, Modifier.weight(1f), size = 16.sp, bold = true, maxLines = 1)
                Mono(if (isLabType(row.classType)) "Lab" else "Theory")
            }
            absent.forEach { d ->
                val mark = flagged.firstOrNull { it.course == row.key && it.date == d.date && it.slot == d.slot }
                RuledRow(padding = 8.dp) {
                    Column(Modifier.weight(1f)) {
                        Words(dayLabel(d.date), size = 14.sp, bold = mark != null)
                        Mono(d.slot)
                    }
                    listOf(false to "Was there", true to "OD").forEach { (od, label) ->
                        val on = mark != null && mark.onDuty == od
                        Spacer(Modifier.width(6.dp))
                        SmallChip(if (on) "✓ $label" else label, on, description = "$label, ${dayLabel(d.date)}") {
                            // Switching between the two replaces the mark; tapping the marked one clears it.
                            if (mark != null) repo.toggleCorrection(row.key, d.date, d.slot, mark.onDuty)
                            if (!on) repo.toggleCorrection(row.key, d.date, d.slot, od)
                        }
                    }
                }
            }
        }
    }
}

/** "Problem Solving using Python · Lab", or the key's code if the course has gone. */
private fun courseLabel(s: Snapshot, key: String): String =
    s.attendance.firstOrNull { it.key == key }?.let { "${it.courseName} · ${if (isLabType(it.classType)) "Lab" else "Theory"}" } ?: key.substringBefore('|')

/** "22-Oct-2026" → "Thu 22 Oct". */
internal fun dayLabel(text: String): String =
    vtopDate(text)?.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)) ?: text

/** Hands [text] to the share menu (email, WhatsApp, notes). */
internal fun shareText(context: Context, title: String, text: String) {
    if (text.isBlank()) return
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
