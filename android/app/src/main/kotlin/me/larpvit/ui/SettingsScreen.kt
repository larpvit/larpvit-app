@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package me.larpvit.ui

import me.larpvit.design.feltClickable
import me.larpvit.design.InkField
import androidx.compose.foundation.layout.FlowRow
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.graphics.toArgb
import me.larpvit.data.icsOf
import me.larpvit.data.classEvents
import me.larpvit.data.PhoneCalendar
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.larpvit.data.AlertPrefs
import me.larpvit.data.Updates
import me.larpvit.data.courseKey
import me.larpvit.data.percent
import me.larpvit.data.shown
import me.larpvit.design.CardShape
import me.larpvit.design.IconGlyph
import me.larpvit.design.InkButton
import me.larpvit.design.InkCard
import me.larpvit.design.InkChip
import me.larpvit.design.InkText
import me.larpvit.design.Inks
import me.larpvit.design.LocalInks
import me.larpvit.design.RisoIcon
import me.larpvit.design.RisoType
import me.larpvit.sync.AutoUpdate
import me.larpvit.sync.BackgroundSync
import me.larpvit.sync.Notifier
import me.larpvit.widget.NowWidgetReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The groups Settings opens onto, each its own short page. */
internal enum class SettingsGroup(val id: String, val title: String, val icon: RisoIcon) {
    Alerts("alerts", "Notifications", RisoIcon.Bell),
    Sync("sync", "Sync and semester", RisoIcon.Today),
    Phone("phone", "On this phone", RisoIcon.Download),
    About("about", "About and help", RisoIcon.Book),
}

/** What tapping "update" does now, for the index's button and the Updates row. */
private class UpdateAction(val label: String, val button: String, val message: String?, val busy: Boolean, val ready: Boolean, val onTap: () -> Unit)

