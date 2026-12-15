package me.larpvit.ui

import me.larpvit.design.LocalInks
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.UiState
import me.larpvit.design.Heading
import me.larpvit.design.InkButton
import me.larpvit.design.InkCard
import me.larpvit.design.InkField
import me.larpvit.design.InkText
import me.larpvit.design.RisoType
import me.larpvit.design.InkChip
import me.larpvit.design.feltClickable
import androidx.compose.ui.semantics.Role
import me.larpvit.vtop.Campus

/**
 * The "poster": sign in with VTOP plus three plain promises. The
 * captcha is solved on the phone by the bundled model, so there is nothing to type but
 * the VTOP username and password.
 */
@Composable
internal fun SignInScreen(state: UiState, onSignIn: (String, String, Campus) -> Unit, onLook: (() -> Unit)? = null) {
    var regNo by rememberSaveable { mutableStateOf("") }
    var campus by rememberSaveable { mutableStateOf(state.campus) }
    SecureWhile(true)
    var password by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val busy = state.busy != null
    val ready = regNo.isNotBlank() && password.isNotEmpty() && !busy
    val submit = {
        if (ready) {
            focus.clearFocus()
            onSignIn(regNo.trim(), password, campus)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Gutter, vertical = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            me.larpvit.design.Logo(size = 48.dp)
            Spacer(Modifier.width(12.dp))
            me.larpvit.design.Wordmark(size = 26.sp)
        }
        Spacer(Modifier.height(36.dp))
        me.larpvit.design.Figure("Sign in with VTOP", 34.sp, maxLines = 2)
        Spacer(Modifier.height(12.dp))
        me.larpvit.design.Mono("On this phone · only VTOP · no tracking", maxLines = 2)
        Spacer(Modifier.height(26.dp))

        if (state.otpWait) {
            val repo = LocalRepo.current
            OtpPrompt(onBack = { repo.cancelOtp() })
            return@Column
        }

        // Each campus runs its own VTOP; this picks whose.
        me.larpvit.design.Mono("Campus")
        Spacer(Modifier.height(8.dp))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Campus.entries.forEach { c ->
                Box(Modifier.feltClickable(enabled = !busy, role = Role.Button) { campus = c }) { InkChip(c.label, solid = campus == c) }
            }
        }
        Spacer(Modifier.height(16.dp))

        InkField(
            value = regNo,
            onValueChange = { regNo = it.filterNot(Char::isWhitespace).uppercase() },
            label = "VTOP username",
            enabled = !busy,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        InkField(
            value = password,
            onValueChange = { password = it },
            label = "VTOP password",
            secret = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
        InkButton(state.busy ?: "Sign in", { submit() }, enabled = ready, fillWidth = true, modifier = Modifier.fillMaxWidth())
        AnimatedVisibility(busy) { SignInSteps(signInStep(state.busy)) }
        if (onLook != null && !busy) {
            Spacer(Modifier.height(12.dp))
            InkButton("Change the look", onLook, quiet = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
        }
        // The Play build: a way in without a VTOP account, for Play's reviewers and the curious.
        if (me.larpvit.BuildConfig.PLAY && !busy) {
            val repo = LocalRepo.current
            val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as android.app.Application
            Spacer(Modifier.height(12.dp))
            InkButton("Look around with sample data", { me.larpvit.Demo.start(app, repo) }, quiet = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
        }

        AnimatedVisibility(state.error != null && !busy) {
            me.larpvit.design.AccentBlock(Modifier.fillMaxWidth().padding(top = 18.dp), dots = false) {
                me.larpvit.design.Words(state.error.orEmpty(), size = 14.sp, bold = true)
            }
        }
        Spacer(Modifier.height(18.dp))
        me.larpvit.design.Caption("Wrong passwords aren't retried: VTOP locks accounts after a few failures.")
    }
}

private val SignInStepNames = listOf("Connecting", "Captcha", "Signing in")

/** Which step of signing in [busy] is: 0 connecting, 1 the captcha, 2 checking the password. */
internal fun signInStep(busy: String?): Int = when {
    busy == null -> 0
    busy.contains("captcha", ignoreCase = true) -> 1
    busy.startsWith("Signing in") -> 2
    else -> 0
}

/** The steps as a row of dots and names: done in ink B, the current one solid, the rest outlined. */
@Composable
private fun SignInSteps(step: Int) {
    val inks = LocalInks.current
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        SignInStepNames.forEachIndexed { i, name ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .then(if (i <= step) Modifier.background(if (i == step) inks.a else inks.text, CircleShape) else Modifier.border(1.5.dp, inks.rule, CircleShape)),
                )
                Spacer(Modifier.width(6.dp))
                InkText(name, style = RisoType.small.copy(fontWeight = if (i == step) FontWeight.SemiBold else FontWeight.Normal))
            }
        }
    }
}
