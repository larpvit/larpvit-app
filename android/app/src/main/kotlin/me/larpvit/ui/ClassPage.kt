package me.larpvit.ui

import me.larpvit.design.feltCombinedClickable
import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.larpvit.data.renamed
import me.larpvit.data.stem
import me.larpvit.data.Attachment
import me.larpvit.data.ClassMeeting
import me.larpvit.data.ClassSlot
import me.larpvit.data.Point
import me.larpvit.data.RemindKind
import me.larpvit.data.ShareAs
import me.larpvit.data.Snapshot
import me.larpvit.data.classesOn
import me.larpvit.data.clock
import me.larpvit.data.openAttachment
import me.larpvit.data.shareMeetings
import me.larpvit.data.weekOf
import me.larpvit.design.Figure
import me.larpvit.design.IconBox
import me.larpvit.design.IconGlyph
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoIcon
import me.larpvit.design.RisoType
import me.larpvit.design.Tile
import me.larpvit.design.TileShape
import me.larpvit.design.Words
import me.larpvit.design.rememberHaptics
import me.larpvit.scan.ClassSpot
import me.larpvit.scan.ScanTarget
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val DayShort: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)
internal val DayLong: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** Every meeting of [course] within ~4 months either side of [around], in order. */
internal fun Snapshot.meetingsOf(course: String, around: LocalDate): List<Pair<LocalDate, ClassSlot>> {
    val week = weekOf(this)
    return (-120L..120L).flatMap { d ->
        val date = around.plusDays(d)
        classesOn(week, date, calendar).filter { it.course.courseCode == course }.map { date to it }
    }
}

/** The class at [start] on [date], or the course's first timetable entry when the day doesn't have it. */
internal fun Snapshot.slotAt(course: String, date: LocalDate, start: Int): ClassSlot? =
    classesOn(weekOf(this), date, calendar).firstOrNull { it.course.courseCode == course && it.meeting.start == start }
        ?: weekOf(this).values.flatten().firstOrNull { it.course.courseCode == course && it.meeting.start == start }
        ?: weekOf(this).values.flatten().firstOrNull { it.course.courseCode == course }

internal fun Long.toLocal(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())

/** "THU 17" for a bell this week or later; "TODAY 20:00" for one today. */
internal fun bellText(at: Long): String {
    val t = at.toLocal()
    return if (t.toLocalDate() == LocalDate.now()) "Today ${clock(t.hour * 60 + t.minute)}" else t.format(DayShort)
}