/** Checks GitHub on a tap, then offers the install. Dev builds are a different app; they only point at the release page. */
@Composable
private fun rememberUpdateAction(): UpdateAction {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version = remember { AutoUpdate.current(context) }
    var update by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    // The Play build: Play updates it; this only opens its page there.
    if (me.larpvit.BuildConfig.PLAY) {
        return UpdateAction("Play", "Open in Google Play", "Updates come through Google Play.", false, false) {
            val page = Uri.parse("https://play.google.com/store/apps/details?id=" + context.packageName)
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, page).setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
    }
    if (AutoUpdate.supported(context)) {
        val s by AutoUpdate.status.collectAsState()
        val check = { scope.launch { runCatching { AutoUpdate.check(context) } }; Unit }
        return when (s.phase) {
            AutoUpdate.Phase.Ready -> UpdateAction("Install", "Install ${s.version}", "${s.version} is downloaded. Install keeps your data and sign-in.", false, true) { AutoUpdate.install(context) }
            AutoUpdate.Phase.Downloading -> UpdateAction("${(s.progress * 100).toInt()}%", "Downloading…", "Downloading ${s.version} · ${(s.progress * 100).toInt()}%", true, false) {}
            AutoUpdate.Phase.Available -> UpdateAction("Download", "Download ${s.version}", "${s.version} is out.", false, true) { AutoUpdate.downloadNow(context) }
            AutoUpdate.Phase.Checking -> UpdateAction("Checking", "Checking…", "Checking GitHub…", true, false) {}
            AutoUpdate.Phase.Current -> UpdateAction("Check", "Check for updates", "You're on the latest version.", false, false, check)
            AutoUpdate.Phase.Error -> UpdateAction("Retry", "Check again", s.error, false, false, check)
            AutoUpdate.Phase.Idle -> UpdateAction("Check", "Check for updates", null, false, false, check)
        }
    }
    var release by remember { mutableStateOf<Updates.Release?>(null) }
    val rel = release
    if (rel != null) {
        return UpdateAction("Get", "Get ${rel.version}", update, false, true) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rel.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    return UpdateAction(if (checking) "Checking" else "Check", if (checking) "Checking…" else "Check for updates", update, checking, false) {
        if (!checking) {
            checking = true
            update = "Checking…"
            scope.launch {
                update = try {
                    val latest = withContext(Dispatchers.IO) { Updates.latest() }
                    if (Updates.isNewer(latest.version, version)) {
                        release = latest
                        "${latest.version} is out. Tap Get to see it."
                    } else {
                        "You're on the latest version."
                    }
                } catch (e: Exception) {
                    "Couldn't reach GitHub. Try again later."
                }
                checking = false
            }
        }
    }
}

/** One group's own page. */
@Composable
internal fun SettingsPageScreen(route: Route.SettingsPage) {
    val g = SettingsGroup.entries.firstOrNull { it.id == route.group } ?: SettingsGroup.About
    RouteScreen(route, g.title) {
        when (g) {
            SettingsGroup.Alerts -> {}
            SettingsGroup.Sync -> SyncSettings()
            SettingsGroup.Phone -> PhoneSettings()
            SettingsGroup.About -> AboutSettings()
        }
    }
}

@Composable
private fun SyncSettings() {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    val snapshot = state.snapshot
    SettingsCard("Sync") {
        InkButton(state.busy ?: "Sync now", repo::sync, enabled = state.busy == null, fillWidth = true, modifier = Modifier.fillMaxWidth())
        if (state.timings.isNotEmpty()) {
            var open by rememberSaveable { mutableStateOf(false) }
            Spacer(Modifier.height(6.dp))
            SettingRow("Last sync", "${state.timings.sumOf { it.second } / 100 / 10.0} s over ${state.timings.size} stages", if (open) "Hide" else "Stages") { open = !open }
            AnimatedVisibility(open) {
                Column {
                    state.timings.forEach { (stage, ms) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                            InkText(stage, style = RisoType.small, modifier = Modifier.weight(1f))
                            InkText("$ms ms", style = RisoType.small.copy(fontWeight = FontWeight.SemiBold))
                        }
                    }
                }
            }
        }
        if (snapshot != null && snapshot.changes.isNotEmpty()) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            LinkRow("Latest changes", if (expanded) "Hide" else snapshot.changes.size.toString()) { expanded = !expanded }
            if (expanded) snapshot.changes.forEach { InkText(it, style = RisoType.small) }
        }
        Hairline()
        ToggleRow(
            "Sync in the background",
            "At :15 and :45 while the app is closed, never between 1 and 6 am." + (state.lastBackground?.let { " Last: $it." } ?: ""),
            state.background,
        ) { repo.setBackground(!state.background) }
        if (state.background && !BackgroundSync.unrestricted(context)) {
            ToggleRow(
                "Let larpVIT run in the background",
                "Your phone pauses apps when the screen is off, which stops background syncs and reminders. Tap to allow.",
                false,
            ) { BackgroundSync.askUnrestricted(context) }
        }
    }

    val semesters = snapshot?.semesters.orEmpty()
    val groups = snapshot?.feeds?.classGroups.orEmpty()
    if (semesters.size > 1 || groups.isNotEmpty()) {
        SettingsCard("Semester") {
            if (semesters.size > 1) {
                semesters.take(4).forEach { sem ->
                    val chosen = sem.id == snapshot?.semester?.id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .feltClickable(enabled = !chosen && state.busy == null, role = Role.RadioButton) { repo.chooseSemester(sem.id) }
                            .semantics { selected = chosen }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Radio(chosen)
                        Spacer(Modifier.width(12.dp))
                        InkText(sem.name)
                    }
                }
            }
            if (groups.isNotEmpty()) {
                if (semesters.size > 1) Hairline()
                val manual = repo.manualCalendarGroup()
                val cal = snapshot?.calendar
                Spacer(Modifier.height(8.dp))
                InkText("Calendar class group", style = RisoType.body.copy(fontWeight = FontWeight.SemiBold))
                InkText(
                    when {
                        manual != null -> "You chose ${groups.firstOrNull { it.id == manual }?.let { "${it.id} (${it.name})" } ?: manual}."
                        cal?.group?.isNotBlank() == true -> "Detected from your attendance: ${cal.group}."
                        else -> "Not detected yet; using General."
                    } + " Freshers' Saturdays and some exam days differ by group.",
                    style = RisoType.small,
                )
                Spacer(Modifier.height(8.dp))
                ChoiceRow(listOf("Auto") + groups.map { it.id }, if (manual == null) 0 else groups.indexOfFirst { it.id == manual } + 1) {
                    repo.setCalendarGroup(if (it == 0) null else groups[it - 1].id)
                }
            }
        }
    }
}

