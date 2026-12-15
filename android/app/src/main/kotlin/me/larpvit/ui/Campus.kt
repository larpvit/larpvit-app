package me.larpvit.ui

import me.larpvit.data.vtopDate
import me.larpvit.data.timesOn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import me.larpvit.map.Places
import me.larpvit.ui.map.Scene
import me.larpvit.ui.map.SceneBuilding
import me.larpvit.ui.map.Shape
import me.larpvit.ui.map.sceneFor
import kotlin.math.max
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.Meal
import me.larpvit.data.MessDay
import me.larpvit.data.Messes
import me.larpvit.data.Snapshot
import me.larpvit.data.UiState
import me.larpvit.data.on
import me.larpvit.data.planFor
import me.larpvit.data.sheetOn
import me.larpvit.data.weekOf
import me.larpvit.design.Avatar
import me.larpvit.design.Figure
import me.larpvit.design.HeavyRule
import me.larpvit.design.IconBox
import me.larpvit.design.IconGlyph
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.RuledRow
import me.larpvit.design.Segments
import me.larpvit.design.SettingRow
import me.larpvit.design.Tile
import me.larpvit.design.TileShape
import me.larpvit.design.Words
import me.larpvit.ui.map.MapTab
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** The next meal: today's next one, or tomorrow's breakfast. */
internal data class NextMeal(val meal: Meal, val date: LocalDate, val at: LocalTime?, val items: List<String>)

internal fun nextMeal(messId: String, now: LocalDateTime = LocalDateTime.now()): NextMeal? {
    val mess = Messes.of(messId)
    for (d in 0..1) {
        val date = now.toLocalDate().plusDays(d.toLong())
        val menu = mess.on(date) as? MessDay.Menu ?: continue
        val times = mess.timesOn(date)
        val meal = Meal.entries.firstOrNull { m -> d > 0 || (times[m]?.end?.let { it > now.toLocalTime() } ?: false) } ?: continue
        return NextMeal(meal, date, times[meal]?.start, menu.meals[meal].orEmpty())
    }
    return null
}