/** Points and class pages stay out of screenshots and Recents when you ask for it. */
@Composable
internal fun SecureWhile(on: Boolean) {
    val activity = LocalContext.current as? Activity ?: return
    val window = activity.window ?: return
    DisposableEffect(on, window) {
        if (on) {
            SecureWhileHolders.acquire(window)
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            // Only the last holder for this window clears the flag, so leaving a nested
            // secure screen (for example an OTP prompt) cannot expose one still active.
            if (on && SecureWhileHolders.release(window)) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

/**
 * One meeting of a class: its points (a line each, with a bell, a pin, a tick), its photos
 * and files, and a bar to add more. Previous and next step through the course's meetings.
 */
@Composable
internal fun ClassPageScreen(route: Route.ClassPage) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val state by repo.state.collectAsState()
    val snapshot = state.snapshot ?: return
    SecureWhile(state.look.hideNotes)

    var date by rememberSaveable { mutableStateOf(route.date) }
    var start by rememberSaveable { mutableStateOf(route.start) }
    val day = classPageDateOrNull(date)
    if (day == null || start !in 0..1439) {
        RouteScreen(route, "Class notes") { Words("This saved class has an invalid date or time.") }
        return
    }
    val slot = remember(snapshot, date, start) { snapshot.slotAt(route.code, day, start) }
    val meetings = remember(snapshot, route.code) { snapshot.meetingsOf(route.code, LocalDate.now()) }
    val here = meetings.indexOfFirst { it.first == day && it.second.meeting.start == start }
    val prev = if (here > 0) meetings[here - 1] else meetings.lastOrNull { it.first < day }
    val next = if (here >= 0 && here < meetings.lastIndex) meetings[here + 1] else meetings.firstOrNull { it.first > day }

    val name = slot?.course?.courseName ?: route.code
    val book by repo.points.book.collectAsState()
    val (points, files) = book.on(route.code, date, start)
    val ordered = points.filter { !it.done }.sortedWith(compareByDescending<Point> { it.remindAt != null || it.pinned }.thenBy { it.created }) +
        points.filter { it.done }.sortedBy { it.created }

    var undo by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    LaunchedEffect(undo) { if (undo != null) { delay(6000); undo = null } }
    var editing by remember { mutableStateOf<Point?>(null) }
    var reminding by remember { mutableStateOf<Point?>(null) }
    var sharing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Attachment?>(null) }

    // Hold a point or a file to start picking; while anything is picked, a tap picks or drops.
    val picked = remember { mutableStateListOf<String>() }
    val selecting = picked.isNotEmpty()
    fun pick(id: String) { if (id in picked) picked.remove(id) else picked.add(id) }
    // Another class, or a picked thing removed elsewhere: let go of what's no longer here.
    LaunchedEffect(date, start) { picked.clear() }
    LaunchedEffect(points, files) {
        val here = (points.map { it.id } + files.map { it.id }).toSet()
        picked.retainAll { it in here }
    }
    BackHandler(enabled = selecting) { picked.clear() }
    val pickedPoints = points.filter { it.id in picked }
    val pickedFiles = files.filter { it.id in picked }

    fun trash(ids: List<String>, what: String) {
        repo.points.trash(ids)
        haptics.tick()
        undo = what to ids
    }

    // The capture bar's four ways in.
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = shot?.let { File(it) }
        if (ok && f != null && f.exists() && f.length() > 0) {
            // Null means the book could not be saved (keep removes the file and the store
            // toasts), so only confirm a photo that was actually kept.
            if (repo.points.keep(route.code, date, start, f, Attachment.Photo, "Photo ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMM HH.mm", Locale.ENGLISH))}.jpg", "image/jpeg") != null) {
                haptics.confirm()
            }
        } else f?.delete()
        shot = null
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { uris ->
        scope.launch { uris.forEach { repo.points.attach(route.code, date, start, it, Attachment.Photo) } }
    }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        scope.launch { uris.forEach { repo.points.attach(route.code, date, start, it, Attachment.File) } }
    }

    fun shoot() {
        val f = repo.points.newFile("jpg")
        shot = f.path
        runCatching { camera.launch(FileProvider.getUriForFile(context, context.packageName + ".files", f)) }
    }
    // The app holds the camera permission for Scan, so Android won't hand a photo to the
    // camera app until it's granted: ask first, then shoot.
    val cameraOk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) shoot() }
    fun snap() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) shoot()
        else cameraOk.launch(android.Manifest.permission.CAMERA)
    }
    // Opened from Snap the board or Add a point: straight into the camera or the field, once.
    var arrived by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!arrived && route.then == "snap") snap()
        if (!arrived && route.then == "scan") {
            repo.scanner.open(ScanTarget(spot = ClassSpot(route.code, date, start, "$name ${day.format(DayLong)}")))
        }
        arrived = true
    }

    Column(Modifier.fillMaxSize().background(inks.paper)) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Gutter)
                .padding(top = 8.dp, bottom = 16.dp),
        ) {
            if (selecting) {
                SelectionBar(
                    count = picked.size,
                    onClose = { picked.clear() },
                    onAll = {
                        picked.clear()
                        picked.addAll(ordered.map { it.id } + files.map { it.id })
                    },
                    onRename = pickedFiles.singleOrNull()?.takeIf { pickedPoints.isEmpty() }?.let { a -> { renaming = a } },
                    onShare = { sharing = true },
                    onRemove = {
                        val ids = picked.toList()
                        picked.clear()
                        trash(ids, if (ids.size == 1) "1 item removed" else "${ids.size} items removed")
                    },
                )
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                BackButton { nav.back() }
                Spacer(Modifier.weight(1f))
                val spot = remember(slot?.course?.venue) { slot?.course?.venue?.let { repo.indoor.find(it) } }
                if (spot != null) {
                    IconBox(RisoIcon.Floors, "Floor plan for ${slot?.course?.venue}", { nav.go(Route.Floor(spot.building, spot.floor, spot.room)) })
                    Spacer(Modifier.width(8.dp))
                }
                IconBox(RisoIcon.Share, "Share this class", { sharing = true })
            }
            Spacer(Modifier.height(12.dp))
            Mono(
                listOfNotNull(if (slot?.isLab == true) "Lab" else "Theory", slot?.course?.venue?.takeIf { it.isNotBlank() }).joinToString(" · "),
                color = inks.a,
            )
            Spacer(Modifier.height(6.dp))
            Figure(name, 32.sp, maxLines = 2)
            LinkRow("Course overview", route.code) { nav.go(Route.Overview(route.code)) }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconBox(RisoIcon.Back, "Previous class", {
                    prev?.let { date = it.first.toString(); start = it.second.meeting.start; haptics.tick() }
                }, tint = if (prev == null) inks.rule else inks.text)
                Tile(Modifier.weight(1f).defaultMinSize(minHeight = 44.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Figure(day.format(DayLong), 16.sp)
                        Spacer(Modifier.width(8.dp))
                        Mono(clock(start))
                    }
                }
                IconBox(RisoIcon.Next, "Next class", {
                    next?.let { date = it.first.toString(); start = it.second.meeting.start; haptics.tick() }
                }, tint = if (next == null) inks.rule else inks.text)
            }

            // VTOP has you absent for this one: say you were there or on duty, and it counts now.
            val key = slot?.attendance?.let { "${it.courseCode}|${it.classType}" }
            val absent = remember(snapshot, key, date) {
                key?.let { k -> snapshot.history[k].orEmpty().filter { me.larpvit.data.vtopDate(it.date) == day && it.status == me.larpvit.vtop.AttendanceDay.Status.Absent } }.orEmpty()
            }
            absent.forEach { line ->
                val mark = state.corrections.firstOrNull { it.course == key && it.date == line.date && it.slot == line.slot }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Mono(if (mark == null) "Absent on VTOP" else "Counted in", Modifier.weight(1f), color = if (mark == null) inks.a else inks.muted)
                    listOf(false to "Was there", true to "OD").forEach { (od, label) ->
                        val on = mark != null && mark.onDuty == od
                        Spacer(Modifier.width(6.dp))
                        SmallChip(if (on) "✓ $label" else label, on, description = "$label for this class") {
                            if (mark != null) repo.toggleCorrection(key!!, line.date, line.slot, mark.onDuty)
                            if (!on) repo.toggleCorrection(key!!, line.date, line.slot, od)
                            haptics.tick()
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            AddPoint(focus = route.then == "write", onAdd = { text, bell ->
                repo.points.add(route.code, date, start, text)?.let { p ->
                    haptics.tick()
                    if (bell) reminding = p
                }
            })

            ordered.forEach { p ->
                androidx.compose.runtime.key(p.id) {
                    PointRow(
                        p,
                        onTick = { repo.points.tick(p, !p.done); haptics.tick() },
                        onOpen = { if (selecting) pick(p.id) else editing = p },
                        selecting = selecting,
                        checked = p.id in picked,
                        onHold = { pick(p.id) },
                    )
                }
            }

            if (files.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                AttachmentGrid(
                    files,
                    picked = picked,
                    onOpen = { a ->
                        if (selecting) pick(a.id)
                        else if (!openAttachment(context, repo.points, a)) haptics.reject()
                    },
                    onHold = { a -> pick(a.id) },
                )
            }
            if (points.isEmpty() && files.isEmpty()) {
                Spacer(Modifier.height(18.dp))
                Mono("Nothing kept yet", Modifier.fillMaxWidth(), align = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }

        undo?.let { (what, ids) ->
            UndoBar(what, Modifier.padding(horizontal = Gutter, vertical = 8.dp)) {
                repo.points.restore(ids)
                undo = null
            }
        }
        CaptureBar(
            onCamera = ::snap,
            onPhoto = { runCatching { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
            onFile = { runCatching { documents.launch(arrayOf("*/*")) } },
            onScan = { repo.scanner.open(ScanTarget(spot = ClassSpot(route.code, date, start, "$name ${day.format(DayLong)}"))) },
        )
    }

    editing?.let { p ->
        PointSheet(
            p,
            onDismiss = { editing = null },
            onSave = { repo.points.update(p.copy(text = it)); editing = null },
            onBell = { editing = null; reminding = p },
            onKeep = { repo.points.update(p.copy(pinned = !p.pinned)); editing = null },
            onDelete = { editing = null; trash(listOf(p.id), "Point removed") },
        )
    }
    reminding?.let { p ->
        RemindSheet(
            nextClass = meetings.firstOrNull { LocalDateTime.of(it.first, LocalTime.of(it.second.meeting.start / 60, it.second.meeting.start % 60)) > LocalDateTime.now() }
                ?.let { LocalDateTime.of(it.first, LocalTime.of(it.second.meeting.start / 60, it.second.meeting.start % 60)) },
            onDismiss = { reminding = null },
            onPick = { at, kind ->
                val now = repo.points.point(p.id) ?: p
                if (at == null) {
                    repo.points.remind(now, null, null, name)
                    repo.points.update(now.copy(pinned = true, remindAt = null, remindKind = null))
                } else repo.points.remind(now, at, kind, name)
                haptics.confirm()
                reminding = null
            },
        )
    }
    renaming?.let { file ->
        RenameSheet(file, onDismiss = { renaming = null }, onRemove = {
            renaming = null
            picked.remove(file.id)
            trash(listOf(file.id), if (file.image) "Photo removed" else "File removed")
        }, onRenamed = { renaming = null; picked.clear() })
    }
    if (sharing) {
        // What's picked, if anything; else the whole class. Only files picked: send them as they are.
        val sendPoints = if (selecting) pickedPoints else points
        val sendFiles = if (selecting) pickedFiles else files
        ShareSheet(
            onDismiss = { sharing = false },
            initial = if (sendPoints.isEmpty() && sendFiles.isNotEmpty()) ShareAs.Files else ShareAs.Pdf,
            count = if (selecting) picked.size else null,
        ) { how ->
            sharing = false
            scope.launch {
                shareMeetings(context, repo.points, listOf(ClassMeeting(route.code, name, date, start, sendPoints, sendFiles)), how, "$name ${day.format(DayLong)}")
                picked.clear()
            }
        }
    }
}

/** Over a class page while things are picked: how many, and what to do with them. */
@Composable
private fun SelectionBar(count: Int, onClose: () -> Unit, onAll: () -> Unit, onRename: (() -> Unit)?, onShare: () -> Unit, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        IconBox(RisoIcon.Close, "Cancel selection", onClose)
        Figure("$count selected", 22.sp, Modifier.weight(1f))
        Box(Modifier.combinedClickableSafe(onAll).padding(8.dp)) { Mono("All") }
        if (onRename != null) IconBox(RisoIcon.Pencil, "Rename", onRename)
        IconBox(RisoIcon.Trash, "Remove selected", onRemove)
        IconBox(RisoIcon.Share, "Share selected", onShare, fill = LocalInks.current.a, tint = LocalInks.current.on)
    }
}

/** The one-line field with its 2 dp rule, and a bell that adds the point and asks when. */
@Composable
private fun AddPoint(focus: Boolean = false, onAdd: (String, Boolean) -> Unit) {
    val inks = LocalInks.current
    var text by rememberSaveable { mutableStateOf("") }
    val focuser = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(focus) { if (focus) runCatching { focuser.requestFocus() } }
    fun add(bell: Boolean) {
        if (text.isBlank()) return
        onAdd(text, bell)
        text = ""
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .drawBehind { drawRect(inks.text, Offset(0f, size.height - 2.dp.toPx()), Size(size.width, 2.dp.toPx())) },
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) Words("Add a point", size = 16.sp, color = inks.muted)
            BasicTextField(
                text, { text = it.replace("\n", " ") },
                Modifier.fillMaxWidth().focusRequester(focuser).semantics { contentDescription = "Add a point" },
                textStyle = RisoType.body.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = inks.text),
                cursorBrush = SolidColor(inks.a),
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add(false) }),
            )
        }
        IconBox(RisoIcon.Bell, "Add with a reminder", { add(true) }, size = 48.dp, tint = if (text.isBlank()) inks.muted else inks.text)
    }
}