@Composable
private fun PhoneSettings() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    SettingsCard("Security") {
        val activity = context as? androidx.activity.ComponentActivity
        if (activity != null && me.larpvit.MainActivity.canLock(activity)) {
            ToggleRow(
                "App lock",
                "Fingerprint, face or screen lock to open larpVIT after a minute away. The widget and notifications still show.",
                state.appLock,
            ) { repo.setAppLock(!state.appLock) }
        } else {
            InkText("This phone has no screen lock set, so larpVIT can't ask for one.", style = RisoType.small)
        }
    }
    val widgets = AppWidgetManager.getInstance(context)
    if (widgets.isRequestPinAppWidgetSupported) SettingsCard("Widgets") {
        SettingRow("Home screen widget", "Your class now or next, its attendance, and what's due.", "Add") {
            widgets.requestPinAppWidget(ComponentName(context, NowWidgetReceiver::class.java), null, null)
        }
        SettingRow("Attendance widget", "Courses near or under the line, worst first, with what it takes.", "Add") {
            widgets.requestPinAppWidget(ComponentName(context, me.larpvit.widget.AttendanceWidgetReceiver::class.java), null, null)
        }
    }
    SettingsCard("Calendar") {
        ClassesInCalendar(state)
    }
    SettingsCard("Stored here") {
        val saved by repo.files.saved.collectAsState()
        SettingRow(
            "Downloads",
            if (saved.isEmpty()) "Files you open from VTOP stay here for offline." else "${saved.size} file${if (saved.size == 1) "" else "s"} on this phone.",
            "Manage",
        ) { nav.go(Route.Downloads) }
    }
    SettingsCard("Account") {
        var confirm by remember { mutableStateOf(false) }
        if (confirm) {
            me.larpvit.design.Caption("Signs out of VTOP and erases your password, session and VTOP data from this phone. Your points, look and backup stay.", Modifier.padding(vertical = 8.dp), maxLines = 4)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InkButton("Keep", { confirm = false }, quiet = true, fillWidth = true, modifier = Modifier.weight(1f))
                InkButton("Sign out", { nav.tab(Tab.Today); repo.signOut() }, accent = true, fillWidth = true, modifier = Modifier.weight(1f))
            }
        } else {
            SettingRow("Sign out", "Erases your VTOP session from this phone", "Sign out") { confirm = true }
        }
    }
}

