package me.larpvit.ui

import me.larpvit.data.timesOn
import me.larpvit.design.feltClickable
import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.AlertPrefs
import me.larpvit.data.Meal
import me.larpvit.data.MealTime
import me.larpvit.data.sheetOn
import me.larpvit.data.Mess
import me.larpvit.data.MessDay
import me.larpvit.data.Messes
import me.larpvit.data.label
import me.larpvit.data.messDayLabel
import me.larpvit.data.on
import me.larpvit.data.startLabel
import me.larpvit.design.EditorialShape
import me.larpvit.design.IconGlyph
import me.larpvit.design.InkButton
import me.larpvit.design.InkCard
import me.larpvit.design.InkChip
import me.larpvit.design.InkText
import me.larpvit.design.LocalInks
import me.larpvit.design.RisoIcon
import me.larpvit.design.RisoType
import me.larpvit.design.printIn
import me.larpvit.sync.Notifier
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class MessPanel { None, Mess, Calendar, Bell }

/**
 * What the mess serves, a day at a time, from its printed sheet. Opens on today; a day the
 * sheet doesn't cover says so rather than guessing. The bell sets a reminder per meal.
 */
@Composable
internal fun MessMenuScreen(route: Route) {
    val repo = LocalRepo.current
    val inks = LocalInks.current
    val state by repo.state.collectAsState()
    // Nothing links here on a campus without mess sheets; a stray route just goes back.
    if (!state.campus.hasMess) {
        val nav = LocalNav.current
        androidx.compose.runtime.LaunchedEffect(Unit) { nav.back() }
        return
    }
    val prefs = state.alertPrefs
    val mess = Messes.of(prefs.mess)
    val clock = currentMinute()
    val today = clock.toLocalDate()
    var day by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var panel by rememberSaveable { mutableStateOf(MessPanel.None) }
    val date = LocalDate.ofEpochDay(day)
    fun toggle(p: MessPanel) { panel = if (panel == p) MessPanel.None else p }
    val now = clock.toLocalTime()

    RouteScreen(route, "Mess", actions = {
        Row(
            Modifier
                .height(44.dp)
                .clip(me.larpvit.design.TileShape)
                .background(inks.surface)
                .border(1.dp, inks.rule, me.larpvit.design.TileShape)
                .feltClickable(role = Role.Button) { toggle(MessPanel.Mess) }
                .semantics { contentDescription = "Mess: ${mess.name}. Change" }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.text.BasicText(mess.name.uppercase() + if (panel == MessPanel.Mess) " ▴" else " ▾", style = RisoType.button.copy(fontSize = 11.sp, color = inks.text), maxLines = 1)
        }
        me.larpvit.design.IconBox(RisoIcon.Today, "Pick a date", { toggle(MessPanel.Calendar) }, fill = if (panel == MessPanel.Calendar) inks.surface else androidx.compose.ui.graphics.Color.Transparent)
    }) {
        if (panel == MessPanel.Mess) {
            MessPicker(mess) { picked ->
                repo.setAlertPrefs(prefs.copy(mess = picked.id))
                panel = MessPanel.None
            }
        }
        if (panel == MessPanel.Calendar) {
            MessCalendar(mess, date, today) {
                day = it.toEpochDay()
                panel = MessPanel.None
            }
        }

        // The week the chosen day is in, Monday first.
        val monday = date.with(java.time.DayOfWeek.MONDAY)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (0L..6L).map { monday.plusDays(it) }.forEach { d ->
                val on = d == date
                Box(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(me.larpvit.design.TileShape)
                        .background(if (on) inks.text else inks.surface)
                        .then(if (on) Modifier else Modifier.border(1.dp, inks.rule, me.larpvit.design.TileShape))
                        .feltClickable(role = Role.Tab) { day = d.toEpochDay() }
                        .semantics { contentDescription = messDayLabel(d); selected = on },
                    contentAlignment = Alignment.Center,
                ) {
                    me.larpvit.design.Mono(
                        d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH).take(2),
                        color = if (on) inks.paper else if (d.isBefore(today)) inks.muted else inks.text,
                    )
                }
            }
        }
        if (date != today) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                me.larpvit.design.Mono(messDayLabel(date), Modifier.weight(1f))
                Box(Modifier.feltClickable(role = Role.Button) { day = today.toEpochDay() }.padding(vertical = 6.dp, horizontal = 4.dp)) {
                    me.larpvit.design.Mono("Today", color = inks.a)
                }
            }
        }
        Spacer(Modifier.height(6.dp))

        when (val menu = mess.on(date)) {
            is MessDay.Menu -> {
                val times = mess.timesOn(date)
                fun over(meal: Meal) = date.isBefore(today) || (date == today && times[meal]?.end?.let { it <= now } == true)
                val next = if (date == today) Meal.entries.firstOrNull { !over(it) && times[it] != null } else null
                Meal.entries.forEach { meal ->
                    MealRow(meal, times[meal], menu.meals[meal].orEmpty(), over(meal), next == meal, now)
                }
            }
            is MessDay.NotOnSheet -> me.larpvit.design.Mono("Not on the ${monthLabel(menu.month)} sheet", Modifier.padding(vertical = 18.dp), maxLines = 2)
            MessDay.NoSheet -> me.larpvit.design.Mono("No sheet for ${monthLabel(YearMonth.from(date))} yet", Modifier.padding(vertical = 18.dp), maxLines = 2)
        }

        // The bell: one switch for every meal, the details a tap away.
        Spacer(Modifier.height(6.dp))
        val anyOn = prefs.meals.isNotEmpty()
        me.larpvit.design.SettingRow(
            if (prefs.beforeMeal == 0) "Remind me when each meal starts" else "Remind me ${prefs.beforeMeal} min before each meal",
            caption = if (anyOn && prefs.meals.size < Meal.entries.size) Meal.entries.filter { it.name in prefs.meals }.joinToString(" · ") { it.title } else null,
            onClick = { repo.setAlertPrefs(prefs.copy(meals = if (anyOn) emptySet() else Meal.entries.map { it.name }.toSet())) },
        ) { me.larpvit.design.Toggle(anyOn) }
        Box(Modifier.feltClickable(role = Role.Button) { toggle(MessPanel.Bell) }.padding(vertical = 10.dp)) {
            me.larpvit.design.Mono(if (panel == MessPanel.Bell) "Done" else "Which meals, how early", color = inks.a)
        }
        if (panel == MessPanel.Bell) MealBell(mess.timesOn(today), prefs, repo::setAlertPrefs)
    }
}

