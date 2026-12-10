package me.larpvit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.Repo
import me.larpvit.data.UiState
import me.larpvit.design.Accent
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Logo
import me.larpvit.design.Mono
import me.larpvit.design.Segments
import me.larpvit.design.TileShape
import me.larpvit.design.Wordmark
import me.larpvit.design.rememberHaptics

/** Before signing in: the logo, your accent and day or night, each change shown at once. */
@Composable
internal fun WelcomeScreen(state: UiState, repo: Repo, onContinue: () -> Unit) {
    val inks = LocalInks.current
    val context = LocalContext.current
    val haptics = rememberHaptics()
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Gutter, vertical = 24.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Logo(size = 96.dp)
        Spacer(Modifier.height(22.dp))
        Wordmark(size = 44.sp)
        Spacer(Modifier.height(10.dp))
        Mono("Attendance · classes · points · campus")
        Spacer(Modifier.height(36.dp))

        Mono("Accent")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Accent.entries.forEach { a ->
                val on = state.look.accentOf == a
                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(TileShape)
                        .then(if (on) Modifier.border(2.dp, inks.text, TileShape) else Modifier)
                        .padding(if (on) 4.dp else 0.dp)
                        .clip(TileShape)
                        .background(if (inks.dark) a.night else a.day)
                        .combinedClickableSafe {
                            haptics.tick()
                            repo.updateLook { it.copy(accent = a.name) }
                        }
                        .semantics { contentDescription = a.label; selected = on },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Mono("Mode")
        Spacer(Modifier.height(8.dp))
        Segments(listOf("Day", "Night", "Auto"), when (state.theme) { 1 -> 0; 2 -> 1; else -> 2 }, { repo.setTheme(when (it) { 0 -> 1; 1 -> 2; else -> 0 }) })

        Spacer(Modifier.height(36.dp))
        InkButton("Sign in with VTOP", onContinue, accent = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        Mono("All of this lives in You › Look")
    }
}
