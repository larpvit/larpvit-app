package me.larpvit.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.larpvit.data.Snapshot
import me.larpvit.design.InkButton
import me.larpvit.design.InkCard
import me.larpvit.design.InkChip
import me.larpvit.design.InkField
import me.larpvit.design.InkText
import me.larpvit.design.Kind
import me.larpvit.design.RisoType
import me.larpvit.design.Rule
import me.larpvit.design.feltClickable
import me.larpvit.vtop.MoodleDeadline
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Study's way in to Moodle, for a campus that has one: how much is due, a tap away. */
@Composable
internal fun MoodleLink(snapshot: Snapshot) {
    val state by LocalRepo.current.state.collectAsState()
    if (state.campus.moodle == null) return
    val nav = LocalNav.current
    val now = System.currentTimeMillis() / 1000
    val open = snapshot.moodle.count { it.due >= now }
    InkButton(
        when {
            !state.moodleSignedIn -> "Moodle deadlines · sign in"
            open == 0 -> "Moodle · nothing due"
            else -> "Moodle · $open due"
        },
        { nav.go(Route.Moodle) },
        quiet = true,
        fillWidth = true,
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
    )
}

/** What's due on the campus Moodle: its own sign-in, then the dashboard's timeline as a list. */
@Composable
internal fun MoodleScreen(route: Route) {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val host = state.campus.moodle?.removePrefix("https://")
    RouteScreen(route, "Moodle", "Deadlines from ${host ?: "your campus Moodle"}. Its own sign-in, not VTOP's.") {
        if (host == null) {
            InkText("larpVIT doesn't know a Moodle for ${state.campus.label} yet.", style = RisoType.small)
            return@RouteScreen
        }
        error?.let { ErrorNote(it) { error = null } }
        if (!state.moodleSignedIn) {
            var user by remember { mutableStateOf("") }
            SecureWhile(true)
    var pass by remember { mutableStateOf("") }
            InkText("Sign in with your Moodle username and password. larpVIT keeps them encrypted on this phone and only reads what's due; it never submits anything.", style = RisoType.small, modifier = Modifier.padding(bottom = 12.dp))
            InkField(user, { user = it.take(60) }, "Moodle username", modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
            Spacer(Modifier.height(10.dp))
            InkField(pass, { pass = it.take(100) }, "Moodle password", modifier = Modifier.fillMaxWidth(), secret = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Spacer(Modifier.height(14.dp))
            InkButton(
                if (busy) "Signing in" else "Sign in to Moodle",
                {
                    busy = true
                    scope.launch {
                        error = repo.moodleSignIn(user, pass)
                        if (error == null) pass = ""
                        busy = false
                    }
                },
                enabled = !busy && user.isNotBlank() && pass.isNotEmpty(),
                fillWidth = true,
                modifier = Modifier.fillMaxWidth(),
            )
            return@RouteScreen
        }
        val snapshot = state.snapshot
        val list = snapshot?.moodle.orEmpty()
        val now = System.currentTimeMillis() / 1000
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun day(d: MoodleDeadline) = Instant.ofEpochSecond(d.due).atZone(zone).toLocalDate()
        val overdue = list.filter { it.due < now }
        val week = list.filter { it.due >= now && day(it).toEpochDay() - today.toEpochDay() < 7 }
        val later = list.filter { it.due >= now && day(it).toEpochDay() - today.toEpochDay() >= 7 }

        @Composable
        fun Group(label: String, items: List<MoodleDeadline>) {
            if (items.isEmpty()) return
            GroupLabel(label)
            InkCard(Modifier.fillMaxWidth(), kind = Kind.Assignments, plateOffset = 3.dp) {
                items.forEachIndexed { i, d ->
                    if (i > 0) Rule()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .feltClickable(enabled = Uri.parse(d.url).let { it.scheme == "https" && !it.host.isNullOrBlank() }, role = Role.Button) {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            InkText(d.name, style = RisoType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
                            InkText(listOf(d.course, d.action).filter { it.isNotBlank() }.joinToString(" · "), style = RisoType.small, maxLines = 2)
                        }
                        Spacer(Modifier.width(10.dp))
                        InkChip(dueText(d, zone, today), solid = d.due < now || day(d) == today)
                    }
                }
            }
        }

        if (list.isEmpty()) InkText(if (snapshot?.moodleAt == 0L) "Reading Moodle…" else "Nothing due on Moodle for the next two months.", style = RisoType.small)
        Group("Overdue", overdue)
        Group("This week", week)
        Group("Later", later)
        Spacer(Modifier.height(16.dp))
        InkButton(
            if (busy) "Reading Moodle" else "Refresh",
            {
                busy = true
                scope.launch {
                    error = repo.moodleRefresh()
                    busy = false
                }
            },
            enabled = !busy,
            quiet = true,
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        InkText("Tap one to open it on Moodle. Due today or tomorrow comes as a deadline alert, like VTOP's.", style = RisoType.small)
        Spacer(Modifier.height(10.dp))
        Row { Spacer(Modifier.weight(1f)); androidx.compose.foundation.layout.Box(Modifier.feltClickable(role = Role.Button) { repo.moodleSignOut() }) { InkChip("Sign out of Moodle") } }
    }
}

/** "Today 23:59", "Tomorrow 17:00", "Fri 12 Dec", "2 days late". */
private fun dueText(d: MoodleDeadline, zone: ZoneId, today: LocalDate): String {
    val at = Instant.ofEpochSecond(d.due).atZone(zone)
    val days = at.toLocalDate().toEpochDay() - today.toEpochDay()
    val time = at.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH))
    return when {
        d.due < System.currentTimeMillis() / 1000 -> if (days == 0L) "Was due $time" else "${-days} day${if (days == -1L) "" else "s"} late"
        days == 0L -> "Today $time"
        days == 1L -> "Tomorrow $time"
        else -> at.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))
    }
}
