package me.larpvit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
private val monthLabel = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val weekdayLabel = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

/** How far the second plate sits off the first: the misregistration every card is printed with. */
private val PlateOffset = 4.dp

@Composable
private fun ListTitle(title: String, empty: String?) {
    Spacer(Modifier.height(18.dp))
    Figure(title, 18.sp)
    Spacer(Modifier.height(8.dp))
    if (empty != null) Mono(empty)
}

/**
 * A second plate under the card: its own shape printed again in [color], nudged down and
 * right, the way a riso print drifts. It stays put while the card sinks under a finger.
 */
private fun Modifier.plate(color: Color, shape: Shape = TileShape): Modifier = drawBehind {
    val o = PlateOffset.toPx()
    val outline = shape.createOutline(size, layoutDirection, this)
    translate(o, o) { drawOutline(outline, color) }
}

/**
 * Halftone that thins out: full dots at one edge of [area], none at the other. [downward]
 * fades from the top edge to the bottom one; otherwise from the right edge to the left.
 * Rows are staggered, as a screen would set them.
 */
private fun DrawScope.fadingDots(color: Color, area: Rect, downward: Boolean, cell: Float = 5.dp.toPx()) {
    val span = if (downward) area.height else area.width
    if (span <= 0f) return
    var row = 0
    var y = area.top + cell / 2
    while (y < area.bottom) {
        var x = area.left + cell / 2 + if (row % 2 == 1) cell / 2 else 0f
        while (x < area.right) {
            val t = if (downward) 1f - (y - area.top) / span else (x - area.left) / span
            val r = cell * 0.46f * t
            if (r > 0.4f) drawCircle(color, r, Offset(x, y))
            x += cell
        }
        y += cell
        row++
    }
}

/** A card's head: a solid bar in the course's ink that breaks up into dots as it comes down. */
@Composable
private fun InkBand(color: Color, modifier: Modifier = Modifier) {
    val dots = LocalInks.current.dots
    Canvas(modifier.fillMaxWidth().height(18.dp)) {
        val bar = 4.dp.toPx()
        drawRect(color, size = Size(size.width, bar))
        if (dots) fadingDots(color, Rect(0f, bar, size.width, size.height), downward = true)
    }
}

/** The tiles' sink under a finger, for cards drawn in a shape a [Tile] can't take. */
@Composable
private fun rememberSink(interaction: MutableInteractionSource): State<Float> {
    val motion = rememberMotionEnabled()
    val pressed by interaction.collectIsPressedAsState()
    return animateFloatAsState(if (pressed && motion) 0.975f else 1f, if (motion) RisoMotion.quick() else snap(), label = "sink")
}

/** "Skippable till CAT1", inked on as a rubber stamp: a dashed frame, set a little crooked. */
@Composable
private fun SkipStamp(budget: ExamBudget?, slot: ClassSlot, modifier: Modifier = Modifier) {
    val inks = LocalInks.current
    val off = budget != null && !budget.reachable
    val ink = if (off) inks.a else inks.muted
    Column(
        modifier
            .width(92.dp)
            .graphicsLayer { rotationZ = -4f }
            .drawBehind {
                val w = 1.5.dp.toPx()
                drawRoundRect(
                    ink, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(4.dp.toPx()),
                    style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()))),
                )
            }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Figure(budget?.skips?.toString() ?: "—", 30.sp, color = if (off) inks.a else Color.Unspecified)
        Mono("Skippable")
        // Always two lines under the figure, so every stamp is one size.
        Mono(
            when {
                budget != null -> "Till " + budget.exam
                slot.attendance == null -> "No record"
                else -> "No cutoff"
            },
        )
        Mono(if (off) "75% gone" else " ", color = inks.a)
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
    // Room on the right and below for the offset plate, which lazy rows would otherwise clip.
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp + PlateOffset),
        contentPadding = PaddingValues(end = PlateOffset, bottom = PlateOffset),
    ) {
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
            val ink = state.look.courseColors[course.courseCode]?.let { Color(it) } ?: inks.second
            Tile(
                Modifier.width(if (isLargeText()) 312.dp else 292.dp).plate(ink.copy(alpha = if (inks.dark) 0.55f else 0.7f)),
                fill = if (live) inks.raised else inks.surface,
                onClick = { nav.go(Route.ClassPage(course.courseCode, date.toString(), m.start)) },
                onLongClick = hold,
                contentPadding = PaddingValues(0.dp),
            ) {
                InkBand(ink)
                Row(
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        StatusTag(status, live)
                        Spacer(Modifier.height(1.dp))
                        // Two lines kept for every name and a line for the room even without one,
                        // so the cards in the row are all one height.
                        Words(course.courseName, size = 16.sp, bold = true, maxLines = 2, minLines = 2)
                        Mono(course.venue.ifBlank { "No room listed" })
                        Mono(clock(m.start) + "–" + clock(m.end))
                        Mono(m.slot + if (slot.isLab) " · Lab" else " · Theory")
                    }
                    if (!snapshot.attendanceExempt) SkipStamp(budget, slot)
                }
                // How far through the class: a bar along the foot that fills in the accent.
                val through = if (live) ((minute - m.start).toFloat() / (m.end - m.start).coerceAtLeast(1)).coerceIn(0f, 1f) else null
                Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                    if (through != null) {
                        drawRect(inks.rule)
                        drawRect(inks.a, size = Size(size.width * through, size.height))
                    }
                }
            }
        }
    }
}