/**
 * A point: the tick, its words, and a chip for its bell or its pin. Done ones go grey and
 * struck through. Hold one to start picking ([onHold]); while [selecting], a box stands in
 * for the tick and a picked row is washed in the accent.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PointRow(
    p: Point,
    onTick: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    selecting: Boolean = false,
    checked: Boolean = false,
    onHold: (() -> Unit)? = null,
) {
    val inks = LocalInks.current
    val bell = p.remindAt?.let(::bellText)
    Row(
        modifier
            .fillMaxWidth()
            .feltCombinedClickable(
                remember { MutableInteractionSource() }, indication = null,
                role = if (selecting) Role.Checkbox else Role.Button,
                onLongClick = onHold, onLongClickLabel = "Select",
                onClick = onOpen,
            )
            .then(if (checked) Modifier.background(inks.a.copy(alpha = 0.12f)) else Modifier)
            .drawBehind { drawRect(if (checked) inks.a else inks.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .semantics { if (selecting) contentDescription = (if (checked) "Selected. " else "Not selected. ") + p.text }
            .padding(vertical = 12.dp, horizontal = if (selecting) 6.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (selecting) Box(Modifier.padding(top = 1.dp)) { CheckBox(checked) }
        // 22 to see; Compose widens the touch to 48 around it.
        else Box(
            Modifier
                .padding(top = 1.dp)
                .size(22.dp)
                .clip(CircleShape)
                .then(if (p.done) Modifier.background(inks.muted) else Modifier.border(2.dp, inks.text, CircleShape))
                .feltCombinedClickable(remember { MutableInteractionSource() }, indication = null, role = Role.Checkbox, onClick = onTick)
                .semantics { contentDescription = if (p.done) "Done. Mark not done" else "Mark done" },
            contentAlignment = Alignment.Center,
        ) { if (p.done) IconGlyph(RisoIcon.Tick, inks.paper, Modifier.size(14.dp)) }
        androidx.compose.foundation.text.BasicText(
            p.text,
            Modifier.weight(1f),
            style = RisoType.body.copy(
                fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = if (p.done) FontWeight.Normal else FontWeight.SemiBold,
                color = if (p.done) inks.muted else inks.text,
                textDecoration = if (p.done) TextDecoration.LineThrough else null,
            ),
        )
        when {
            p.done -> {}
            bell != null -> Chip(RisoIcon.Bell, bell, solid = true)
            p.pinned -> Chip(RisoIcon.Pin, "Keep", solid = false)
        }
    }
}

/** A point's chip: the accent bell with its day, or an outlined pin. */
@Composable
internal fun Chip(icon: RisoIcon, text: String, solid: Boolean) {
    val inks = LocalInks.current
    Row(
        Modifier
            .clip(RoundedCornerShape(2.dp))
            .then(if (solid) Modifier.background(inks.a) else Modifier.border(1.dp, inks.rule, RoundedCornerShape(2.dp)))
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconGlyph(icon, if (solid) inks.on else inks.muted, Modifier.size(12.dp))
        Mono(text, color = if (solid) inks.on else inks.muted)
    }
}

