package me.larpvit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.*
import me.larpvit.design.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val dayLabel = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

@Composable
private fun ListTitle(title: String, empty: String?) {
    Spacer(Modifier.height(18.dp))
    Figure(title, 18.sp)
    Spacer(Modifier.height(8.dp))
    if (empty != null) Mono(empty)
}

@Composable
private fun CourseStripe(color: Int?) {
    if (color != null) {
        Box(Modifier.width(38.dp).height(4.dp).background(Color(color), TileShape))
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
internal fun HomeClasses(state: UiState, snapshot: Snapshot, plan: TodayPlan, now: LocalDateTime, hold: () -> Unit) {
    val nav = LocalNav.current
    val inks = LocalInks.current
    val minute = now.hour * 60 + now.minute
    val today = now.toLocalDate()
    val classes = plan.today.filter { it.meeting.end > minute }.map { today to it } +
        listOfNotNull(plan.nextDate?.takeIf { it > today }?.let { date -> plan.next?.let { date to it } })
    ListTitle("Ongoing Classes", if (classes.isEmpty()) "No upcoming classes" else null)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(classes) { _, (date, slot) ->
            val course = slot.course
            val m = slot.meeting
            val live = date == today && m.start <= minute
            val budget = remember(snapshot, slot, now) { snapshot.examBudget(slot, now) }
            val status = when {
                live -> "Ongoing"
                date != today -> date.format(dayLabel)
                slot == plan.next -> "Up next"
                else -> "Later today"
            }
            Tile(Modifier.width(if (isLargeText()) 300.dp else 282.dp),
                fill = if (live) inks.raised else inks.surface,
                onClick = { nav.go(Route.ClassPage(course.courseCode, date.toString(), m.start)) },
                onLongClick = hold) {
                CourseStripe(state.look.courseColors[course.courseCode])
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Mono(status, color = if (live) inks.a else inks.muted)
                        Words(course.courseName, size = 16.sp, bold = true, maxLines = 2)
                        if (course.venue.isNotBlank()) Mono(course.venue)
                        Mono(clock(m.start) + "–" + clock(m.end))
                        Mono(m.slot + if (slot.isLab) " · Lab" else " · Theory")
                    }
                    if (!snapshot.attendanceExempt) {
                        Column(Modifier.width(94.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Figure(budget?.skips?.toString() ?: "—", 30.sp)
                            Mono("Skippable")
                            if (budget != null) {
                                Mono("Till " + budget.exam)
                                if (!budget.reachable) Mono("75% out of reach", color = inks.a, maxLines = 2)
                            } else Mono(if (slot.attendance == null) "No record" else "No cutoff")
                        }
                    }
                }
            }
        }
    }
}

internal data class Due(val day: LocalDate, val course: String?, val title: String, val route: Route?, val time: String? = null)

internal const val HomeRemindersShown = 50

// Keep only the nearest entries, regardless of the order in which notes were saved.
internal fun homeReminderDue(
    assignments: List<me.larpvit.vtop.CourseAssignments>,
    points: List<Point>,
    reminders: List<Reminder>,
    now: LocalDateTime,
): List<Due> {
    val today = now.toLocalDate()
    val horizon = today.plusYears(5)
    val order = compareBy<Due> { it.day }.thenBy { it.time ?: "24:00" }
    val due = ArrayList<Due>(HomeRemindersShown)
    fun offer(item: Due) {
        if (due.size == HomeRemindersShown) {
            if (order.compare(item, due.last()) >= 0) return
            due.removeAt(due.lastIndex)
        }
        val i = due.indexOfLast { order.compare(it, item) <= 0 }
        due.add(i + 1, item)
    }
    for (c in assignments) {
        for ((i, a) in c.items.withIndex()) {
            val day = a.dueDay() ?: continue
            if (!a.hasSubmission && day in today..horizon) {
                offer(Due(day, c.courseCode, a.title, Route.Assignment(c.classId, a.routeCode(i))))
            }
        }
    }
    for (p in points) {
        if (p.done || p.trashedAt != null) continue
        val remindAt = p.remindAt ?: continue
        val at = runCatching {
            LocalDateTime.ofInstant(Instant.ofEpochMilli(remindAt), ZoneId.systemDefault())
        }.getOrNull() ?: continue
        if (at < now || at.toLocalDate() > horizon) continue
        if (classPageDateOrNull(p.date) == null || p.start !in 0..1439) continue
        offer(Due(
            at.toLocalDate(),
            p.course,
            p.text,
            Route.ClassPage(p.course, p.date, p.start),
            clock(at.hour * 60 + at.minute),
        ))
    }
    for (reminder in reminders) {
        if (reminder.date in today..horizon) {
            offer(Due(reminder.date, null, reminder.title, null))
        }
    }
    return due
}

@Composable
internal fun HomeReminders(state: UiState, snapshot: Snapshot, now: LocalDateTime, hold: () -> Unit) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val book by repo.points.book.collectAsState()
    val today = now.toLocalDate()
    val due = remember(snapshot, state.reminders, book, now) {
        homeReminderDue(snapshot.assignments, book.points, state.reminders, now)
    }
    ListTitle("Upcoming Reminders", if (due.isEmpty()) "No upcoming reminders" else null)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(due) { _, item ->
            val days = ChronoUnit.DAYS.between(today, item.day)
            val left = when (days) { 0L -> "Today"; 1L -> "Tomorrow"; else -> "$days days left" }
            Tile(Modifier.width(202.dp), onClick = item.route?.let { route -> { nav.go(route) } }, onLongClick = hold) {
                CourseStripe(state.look.courseColors[item.course])
                Mono(item.course?.let { state.aliases[it] ?: it } ?: "Reminder")
                Spacer(Modifier.height(4.dp))
                Words(item.title, size = 16.sp, bold = true, maxLines = 2)
                Spacer(Modifier.height(10.dp))
                Mono(listOfNotNull(item.day.format(dayLabel), item.time).joinToString(" · "))
                Mono(left, color = if (days <= 1) LocalInks.current.a else LocalInks.current.text)
            }
        }
    }
}
