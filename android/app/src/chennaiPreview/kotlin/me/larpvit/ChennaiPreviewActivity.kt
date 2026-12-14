package me.larpvit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import me.larpvit.data.Snapshot
import me.larpvit.design.RisoTheme
import me.larpvit.ui.*
import me.larpvit.ui.map.MapTab
import me.larpvit.vtop.Campus
import me.larpvit.vtop.Semester

/** The standalone debug preview uses a blank schedule and never loads a student account. */
class ChennaiPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = me.larpvit.data.Repo(applicationContext)
        val snapshot = Snapshot(Semester("preview", "Preview"), emptyList(), emptyList(), emptyList(), 0L, emptyList())
        setContent {
            val inks = repo.state.value.look.inks(isSystemInDarkTheme())
            val nav = remember { Nav(mutableStateListOf()) {} }
            CompositionLocalProvider(LocalRepo provides repo, LocalNav provides nav) {
                RisoTheme(inks, lessMotion = false, haptics = true) {
                    Box(Modifier.fillMaxSize().background(inks.paper).safeDrawingPadding()) {
                        MapTab(snapshot, Campus.Chennai) { finish() }
                    }
                }
            }
        }
    }
}
