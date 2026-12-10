package me.larpvit.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import me.larpvit.data.Repo
import me.larpvit.data.UiState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import me.larpvit.design.Figure
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Logo
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.Segments
import me.larpvit.design.SettingRow
import me.larpvit.design.Toggle
import me.larpvit.sync.BackgroundSync
import me.larpvit.sync.Notifier

/**
 * Once, after the first sync: alerts, background sync and which semester, each a row you
 * can skip. All of it is in Settings too.
 */
@Composable
internal fun SetupScreen(state: UiState, repo: Repo, onDone: () -> Unit) {
    val context = LocalContext.current
    // Android's own screens come back here; re-read what they changed when we're resumed.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checks++ }
    val allowed = remember(checks) { Notifier.permitted(context) }
    val unrestricted = remember(checks) { BackgroundSync.unrestricted(context) }

    val inks = LocalInks.current
    Column(
        Modifier
            .fillMaxSize()
            .background(inks.paper)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Gutter, vertical = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Logo(size = 40.dp, description = null)
            Figure("Set up", 34.sp)
        }
        Spacer(Modifier.height(8.dp))
        Mono("Each one optional · all in You › Settings")

        ListHead("01", "Alerts")
        SettingRow(
            "Notify me", caption = "Attendance, marks, due, exams", icon = RisoIcon.Bell,
            onClick = if (allowed) null else ({
                repo.askedForNotifications = true
                if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }),
        ) { Mono(if (allowed) "On" else "Allow", color = if (allowed) inks.muted else inks.a) }
        val p = state.alertPrefs
        SettingRow(
            "Before class", caption = "10 min ahead, courses near 75%", icon = RisoIcon.Clock,
            onClick = { repo.setAlertPrefs(p.copy(beforeClass = if (p.beforeClass > 0) 0 else 10, beforeClassNearLine = true)) },
        ) { Toggle(p.beforeClass > 0) }

        ListHead("02", "Sync")
        SettingRow(
            "In the background", caption = "x:15 and x:45 · never 1–6 am", icon = RisoIcon.Sync,
            onClick = { repo.setBackground(!state.background) },
        ) { Toggle(state.background) }
        if (state.background && !unrestricted) {
            SettingRow(
                "With the screen off", caption = "Some phones pause apps", icon = RisoIcon.Lock,
                onClick = { BackgroundSync.askUnrestricted(context) },
            ) { Mono("Allow", color = inks.a) }
        }

        val snapshot = state.snapshot
        if (snapshot != null && snapshot.semesters.size > 1) {
            ListHead("03", "Semester")
            Spacer(Modifier.height(10.dp))
            val shown = snapshot.semesters.take(3)
            Segments(
                shown.map { shortSemester(it.name) },
                shown.indexOfFirst { it.id == snapshot.semester.id },
                { i -> shown.getOrNull(i)?.takeIf { it.id != snapshot.semester.id }?.let { repo.chooseSemester(it.id) } },
            )
        }

        Spacer(Modifier.height(28.dp))
        InkButton("Done", {
            repo.askedForNotifications = true
            onDone()
        }, accent = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
    }
}

/** "Fall Semester 2026-27 - VLR" as "Fall 26-27": enough to tell them apart on a segment. */
internal fun shortSemester(name: String): String {
    val base = name.substringBefore(" - ").trim()
    val season = base.substringBefore(" ").ifBlank { base }
    val years = Regex("""20(\d\d)-(\d\d)""").find(base)?.let { "${it.groupValues[1]}-${it.groupValues[2]}" }
    return if (years != null) "$season $years" else base
}
