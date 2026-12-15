package me.larpvit.data

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupSafetyTest {
    @get:Rule val temp = TemporaryFolder()
    @Test fun recoveryAndCorruptionProtection() {
        val dir = temp.newFolder()
        val file = java.io.File(dir, "book.json")
        val book = PointsBook(points = listOf(Point("p", "a", "2026-12-01", 540, "hello", 1)))
        writeBook(dir, book)
        writeBook(dir, PointsBook())
        file.writeText("broken")
        assertEquals(book, readBook(dir))
        java.io.File(dir, "book.json.bak").writeText("broken too")
        assertThrows(IllegalStateException::class.java) { writeBook(dir, PointsBook()) }
        assertEquals("broken", file.readText())
        assertNull(attachmentFile(dir, "book.json.bak"))
    }

    @Test fun interruptedRestoreUsesTheBookAsCommitPoint() {
        for (committed in listOf(false, true)) {
            val root = temp.newFolder()
            val stage = java.io.File(root, "restore-123").apply { mkdir(); resolve("points").mkdir() }
            java.io.File(stage, "journal.json").writeText("""{"prior":{"look":{}},"photo":true,"added":["new.pdf"]}""")
            val points = java.io.File(root, "points").apply { mkdir() }
            val picture = java.io.File(root, "look/picture.jpg").apply { parentFile!!.mkdir(); writeText("new") }
            java.io.File(stage, "prior.jpg").writeText("old")
            val file = java.io.File(points, "new.pdf").apply { writeText("attachment") }
            writeBook(points, PointsBook(restoreId = stage.name.takeIf { committed }))
            var rolledBack = false
            Backup.recover(root) { _, _, _ -> rolledBack = true }
            assertEquals(committed, file.exists())
            assertEquals(!committed, rolledBack)
            assertEquals(if (committed) "new" else "old", picture.readText())
            assertFalse(stage.exists())
        }
    }

    @Test fun cappedCopyRemovesPartialFile() {
        val file = java.io.File(temp.newFolder(), "photo")
        assertThrows(IllegalStateException::class.java) { byteArrayOf(1, 2).inputStream().copyNewFile(file, 1) }
        assertFalse(file.exists())
        assertNotEquals(cacheId("x/y"), cacheId("x_y"))
    }

    @Test fun longNoteConsumesEveryLine() {
        var start = 0
        var pages = 0
        while (start < 200) {
            val end = pageEnd(start, 200, 720) { it * 18 }
            assertTrue(end > start)
            start = end
            pages++
        }
        assertEquals(5, pages)
        assertEquals(200, start)
    }

    @Test fun oversizedWeeksAreRejected() {
        assertNull(WeekCode.decode("LARPVIT1:" + "a".repeat(200) + ":A1@SJT"))
        assertNull(WeekCode.decode("LARPVIT1:Name:" + "A1@SJT,".repeat(200)))
    }

    private val manifest = "larpvit.json" to """{"at":1,"files":true}"""
    private fun archive(vararg files: Pair<String, String>) = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray().inputStream()

    private fun book(name: String) = "points/book.json" to
        """{"files":[{"id":"1","course":"ABC","date":"2026-01-01","start":1,"kind":"file","file":"$name","name":"memo","mime":"text/plain","created":1}]}"""

    @Test fun onlyFlatAttachmentsWithContentAreRestored() {
        val contents = archive(manifest, book("note.txt"), "points/note.txt" to "hello")
        val valid = Backup.unpack(contents, temp.newFolder())
        assertEquals("note.txt", valid.files.single().file)
        assertTrue(Backup.unpack(archive(manifest, book("note.txt")), temp.newFolder()).files.isEmpty())
        for (name in listOf(".", "..", "../outside", "sub/file", "/absolute", "book.json", "book.json.tmp", "")) {
            assertThrows(IllegalArgumentException::class.java) {
                Backup.unpack(archive(manifest, book(name)), temp.newFolder())
            }
            assertTrue(PointsBook(files = listOf(valid.files.single().copy(file = name))).safeAttachments(temp.newFolder()).files.isEmpty())
        }
        assertNull(attachmentFile(temp.newFolder(), "sub\\file"))
    }

    @Test fun largeBackupsDependOnAvailableStorage() {
        val mib = 1024L * 1024
        assertEquals(0L, Backup.restoreBudget(32 * mib))
        assertEquals(100L * mib, Backup.restoreBudget(264 * mib))
        assertTrue(Backup.restoreBudget(5 * 1024 * mib) >= 2 * 1024 * mib)
        assertEquals(Backup.restoreBudget(5 * 1024 * mib), Backup.restoreBudget(Long.MAX_VALUE))
    }

    @Test fun limitsIncludeUnknownEntriesAndEachJsonFile() {
        for (name in listOf("larpvit.json", "points/book.json", "yours.json", "extra")) {
            val input = archive(name to (" ".repeat(512) + "{}"))
            val error = assertThrows(IllegalArgumentException::class.java) {
                Backup.unpack(input, temp.newFolder(), maxJson = 256)
            }
            assertTrue(error.message.orEmpty().contains("size limit"))
        }
        val contents = arrayOf(manifest, "points/a" to "12345", "points/b" to "67890")
        assertThrows(IllegalArgumentException::class.java) { Backup.unpack(archive(*contents), temp.newFolder(), maxEntries = 2) }
        assertThrows(IllegalArgumentException::class.java) { Backup.unpack(archive(*contents), temp.newFolder(), maxTotal = manifest.second.length + 9L) }
        Backup.unpack(archive(*contents), temp.newFolder(), maxEntries = 3, maxTotal = manifest.second.length + 10L)
    }
}