/** Rename one attachment, or remove it. */
@Composable
internal fun RenameSheet(file: Attachment, onDismiss: () -> Unit, onRemove: () -> Unit, onRenamed: () -> Unit) {
    val repo = LocalRepo.current
    val inks = LocalInks.current
    var stem by remember(file) { mutableStateOf(file.stem) }
    var note by remember(file) { mutableStateOf<String?>(null) }
    val name = file.renamed(stem)
    PaperSheet(onDismiss) {
        Mono("Rename attachment")
        Spacer(Modifier.height(10.dp))
        BasicTextField(stem, { stem = it; note = null }, Modifier.fillMaxWidth().clip(TileShape)
            .background(inks.raised).padding(12.dp).semantics { contentDescription = "File name" },
            singleLine = true, textStyle = RisoType.body.copy(color = inks.text), cursorBrush = SolidColor(inks.a))
        Spacer(Modifier.height(6.dp))
        Mono(
            note ?: name ?: "Enter a name up to 120 characters, without slashes or another extension",
            maxLines = 2,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkButton("Remove", onRemove, Modifier.weight(1f), quiet = true)
            InkButton("Rename", {
                if (repo.points.rename(file, stem)) onRenamed()
                else note = "Couldn't rename it. It may have been removed."
            },
                Modifier.weight(1f), enabled = name != null && name != file.name)
        }
    }
}