@Composable
private fun AboutSettings() {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    SettingsCard("Updates") {
        val version = remember { AutoUpdate.current(context) }
        val updates = rememberUpdateAction()
        SettingRow("larpVIT $version", updates.message ?: "Check GitHub for a newer release.", updates.label, updates.onTap)
        if (AutoUpdate.supported(context)) {
            val s by AutoUpdate.status.collectAsState()
            if (s.notes.isNotEmpty() && s.phase in setOf(AutoUpdate.Phase.Available, AutoUpdate.Phase.Downloading, AutoUpdate.Phase.Ready)) {
                me.larpvit.design.Mono("New in ${s.version}", Modifier.padding(top = 10.dp))
                s.notes.forEach { me.larpvit.design.Caption("· $it", Modifier.padding(top = 4.dp), maxLines = 4) }
            }
            var auto by remember { mutableStateOf(AutoUpdate.enabled(context)) }
            ToggleRow(
                "Update by itself",
                "Downloads new releases by itself. Installing is your tap; off, you're still told.",
                auto,
            ) {
                auto = !auto
                AutoUpdate.setEnabled(context, auto)
            }
        }
    }

    SettingsCard("Privacy") {
        InkText("No server, account, analytics or ads. What larpVIT reads stays on this phone, and your password goes only to your campus's VTOP. Unofficial: not made by, or affiliated with, VIT.", style = RisoType.small)
        Spacer(Modifier.height(4.dp))
        SettingRow("Privacy policy", "All of it, on larpVIT's site.", "Read") {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://app.larpvit.me/privacy/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    // The people whose work this stands on.
    SettingsCard("Credits") {
        val open = { url: String -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; Unit }
        SettingRow("Source code", "AGPL-3.0-only", "GitHub") { open("https://github.com/larpvit/larpvit-app") }
        SettingRow("Campus map idea", "Jeman", "LinkedIn") { open("https://www.linkedin.com/in/jemankalita/") }
        SettingRow("Faculty reviews by No8AM", "Student ratings and reviews, as of 1 November 2026.", "No8AM") { open("https://no8am.site/") }
        SettingRow("Map data", "© OpenStreetMap contributors, under the Open Database Licence.", "OSM") { open("https://www.openstreetmap.org/copyright") }
        me.larpvit.design.Caption("Type: Syne Mono, under the SIL Open Font Licence.", Modifier.padding(top = 8.dp))
    }

    // For fixing things.
    SettingsCard("Debugging") {
        var queued by remember { mutableStateOf(false) }
        // A new "Last" line means the queued run happened.
        LaunchedEffect(state.lastBackground) { queued = false }
        SettingRow(
            "Test background sync",
            if (queued) "Queued: lock the phone now, then check \"Last\" under Sync in the background in a minute."
            else "Runs one background sync in 30 seconds.",
            if (queued) "Queued" else "Run",
        ) {
            BackgroundSync.testSoon(context)
            queued = true
        }
        ToggleRow(
            "Save VTOP pages",
            "Keeps a filtered copy in private cache for debugging. Pages can still contain personal details.",
            state.dumpPages,
        ) { repo.setDumpPages(!state.dumpPages) }
    }
}

/**
 * What to notify about: attendance lines, skips, muted courses, reminders before class,
 * and each other kind of alert on its own switch.
 */
@Composable
internal fun NotificationsScreen(route: Route) {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    val p = state.alertPrefs
    fun set(next: AlertPrefs) = repo.setAlertPrefs(next)
    val blocked = state.alerts && !Notifier.permitted(context)
    val openAndroid = {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    RouteScreen(route, "Notifications", if (state.alerts) alertSummary(p) else "Off") {
        InkCard(Modifier.fillMaxWidth(), plateOffset = 4.dp) {
            ToggleRow(
                "Notifications",
                if (blocked) "Blocked in Android settings. Tap to open them." else "Checked after each background sync; reminders at the minute you set.",
                state.alerts,
            ) { if (blocked) openAndroid() else repo.setAlerts(!state.alerts) }
        }
        if (!state.alerts) return@RouteScreen

        val exempt = state.snapshot?.attendanceExempt == true
        SettingsCard("Attendance") {
            if (exempt) {
                InkText("Your CGPA is 9 or more, so attendance doesn't hold you back. These stay off until it does.", style = RisoType.small)
                Spacer(Modifier.height(8.dp))
            }
            ToggleRow("Attendance warnings", "When a course slips, once per change.", p.attendance) { set(p.copy(attendance = !p.attendance)) }
            if (p.attendance) {
                Spacer(Modifier.height(6.dp))
                InkText("Warn me below", style = RisoType.body.copy(fontWeight = FontWeight.SemiBold))
                InkText("75% is VTOP's line; a higher one warns while there's still room.", style = RisoType.small)
                Spacer(Modifier.height(8.dp))
                ChoiceRow(AlertPrefs.WarnLines.map { "$it%" }, AlertPrefs.WarnLines.indexOf(p.warnBelow).coerceAtLeast(0)) { set(p.copy(warnBelow = AlertPrefs.WarnLines[it])) }
                Spacer(Modifier.height(14.dp))
                InkText("When skips run low", style = RisoType.body.copy(fontWeight = FontWeight.SemiBold))
                InkText("Skips are classes you can miss in a row and stay at 75%.", style = RisoType.small)
                Spacer(Modifier.height(8.dp))
                ChoiceRow(listOf("Never", "None left", "1 left", "2 left", "3 left"), AlertPrefs.SkipOptions.indexOf(p.skipsLeft).coerceAtLeast(0)) {
                    set(p.copy(skipsLeft = AlertPrefs.SkipOptions[it]))
                }
            }
        }

        // Each course on its own switch, the closest to the line first.
        val rows = state.snapshot?.attendance.orEmpty().sortedBy { it.percent }
        if (p.attendance && rows.isNotEmpty()) {
            SettingsCard("Courses") {
                InkText("Mute a course you've made peace with; the rest still warn.", style = RisoType.small)
                Spacer(Modifier.height(4.dp))
                rows.forEach { r ->
                    val key = courseKey(r.courseCode, r.classType)
                    val on = key !in p.muted
                    ToggleRow(r.courseName, "${r.classType} · ${r.shown} · ${r.attended}/${r.total}", on) {
                        set(p.copy(muted = if (on) p.muted + key else p.muted - key))
                    }
                }
            }
        }

        SettingsCard("Before class") {
            InkText("A reminder before class, with the room and what missing it would cost.", style = RisoType.small)
            Spacer(Modifier.height(8.dp))
            ChoiceRow(AlertPrefs.BeforeClassOptions.map { if (it == 0) "Off" else "$it min" }, AlertPrefs.BeforeClassOptions.indexOf(p.beforeClass).coerceAtLeast(0)) {
                set(p.copy(beforeClass = AlertPrefs.BeforeClassOptions[it]))
            }
            if (p.beforeClass > 0) {
                Spacer(Modifier.height(14.dp))
                InkText("For", style = RisoType.body.copy(fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(8.dp))
                ChoiceRow(listOf("Courses near the line", "Every class"), if (p.beforeClassNearLine) 0 else 1) { set(p.copy(beforeClassNearLine = it == 0)) }
                Spacer(Modifier.height(6.dp))
                InkText(
                    if (p.beforeClassNearLine) "Near the line: below ${p.warnBelow}%, or two skips or fewer from 75%."
                    else "Every class, with its room.",
                    style = RisoType.small,
                )
                var checks by remember { mutableStateOf(0) }
                androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                    checks++
                    onPauseOrDispose { }
                }
                if (!remember(checks) { me.larpvit.sync.ClassAlarms.exactAllowed(context) }) {
                    Spacer(Modifier.height(6.dp))
                    SettingRow("On the minute", "Reminders can come up to 5 minutes early until you allow alarms and reminders.", "Allow") {
                        me.larpvit.sync.ClassAlarms.askExact(context)
                    }
                }
            }
        }

        if (state.campus.hasMess) SettingsCard("Meals") {
            val nav = LocalNav.current
            SettingRow("Meal reminders", if (p.meals.isEmpty()) "Off. Set them from the bell on the mess menu." else "${p.meals.size} of 4 meals, set from the bell on the mess menu.", "Open") { nav.go(Route.MessMenu) }
        }

        SettingsCard("Also tell me about") {
            ToggleRow("VTOP remarks", "A course marked Debarred or Revoked, or a change in which exams it covers.", p.remarks) { set(p.copy(remarks = !p.remarks)) }
            ToggleRow("New marks", "A quiz, CAT or assignment score as it appears.", p.marks) { set(p.copy(marks = !p.marks)) }
            ToggleRow("Deadlines", "Assignments due today or tomorrow, and your own reminders.", p.deadlines) { set(p.copy(deadlines = !p.deadlines)) }
            ToggleRow("Exams", "The day before, with the time, venue and seat.", p.exams) { set(p.copy(exams = !p.exams)) }
            ToggleRow("Registration", "A new registration window, and 30 minutes before it opens.", p.notices) { set(p.copy(notices = !p.notices)) }
        }

        SettingsCard("Check") {
            var sent by remember { mutableStateOf(false) }
            SettingRow("Send a test", if (sent) "Sent. If nothing showed up, check Android's settings below." else "Posts one notification now, so you see how they look.", "Send") {
                Notifier.post(
                    context,
                    listOf(
                        me.larpvit.data.Alert(
                            me.larpvit.data.AlertChannel.Classes, "test:${System.currentTimeMillis()}",
                            "Notifications on", "Reminders look like this",
                        ),
                    ),
                )
                sent = true
            }
            SettingRow("Sounds and channels", "Android's own settings for each kind of notification.", "Open") { openAndroid() }
        }
    }
}

/** "Below 80% · 1 skip left · 10 min before class". */
private fun alertSummary(p: AlertPrefs): String = listOfNotNull(
    if (!p.attendance) "No attendance warnings" else "Below ${p.warnBelow}%",
    when {
        !p.attendance || p.skipsLeft < 0 -> null
        p.skipsLeft == 0 -> "no skips left"
        else -> "${p.skipsLeft} skip${if (p.skipsLeft == 1) "" else "s"} left"
    },
    if (p.beforeClass > 0) "${p.beforeClass} min before class" else null,
).joinToString(" · ")

/** A numbered-list section of settings: a heavy title over a 2 dp rule. */
@Composable
internal fun SettingsCard(title: String, @Suppress("UNUSED_PARAMETER") icon: RisoIcon? = null, content: @Composable ColumnScope.() -> Unit) {
    ListHead(null, title)
    Column(content = content)
}

/** A setting that's on or off: its name and what it does, the switch at the right. */
@Composable
internal fun ToggleRow(title: String, body: String, on: Boolean, onToggle: () -> Unit) {
    me.larpvit.design.SettingRow(title, Modifier.semantics { stateDescription = if (on) "On" else "Off" }, caption = body, onClick = onToggle) {
        me.larpvit.design.Toggle(on)
    }
}

/** A setting you act on: its name and what it does, a mono action at the right. */
@Composable
internal fun SettingRow(title: String, body: String, action: String, onClick: () -> Unit) {
    me.larpvit.design.SettingRow(title, caption = body, onClick = onClick) {
        me.larpvit.design.Mono(action, color = LocalInks.current.a)
    }
}

/** VTOP's profile photo, decoded once, in a small ink-framed square. */
@Composable
private fun VtopPhoto(dataUri: String) {
    val inks = LocalInks.current
    val bitmap = remember(dataUri) {
        runCatching {
            val bytes = android.util.Base64.decode(dataUri.substringAfter(','), android.util.Base64.DEFAULT)
            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            opts.inJustDecodeBounds = false
            opts.inSampleSize = 1
            while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 512) opts.inSampleSize *= 2
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
        }.getOrNull()
    } ?: return
    Image(
        bitmap, contentDescription = "Your VTOP photo",
        contentScale = ContentScale.Crop,
        modifier = Modifier.padding(end = 14.dp).size(48.dp).clip(CardShape).border(2.dp, inks.text, CardShape),
    )
}

/**
 * Your classes in the phone's calendar app (asks for the calendar permission when you
 * turn it on), kept up to date after each sync; or the semester as a file for other apps.
 */
@Composable
private fun ClassesInCalendar(state: me.larpvit.data.UiState) {
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot = state.snapshot
    var on by remember { mutableStateOf(PhoneCalendar.enabled(context)) }
    var note by remember { mutableStateOf<String?>(null) }
    val color = LocalInks.current.a.toArgb()
    fun add() = scope.launch {
        note = "Adding your classes…"
        note = runCatching { PhoneCalendar.turnOn(context, snapshot!!.classEvents(java.time.LocalDate.now()), color) }
            .fold({ n -> on = true; "$n classes added to \"larpVIT classes\" in your calendar." }, { "Couldn't write to the phone's calendar." })
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) add() else note = "larpVIT needs the calendar permission for this."
    }
    when {
        snapshot?.calendar == null -> SettingRow("Classes in your calendar", "Needs the academic calendar, which comes with the next sync.", "Later") {}
        on -> SettingRow("Classes in your calendar", note ?: "On: \"larpVIT classes\", updated after each sync. Holidays and swapped days included.", "Remove") {
            scope.launch {
                PhoneCalendar.turnOff(context)
                on = false
                note = "Removed from your calendar."
            }
        }
        else -> SettingRow("Classes in your calendar", note ?: "Every class until the semester ends, holidays and swapped days included, in your phone's calendar app.", "Add") {
            if (PhoneCalendar.permitted(context)) add()
            else ask.launch(arrayOf(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.WRITE_CALENDAR))
        }
    }
    if (snapshot?.calendar != null) {
        SettingRow("Classes as a file", "An .ics file of the semester, for calendar apps that import one.", "Share") {
            scope.launch {
                val file = withContext(Dispatchers.IO) {
                    java.io.File(context.cacheDir, "exports").apply { mkdirs() }.resolve("larpVIT classes.ics").apply {
                        writeText(icsOf(snapshot.classEvents(java.time.LocalDate.now()), java.time.Instant.now()))
                    }
                }
                repo.files.share(file)
            }
        }
    }
}
