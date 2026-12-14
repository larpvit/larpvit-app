package me.larpvit.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/** How a point's reminder was picked, so it can say so: the course's next class, tonight, tomorrow, or a date. */
enum class RemindKind { NextClass, Tonight, Tomorrow, Pick }

/**
 * One line kept against a class meeting: a thing to remember, a question to ask, a page to
 * read. A bell makes it a reminder at [remindAt]; a pin keeps it in mind; a tick clears it.
 */
@Serializable
data class Point(
    val id: String,
    val course: String,
    /** The meeting: its date (ISO) and start minute. */
    val date: String,
    val start: Int,
    val text: String,
    val created: Long,
    val done: Boolean = false,
    val pinned: Boolean = false,
    /** Epoch millis, or null. */
    val remindAt: Long? = null,
    val remindKind: RemindKind? = null,
    /** When it went to the trash; it's gone for good 30 days after. */
    val trashedAt: Long? = null,
) {
    val day: LocalDate get() = LocalDate.parse(date)
}

/** A photo, scan or file kept against a class meeting. [file] is its name in the points folder. */
@Serializable
data class Attachment(
    val id: String,
    val course: String,
    val date: String,
    val start: Int,
    val kind: String,
    val file: String,
    val name: String,
    val mime: String,
    val created: Long,
    val trashedAt: Long? = null,
) {
    val day: LocalDate get() = LocalDate.parse(date)
    val image: Boolean get() = mime.startsWith("image/")

    companion object {
        const val Photo = "photo"
        const val Scan = "scan"
        const val File = "file"
    }
}

@Serializable
data class PointsBook(val points: List<Point> = emptyList(), val files: List<Attachment> = emptyList()) {
    val livePoints: List<Point> get() = points.filter { it.trashedAt == null }
    val liveFiles: List<Attachment> get() = files.filter { it.trashedAt == null }

    fun on(course: String, date: String, start: Int): Pair<List<Point>, List<Attachment>> =
        livePoints.filter { it.course == course && it.date == date && it.start == start } to
            liveFiles.filter { it.course == course && it.date == date && it.start == start }

    /** How many things a class meeting holds, for the small count on its row. */
    fun count(course: String, date: String, start: Int): Int =
        livePoints.count { it.course == course && it.date == date && it.start == start && !it.done } +
            liveFiles.count { it.course == course && it.date == date && it.start == start }
}

private val BookJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

/**
 * Your points and their files, on this phone only: `files/points/book.json` and the files
 * beside it. Never sent anywhere; a backup is a file you save yourself. They stay when you
 * sign out, as they're yours rather than VTOP's.
 */
class PointsStore(private val context: Context, private val scope: CoroutineScope) {
    val dir: File get() = File(context.filesDir, "points").apply { mkdirs() }
    private val bookFile get() = File(dir, "book.json")

    private val _book = MutableStateFlow(load())
    val book: StateFlow<PointsBook> = _book

    private fun load(): PointsBook = runCatching {
        BookJson.decodeFromString(PointsBook.serializer(), bookFile.readText()).safeAttachments(dir)
    }.getOrDefault(PointsBook())

    private fun save(next: PointsBook) {
        _book.value = next
        scope.launch(Dispatchers.IO) {
            val tmp = File(dir, "book.json.tmp")
            tmp.writeText(BookJson.encodeToString(PointsBook.serializer(), next))
            tmp.renameTo(bookFile)
        }
    }

    private fun change(f: (PointsBook) -> PointsBook) = save(f(_book.value))

