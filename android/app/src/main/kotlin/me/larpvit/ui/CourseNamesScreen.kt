package me.larpvit.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import me.larpvit.design.feltClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.suggestCode
import me.larpvit.data.suggestName
import me.larpvit.design.HeavyRule
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoType
import me.larpvit.design.TileShape
import me.larpvit.design.Words
import me.larpvit.design.rememberHaptics

/**
 * Your names and short codes for courses. They show everywhere the course does; leave a
 * name empty for VTOP's. One button takes every suggestion.
 */
@Composable
internal fun CourseNamesScreen(route: Route) {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    val haptics = rememberHaptics()
    val courses = remember(state.snapshot?.syncedAt) { repo.vtopCourses() }
    RouteScreen(route, "Names & colors") {
        if (courses.isEmpty()) {
            Mono("Your courses show here after the first sync")
            return@RouteScreen
        }
        InkButton("Use all suggestions", {
            courses.forEach { (code, vtop) ->
                if (state.aliases[code].isNullOrBlank()) repo.setAlias(code, suggestName(vtop))
                if (state.codes[code].isNullOrBlank()) repo.setCode(code, suggestCode(suggestName(vtop)))
            }
            haptics.confirm()
        }, raised = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(14.dp))
        HeavyRule()
        courses.forEach { (code, vtop) ->
            androidx.compose.runtime.key(code) {
                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Mono(vtop, maxLines = 2)
                    Spacer(Modifier.height(6.dp))
                    NameAndCode(
                        name = state.aliases[code].orEmpty(),
                        code = state.codes[code].orEmpty(),
                        nameHint = suggestName(vtop),
                        codeHint = suggestCode(state.aliases[code]?.ifBlank { null } ?: suggestName(vtop)),
                        label = vtop,
                        onName = { repo.setAlias(code, it) },
                        onCode = { repo.setCode(code, it) },
                    )
                    CourseColors(code, state.look.courseColors[code])
                }
                me.larpvit.design.Rule()
            }
        }
    }
}

/** The two boxes side by side: your name for the course, and its short code. */
@Composable
internal fun NameAndCode(name: String, code: String, nameHint: String, codeHint: String, label: String, onName: (String) -> Unit, onCode: (String) -> Unit) {
    var n by remember(label) { mutableStateOf(name) }
    var c by remember(label) { mutableStateOf(code) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.weight(1f)) {
            Field(n, nameHint, "Your name for $label", KeyboardCapitalization.Words) { n = it.take(40); onName(n) }
        }
        Box(Modifier.width(84.dp)) {
            Field(c, codeHint, "Short code", KeyboardCapitalization.Characters, center = true) { c = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(5); onCode(c) }
        }
    }
}

@Composable
private fun Field(value: String, hint: String, description: String, caps: KeyboardCapitalization, center: Boolean = false, onChange: (String) -> Unit) {
    val inks = LocalInks.current
    Box(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(TileShape)
            .background(inks.surface)
            .border(1.dp, inks.rule, TileShape)
            .padding(horizontal = 12.dp),
        contentAlignment = if (center) Alignment.Center else Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Words(hint, size = 15.sp, color = inks.muted, maxLines = 1, align = if (center) TextAlign.Center else TextAlign.Start)
        BasicTextField(
            value, onChange,
            Modifier.fillMaxWidth().semantics { contentDescription = description },
            textStyle = RisoType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = inks.text, textAlign = if (center) TextAlign.Center else TextAlign.Start),
            cursorBrush = SolidColor(inks.a),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = caps, imeAction = ImeAction.Next),
        )
    }
}

/** Hold any course name: rename it right there. */
@Composable
internal fun RenameSheet(courseCode: String, onDismiss: () -> Unit) {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    val vtop = repo.vtopCourses().firstOrNull { it.first == courseCode }?.second ?: courseCode
    PaperSheet(onDismiss) {
        Mono(vtop, maxLines = 2)
        Spacer(Modifier.height(8.dp))
        NameAndCode(
            name = state.aliases[courseCode].orEmpty(),
            code = state.codes[courseCode].orEmpty(),
            nameHint = suggestName(vtop),
            codeHint = suggestCode(state.aliases[courseCode]?.ifBlank { null } ?: suggestName(vtop)),
            label = vtop,
            onName = { repo.setAlias(courseCode, it) },
            onCode = { repo.setCode(courseCode, it) },
        )
        CourseColors(courseCode, state.look.courseColors[courseCode])
        Spacer(Modifier.height(10.dp))
        InkButton("Save", onDismiss, fillWidth = true, modifier = Modifier.fillMaxWidth())
    }
}

private val palette = listOf(
    "Default" to null, "Red" to 0xffb63445.toInt(), "Orange" to 0xffad5019.toInt(),
    "Green" to 0xff267447.toInt(), "Teal" to 0xff007575.toInt(), "Blue" to 0xff285caa.toInt(),
    "Violet" to 0xff7045ad.toInt(), "Pink" to 0xffab326f.toInt(),
)

@Composable
private fun CourseColors(code: String, current: Int?) {
    val repo = LocalRepo.current
    val inks = LocalInks.current
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        palette.forEach { (name, color) ->
            val active = current == color
            Box(Modifier.size(44.dp).semantics {
                contentDescription = "$code color, $name"
                selected = active
            }.feltClickable {
                repo.updateLook { look ->
                    look.copy(courseColors = if (color == null) look.courseColors - code else look.courseColors + (code to color))
                }
            }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(34.dp).then(if (active) Modifier.border(2.dp, inks.text, CircleShape) else Modifier)
                    .padding(5.dp).background(color?.let { Color(it) } ?: inks.raised, CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (color == null) Words("×", size = 16.sp)
                }
            }
        }
    }
}