/** Campus: the next meal and the map up top, hostel if you live in one, then three lists. */
@Composable
internal fun CampusTab(state: UiState, snapshot: Snapshot) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val campus by repo.campus.state.collectAsState()
    TabColumn {
        TabTitle("Campus")
        Spacer(Modifier.height(14.dp))
        if (!state.campus.hasMess) {
            LibraryTile(state.campus)
            if (state.campus.hasMap) {
                Spacer(Modifier.height(8.dp))
                MapTile(snapshot, Modifier.fillMaxWidth().height(156.dp)) { nav.go(Route.Map) }
            }
        }
        else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val now = currentMinute()
            val meal = remember(state.alertPrefs.mess, now) { nextMeal(state.alertPrefs.mess, now) }
            val mess = Messes.of(state.alertPrefs.mess)
            Tile(
                Modifier.weight(1.2f).fillMaxHeight().defaultMinSize(minHeight = 132.dp),
                onClick = { nav.go(Route.MessMenu) },
                description = meal?.let { "Mess, ${it.meal.title} at ${it.at?.toString() ?: "its time"}: ${it.items.take(3).joinToString()}. Opens the full menu." } ?: "Mess menu",
            ) {
                Mono("Mess · ${meal?.meal?.title ?: "menu"}" + if (meal != null && meal.date != LocalDate.now()) " · tomorrow" else "", color = inks.a)
                Spacer(Modifier.height(8.dp))
                Figure(meal?.at?.toString() ?: "—", 26.sp)
                Spacer(Modifier.height(6.dp))
                Words(meal?.items?.take(3)?.joinToString(", ")?.ifBlank { null } ?: "No sheet for today", size = 13.sp, bold = true, maxLines = 2)
                Spacer(Modifier.weight(1f).defaultMinSize(minHeight = 6.dp))
                Mono(mess.name.removeSuffix(" Mess").removeSuffix(" mess") + " →")
            }
            MapTile(snapshot, Modifier.weight(1f).fillMaxHeight().defaultMinSize(minHeight = 132.dp)) { nav.go(Route.Map) }
        }
        if (snapshot.profile?.hostel != null) {
            Spacer(Modifier.height(8.dp))
            val laundry = me.larpvit.data.Laundry.dayFor(state.alertPrefs, state.campus, snapshot.profile?.hostel, snapshot.profile?.gender.orEmpty())
                ?.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
            Tile(Modifier.fillMaxWidth(), onClick = { nav.go(Route.Hostel) }, description = "Hostel: leave, night slip, mess change" + (laundry?.let { ", laundry on $it" } ?: "")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Mono("Hostel", color = inks.a)
                    Words(laundry?.let { "Laundry $it · leave · night slip" } ?: "Leave · night slip · mess change", Modifier.weight(1f), size = 14.sp, medium = true, maxLines = 1)
                    Mono("→")
                }
            }
        }

        val unread = (campus.classMessages + campus.proctorMessages).filterNot { it.hashCode() in campus.seenMessages }
        val latest = unread.maxByOrNull { vtopDate(it.date) ?: LocalDate.MIN }
        val event = snapshot.feeds.events.filter { it.date?.isBefore(LocalDate.now()) == false }.minByOrNull { it.date!! }
        val circularsWeek = snapshot.feeds.circulars.size
        ListHead("01", "News")
        LinkRow("Messages", unread.size.takeIf { it > 0 }?.toString(), hot = latest != null,
            preview = latest?.let { it.course.ifBlank { it.from } + " · " + it.text }) { nav.go(Route.Messages) }
        LinkRow("Circulars", circularsWeek.takeIf { it > 0 }?.let { "$it" }) { nav.go(Route.Circulars) }
        LinkRow("What's open", snapshot.feeds.windows.take(2).joinToString(" · ") { it.title.substringBefore(' ') }.ifBlank { null }) { nav.go(Route.Windows) }
        LinkRow("Spot-light", campus.spotlight.size.takeIf { it > 0 }?.let { "$it notices" }) { nav.go(Route.Spotlight) }

        ListHead("02", "Clubs and sports")
        LinkRow("Club events", event?.date?.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)),
            preview = event?.title ?: snapshot.feeds.events.firstOrNull { it.date == null }?.title) { nav.go(Route.Events) }
        LinkRow("All clubs", null) { nav.go(Route.ClubDirectory) }
        LinkRow("Sports and gym", null) { nav.go(Route.Sports) }

        ListHead("03", "People")
        LinkRow("Faculty reviews", "Offline") { nav.go(Route.FacultyReviews) }
        LinkRow("Proctor, HOD, dean", campus.proctor?.name?.let(::titleCase)) { nav.go(Route.People) }
        LinkRow("Faculty projects", snapshot.feeds.projects.size.takeIf { it > 0 }?.let { "$it open" }) { nav.go(Route.Projects) }
        LinkRow("Free with friends", null) { nav.go(Route.Friends) }

        ListHead("04", "Help")
        if (state.campus == me.larpvit.vtop.Campus.Vellore) {
            val context = androidx.compose.ui.platform.LocalContext.current
            LinkRow("Library account", "WebOPAC ↗", preview = "Sign in to search or renew books") {
                context.openResource("https://webopac.vit.ac.in/")
            }
        }
        LinkRow("Emergency numbers", state.campus.label) { nav.go(Route.Emergency) }
    }
}

/** The library's catalogue, for a campus whose catalogue is open: find a book, see if it's on the shelf. */
@Composable
private fun LibraryTile(campus: me.larpvit.vtop.Campus) {
    if (campus.library == null) return
    val nav = LocalNav.current
    val inks = LocalInks.current
    Tile(Modifier.fillMaxWidth(), onClick = { nav.go(Route.Library) }, description = "Library: search the catalogue and see what's on the shelf") {
        Mono("Library", color = inks.a)
        Spacer(Modifier.height(8.dp))
        Figure("Find a book", 26.sp)
        Spacer(Modifier.height(8.dp))
        Mono("Search →")
    }
}