    fun add(course: String, date: String, start: Int, text: String): Point? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val p = Point(UUID.randomUUID().toString(), course, date, start, t, System.currentTimeMillis())
        change { it.copy(points = it.points + p) }
        return p
    }

    fun update(p: Point) = change { b -> b.copy(points = b.points.map { if (it.id == p.id) p else it }) }

    /**
     * Rings at [at] with [title] (the class) over the point's words, or no bell when [at] is
     * null. A bell and a pin don't mix: a reminder isn't also kept in mind.
     */
    fun remind(p: Point, at: LocalDateTime?, kind: RemindKind?, title: String) {
        if (at == null) {
            me.larpvit.sync.Reminders.cancelPoint(context, p.id)
            update(p.copy(remindAt = null, remindKind = null))
            return
        }
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        update(p.copy(remindAt = millis, remindKind = kind, pinned = false, done = false))
        me.larpvit.sync.Reminders.point(context, p.id, title, p.text, at)
    }

    /** Done: ticked off, and its bell stops. */
    fun tick(p: Point, done: Boolean) {
        if (done) me.larpvit.sync.Reminders.cancelPoint(context, p.id)
        update(p.copy(done = done))
    }

    fun point(id: String): Point? = _book.value.points.firstOrNull { it.id == id }

    /** To the trash (kept 30 days); [restore] brings it back. */
    fun trash(ids: Collection<String>) {
        ids.forEach { me.larpvit.sync.Reminders.cancelPoint(context, it) }
        val now = System.currentTimeMillis()
        change { b ->
            b.copy(
                points = b.points.map { if (it.id in ids) it.copy(trashedAt = now) else it },
                files = b.files.map { if (it.id in ids) it.copy(trashedAt = now) else it },
            )
        }
    }

    fun restore(ids: Collection<String>) {
        val now = System.currentTimeMillis()
        _book.value.points.filter { it.id in ids && !it.done && (it.remindAt ?: 0) > now }.forEach { p ->
            me.larpvit.sync.Reminders.point(context, p.id, p.course, p.text, LocalDateTime.ofInstant(Instant.ofEpochMilli(p.remindAt!!), ZoneId.systemDefault()))
        }
        change { b ->
            b.copy(
                points = b.points.map { if (it.id in ids) it.copy(trashedAt = null) else it },
                files = b.files.map { if (it.id in ids) it.copy(trashedAt = null) else it },
            )
        }
    }

    /** Gone for good: out of the book and off the phone. */
    fun purge(ids: Collection<String>) {
        val b = _book.value
        b.files.filter { it.id in ids }.forEach { attachmentFile(dir, it.file)?.delete() }
        save(b.copy(points = b.points.filterNot { it.id in ids }, files = b.files.filterNot { it.id in ids }))
    }

    /** Empties anything that's been in the trash for more than 30 days. */
    fun purgeOld() {
        val cutoff = System.currentTimeMillis() - 30L * 24 * 3_600_000
        val b = _book.value
        val old = (b.points.mapNotNull { p -> p.id.takeIf { p.trashedAt?.let { it < cutoff } == true } } +
            b.files.mapNotNull { f -> f.id.takeIf { f.trashedAt?.let { it < cutoff } == true } })
        if (old.isNotEmpty()) purge(old)
    }

    /** Copies [uri] (a photo, a picked file) into the points folder against a class meeting. */
    suspend fun attach(course: String, date: String, start: Int, uri: Uri, kind: String): Attachment? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "${kind}-${System.currentTimeMillis()}"
            val id = UUID.randomUUID().toString()
            val ext = name.substringAfterLast('.', "").take(8).ifEmpty { if (mime.startsWith("image/")) "jpg" else "bin" }
            val stored = "$id." + (ext.takeIf { it.all(Char::isLetterOrDigit) } ?: "bin")
            resolver.openInputStream(uri)?.use { input -> File(dir, stored).outputStream().use { input.copyTo(it) } } ?: return@runCatching null
            val a = Attachment(id, course, date, start, kind, stored, name, mime, System.currentTimeMillis())
            change { it.copy(files = it.files + a) }
            a
        }.getOrNull()
    }

    /** Keeps a file already written into the points folder (a camera shot, a scan's PDF). */
    fun keep(course: String, date: String, start: Int, file: File, kind: String, name: String, mime: String): Attachment {
        val a = Attachment(UUID.randomUUID().toString(), course, date, start, kind, file.name, name, mime, System.currentTimeMillis())
        change { it.copy(files = it.files + a) }
        return a
    }

    fun fileOf(a: Attachment): File = requireNotNull(attachmentFile(dir, a.file)) { "Invalid attachment name." }

    /** A fresh file in the points folder to write into: a camera shot, a scan. */
    fun newFile(ext: String): File = File(dir, "${UUID.randomUUID()}.$ext")

    /** Replaces the book with [next] (a restore), keeping files already here. */
    fun replace(next: PointsBook) = save(next.safeAttachments(dir))

    /** Sets every future bell ringing again (after a restore). */
    fun rearm() {
        val now = System.currentTimeMillis()
        _book.value.livePoints.filter { !it.done && (it.remindAt ?: 0) > now }.forEach { p ->
            me.larpvit.sync.Reminders.point(context, p.id, p.course, p.text, LocalDateTime.ofInstant(Instant.ofEpochMilli(p.remindAt!!), ZoneId.systemDefault()))
        }
    }

    fun refresh() = _book.update { load() }
}

/** All attachments live directly beside the book and may never address the book itself. */
internal fun attachmentFile(dir: File, name: String): File? {
    if (name.isBlank() || name == "." || name == ".." || name.any { it == '/' || it == '\\' || it.isISOControl() } ||
        name.equals("book.json", true) || name.equals("book.json.tmp", true)) return null
    val file = File(dir, name)
    if (java.nio.file.Files.isSymbolicLink(file.toPath()) || file.isDirectory) return null
    return file.takeIf { it.canonicalFile.parentFile == dir.canonicalFile }
}

internal fun PointsBook.safeAttachments(dir: File) = copy(files = files.filter { attachmentFile(dir, it.file) != null })
