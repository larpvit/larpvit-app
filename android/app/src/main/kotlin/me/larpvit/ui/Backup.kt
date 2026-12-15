package me.larpvit.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.larpvit.data.Backup
import me.larpvit.data.sizeText
import me.larpvit.design.Figure
import me.larpvit.design.HeavyRule
import me.larpvit.design.IconGlyph
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.SettingRow
import me.larpvit.design.Tile
import me.larpvit.design.TileShape
import me.larpvit.design.Toggle
import me.larpvit.design.Words
import me.larpvit.design.rememberHaptics
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The Drive switches, kept for when the connection lands. */
private class DrivePrefs(context: Context) {
    private val p = context.getSharedPreferences("drive", Context.MODE_PRIVATE)
    var wifi: Boolean
        get() = p.getBoolean("wifi", true)
        set(v) = p.edit().putBoolean("wifi", v).apply()
    var files: Boolean
        get() = p.getBoolean("files", true)
        set(v) = p.edit().putBoolean("files", v).apply()
    var same: Boolean
        get() = p.getBoolean("same", false)
        set(v) = p.edit().putBoolean("same", v).apply()
}

/**
 * Backup: Google Drive (a placeholder, its connection comes later) and, without an account,
 * one .larpvit file you save anywhere and restore from.
 */
@Composable
internal fun BackupScreen(route: Route) {
    val repo = LocalRepo.current
    val inks = LocalInks.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val drive = remember { DrivePrefs(context) }
    var wifi by remember { mutableStateOf(drive.wifi) }
    var files by remember { mutableStateOf(drive.files) }
    var same by remember { mutableStateOf(drive.same) }
    var busy by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableLongStateOf(repo.backedUpAt) }
    val book by repo.points.book.collectAsState()
    val size by produceState(0L, book) { value = withContext(Dispatchers.IO) { Backup.size(repo) } }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backup.Mime)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Saving"
        scope.launch {
            val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { Backup.write(repo, it, files) } != null }.getOrDefault(false)
            busy = null
            if (ok) { haptics.confirm(); last = repo.backedUpAt; note = "Saved" } else { haptics.reject(); note = "Couldn't save it there" }
        }
    }
    var picked by remember { mutableStateOf<android.net.Uri?>(null) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        picked = uri
    }
    fun restoreFile(uri: android.net.Uri) {
        picked = null
        busy = "Restoring"
        scope.launch {
            note = runCatching {
                context.contentResolver.openInputStream(uri)?.use { Backup.read(repo, it) } ?: error("Couldn't open that file.")
            }.fold(
                { r -> haptics.confirm(); "Back: ${r.points} points, ${r.files} files" },
                { e -> haptics.reject(); e.message ?: "Couldn't read that file" },
            )
            busy = null
        }
    }

    picked?.let { uri ->
        PaperSheet(onDismiss = { picked = null }) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Words("Restore this backup?", size = 19.sp, bold = true)
                Words("Notes and files will merge. Matching entries, your picture, appearance, codes and course names may be replaced.", size = 15.sp)
                InkButton("Cancel", { picked = null }, raised = true, fillWidth = true)
                InkButton("Restore backup", { if (picked == uri && busy == null) restoreFile(uri) }, fillWidth = true)
            }
        }
    }

    RouteScreen(route, "Backup", "Stays on this phone unless you back it up.") {
        Tile(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(36.dp).clip(TileShape).background(inks.raised), contentAlignment = Alignment.Center) { IconGlyph(RisoIcon.Cloud, inks.text) }
                Column(Modifier.weight(1f)) {
                    Words("Google Drive", size = 15.sp, bold = true)
                    Mono("Not connected", Modifier.padding(top = 3.dp))
                }
                Box(Modifier.border(1.dp, inks.rule, RoundedCornerShape(2.dp)).padding(horizontal = 7.dp, vertical = 3.dp)) { Mono("Soon") }
            }
            Spacer(Modifier.height(12.dp))
            me.larpvit.design.Rule()
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.weight(1f).padding(top = 10.dp)) {
                    Figure(if (last > 0) Instant.ofEpochMilli(last).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) else "—", 22.sp, color = if (last > 0) inks.text else inks.muted)
                    Mono("Last backup", Modifier.padding(top = 4.dp))
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(inks.rule))
                Column(Modifier.weight(1f).padding(start = 10.dp, top = 10.dp)) {
                    Figure(sizeText(size), 22.sp)
                    Mono("On this phone", Modifier.padding(top = 4.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            InkButton("Connect · coming soon", {}, raised = true, enabled = false, fillWidth = true, modifier = Modifier.fillMaxWidth().alpha(0.6f))
        }

        Spacer(Modifier.height(16.dp))
        HeavyRule()
        SettingRow("Only on Wi-Fi", caption = "Drive backs up when you're on Wi-Fi", onClick = { wifi = !wifi; drive.wifi = wifi }) { Toggle(wifi) }
        SettingRow("Include photos and files", caption = "Off keeps just the points", onClick = { files = !files; drive.files = files }) { Toggle(files) }
        SettingRow("Keep phone and desktop the same", caption = "Through Drive, when it's connected", onClick = { same = !same; drive.same = same }) { Toggle(same) }

        Spacer(Modifier.height(16.dp))
        Mono("Without an account")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkButton("Save a file", {
                val stamp = java.time.LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                runCatching { save.launch("larpVIT $stamp.${Backup.Extension}") }
            }, raised = true, enabled = busy == null, fillWidth = true, modifier = Modifier.weight(1f))
            InkButton("Restore", { runCatching { restore.launch(arrayOf("*/*")) } }, raised = true, enabled = busy == null, fillWidth = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Mono(busy?.let { "$it…" } ?: note ?: "One .larpvit file, for any cloud", maxLines = 2, color = if (note != null && busy == null) inks.text else inks.muted)
    }
}
