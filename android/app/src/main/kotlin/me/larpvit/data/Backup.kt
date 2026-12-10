package me.larpvit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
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

    /** Bytes the points' files take on this phone. */
    fun size(repo: Repo): Long = repo.points.dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } +
        repo.picturePhoto.takeIf { it.exists() }?.length().let { it ?: 0 }

    suspend fun write(repo: Repo, out: OutputStream, withFiles: Boolean) = withContext(Dispatchers.IO) {
        val s = repo.state.value
        val book = repo.points.book.value
        ZipOutputStream(out.buffered()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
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
                    if (f.exists()) {
                        zip.putNextEntry(ZipEntry("points/" + f.name))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                repo.picturePhoto.takeIf { it.exists() }?.let { f ->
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
        val staging = File(repo.points.dir.parentFile, "restore").apply { deleteRecursively(); mkdirs() }
        var manifest: Manifest? = null
        var yours: Yours? = null
        var book: PointsBook? = null
        try {
            ZipInputStream(input.buffered()).use { zip ->
                var total = 0L
                while (true) {
                    val e = zip.nextEntry ?: break
                    val name = e.name
                    // Only flat names we wrote ourselves; nothing can climb out of the folder.
                    if (e.isDirectory || ".." in name || name.startsWith("/") || "\\" in name) continue
                    when {
                        name == "larpvit.json" -> manifest = json.decodeFromString(Manifest.serializer(), zip.readBytes().decodeToString())
                        name == "yours.json" -> yours = json.decodeFromString(Yours.serializer(), zip.readBytes().decodeToString())
                        name == "points/book.json" -> book = json.decodeFromString(PointsBook.serializer(), zip.readBytes().decodeToString())
                        name == "picture.jpg" || (name.startsWith("points/") && name.count { it == '/' } == 1) -> {
                            val out = File(staging, name.removePrefix("points/"))
                            out.outputStream().use { o ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = zip.read(buf)
                                    if (n < 0) break
                                    total += n
                                    if (total > 2L * 1024 * 1024 * 1024) error("That file is too big to be a backup.")
                                    o.write(buf, 0, n)
                                }
                            }
                        }
                    }
                }
            }
            val m = manifest ?: error("That isn't a larpVIT backup.")
            if (m.app != "larpvit") error("That isn't a larpVIT backup.")
            if (m.version > Version) error("This backup is from a newer larpVIT. Update first.")
            val incoming = book ?: PointsBook()
            // Files first, then the book that points at them.
            staging.listFiles()?.forEach { f ->
                if (f.name == "picture.jpg") {
                    repo.picturePhoto.parentFile?.mkdirs()
                    f.copyTo(repo.picturePhoto, overwrite = true)
                } else if (incoming.files.any { it.file == f.name }) {
                    f.copyTo(File(repo.points.dir, f.name), overwrite = true)
                }
            }
            val here = repo.points.book.value
            val files = incoming.files.filter { File(repo.points.dir, it.file).exists() }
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