@Composable
internal fun ListHead(number: String?, title: String) {
    me.larpvit.design.SectionHead(title, Modifier.padding(top = 18.dp, bottom = 8.dp), number = number, size = 20.sp)
    HeavyRule()
}

/** A row of a numbered list: its name and a live hint at the right, or the accent tag when something's new. */
@Composable
internal fun LinkRow(title: String, hint: String?, hot: Boolean = false, preview: String? = null, onClick: () -> Unit) {
    val inks = LocalInks.current
    RuledRow(onClick = onClick, padding = 12.dp, description = listOfNotNull(title, hint, preview).joinToString(", ")) {
        Column(Modifier.weight(1f)) {
            Words(title, size = 15.sp, medium = true, maxLines = 1)
            if (!preview.isNullOrBlank()) Words(preview, Modifier.padding(top = 3.dp, end = 8.dp), size = 13.sp, color = inks.muted, maxLines = 2)
        }
        if (hint != null) {
            if (hot) {
                Box(Modifier.clip(RoundedCornerShape(2.dp)).background(inks.a).padding(horizontal = 7.dp, vertical = 3.dp)) {
                    Mono("$hint new", color = inks.on)
                }
            } else Mono(hint)
        }
    }
}

/**
 * The campus itself, cut down to a tile: the real ground, water, roads and buildings around
 * your next class, its building on the accent. Before the map is fetched, just the word.
 */
@Composable
private fun MapTile(snapshot: Snapshot, modifier: Modifier, onClick: () -> Unit) {
    val inks = LocalInks.current
    val repo = LocalRepo.current
    val store = if (repo.state.value.campus == me.larpvit.vtop.Campus.Chennai) repo.chennaiMap else repo.maps
    val st by store.state.collectAsState()
    // The phone keeps a copy (and the app ships one), so this is a disk read, not a fetch.
    LaunchedEffect(store) { store.ensure() }
    val now = currentMinute()
    val plan = remember(snapshot, now) { planFor(weekOf(snapshot), now, snapshot.calendar) }
    val venue = (plan.now ?: plan.next)?.course?.venue?.takeIf { it.isNotBlank() }
    val scene = remember(st.map) { st.map?.let(::sceneFor) }
    val spot = remember(scene, venue) { if (scene != null && venue != null) Places.resolve(scene.map, venue) else null }
    val target = remember(scene, spot) {
        if (scene == null || spot == null) null
        else scene.x(spot.lon).let { x -> scene.y(spot.lat).let { y -> Triple(x, y, scene.buildingAt(x, y)) } }
    }
    val mini = remember(scene) { scene?.let(::MiniMap) }
    val night = inks.dark
    val land = Color(if (night) 0xFF15171A else 0xFFEFE8DA)
    val grass = Color(if (night) 0xFF1A2A1D else 0xFFD3D9B4)
    val water = Color(if (night) 0xFF123039 else 0xFF86A9AE)
    val road = Color(if (night) 0xFF2B2D32 else 0xFFFBF7EE)
    val roof = Color(if (night) 0xFF3A3C42 else 0xFFF6F1E6)
    val wall = Color(if (night) 0xFF202125 else 0xFFB9B2A3)
    val litWall = Color(if (night) 0xFF2C2E33 else 0xFFD6CFBF)
    val accentWall = lerp(inks.a, Color.Black, 0.35f)
    val what = when {
        spot != null -> spot.building.ifBlank { spot.title }
        venue != null -> venue
        else -> null
    }
    Tile(modifier, onClick = onClick, description = "Campus map" + (what?.let { ". Next class in $it" } ?: ""), contentPadding = PaddingValues(0.dp)) {
        Box(Modifier.fillMaxSize()) {
            if (mini != null && scene != null) {
                Canvas(Modifier.fillMaxSize().clip(TileShape)) {
                    drawRect(land)
                    val cx = target?.first ?: scene.midX
                    val cy = target?.second ?: scene.midY
                    // About 260 m across the tile around your class, the whole campus without one.
                    val span = if (target != null) 260f else max(scene.width, scene.height) * 0.75f
                    val k = size.width / span
                    withTransform({
                        translate(size.width / 2, size.height * 0.36f)
                        scale(k, -k, Offset.Zero)
                        translate(-cx, -cy)
                    }) {
                        drawPath(mini.green, grass)
                        drawPath(mini.water, water)
                        drawPath(mini.roads, road, style = Stroke(7f))
                        // Each block stands up: walls stacked from the ground, then the roof on top,
                        // the far ones first so the near ones cover them. Your class's block in the accent.
                        for (b in mini.blocks) {
                            val mine = b.building === target?.third
                            val lift = b.building.height * 1.1f
                            val steps = 8
                            for (i in 0 until steps) {
                                translate(0f, lift * i / steps) { drawPath(b.path, if (mine) accentWall else if (i == steps - 1) litWall else wall) }
                            }
                            translate(0f, lift) { drawPath(b.path, if (mine) inks.a else roof) }
                        }
                    }
                    if (target != null && target.third == null) {
                        drawCircle(inks.a, 5.dp.toPx(), Offset(size.width / 2, size.height * 0.36f))
                    }
                }
            } else {
                IconGlyph(RisoIcon.Map, inks.muted, Modifier.align(Alignment.Center).size(34.dp))
            }
            if (venue != null) Canvas(Modifier.fillMaxSize()) {
                val start = Offset(size.width * 0.13f, size.height * 0.22f)
                val end = Offset(size.width * 0.5f, size.height * 0.36f)
                val line = Path().apply {
                    moveTo(start.x, start.y)
                    lineTo(size.width * 0.30f, start.y)
                    lineTo(size.width * 0.30f, end.y)
                    lineTo(end.x, end.y)
                }
                drawPath(line, inks.a, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.dp.toPx()))))
                drawCircle(inks.text, 4.dp.toPx(), start)
                drawCircle(inks.paper, 7.dp.toPx(), end)
                drawCircle(inks.a, 5.dp.toPx(), end)
            }
            Column(
                Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(2.dp)).background(inks.paper).padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Mono(if (what != null) "Map · next class" else "Map", color = inks.text)
                if (what != null) {
                    Spacer(Modifier.height(2.dp))
                    Mono(what, maxLines = 1)
                }
            }
        }
    }
}