/**
 * Four to a row, square: photos as themselves, anything else by its type. Hold one to start
 * picking ([onHold]); a picked one gets an accent frame and a tick in its corner.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AttachmentGrid(files: List<Attachment>, picked: List<String>, onOpen: (Attachment) -> Unit, onHold: (Attachment) -> Unit) {
    val inks = LocalInks.current
    val selecting = picked.isNotEmpty()
    Mono(if (selecting) "Tap to pick more" else "Hold to select, share or rename", Modifier.padding(bottom = 6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        files.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { a ->
                    androidx.compose.runtime.key(a.id) {
                        val on = a.id in picked
                        Column(Modifier.weight(1f)
                            .feltCombinedClickable(remember { MutableInteractionSource() }, indication = null,
                                role = if (selecting) Role.Checkbox else Role.Button,
                                onLongClick = { onHold(a) }, onLongClickLabel = "Select", onClick = { onOpen(a) })
                            .semantics {
                                contentDescription = a.name + when {
                                    on -> ". Selected"
                                    selecting -> ". Not selected"
                                    else -> ". Hold to select"
                                }
                            }) {
                            Box {
                                Thumb(a, Modifier.fillMaxWidth().aspectRatio(1f)
                                    .then(if (on) Modifier.border(3.dp, inks.a, TileShape).padding(5.dp) else Modifier))
                                if (selecting) Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                                    if (on) CheckBox(true)
                                    else Box(Modifier.size(20.dp).clip(RoundedCornerShape(2.dp)).background(inks.paper.copy(alpha = 0.7f))
                                        .border(2.dp, inks.muted, RoundedCornerShape(2.dp)))
                                }
                            }
                            if (a.image) Mono(a.stem, Modifier.padding(top = 4.dp), maxLines = 2)
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A photo, small; a PDF or file as its type and name on the raised grey. */
@Composable
internal fun Thumb(a: Attachment, modifier: Modifier = Modifier) {
    val repo = LocalRepo.current
    val inks = LocalInks.current
    val image by produceState<ImageBitmap?>(null, a.id) {
        if (a.image) value = withContext(Dispatchers.IO) { decodeThumb(repo.points.fileOf(a), 256)?.asImageBitmap() }
    }
    Box(modifier.clip(TileShape).background(inks.raised), contentAlignment = Alignment.Center) {
        val img = image
        if (img != null) {
            Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(4.dp)) {
                Mono(a.name.substringAfterLast('.', "file").take(4), color = inks.text)
                Spacer(Modifier.height(4.dp))
                Mono(a.name.substringBeforeLast('.'), maxLines = 1)
            }
        }
    }
}

