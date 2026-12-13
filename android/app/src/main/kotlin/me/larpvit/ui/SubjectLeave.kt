package me.larpvit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import me.larpvit.data.*
import me.larpvit.design.*
import java.time.LocalDate
import java.time.LocalDateTime

/** Save only date strings and date|course exceptions across rotation. */
internal class SubjectLeave {
    var subject by mutableStateOf("")
    var picks by mutableStateOf(emptyList<String>())
    val common get() = picks.filterNot { '|' in it }.map(LocalDate::parse).toSet()
    val exceptions get() = picks.filter { '|' in it }.groupBy(
        { it.substringAfter('|') }, { LocalDate.parse(it.substringBefore('|')) }
    ).mapValues { it.value.toSet() }
    val days get() = picks.map { LocalDate.parse(it.substringBefore('|')) }.toSet()
    fun selected(d: LocalDate) = (d.toString() in picks) xor (subject.isNotEmpty() && "${d}|${subject}" in picks)
    fun toggle(d: LocalDate) {
        if (subject.isEmpty()) {
            val on = selected(d)
            val rest = picks.filterNot { it.substringBefore('|') == d.toString() }
            picks = if (on) rest else rest + d.toString()
        } else {
            val id = "${d}|${subject}"
            picks = if (id in picks) picks - id else picks + id
        }
    }
    fun clear() { picks = emptyList(); subject = "" }
}

@Composable
internal fun rememberSubjectLeave(): SubjectLeave = rememberSaveable(
    saver = androidx.compose.runtime.saveable.listSaver<SubjectLeave, String>(
        save = { listOf(it.subject) + it.picks },
        restore = { SubjectLeave().apply { subject = it.first(); picks = it.drop(1) } }
    )
) { SubjectLeave() }

@Composable
internal fun SubjectLeave.selector(snapshot: Snapshot, now: LocalDateTime): (LocalDate) -> Boolean {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val week = remember(snapshot) { weekOf(snapshot) }
    val cal = remember(snapshot) { snapshot.effectiveCalendar() }
    val row = snapshot.attendance.find { it.key == subject }
    val meetings = remember(snapshot, row) { row?.let { snapshot.meetingsFor(it, week) }.orEmpty() }
    val end = row?.let { cal?.endFor(isLabType(it.classType)) }
    val label = { r: me.larpvit.vtop.AttendanceRow ->
        r.courseName + if (isLabType(r.classType)) " · Lab" else " · Theory"
    }
    InkButton(row?.let(label) ?: "All subjects", { choosing = true }, fillWidth = true, quiet = true)
    InkText(when {
        row == null -> "Choose a subject for exceptions. Changing a whole day resets its exceptions."
        meetings.isEmpty() -> "No timetable slots for this subject."
        else -> "Tap a class day to skip it. Tap a highlighted day to attend instead."
    }, style = RisoType.small)
    if (choosing) PaperSheet({ choosing = false }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GroupLabel("Plan leave for")
            InkButton("All subjects", { subject = ""; choosing = false }, fillWidth = true, quiet = true)
            snapshot.attendance.forEach { r ->
                InkButton(label(r), { subject = r.key; choosing = false }, fillWidth = true, quiet = true)
            }
        }
    }
    return { day -> row == null || (end == null || day <= end) && countOn(meetings, cal, day, now) > 0 }
}