/** The campus as three paths in metres, built once for the tile. */
private class MiniMap(scene: Scene) {
    fun path(sh: Shape) = Path().apply {
        if (sh.size == 0) return@apply
        moveTo(sh.x[0], sh.y[0])
        for (i in 1 until sh.size) lineTo(sh.x[i], sh.y[i])
        close()
    }
    private fun all(shapes: List<Shape>) = Path().apply { shapes.forEach { addPath(path(it)) } }
    val green = all(scene.green)
    val water = all(scene.water)
    class Block(val building: SceneBuilding, val path: Path)
    /** North first: drawn from the back of the view to the front. */
    val blocks = scene.buildings.sortedByDescending { it.shape.cy }.map { Block(it, path(it.shape)) }
    val roads = Path().apply {
        for (r in scene.roads) {
            val sh = r.shape
            if (sh.size < 2) continue
            moveTo(sh.x[0], sh.y[0])
            for (i in 1 until sh.size) lineTo(sh.x[i], sh.y[i])
        }
    }
}

/** The map, full screen, with a way back. */
@Composable
internal fun MapScreen(route: Route) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val state by repo.state.collectAsState()
    val snapshot = state.snapshot ?: return
    Box(Modifier.fillMaxSize().background(inks.paper)) {
        MapTab(snapshot) { nav.back() }
    }
}

/**
 * You: opened from the avatar. Your requests and records on VTOP, what you've made yours,
 * and settings.
 */