/** A photo decoded at no more than [px] on its long side, turned as the camera held it. */
internal fun decodeThumb(file: File, px: Int): android.graphics.Bitmap? {
    if (!file.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > px.coerceIn(1, 2048)) sample *= 2
    val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val turn = runCatching {
        when (android.media.ExifInterface(file.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
            6 -> 90f
            3 -> 180f
            8 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    if (turn == 0f) return bmp
    val m = android.graphics.Matrix().apply { postRotate(turn) }
    return android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
}

/** "Point removed · UNDO", in the text ink, for six seconds after a delete. */
@Composable
internal fun UndoBar(what: String, modifier: Modifier = Modifier, onUndo: () -> Unit) {
    val inks = LocalInks.current
    Row(
        modifier.fillMaxWidth().clip(TileShape).background(inks.text).padding(start = 14.dp).defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words(what, Modifier.weight(1f), size = 14.sp, medium = true, color = inks.paper)
        Box(
            Modifier
                .defaultMinSize(minHeight = 48.dp, minWidth = 64.dp)
                .combinedClickableSafe(onUndo)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) { Mono("Undo", color = inks.a) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.combinedClickableSafe(onClick: () -> Unit): Modifier =
    feltCombinedClickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)

/** Camera, Photo, File, Scan: the bottom bar of a class page, on the surface. */
@Composable
private fun CaptureBar(onCamera: () -> Unit, onPhoto: () -> Unit, onFile: () -> Unit, onScan: () -> Unit) {
    val inks = LocalInks.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(inks.surface)
            .drawBehind { drawRect(inks.rule, size = Size(size.width, 1.dp.toPx())) }
            ,
    ) {
        listOf(
            Triple(RisoIcon.Camera, "Camera", onCamera),
            Triple(RisoIcon.Picture, "Photo", onPhoto),
            Triple(RisoIcon.Clip, "File", onFile),
            Triple(RisoIcon.Scan, "Scan", onScan),
        ).forEach { (icon, label, go) ->
            Column(
                Modifier.weight(1f).combinedClickableSafe(go).padding(top = 10.dp, bottom = 12.dp).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconGlyph(icon, inks.text)
                Spacer(Modifier.height(4.dp))
                androidx.compose.foundation.text.BasicText(label, style = RisoType.tab.copy(color = inks.text))
            }
        }
    }
}

/** A sheet on the paper, square-cornered at radius 3, no handle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaperSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val inks = LocalInks.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = inks.paper,
        contentColor = inks.text,
        shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
        dragHandle = null,
        scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(inks.text, size = Size(size.width, 2.dp.toPx())) }
                .padding(horizontal = Gutter)
                .padding(top = 16.dp, bottom = 16.dp)
                .windowInsetsPadding(WindowInsets.navigationBars),
            content = content,
        )
    }
}

/** A point opened: edit its words, give it a bell, keep it in mind, or remove it. */
@Composable
private fun PointSheet(p: Point, onDismiss: () -> Unit, onSave: (String) -> Unit, onBell: () -> Unit, onKeep: () -> Unit, onDelete: () -> Unit) {
    val inks = LocalInks.current
    var text by remember { mutableStateOf(p.text) }
    PaperSheet(onDismiss) {
        Box(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                .drawBehind { drawRect(inks.text, Offset(0f, size.height - 2.dp.toPx()), Size(size.width, 2.dp.toPx())) },
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                text, { text = it.replace("\n", " ") }, Modifier.fillMaxWidth().semantics { contentDescription = "The point" },
                textStyle = RisoType.body.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = inks.text),
                cursorBrush = SolidColor(inks.a),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onSave(text.trim()) }),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SheetTile(RisoIcon.Bell, p.remindAt?.let(::bellText) ?: "Remind", p.remindAt != null, Modifier.weight(1f), onBell)
            SheetTile(RisoIcon.Pin, if (p.pinned) "Kept" else "Keep", p.pinned, Modifier.weight(1f), onKeep)
            SheetTile(RisoIcon.Trash, "Remove", false, Modifier.weight(1f), onDelete)
        }
        Spacer(Modifier.height(8.dp))
        InkButton("Save", { if (text.isNotBlank()) onSave(text.trim()) }, fillWidth = true, enabled = text.isNotBlank() && text.trim() != p.text, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SheetTile(icon: RisoIcon, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val inks = LocalInks.current
    Tile(modifier.defaultMinSize(minHeight = 64.dp), fill = if (on) inks.a else inks.surface, border = !on, onClick = onClick, contentPadding = PaddingValues(10.dp)) {
        IconGlyph(icon, if (on) inks.on else inks.text)
        Spacer(Modifier.height(8.dp))
        Mono(label, color = if (on) inks.on else inks.text)
    }
}

/**
 * When to ring: at the course's next class (the one only larpVIT knows), tonight at 20:00,
 * tomorrow at 08:00, or a date and time you pick. Or no bell, just kept in mind.
 */
@Composable
internal fun RemindSheet(nextClass: LocalDateTime?, onDismiss: () -> Unit, onPick: (LocalDateTime?, RemindKind?) -> Unit) {
    val context = LocalContext.current
    val now = LocalDateTime.now()
    val tonight = LocalDate.now().atTime(20, 0).takeIf { it > now }
    val tomorrow = LocalDate.now().plusDays(1).atTime(8, 0)
    PaperSheet(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconGlyph(RisoIcon.Bell, LocalInks.current.text)
            Spacer(Modifier.width(8.dp))
            Figure("Remind me", 20.sp, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RemindTile("Next class", nextClass?.let { "${it.format(DayShort)} · ${clock(it.hour * 60 + it.minute)}" } ?: "None left", true, nextClass != null, Modifier.weight(1f)) {
                onPick(nextClass, RemindKind.NextClass)
            }
            RemindTile("Tonight", "20:00", false, tonight != null, Modifier.weight(1f)) { onPick(tonight, RemindKind.Tonight) }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RemindTile("Tomorrow", "08:00", false, true, Modifier.weight(1f)) { onPick(tomorrow, RemindKind.Tomorrow) }
            RemindTile("Pick", "Date…", false, true, Modifier.weight(1f)) {
                val d = LocalDate.now()
                DatePickerDialog(context, { _, y, m, day ->
                    TimePickerDialog(context, { _, h, min ->
                        onPick(LocalDateTime.of(y, m + 1, day, h, min), RemindKind.Pick)
                    }, 9, 0, true).show()
                }, d.year, d.monthValue - 1, d.dayOfMonth).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
            }
        }
        Spacer(Modifier.height(8.dp))
        InkButton("Just keep in mind", { onPick(null, null) }, quiet = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun RemindTile(label: String, value: String, accent: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val inks = LocalInks.current
    val on = accent && enabled
    Tile(
        modifier.defaultMinSize(minHeight = 56.dp),
        fill = if (on) inks.a else inks.surface, border = !on,
        onClick = if (enabled) onClick else null,
        description = "$label, $value",
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Mono(label, color = if (on) inks.on else if (enabled) inks.muted else inks.rule)
        Spacer(Modifier.height(4.dp))
        Figure(value, 16.sp, color = if (on) inks.on else if (enabled) inks.text else inks.muted)
    }
}

/** One PDF, the files as they are, or text: then the phone's own share sheet. */
@Composable
internal fun ShareSheet(onDismiss: () -> Unit, initial: ShareAs = ShareAs.Pdf, count: Int? = null, onShare: (ShareAs) -> Unit) {
    val inks = LocalInks.current
    var how by rememberSaveable { mutableStateOf(initial) }
    PaperSheet(onDismiss) {
        Mono(if (count == null) "Share as" else "Share $count selected as")
        Spacer(Modifier.height(4.dp))
        ShareAs.entries.forEach { s ->
            me.larpvit.design.RuledRow(onClick = { how = s }, padding = 10.dp, description = "${s.title}. ${s.note}") {
                Radio(how == s)
                Column(Modifier.weight(1f)) {
                    Words(s.title, size = 15.sp, bold = true)
                    Words(s.note, size = 12.sp, color = inks.muted)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        InkButton("Share…", { onShare(how) }, accent = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun Radio(on: Boolean) {
    val inks = LocalInks.current
    Box(Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (on) inks.a else inks.muted, CircleShape), contentAlignment = Alignment.Center) {
        if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(inks.a))
    }
}

@Composable
internal fun CheckBox(on: Boolean) {
    val inks = LocalInks.current
    Box(
        Modifier.size(20.dp).clip(RoundedCornerShape(2.dp))
            .then(if (on) Modifier.background(inks.a) else Modifier.border(2.dp, inks.muted, RoundedCornerShape(2.dp))),
        contentAlignment = Alignment.Center,
    ) { if (on) IconGlyph(RisoIcon.Tick, inks.on, Modifier.size(14.dp)) }
}
