package me.larpvit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * A .larpvit file: a zip of what's yours and not VTOP's. Your points and their files, your
 * look and Home picture, your course names and codes. Nothing of your account: no password,
 * no session, no marks. Phone and desktop read each other's.
 */
object Backup {
    const val Extension = "larpvit"
    const val Mime = "application/octet-stream"
    private const val Version = 1

    @Serializable
    private data class Manifest(val app: String = "larpvit", val version: Int = Version, val at: Long, val files: Boolean)

    @Serializable
    private data class Yours(val look: Look, val codes: Map<String, String> = emptyMap(), val aliases: Map<String, String> = emptyMap())

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private const val MaxEntries = 4096
    private const val MaxJson = 10 * 1024 * 1024
    private const val MaxFiles = 2L * 1024 * 1024 * 1024
    private const val MaxTotal = MaxFiles + 3L * MaxJson
    private const val Reserve = 64L * 1024 * 1024

    // Staging and the final copy can coexist. Keep space available for the OS.
    internal fun restoreBudget(available: Long) = ((available.coerceAtLeast(Reserve) - Reserve) / 2).coerceAtMost(MaxTotal)

    /** Count actual expanded bytes, including unknown entries and directory payloads. */
    internal fun unpack(input: InputStream, staging: File, maxEntries: Int = MaxEntries,
                        maxJson: Int = MaxJson, maxTotal: Long = MaxTotal): PointsBook {
        val seen = mutableSetOf<String>()
        var total = 0L
        var fileBytes = 0L
        val buffer = ByteArray(32 * 1024)
        val points = File(staging, "points").apply { check(mkdir()) }
        var manifest: Manifest? = null
        var book = PointsBook()
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                require(name.length <= 512 && seen.size < maxEntries && seen.add(name)) { "Too many or duplicate entries in backup." }
                fun transfer(out: OutputStream?, limit: Long) {
                    var bytes = 0L
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        bytes += count
                        total += count
                        require(bytes <= limit) { "Backup exceeds the restore size limit." }
                        require(total <= maxTotal) { "Backup exceeds the restore size limit or available storage." }
                        out?.write(buffer, 0, count)
                    }
                }
                fun text(): String = ByteArrayOutputStream().also { transfer(it, maxJson.toLong()) }.toString("UTF-8")
                when {
                    entry.isDirectory -> transfer(null, 0)
                    name == "larpvit.json" -> manifest = json.decodeFromString(Manifest.serializer(), text())
                    name == "yours.json" -> File(staging, name).writeText(text())
                    name == "points/book.json" -> book = json.decodeFromString(PointsBook.serializer(), text())
                    name == "picture.jpg" || name.startsWith("points/") -> {
                        val file = if (name == "picture.jpg") File(staging, name) else
                            requireNotNull(attachmentFile(points, name.removePrefix("points/"))) { "Invalid attachment name." }
                        val before = total
                        file.outputStream().use { transfer(it, MaxFiles - fileBytes) }
                        fileBytes += total - before
                    }
                    else -> transfer(null, maxJson.toLong())
                }
            }
        }
        val m = manifest ?: error("That isn't a larpVIT backup.")
        require(m.app == "larpvit") { "That isn't a larpVIT backup." }
        require(m.version <= Version) { "This backup is from a newer larpVIT. Update first." }
        require(book.points.all { runCatching { it.day.year in 2000..2100 }.getOrDefault(false) && it.start in 0..1439 } &&
            book.files.all { runCatching { it.day.year in 2000..2100 }.getOrDefault(false) && it.start in 0..1439 }) { "Invalid class date or time." }
        require(book.files.all { attachmentFile(points, it.file) != null }) { "Invalid attachment name." }
        // Metadata alone must never adopt an existing local file.
        return book.copy(files = book.files.filter { File(points, it.file).isFile })
    }

    /** Bytes the points' files take on this phone. */
    fun size(repo: Repo): Long = repo.points.dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } +
        repo.picturePhoto.takeIf { it.exists() }?.length().let { it ?: 0 }

    suspend fun write(repo: Repo, out: OutputStream, withFiles: Boolean) = withContext(Dispatchers.IO) {
        val s = repo.state.value
        val book = repo.points.book.value
        var fileBytes = 0L
        var entries = 0
        fun account(bytes: Long = 0) {
            fileBytes += bytes
            require(++entries <= MaxEntries && fileBytes <= MaxFiles) { "Backup too large. Try without files." }
        }
        ZipOutputStream(out.buffered()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                require(bytes.size <= MaxJson) { "Backup data too large." }
                account()
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("larpvit.json", json.encodeToString(Manifest.serializer(), Manifest(at = System.currentTimeMillis(), files = withFiles)).toByteArray())
            put("yours.json", json.encodeToString(Yours.serializer(), Yours(s.look, s.codes, s.aliases)).toByteArray())
            val kept = book.copy(files = if (withFiles) book.files else emptyList(), restoreId = null)
            put("points/book.json", json.encodeToString(PointsBook.serializer(), kept).toByteArray())
            if (withFiles) {
                book.files.forEach { a ->
                    val f = repo.points.fileOf(a)
                    if (f.isFile) {
                        account(f.length())
                        zip.putNextEntry(ZipEntry("points/" + f.name))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                repo.picturePhoto.takeIf { it.exists() }?.let { f ->
                    account(f.length())
                    zip.putNextEntry(ZipEntry("picture.jpg"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        repo.backedUpAt = System.currentTimeMillis()
    }

    // Published before any move. The atomic book replacement is the commit point.
    @Serializable
    private data class Journal(val prior: Yours, val photo: Boolean, val added: List<String>)

    internal fun recover(root: File, restore: (Look, Map<String, String>, Map<String, String>) -> Unit) {
        val dir = File(root, "points")
        for (stage in root.listFiles().orEmpty()) {
            if (!stage.isDirectory || !stage.name.matches(Regex("restore-[0-9]+")) ||
                Files.isSymbolicLink(stage.toPath())) continue
            val journal = File(stage, "journal.json")
            if (journal.isFile) {
                val book = readBook(dir)
                if (book.restoreId != stage.name) {
                    val info = json.decodeFromString(Journal.serializer(), journal.readText())
                    val inUse = book.files.mapTo(mutableSetOf()) { it.file }
                    info.added.filterNot { it in inUse }.forEach { attachmentFile(dir, it)?.delete() }
                    if (info.photo) {
                        val prior = File(stage, "prior.jpg")
                        val target = File(root, "look/picture.jpg")
                        if (prior.exists()) prior.copyTo(target, overwrite = true) else target.delete()
                    }
                    restore(info.prior.look, info.prior.codes, info.prior.aliases)
                }
                if (!journal.delete()) continue
            }
            if (File(stage, "points").isDirectory) stage.deleteRecursively()
        }
    }

    /** What a restore brought back. */
    data class Restored(val points: Int, val files: Int)

    /**
     * Reads a .larpvit file. Points and files merge with what's here (same id: the file's
     * copy wins); look, codes and names are replaced. Throws on anything that isn't one.
     */
    suspend fun read(repo: Repo, input: InputStream): Restored = withContext(Dispatchers.IO) {
        val dir = repo.points.dir
        val staging = Files.createTempDirectory(dir.parentFile!!.toPath(), "restore-").toFile()
        try {
            val incoming = unpack(input, staging, maxTotal = restoreBudget(staging.usableSpace))
            val yours = File(staging, "yours.json").takeIf { it.isFile }?.let {
                json.decodeFromString(Yours.serializer(), it.readText())
            }
            require(incoming.files.distinctBy { it.file }.size == incoming.files.size) { "Duplicate backup file." }
            synchronized(repo.points) {
                val here = repo.points.book.value
                val state = repo.state.value
                val added = mutableListOf<File>()
                val photo = File(staging, "picture.jpg")
                val prior = File(staging, "prior.jpg")
                val target = repo.picturePhoto
                var changedPhoto = false
                var changedPrefs = false
                val fileIds = incoming.files.map { it.id }.toSet()
                val pointIds = incoming.points.map { it.id }.toSet()
                val destinations = incoming.files.map { f ->
                    repo.points.newFile(f.file.substringAfterLast('.', "bin").take(8)
                            .takeIf { it.isNotEmpty() && it.all(Char::isLetterOrDigit) } ?: "bin")
                }
                if (photo.isFile && target.exists()) target.copyTo(prior)
                val journal = Journal(Yours(state.look, state.codes, state.aliases), photo.isFile, destinations.map { it.name })
                File(staging, "journal.json").publishText(json.encodeToString(Journal.serializer(), journal))
                try {
                    val files = incoming.files.zip(destinations) { f, dest ->
                        java.nio.file.Files.move(File(staging, "points/" + f.file).toPath(), dest.toPath())
                        added += dest
                        f.copy(file = dest.name)
                    }
                    val merged = PointsBook(here.points.filterNot { it.id in pointIds } + incoming.points,
                        here.files.filterNot { it.id in fileIds } + files)
                    if (photo.isFile) {
                        target.parentFile?.mkdirs()
                        java.nio.file.Files.move(photo.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                        changedPhoto = true
                    }
                    if (yours != null || changedPhoto) {
                        changedPrefs = true
                        repo.restoreYours(yours?.look ?: state.look, yours?.codes ?: state.codes, yours?.aliases ?: state.aliases)
                    }
                    repo.points.replace(merged.copy(restoreId = staging.name))
                } catch (failure: Throwable) {
                    added.forEach { it.delete() }
                    if (changedPhoto) {
                        if (prior.exists()) java.nio.file.Files.move(prior.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                        else target.delete()
                    }
                    if (changedPrefs) repo.restoreYours(state.look, state.codes, state.aliases)
                    throw failure
                }
                val kept = repo.points.book.value.files.map { it.file }.toSet()
                here.files.filter { it.id in fileIds && it.file !in kept }.forEach { runCatching { attachmentFile(dir, it.file)?.delete() } }
            }
            runCatching { repo.points.rearm() }
            Restored(incoming.points.size, incoming.files.size)
        } finally {
            File(staging, "journal.json").delete()
            staging.deleteRecursively()
        }
    }
}
