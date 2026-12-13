package me.larpvit.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import me.larpvit.design.InkButton
import me.larpvit.vtop.Campus

internal fun Context.openResource(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { Toast.makeText(this, "Couldn’t open a browser", Toast.LENGTH_SHORT).show() }
}

@Composable
internal fun PastPapers(code: String) {
    val context = LocalContext.current
    val state by LocalRepo.current.state.collectAsState()
    val (name, directory) = when (state.campus) {
        Campus.Vellore -> "ExamCooker" to "https://examcooker.acmvit.in/past_papers"
        Campus.Chennai -> "V Help" to "https://www.vhelpcc.com/"
        Campus.Ap -> "PaperVault" to "https://kunal4060.github.io/papervault/"
        Campus.Bhopal -> "VIT Bhopal PYQ" to "https://vitbhopal-pyq.vercel.app/vit-bhopal-pyq"
    }
    val key = code.trim().uppercase()
    val direct = state.campus == Campus.Vellore && key.matches(Regex("[A-Z]{3,5}[0-9]{3,4}[A-Z]?"))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (direct) {
            InkButton("$key papers ↗", { context.openResource("$directory/$key") }, Modifier.weight(1f), quiet = true)
            InkButton("ExamCooker · All ↗", { context.openResource(directory) }, Modifier.weight(1f), quiet = true)
        } else {
            InkButton("Past papers · $name ↗", { context.openResource(directory) }, quiet = true)
        }
    }
}