/** "Ongoing" printed solid in the accent; anything else outlined. One height either way. */
@Composable
private fun StatusTag(text: String, live: Boolean) {
    val inks = LocalInks.current
    Row(
        Modifier
            .clip(TileShape)
            .then(if (live) Modifier.background(inks.a) else Modifier.drawBehind {
                val w = 1.dp.toPx()
                drawRoundRect(inks.rule, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(3.dp.toPx()), style = Stroke(w))
            })
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (live) Box(Modifier.size(5.dp).background(inks.on, androidx.compose.foundation.shape.CircleShape))
        Mono(text, color = if (live) inks.on else inks.muted)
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
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp + PlateOffset),
        contentPadding = PaddingValues(end = PlateOffset, bottom = PlateOffset),
    ) {
        itemsIndexed(due) { _, item ->
            val days = ChronoUnit.DAYS.between(today, item.day)
            ReminderTicket(state, item, days, onClick = item.route?.let { route -> { nav.go(route) } }, onLongClick = hold)
        }
    }
}

private val StubWidth = 58.dp

/**
 * A ticket's outline: a tile with a half-round bite out of the top and bottom edges where
 * the stub tears off.
 */
private class TicketShape(private val stub: Dp, private val notch: Dp = 6.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val x = stub.toPx()
        val r = notch.toPx()
        val card = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(3.dp.toPx()))) }
        val bites = Path().apply {
            addOval(Rect(Offset(x, 0f), r))
            addOval(Rect(Offset(x, size.height), r))
        }
        Outline.Generic(Path.combine(PathOperation.Difference, card, bites))
    }
}

/**
 * A reminder as a tear-off ticket: the day on the stub (printed in the accent when it's due
 * today or tomorrow), a perforation, then what it is and how long is left. Dots thin out
 * along the right edge in the course's ink.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReminderTicket(state: UiState, item: Due, days: Long, onClick: (() -> Unit)?, onLongClick: () -> Unit) {
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val sink by rememberSink(interaction)
    val shape = remember { TicketShape(StubWidth) }
    val ink = state.look.courseColors[item.course]?.let { Color(it) } ?: inks.second
    val soon = days <= 1
    val left = when (days) { 0L -> "Today"; 1L -> "Tomorrow"; else -> "$days days left" }
    val stubInk = if (soon) inks.on else inks.text
    val label = item.course?.let { state.aliases[it] ?: it } ?: "Reminder"
    Row(
        Modifier
            .width(if (isLargeText()) 280.dp else 252.dp)
            .plate(ink.copy(alpha = if (inks.dark) 0.55f else 0.7f), shape)
            .graphicsLayer { scaleX = sink; scaleY = sink }
            .clip(shape)
            .background(inks.surface)
            .drawBehind {
                val w = 1.dp.toPx()
                // The stub's ground and the perforation, painted to the ticket's full height.
                val stub = StubWidth.toPx()
                drawRect(if (soon) inks.a else inks.raised, size = Size(stub, size.height))
                val gap = 7.dp.toPx()
                drawLine(
                    inks.muted, Offset(stub + w / 2, gap), Offset(stub + w / 2, size.height - gap), strokeWidth = w,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                )
                // The hairline edge, notches and all.
                drawOutline(shape.createOutline(size, layoutDirection, this), inks.rule, style = Stroke(w * 2))
                if (inks.dots) {
                    val strip = 22.dp.toPx()
                    fadingDots(ink.copy(alpha = 0.55f), Rect(size.width - strip, 0f, size.width, size.height), downward = false)
                }
            }
            .combinedClickable(
                interaction, indication = null, role = Role.Button,
                onLongClick = { haptics.heavy(); onLongClick() },
                onClick = { if (onClick != null) { haptics.tick(); onClick() } },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(label, item.title, item.day.format(dayLabel), item.time, left).joinToString(". ")
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.width(StubWidth).padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Mono(item.day.format(weekdayLabel), color = stubInk)
            Figure(item.day.dayOfMonth.toString(), 28.sp, color = stubInk)
            Mono(item.day.format(monthLabel), color = stubInk)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 26.dp, top = 11.dp, bottom = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).background(ink, TileShape))
                Mono(label)
            }
            Spacer(Modifier.height(5.dp))
            Words(item.title, size = 15.sp, bold = true, maxLines = 2, minLines = 2)
            Spacer(Modifier.height(8.dp))
            Mono(item.time ?: "All day")
            Mono(left, color = if (soon) inks.a else inks.text)
        }
    }
}