@Composable
internal fun YouScreen(route: Route) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val state by repo.state.collectAsState()
    val snapshot = state.snapshot
    val name = snapshot?.profile?.name?.let(::titleCase) ?: "You"
    RouteScreen(route, "", actions = { IconBox(RisoIcon.Search, "Search everything", { nav.go(Route.Find) }) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MascotAvatar(state.mascot, 64.dp, "Your mascot, tap to change it") { nav.go(Route.Mascot) }
            Column(Modifier.weight(1f)) {
                Figure(name, 24.sp, maxLines = 2)
                Spacer(Modifier.height(4.dp))
                Mono(listOfNotNull(state.regNo?.takeIf { it.isNotBlank() }, snapshot?.semester?.name).joinToString(" · "), maxLines = 2)
            }
        }
        Spacer(Modifier.height(14.dp))
        Segments(listOf("Day", "Night", "Auto"), when (state.theme) { 1 -> 0; 2 -> 1; else -> 2 }, { repo.setTheme(when (it) { 0 -> 1; 1 -> 2; else -> 0 }) })

        ListHead(null, "Personalise")
        SettingRow("Look", icon = RisoIcon.Palette, onClick = { nav.go(Route.Look) }) {
            Box(Modifier.size(24.dp).clip(TileShape).background(inks.a))
        }
        SettingRow("Home and picture", icon = RisoIcon.Home, onClick = { nav.go(Route.EditHome) }) {
            HomePicture(state.look, state.pictureAt, repo.picturePhoto, Modifier.size(34.dp).clip(TileShape))
        }
        SettingRow("Course names & colors", icon = RisoIcon.Pencil, onClick = { nav.go(Route.CourseNames) }) {
            snapshot?.timetable?.firstOrNull()?.let { Mono(state.chipCode(snapshot, it.courseCode)) }
        }
        ListHead("01", "Requests")
        LinkRow("Course feedback", null) { nav.go(Route.CourseFeedback) }
        LinkRow("Bonafide", null) { nav.go(Route.Bonafide) }
        LinkRow("Paper seeing", null) { nav.go(Route.PaperSeeing) }

        ListHead("02", "Records")
        TwoColumns(
            listOf(
                "Receipts and dues" to Route.Money, "Gate log" to Route.Gate,
                "Certificates" to Route.Certificates, "Activities and QCM" to Route.Activities,
                "Sign-in activity" to Route.SignIns, "Rules and FAQ" to Route.Rules,
            ),
        ) { nav.go(it) }

        ListHead("03", "Yours")
        TwoColumns(
            listOf(
                "Downloads" to Route.Downloads, "Scan to PDF" to null, "Trash" to Route.Trash,
            ),
        ) { r -> if (r == null) repo.scanner.open(me.larpvit.scan.ScanTarget()) else nav.go(r) }

        ListHead("04", "Settings")
        SettingRow("Notifications", icon = RisoIcon.Bell, onClick = { nav.go(Route.Notifications) }) { IconGlyph(RisoIcon.Next, inks.muted) }
        SettingRow("Sync and semester", icon = RisoIcon.Sync, onClick = { nav.go(Route.SettingsPage("sync")) }) { IconGlyph(RisoIcon.Next, inks.muted) }
        SettingRow("On this phone", icon = RisoIcon.Lock, onClick = { nav.go(Route.SettingsPage("phone")) }) { IconGlyph(RisoIcon.Next, inks.muted) }
        SettingRow("Backup", caption = "File · Drive soon", icon = RisoIcon.Cloud, onClick = { nav.go(Route.Backup) }) { IconGlyph(RisoIcon.Next, inks.muted) }
        SettingRow("About larpVIT", caption = remember { me.larpvit.sync.AutoUpdate.current(context) }, icon = RisoIcon.Info, onClick = { nav.go(Route.SettingsPage("about")) }) { IconGlyph(RisoIcon.Next, inks.muted) }
    }
}

/** Short links two to a row, ruled. */
@Composable
private fun <T> TwoColumns(items: List<Pair<String, T>>, onClick: (T) -> Unit) {
    items.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { (label, target) ->
                Box(Modifier.weight(1f)) {
                    RuledRow(onClick = { onClick(target) }, padding = 12.dp, description = label) {
                        Words(label, Modifier.weight(1f), size = 14.sp, medium = true, maxLines = 1)
                    }
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
