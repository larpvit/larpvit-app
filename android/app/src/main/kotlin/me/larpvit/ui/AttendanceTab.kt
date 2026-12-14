package me.larpvit.ui

import me.larpvit.data.summary
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.Snapshot
import me.larpvit.data.stateIn
import me.larpvit.data.THRESHOLD
import me.larpvit.data.afterMissing
import me.larpvit.data.atRisk
import me.larpvit.data.belowAfterMissing
import me.larpvit.data.canSkipNow
import me.larpvit.data.hint
import me.larpvit.data.isLabType
import me.larpvit.data.key
import me.larpvit.data.percent
import me.larpvit.data.spoken
import me.larpvit.data.shown
import me.larpvit.data.recoveryDate
import me.larpvit.data.remainingFor
import me.larpvit.data.remarkFor
import me.larpvit.design.AttendanceStrip
import me.larpvit.design.Caption
import me.larpvit.design.Figure
import me.larpvit.design.HalftoneBar
import me.larpvit.design.HeavyRule
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RuledRow
import me.larpvit.design.Segments
import me.larpvit.design.Tile
import me.larpvit.design.Words
import me.larpvit.design.rememberHaptics
import me.larpvit.vtop.AttendanceDay
import me.larpvit.vtop.AttendanceRow

/**
 * Attendance by course, worst first. Tap a course to open it: the bar against
 * the 75 line, what to do, the last twelve classes (a missed one is a hollow square), and
 * what missing the next few would leave you on.
 */
@Composable
internal fun AttendanceTab(snapshot: Snapshot) {
    val repo = LocalRepo.current
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    val exempt = snapshot.attendanceExempt
    val all = snapshot.attendance.sortedBy { it.percent }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val rows = when (filter) {
        1 -> all.filter { !isLabType(it.classType) }
        2 -> all.filter { isLabType(it.classType) }
        else -> all
    }
    val focus by repo.attendanceFocus.collectAsState()
    var open by rememberSaveable { mutableStateOf(all.firstOrNull { it.atRisk && !exempt }?.key) }
    LaunchedEffect(focus) {
        focus?.let {
            open = it
            filter = 0
            repo.attendanceFocus.value = null
        }
    }
    val under = all.count { it.atRisk }
    val now = currentMinute()
    val ui by repo.state.collectAsState()
    // Classes you marked as attended or on duty that VTOP hasn't fixed yet: already counted in.
    val marked = remember(ui.corrections, snapshot) { ui.corrections.filter { it.stateIn(snapshot) == me.larpvit.data.CorrectionState.Waiting } }

    TabColumn {
        TabTitle("Attendance")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            Mono("${all.size} courses · ")
            when {
                exempt -> Mono("CGPA 9+ · 75 rule off")
                under > 0 -> Mono("$under under 75", color = inks.a)
                else -> Mono("all over 75")
            }
            Mono(" · worst first")
        }
        Spacer(Modifier.height(14.dp))
        Segments(listOf("All", "Theory", "Lab"), filter, { filter = it })
        Spacer(Modifier.height(14.dp))
        HeavyRule()
        if (rows.isEmpty()) {
            Spacer(Modifier.height(16.dp))
            Words(if (all.isEmpty()) "Nothing from VTOP for ${snapshot.semester.name} yet." else "None here.", color = inks.muted)
        }
        rows.forEach { row ->
            val isOpen = open == row.key
            CourseIndexRow(
                row, isOpen, exempt,
                recovery = remember(snapshot, row, now) { snapshot.recoveryDate(row, now)?.format(DayLong) },
                remaining = remember(snapshot, row, now) { snapshot.remainingFor(row, now) },
                history = snapshot.history[row.key].orEmpty(),
                remark = snapshot.feeds.remarkFor(row)?.takeIf { it.remark.isNotBlank() }?.let { it.remark to it.serious },
                marked = marked.filter { it.course == row.key }.map { it.date + "|" + it.slot }.toSet(),
            ) {
                haptics.tick()
                open = if (isOpen) null else row.key
            }
        }
    }
}

