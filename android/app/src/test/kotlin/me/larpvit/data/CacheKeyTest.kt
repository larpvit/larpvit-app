package me.larpvit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheKeyTest {
    @Test
    fun punctuationDoesNotCollide() {
        val names = listOf("a/b", "a:b", "a b", "a_b").map { FileStore.folderName(it) }
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun hashCodeCollisionsDoNotCollide() {
        assertEquals("Aa".hashCode(), "BB".hashCode())
        assertNotEquals(FileStore.folderName("Aa"), FileStore.folderName("BB"))
    }

    @Test
    fun sameKeySameName() {
        val name = FileStore.folderName("course/notes.pdf")
        assertEquals(name, FileStore.folderName("course/notes.pdf"))
        assertTrue(name.startsWith("course_notes.pdf-"))
        assertTrue(FileStore.isCacheName(name))
        assertFalse(FileStore.isCacheName("course_notes.pdf"))
        assertTrue(FileStore.isCacheName((name + ".enc").removeSuffix(".enc")))
        assertEquals(
            "abc-ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            FileStore.folderName("abc"),
        )
    }

    @Test
    fun longKeysStayBoundedAndDistinct() {
        val first = FileStore.folderName("a".repeat(100) + "1")
        val second = FileStore.folderName("a".repeat(100) + "2")
        assertNotEquals(first, second)
        assertEquals(105, first.length)
        assertEquals(105, second.length)
        assertTrue(first.startsWith("a".repeat(40) + "-"))
        assertTrue(FileStore.isCacheName(first))
    }
}
