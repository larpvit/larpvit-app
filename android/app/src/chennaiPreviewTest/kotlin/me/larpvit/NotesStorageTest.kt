package me.larpvit

import android.content.ContextWrapper
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import me.larpvit.data.Backup
import me.larpvit.data.ClassMeeting
import me.larpvit.data.Repo
import me.larpvit.data.writePdf
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Uses a separate files directory and preferences, even on a reused preview emulator. */
class NotesStorageTest {
    @Test fun concurrentEditsPdfAndRestore() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(app.cacheDir.toPath(), "notes-").toFile()
        val isolated = object : ContextWrapper(app) {
            override fun getFilesDir() = root
            override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(root.name, mode)
        }
        val repo = Repo(isolated)
        try {
            val store = repo.points
            val date = "2026-12-15"
            val point = checkNotNull(store.add("MA", date, 540, (1..200).joinToString("\n") { "Line $it" }))
            val pdf = File(root, "test.pdf")
            writePdf(store, listOf(ClassMeeting("MA", "Test", date, 540, listOf(point), emptyList())), "Test", pdf)
            PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use {
                assertTrue(it.pageCount in 2..12)
            }
            coroutineScope {
                repeat(4) { worker ->
                    launch(Dispatchers.IO) {
                        repeat(10) { checkNotNull(store.add("MA", date, 540, "Note $worker-$it")) }
                    }
                }
            }
            store.refresh()
            assertEquals(41, store.book.value.points.distinctBy { it.text }.size)

            val file = store.newFile("txt").apply { writeText("synthetic") }
            store.keep("MA", date, 540, file, "file", "test.txt", "text/plain")
            val photo = repo.picturePhoto.apply { parentFile!!.mkdirs(); writeText("incoming") }
            val backup = File(root, "sample.larpvit")
            backup.outputStream().use { Backup.write(repo, it, true) }
            photo.writeText("original")

            // Force the final rename to fail after files and settings have been staged.
            val book = File(store.dir, "book.json")
            val saved = File(root, "saved.json")
            val original = store.dir.list()!!.toSet()
            check(book.renameTo(saved) && book.mkdir())
            val failed = runCatching { backup.inputStream().use { Backup.read(repo, it) } }.exceptionOrNull()
            assertTrue(failed is IOException)
            assertEquals("original", photo.readText())
            assertEquals(original, store.dir.list()!!.toSet())
            check(book.delete() && saved.renameTo(book))

            backup.inputStream().use { Backup.read(repo, it) }
            store.refresh()
            assertFalse(file.exists())
            assertEquals("incoming", photo.readText())
            assertEquals("synthetic", store.fileOf(store.book.value.files.single()).readText())
            assertEquals(41, store.book.value.points.size)
        } finally {
            repo.scope.cancel()
            app.deleteSharedPreferences(root.name)
            root.deleteRecursively()
        }
    }

    @Test fun corruptPdfSkippedAndKeepFailureReported() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(app.cacheDir.toPath(), "notes-").toFile()
        val isolated = object : ContextWrapper(app) {
            override fun getFilesDir() = root
            override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(root.name, mode)
        }
        val repo = Repo(isolated)
        try {
            val store = repo.points
            val date = "2026-12-15"
            val point = checkNotNull(store.add("MA", date, 540, "Kept point"))
            val corrupt = store.newFile("pdf").apply { writeText("not a pdf") }
            val kept = checkNotNull(store.keep("MA", date, 540, corrupt, "file", "corrupt.pdf", "application/pdf"))

            // One corrupt PDF attachment is skipped, the points page still shares.
            val pdf = File(root, "shared.pdf")
            val skipped = writePdf(store, listOf(ClassMeeting("MA", "Test", date, 540, listOf(point), listOf(kept))), "Test", pdf)
            assertEquals(1, skipped)
            PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use {
                assertTrue(it.pageCount >= 1)
            }

            // A book that cannot be saved makes keep report failure and remove the orphan.
            val book = File(store.dir, "book.json")
            val saved = File(root, "saved.json")
            check(book.renameTo(saved) && book.mkdir())
            val orphan = store.newFile("txt").apply { writeText("synthetic") }
            assertNull(store.keep("MA", date, 540, orphan, "file", "orphan.txt", "text/plain"))
            assertFalse(orphan.exists())
            assertEquals(1, store.book.value.files.size)
            check(book.delete() && saved.renameTo(book))
        } finally {
            repo.scope.cancel()
            app.deleteSharedPreferences(root.name)
            root.deleteRecursively()
        }
    }
}