@Composable
private fun CourseIndexRow(
    row: AttendanceRow,
    open: Boolean,
    exempt: Boolean,
    recovery: String?,
    remaining: Int?,
    history: List<AttendanceDay>,
    remark: Pair<String, Boolean>?,
    marked: Set<String> = emptySet(),
    onToggle: () -> Unit,
) {
    val inks = LocalInks.current
    val nav = LocalNav.current
    val risky = row.atRisk && !exempt
    val advice = if (exempt) "Exempt from the 75% rule" else row.hint(remaining)
    val kind = if (isLabType(row.classType)) "Lab" else "Theory"
    var renaming by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (renaming) RenameSheet(row.courseCode) { renaming = false }
    Column(Modifier.fillMaxWidth().animateContentSize(spring(dampingRatio = 0.9f, stiffness = 420f))) {
        RuledRow(
            onClick = onToggle,
            onLongClick = { renaming = true },
            description = "${row.courseName}, $kind, ${row.spoken}, ${row.attended} of ${row.total}" + (if (marked.isNotEmpty()) ", counting ${marked.size} you marked" else "") + ". $advice. ${if (open) "Close" else "Open"}.",
        ) {
            Column(Modifier.weight(1f)) {
                Words(row.courseName, size = 16.sp, bold = true, maxLines = 2)
                Spacer(Modifier.height(2.dp))
                Caption(
                    "$kind · " + when {
                        open -> "${row.attended} of ${row.total}"
                        exempt -> "Exempt"
                        else -> row.summary(remaining)
                    } + if (marked.isNotEmpty()) " · +${marked.size} marked" else "",
                    maxLines = 2,
                )
                if (!open) {
                    Spacer(Modifier.height(6.dp))
                    HalftoneBar(if (row.total == 0) 0f else row.attended.toFloat() / row.total,
                        Modifier.fillMaxWidth(0.85f), height = 5.dp, threshold = THRESHOLD.toFloat(), atRisk = risky)
                }
            }
            Figure("${row.shown}", if (open) 36.sp else 30.sp, color = if (risky) inks.a else inks.text)
        }
        if (open) {
            Column(Modifier.padding(start = 0.dp, top = 12.dp, bottom = 14.dp)) {
                HalftoneBar(if (row.total == 0) 0f else row.attended.toFloat() / row.total, threshold = THRESHOLD.toFloat(), atRisk = risky)
                Mono("75 line", Modifier.fillMaxWidth().padding(top = 2.dp), align = TextAlign.End)
                Spacer(Modifier.height(10.dp))
                Words(advice.replaceFirstChar { it.uppercase() } + ".", size = 15.sp, bold = true)
                recovery?.let { Words("Earliest 75% · $it if you attend every class", size = 15.sp) }
                LinkRow("Course overview", row.courseCode) { nav.go(Route.Overview(row.courseCode)) }
                if (remark != null && !(marked.isNotEmpty() && !risky)) {
                    Spacer(Modifier.height(6.dp))
                    Words("VTOP: ${remark.first}", size = 13.sp, bold = remark.second, color = if (remark.second) inks.a else inks.muted)
                }
                val recent = history.filter { it.status != AttendanceDay.Status.Other }.takeLast(12)
                if (recent.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Mono("Last ${recent.size} classes")
                    Spacer(Modifier.height(6.dp))
                    AttendanceStrip(recent.map { it.status != AttendanceDay.Status.Absent || (it.date + "|" + it.slot) in marked })
                }
                Spacer(Modifier.height(14.dp))
                var calculating by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                if (calculating) AttendanceCalculator(row) { calculating = false }
                Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    InkButton("Plan a leave", { nav.go(Route.LeavePlanner) }, Modifier.weight(1f).fillMaxHeight(), fillWidth = true, raised = true)
                    InkButton("Marked wrong?", { nav.go(Route.Corrections) }, Modifier.weight(1f).fillMaxHeight(), fillWidth = true, quiet = true)
                    InkButton("Calculator", { calculating = true }, Modifier.weight(1f).fillMaxHeight(), fillWidth = true, quiet = true)
                }
            }
        }
    }
}
