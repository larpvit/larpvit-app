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
            val kept = if (withFiles) book else book.copy(files = emptyList())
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
            val here = repo.points.book.value
            val owners = here.files.associateBy { it.file }
            val files = incoming.files
            val targets = files.associateWith { a ->
                val target = requireNotNull(attachmentFile(dir, a.file)) { "Invalid attachment name." }
                require(!target.exists() || owners[a.file]?.id == a.id) { "Attachment name already in use." }
                target
            }
            require(files.map { it.file }.distinct().size == files.size) { "Duplicate attachment name." }
            File(staging, "picture.jpg").takeIf { it.isFile }?.let {
                repo.picturePhoto.parentFile?.mkdirs()
                it.copyTo(repo.picturePhoto, overwrite = true)
            }
            for ((a, target) in targets) File(staging, "points/" + a.file).copyTo(target, overwrite = true)
            val merged = PointsBook(
                points = (here.points.filterNot { p -> incoming.points.any { it.id == p.id } } + incoming.points),
                files = (here.files.filterNot { f -> files.any { it.id == f.id } } + files),
            )
            repo.points.replace(merged)
            repo.points.rearm()
            yours?.let { repo.restoreYours(it.look, it.codes, it.aliases) }
            Restored(incoming.points.size, files.size)
        } finally {
            staging.deleteRecursively()
        }
    }
}