/** A meal as a card: name and time, the menu, and its own picture at the right so each reads at a glance. */
@Composable
private fun MealRow(meal: Meal, time: MealTime?, items: List<String>, over: Boolean, next: Boolean, now: java.time.LocalTime) {
    val inks = LocalInks.current
    val at = time?.start?.format(DateTimeFormatter.ofPattern("HH:mm"))
    val until = time?.end?.format(DateTimeFormatter.ofPattern("HH:mm"))
    val description = "${meal.title}${at?.let { " at $it" } ?: ""}: ${items.joinToString()}" + if (over) ", over" else if (next) ", next" else ""
    val body: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        val ink = me.larpvit.design.contentInk()
        Box(Modifier.fillMaxWidth()) {
            MealArt(
                meal,
                if (next) inks.on.copy(alpha = 0.9f) else if (over) inks.muted.copy(alpha = 0.35f) else inks.second,
                if (next) inks.on.copy(alpha = 0.45f) else inks.muted.copy(alpha = if (over) 0.25f else 0.5f),
                Modifier.align(Alignment.TopEnd).size(60.dp),
            )
            Column(Modifier.padding(end = 68.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    me.larpvit.design.Figure(at ?: "—", 24.sp, color = if (over) inks.muted else ink.text)
                    until?.let { me.larpvit.design.Mono(" – $it", Modifier.padding(bottom = 2.dp), color = if (next) ink.text else inks.muted) }
                }
                Spacer(Modifier.height(2.dp))
                me.larpvit.design.Mono(
                    meal.title + if (next) {
                        val mins = time?.start?.let { java.time.Duration.between(now, it).toMinutes().toInt() } ?: 0
                        val left = time?.let { (java.time.Duration.between(now, it.end).seconds + 59) / 60 }
                        when {
                            mins > 0 -> " · in " + if (mins >= 60) "${mins / 60} h ${mins % 60}" else "$mins min"
                            left != null && left in 1L..30L -> " · Ends in $left min"
                            else -> " · Now"
                        }
                    } else "",
                    color = if (next) ink.text else if (over) inks.muted else inks.a,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        val (extras, mains) = items.partition { it.trim().lowercase() in mealExtras }
        val separate = mains.isNotEmpty() && extras.isNotEmpty()
        me.larpvit.design.Words(
            (if (separate) mains else items).joinToString(" · ").ifBlank { "—" }, size = 15.sp, bold = !over,
            color = if (over) inks.muted else ink.text,
        )
        if (separate) {
            Spacer(Modifier.height(4.dp))
            me.larpvit.design.Words(extras.joinToString(" · "), size = 13.sp,
                color = if (next) ink.text.copy(alpha = 0.9f) else inks.muted)
        }
    }
    Spacer(Modifier.height(8.dp))
    if (next) {
        me.larpvit.design.AccentBlock(Modifier.fillMaxWidth(), description = description, dots = false, contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp), content = body)
    } else {
        me.larpvit.design.Tile(Modifier.fillMaxWidth(), fill = if (over) inks.paper else inks.surface, description = description, contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp), content = body)
    }
}

