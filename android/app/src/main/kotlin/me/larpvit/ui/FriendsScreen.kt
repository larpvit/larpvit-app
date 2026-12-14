@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package me.larpvit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import me.larpvit.data.SharedBreak
import me.larpvit.data.sharedBreaks
import me.larpvit.data.breakMatches
import me.larpvit.data.classesOn
import me.larpvit.data.weekOf
import me.larpvit.design.RuledRow
import me.larpvit.design.Words
import me.larpvit.design.LocalInks
import androidx.compose.ui.unit.sp
import me.larpvit.ui.map.showOnMap
import me.larpvit.data.SharedClass
import me.larpvit.data.blockOf
import me.larpvit.data.WeekCode
import me.larpvit.data.clock
import me.larpvit.data.effectiveCalendar
import me.larpvit.data.freeTogether
import me.larpvit.data.shared
import me.larpvit.design.InkButton
import me.larpvit.design.InkField
import me.larpvit.design.InkText
import me.larpvit.design.RisoType
import java.time.LocalDate

/**
 * Swap weeks with friends by QR code (or a message) and see when you're all out of class,
 * and which block each of you is coming from. Only slots and blocks are shared, phone to
 * phone; nothing goes to a server.
 */
@Composable
internal fun FriendsScreen(route: Route) {
    val repo = LocalRepo.current
    val state by repo.state.collectAsState()
    val context = LocalContext.current
    var scanning by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var updating by rememberSaveable { mutableStateOf<Long?>(null) }
    var mode by rememberSaveable { mutableStateOf(if (state.friends.isEmpty()) 2 else 0) }
    fun accept(text: String): Boolean {
        val ok = repo.addFriend(text, updating)
        note = if (!ok) "No valid timetable found. Check the code and campus." else if (updating == null) "Friend added." else "Week updated."
        if (ok) updating = null
        return ok
    }
    if (scanning) {
        BackHandler { scanning = false }
        QrScanner(
            onCode = { code ->
                scanning = false
                accept(code)
            },
            onClose = { scanning = false },
        )
        return
    }
    val s = state.snapshot
    val mine = s?.timetable.orEmpty().shared()
    val defaultName = s?.profile?.name?.substringBefore(' ')?.lowercase()?.replaceFirstChar { it.uppercase() }.orEmpty()
    val name = state.shareName.ifBlank { defaultName }
    // Your FFCS plan travels the same way, for friends lining up next semester.
    val planned = state.plan.second.map { SharedClass(it.slot.replace(" ", "").uppercase(), blockOf(it.venue)) }.distinct()
    var sharePlan by rememberSaveable { mutableStateOf(false) }
    val showing = if (sharePlan && planned.isNotEmpty()) planned else mine
    val code = WeekCode.encode(name.ifBlank { "Friend" }.let { if (showing === planned) "${it.take(23)} · plan" else it }, showing)

    val now = currentMinute()
    val today = now.toLocalDate()
    val calendar = remember(s) { s?.effectiveCalendar() }
    val friends = state.friends.sortedBy { it.name.lowercase() }
    val current = friends.filterNot { it.plan }
    val requested = route as? Route.FreeGap
    val minute = now.hour * 60 + now.minute
    val gaps = remember(s, now) {
        val week = s?.let(::weekOf).orEmpty()
        (0L..6L).flatMap { offset ->
            val d = today.plusDays(offset)
            classesOn(week, d, calendar).zipWithNext().mapNotNull { (a, b) ->
                val from = maxOf(a.meeting.end, if (offset == 0L) minute else 0)
                if (b.meeting.start - from >= 30) Route.FreeGap(d.toEpochDay(), from, b.meeting.start) else null
            }
        }
    }
    var chosen by rememberSaveable { mutableStateOf<List<Long>?>((route as? Route.FriendWeek)?.let { listOf(it.friend) }) }
    val selected = current.filter { chosen?.contains(it.id) != false }
    var picking by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var nickname by rememberSaveable { mutableStateOf("") }
    val groups = current.flatMap { it.groups }.distinct().sorted()
    RouteScreen(route, "Friends") {
        ChoiceRow(listOf("My break", "Together", "Manage"), mode) { mode = it; picking = false; query = ""; note = null }
        Spacer(Modifier.height(12.dp))
        note?.let { InkText(it, style = RisoType.small) }
        if (mode != 2) {
            if (current.isEmpty()) {
                LinkRow("Add a current week", "Manage") { mode = 2 }
                return@RouteScreen
            }
            LinkRow(if (selected.size == current.size) "All friends" else "${selected.size} of ${current.size} selected",
                if (picking) "Done" else "Choose", preview = if (selected.size in 1..3) selected.joinToString { it.name } else null) {
                picking = !picking; query = ""
            }
            if (picking) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallChip("All", chosen == null) { chosen = null; group = "" }
                    SmallChip("Clear", selected.isEmpty()) { chosen = emptyList(); group = "" }
                    groups.forEach { g -> SmallChip(g, group == g) { group = g; chosen = current.filter { g in it.groups }.map { it.id } } }
                }
                InkField(group, { group = it.take(24) }, "Group name", modifier = Modifier.fillMaxWidth())
                if (group.isNotBlank() && (selected.isNotEmpty() || group.trim() in groups)) {
                    val label = group.trim()
                    LinkRow(if (selected.isEmpty()) "Delete $label" else if (label in groups) "Update $label" else "Save $label", "${selected.size} people") {
                        repo.saveGroup(label, selected.map { it.id }); group = ""; picking = false
                    }
                }
                InkField(query, { query = it }, "Search friends", modifier = Modifier.fillMaxWidth())
                current.filter { it.name.contains(query, true) }.forEach { friend ->
                    val on = friend in selected
                    FriendRow(friend.name, if (on) "Selected" else "Add", active = on) {
                        val ids = selected.map { it.id }
                        chosen = if (on) ids - friend.id else ids + friend.id
                    }
                }
                return@RouteScreen
            }
            if (selected.isEmpty()) {
                InkText("Choose at least one friend.", style = RisoType.body)
                return@RouteScreen
            }
            if (mine.isEmpty()) {
                InkText("Sync your timetable first.", style = RisoType.body)
                return@RouteScreen
            }
            if (mode == 0) {
                val gap = requested ?: gaps.firstOrNull()
                if (gap == null) LinkRow("No breaks between classes this week", "Together") { mode = 1 }
                else {
                    val date = LocalDate.ofEpochDay(gap.date)
                    val order = if (calendar == null) date.dayOfWeek.value else calendar.timetableDay(date)
                    val matches = remember(selected, gap, order) { order?.let { breakMatches(selected, it, gap.start, gap.end) }.orEmpty() }
                    ListHead(null, "${date.dayOfWeek.name.take(3)} ${date.dayOfMonth} · ${clock(gap.start)} – ${clock(gap.end)}")
                    InkText("${matches.size} of ${selected.size} free for at least 30 min", style = RisoType.body)
                    var expanded by remember(gap.date) { mutableStateOf<Long?>(null) }
                    val buckets = matches.groupBy { it.windows.first().let { w -> w.start to w.end } }
                    buckets.entries.forEachIndexed { i, (range, people) ->
                        val grouped = matches.size > 6 && people.size > 1
                        var visible by remember(range, people) { mutableStateOf(i == 0) }
                        if (grouped) {
                            FriendRow("${clock(range.first)} – ${clock(range.second)}", "${people.size} ${if (visible) "−" else "+"}") { visible = !visible }
                        }
                        if (!grouped || visible) people.forEach { m ->
                            val w = m.windows.first()
                            val open = expanded == m.friend.id
                            FriendRow(m.friend.name, if (grouped) (if (open) "Less" else "Details") else "${clock(w.start)}–${clock(w.end)}", preview = if (open) listOfNotNull(
                                w.comingFrom.values.firstOrNull()?.takeIf { it.isNotBlank() }?.let { "From $it" },
                                m.next?.takeIf { it.isNotBlank() }?.let { "Next $it" },
                            ).joinToString(" · ").ifBlank { "No nearby class details" } else null) { expanded = if (open) null else m.friend.id }
                            if (open) m.windows.drop(1).forEach { InkText("Also ${clock(it.start)}–${clock(it.end)}", style = RisoType.small) }
                        }
                    }
                    val busy = selected.filter { f -> matches.none { it.friend.id == f.id } }
                    if (busy.isNotEmpty()) {
                        var show by remember { mutableStateOf(false) }
                        LinkRow("No shared half hour", "${busy.size} friends") { show = !show }
                        if (show) InkText(busy.joinToString { it.name }, style = RisoType.body)
                    }
                }
            } else {
                val computed by androidx.compose.runtime.produceState<List<SharedBreak>?>(null, selected, now, mine, calendar) {
                    value = null
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        (0L..6L).flatMap { offset ->
                            val d = today.plusDays(offset)
                            val day = (if (calendar == null) d.dayOfWeek.value else calendar.timetableDay(d)) ?: return@flatMap emptyList()
                            if (day == 7) return@flatMap emptyList()
                            freeTogether(mapOf("You" to mine), day).flatMap { w ->
                                sharedBreaks(d, breakMatches(selected, day, maxOf(w.start, if (offset == 0L) minute else 0), w.end))
                            }
                        }
                    }
                }
                val options = computed
                if (options == null) {
                    InkText("Checking shared breaks…", style = RisoType.small)
                    return@RouteScreen
                }
                val full = options.filter { it.members.size == selected.size }
                ListHead(null, if (full.isEmpty()) "Most people free" else "Free together")
                if (full.isEmpty()) InkText(if (options.isEmpty()) "No shared half hour in the next seven days." else "No full overlap in the next seven days.", style = RisoType.small)
                val results = full.ifEmpty { options.sortedWith(compareByDescending<SharedBreak> { it.members.size }.thenByDescending { it.end - it.start }).take(5) }
                var open by remember { mutableStateOf<String?>(null) }
                results.forEach { b ->
                    val key = "${b.date}-${b.start}-${b.end}"
                    LinkRow("${clock(b.start)} – ${clock(b.end)}", "${b.members.size}/${selected.size}",
                        preview = "${b.date.dayOfWeek.name.take(3)} ${b.date.dayOfMonth} · ${length(b.end - b.start)}") { open = if (open == key) null else key }
                    if (open == key) {
                        val day = calendar?.timetableDay(b.date) ?: b.date.dayOfWeek.value
                        val people = b.members.associate { it.name to it.classes } + ("You" to mine)
                        val origins = freeTogether(people, day).firstOrNull { it.start <= b.start && it.end >= b.end }?.comingFrom.orEmpty()
                        people.keys.forEach { who -> InkText(listOfNotNull(who, origins[who]?.takeIf { it.isNotBlank() }?.let { "from $it" }).joinToString(" · "), style = RisoType.body) }
                        if (state.campus == me.larpvit.vtop.Campus.Vellore) MeetingPoint(origins.values.toList())
                    }
                }
            }
            InkText("Based on shared slots and your calendar. Exams and personal plans may differ.", style = RisoType.small, modifier = Modifier.padding(top = 14.dp))
            return@RouteScreen
        }
        var share by rememberSaveable { mutableStateOf(false) }
        LinkRow("Your QR code", if (share) "Close" else "Share") { share = !share }
        if (!share) {
            val target = friends.find { it.id == updating }
            if (target != null) LinkRow("Updating ${target.name}", "Cancel") { updating = null }
            InkButton("Scan a friend's code", { note = null; scanning = true }, fillWidth = true, modifier = Modifier.fillMaxWidth())
            var pasting by remember { mutableStateOf(false) }
            var pasted by remember { mutableStateOf("") }
            Spacer(Modifier.height(8.dp))
            if (!pasting) {
                InkButton("Paste a code they sent", { pasting = true }, quiet = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
            } else {
                InkField(pasted, { pasted = it }, "Their message or code", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                InkButton(if (target == null) "Add" else "Update ${target.name}", {
                    if (accept(pasted)) { pasting = false; pasted = "" }
                }, fillWidth = true, modifier = Modifier.fillMaxWidth())
            }

            Spacer(Modifier.height(22.dp))
            InkField(query, { query = it }, "Search friends · ${friends.size}", modifier = Modifier.fillMaxWidth())
            friends.filter { it.name.contains(query, true) }.forEach { f ->
                val stamp = if (f.updated > 0) java.time.Instant.ofEpochMilli(f.updated).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString() else "Unknown date"
                FriendRow(f.name, if (editing == f.id) "Close" else "Edit", preview = if (f.plan) "FFCS plan · $stamp" else "${f.classes.size} ${if (f.classes.size == 1) "slot" else "slots"} · $stamp") {
                    editing = if (editing == f.id) null else f.id; nickname = f.name
                }
                if (editing == f.id) {
                    InkField(nickname, { nickname = it.take(30) }, "Nickname", modifier = Modifier.fillMaxWidth())
                    LinkRow("Save name", null) {
                        if (repo.renameFriend(f.id, nickname.trim())) editing = null else note = "Choose a unique name."
                    }
                    LinkRow("Update timetable", "Scan or paste above") { updating = f.id; editing = null; query = "" }
                    var confirm by remember(f.id) { mutableStateOf(false) }
                    LinkRow(if (confirm) "Confirm removal of ${f.name}" else "Remove", null) {
                        if (confirm) { repo.removeFriend(f.id); editing = null; if (updating == f.id) updating = null } else confirm = true
                    }
                }
            }
            return@RouteScreen
        }
        GroupLabel("Your code")
        if (planned.isNotEmpty()) {
            ChoiceRow(listOf("This semester", "FFCS plan"), if (sharePlan) 1 else 0) { sharePlan = it == 1 }
            if (sharePlan) InkText("Your FFCS plan's slots, for friends planning next semester with you. It shows to them as \"${name.ifBlank { "Friend" }} · plan\".", style = RisoType.small, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(10.dp))
        }
        if (showing.isEmpty()) {
            InkText("Your code shows here once your timetable has synced.", style = RisoType.small)
            return@RouteScreen
        }
        InkField(name, { repo.setShareName(it.take(30)) }, "Shown to friends as", modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            QrImage(code, 220.dp, description = "Your week as a QR code, for a friend to scan")
        }
        Spacer(Modifier.height(10.dp))
        InkText("${showing.size} classes: their slots and blocks, and the name above. Nothing else.", style = RisoType.small)
        Spacer(Modifier.height(10.dp))
        InkButton("Send it as a message", { shareText(context, "My week on larpVIT", "My week on larpVIT, for free time together. Paste this into larpVIT → Free time with friends:\n\n$code") }, quiet = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
    }
}

/** 140 → "2 h 20", 45 → "45 min". */
private fun length(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

@Composable
private fun MeetingPoint(blocks: List<String>) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    androidx.compose.runtime.LaunchedEffect(repo) { repo.maps.ensure() }
    val state by repo.maps.state.collectAsState()
    val map = state.map ?: return
    val points = blocks.filter { it.isNotBlank() }.mapNotNull { code -> me.larpvit.map.Places.resolve(map, code)?.let { code to it } }
    if (points.size < 2) return
    val best = points.minBy { (_, p) -> points.sumOf { (_, q) -> kotlin.math.hypot(p.lat - q.lat, p.lon - q.lon) } }.first
    LinkRow("Meet at $best", "Map", preview = "Shortest total straight-line distance among known starting blocks") { nav.showOnMap(repo, best) }
}

@Composable
private fun FriendRow(name: String, detail: String, active: Boolean = false, preview: String? = null, onClick: () -> Unit) {
    val inks = LocalInks.current
    RuledRow(onClick = onClick, description = listOfNotNull(name, detail, preview).joinToString(", ")) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Words(name, size = 16.sp, bold = true, maxLines = 2)
            if (!preview.isNullOrBlank()) Words(preview, size = 14.sp, color = inks.muted, maxLines = 3)
        }
        Words(detail, size = 15.sp, medium = true, color = if (active) inks.a else inks.text)
    }
}
