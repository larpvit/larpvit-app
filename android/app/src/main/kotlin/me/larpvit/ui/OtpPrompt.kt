package me.larpvit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import me.larpvit.design.InkButton
import me.larpvit.design.InkCard
import me.larpvit.design.InkField
import me.larpvit.design.InkText
import me.larpvit.design.LocalInks
import me.larpvit.design.RisoType

/**
 * VTOP's emailed sign-in code (VIT-AP asks for one now and then). Nothing signs in again
 * while this is up, since a new sign-in would void the code that was sent.
 */
@Composable
internal fun OtpPrompt(modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    SecureWhile(true)
    var code by androidx.compose.runtime.remember { mutableStateOf("") }
    val busy = state.busy != null
    val ready = code.length >= 4 && !busy
    InkCard(modifier.fillMaxWidth(), kind = me.larpvit.design.Kind.Vtop, plate = LocalInks.current.a, plateOffset = 4.dp) {
        InkText("Code from VTOP", style = RisoType.title)
        InkText("VTOP emailed a code to your VIT email to finish signing in. It asks now and then, after a quiet spell or on a new network.", style = RisoType.small)
        Spacer(Modifier.height(12.dp))
        InkField(
            value = code,
            onValueChange = { code = it.filter(Char::isLetterOrDigit).take(8) },
            label = "Code",
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { if (ready) repo.submitOtp(code) }),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        InkButton(state.busy ?: "Sign in", { repo.submitOtp(code) }, enabled = ready, fillWidth = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkButton("Send a new code", { code = ""; repo.resendOtp() }, enabled = !busy, quiet = true, fillWidth = true, modifier = Modifier.weight(1f))
            if (onBack != null) InkButton("Back", onBack, enabled = !busy, quiet = true, fillWidth = true, modifier = Modifier.weight(1f))
        }
        state.error?.takeIf { !busy }?.let {
            Spacer(Modifier.height(8.dp))
            InkText(it, style = RisoType.small.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}