/**
 * Each meal's picture, cut from flat shapes like the logo: a sun coming up for breakfast,
 * a plate at noon, a steaming cup for snacks, a moon for dinner.
 */
@Composable
private fun MealArt(meal: Meal, ink: androidx.compose.ui.graphics.Color, line: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
        val w = size.width
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.045f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        fun o(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(w * x, w * y)
        when (meal) {
            Meal.Breakfast -> {
                // A half sun on the horizon, its rays fanned above.
                drawArc(ink, 180f, 180f, true, o(0.2f, 0.42f), androidx.compose.ui.geometry.Size(w * 0.6f, w * 0.6f))
                drawLine(line, o(0.05f, 0.74f), o(0.95f, 0.74f), w * 0.045f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                for (k in 0..4) {
                    val a = Math.toRadians((200 + k * 35).toDouble())
                    val c = o(0.5f, 0.72f)
                    drawLine(line, androidx.compose.ui.geometry.Offset(c.x + (w * 0.38f * Math.cos(a)).toFloat(), c.y + (w * 0.38f * Math.sin(a)).toFloat()), androidx.compose.ui.geometry.Offset(c.x + (w * 0.48f * Math.cos(a)).toFloat(), c.y + (w * 0.48f * Math.sin(a)).toFloat()), w * 0.045f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
            Meal.Lunch -> {
                // A plate between a fork and a knife.
                drawCircle(ink, w * 0.28f, o(0.5f, 0.5f))
                drawCircle(line, w * 0.17f, o(0.5f, 0.5f), style = stroke)
                drawLine(line, o(0.1f, 0.22f), o(0.1f, 0.82f), w * 0.045f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(line, o(0.06f, 0.22f), o(0.06f, 0.4f), w * 0.03f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(line, o(0.14f, 0.22f), o(0.14f, 0.4f), w * 0.03f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawRoundRect(line, o(0.86f, 0.2f), androidx.compose.ui.geometry.Size(w * 0.07f, w * 0.62f), androidx.compose.ui.geometry.CornerRadius(w * 0.035f))
            }
            Meal.Snacks -> {
                // A cup with steam.
                drawRoundRect(ink, o(0.2f, 0.42f), androidx.compose.ui.geometry.Size(w * 0.46f, w * 0.4f), androidx.compose.ui.geometry.CornerRadius(w * 0.06f))
                drawArc(line, -90f, 180f, false, o(0.56f, 0.5f), androidx.compose.ui.geometry.Size(w * 0.2f, w * 0.2f), style = stroke)
                drawLine(line, o(0.12f, 0.88f), o(0.78f, 0.88f), w * 0.045f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                for (x in listOf(0.32f, 0.46f)) {
                    val p = androidx.compose.ui.graphics.Path().apply {
                        moveTo(w * x, w * 0.34f); cubicTo(w * (x - 0.06f), w * 0.26f, w * (x + 0.06f), w * 0.2f, w * x, w * 0.1f)
                    }
                    drawPath(p, line, style = stroke)
                }
            }
            Meal.Dinner -> {
                // A crescent moon and two stars.
                drawCircle(ink, w * 0.3f, o(0.52f, 0.52f))
                drawCircle(androidx.compose.ui.graphics.Color.Black, w * 0.25f, o(0.66f, 0.42f), blendMode = androidx.compose.ui.graphics.BlendMode.DstOut)
                drawCircle(line, w * 0.04f, o(0.16f, 0.22f))
                drawCircle(line, w * 0.03f, o(0.86f, 0.84f))
            }
        }
    }
}

private fun monthLabel(month: YearMonth) = month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))


/** A 44 dp icon button, built like [BackButton] in each style. */
@Composable
private fun MessButton(icon: RisoIcon, label: String, on: Boolean = false, onClick: () -> Unit) {
    MessButtonFrame(label, onClick) { IconGlyph(icon, if (on) LocalInks.current.a else LocalInks.current.text, Modifier.size(20.dp)) }
}

/** A day or a month back or on: a plain chevron, the same as [BackButton]'s. */
@Composable
private fun MessArrow(label: String, forward: Boolean, onClick: () -> Unit) {
    val ink = LocalInks.current.text
    MessButtonFrame(label, onClick) {
        Canvas(Modifier.size(18.dp).graphicsLayer { scaleX = if (forward) -1f else 1f }) {
            val w = 2.4.dp.toPx()
            drawLine(ink, Offset(size.width * 0.62f, size.height * 0.18f), Offset(size.width * 0.3f, size.height * 0.5f), w, StrokeCap.Round)
            drawLine(ink, Offset(size.width * 0.3f, size.height * 0.5f), Offset(size.width * 0.62f, size.height * 0.82f), w, StrokeCap.Round)
        }
    }
}

@Composable
private fun MessButtonFrame(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val inks = LocalInks.current
    val shape = me.larpvit.design.TileShape
    Box(
        Modifier
            .size(44.dp)
            .clip(shape)
            .border(1.dp, inks.rule, shape)
            .feltClickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Which mess to read. The list grows with [Messes.all]. */
@Composable
private fun MessPicker(current: Mess, onPick: (Mess) -> Unit) {
    InkCard(Modifier.fillMaxWidth().padding(top = 8.dp), plateOffset = 3.dp) {
        Messes.all.forEach { m ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .feltClickable(role = Role.RadioButton) { onPick(m) }
                    .semantics { selected = m.id == current.id }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    InkText(m.name, style = RisoType.body.copy(fontWeight = FontWeight.SemiBold))
                    InkText(m.hostel, style = RisoType.small)
                }
                if (m.id == current.id) InkChip("Showing", solid = true)
            }
        }
    }
}

/** The bell: a switch per meal, how early, and what to do if notifications are off. */
@Composable
private fun MealBell(times: Map<Meal, MealTime>, prefs: AlertPrefs, set: (AlertPrefs) -> Unit) {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    var permitted by remember { mutableStateOf(Notifier.permitted(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = Notifier.permitted(context) }
    InkCard(Modifier.fillMaxWidth().padding(top = 8.dp), plateOffset = 3.dp) {
        InkText("Remind me", style = RisoType.title.copy(fontSize = 17.sp))
        Spacer(Modifier.height(4.dp))
        Meal.entries.forEach { meal ->
            val time = times[meal]
            val on = meal.name in prefs.meals
            if (time == null) {
                InkText(meal.title, style = RisoType.body.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = 8.dp))
                InkText("No reminder until its time is known.", style = RisoType.small, modifier = Modifier.padding(bottom = 8.dp))
            } else {
                ToggleRow(meal.title, "Starts at ${time.startLabel()}", on) {
                    set(prefs.copy(meals = if (on) prefs.meals - meal.name else prefs.meals + meal.name))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        InkText("How early", style = RisoType.body.copy(fontWeight = FontWeight.SemiBold))
        Spacer(Modifier.height(6.dp))
        ChoiceRow(AlertPrefs.BeforeMealOptions.map { if (it == 0) "When it starts" else "$it min" }, AlertPrefs.BeforeMealOptions.indexOf(prefs.beforeMeal).coerceAtLeast(0)) {
            set(prefs.copy(beforeMeal = AlertPrefs.BeforeMealOptions[it]))
        }
        if (prefs.meals.isNotEmpty() && (!state.alerts || !permitted)) {
            Spacer(Modifier.height(8.dp))
            InkText(
                if (!state.alerts) "Notifications are off in larpVIT, so these won't reach you." else "Android is blocking larpVIT's notifications, so these won't reach you.",
                style = RisoType.small,
            )
            Spacer(Modifier.height(8.dp))
            InkButton("Turn on", {
                repo.setAlerts(true)
                if (!permitted) {
                    if (Build.VERSION.SDK_INT >= 33 && !repo.askedForNotifications) {
                        repo.askedForNotifications = true
                        ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                }
            }, quiet = true)
        }
    }
}

/** A month to jump around in. Faded days aren't on the sheet; they can still be opened, to say so. */
@Composable
private fun MessCalendar(mess: Mess, date: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit) {
    val inks = LocalInks.current
    var shown by rememberSaveable(date.toEpochDay()) { mutableLongStateOf(date.withDayOfMonth(1).toEpochDay()) }
    val month = YearMonth.from(LocalDate.ofEpochDay(shown))
    val shape = me.larpvit.design.TileShape
    InkCard(Modifier.fillMaxWidth().padding(top = 10.dp), plateOffset = 3.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InkText(monthLabel(month), style = RisoType.title.copy(fontSize = 17.sp), modifier = Modifier.weight(1f))
            MessArrow("Previous month", forward = false) { shown = month.minusMonths(1).atDay(1).toEpochDay() }
            Spacer(Modifier.width(8.dp))
            MessArrow("Next month", forward = true) { shown = month.plusMonths(1).atDay(1).toEpochDay() }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { InkText(it, label = true) } }
        }
        val lead = month.atDay(1).dayOfWeek.value - 1
        for (wk in 0 until (lead + month.lengthOfMonth() + 6) / 7) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val n = wk * 7 + col - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1.3f).padding(2.dp)) {
                        if (n in 1..month.lengthOfMonth()) {
                            val d = month.atDay(n)
                            val on = d == date
                            val hasMenu = mess.on(d) is MessDay.Menu
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(shape)
                                    .background(if (on) inks.a else Color.Transparent)
                                    .then(if (d == today) Modifier.border(2.dp, inks.text, shape) else Modifier)
                                    .feltClickable(role = Role.Button) { onPick(d) }
                                    .semantics { selected = on },
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    "$n",
                                    style = RisoType.small.copy(
                                        color = when {
                                            on -> inks.paper
                                            hasMenu -> inks.text
                                            else -> inks.muted.copy(alpha = 0.45f)
                                        },
                                        fontWeight = if (hasMenu) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        InkText("Faded days aren't on the sheet.", style = RisoType.small)
    }
}

private val mealExtras = setOf("milk", "tea", "coffee", "curd", "loose curd", "butter milk", "buttermilk",
    "appalam", "pickle", "vegetable salad", "veg salad", "butter", "jam", "lemon wedges", "water melon juice", "seasonal fruit")
