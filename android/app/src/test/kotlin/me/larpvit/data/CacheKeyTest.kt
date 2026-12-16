package me.larpvit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheKeyTest {
    @Test fun punctuationOnlyDifferencesStayDistinct() {
        // The pre-hash naming folded punctuation away, so these collided.
        assertNotEquals(cacheId("CSE-101/notes.pdf"), cacheId("CSE 101 notes.pdf"))
        assertNotEquals(cacheId("a/b"), cacheId("a:b"))
        assertNotEquals(cacheId("a.b"), cacheId("a_b"))
    }

    @Test fun hashCodeCollisionsStayDistinct() {
        // "Aa" and "BB" share a Java hashCode, the old cache name.
        assertEquals("Aa".hashCode(), "BB".hashCode())
        assertNotEquals(cacheId("Aa"), cacheId("BB"))
    }

    @Test fun isCacheIdOnlyAcceptsHashedNames() {
        assertTrue(isCacheId(cacheId("CSE101")))
        assertEquals(cacheId("CSE101"), cacheId("CSE101"))
        assertFalse(isCacheId("CSE101"))
        assertFalse(isCacheId("Aa".hashCode().toString()))
        assertFalse(isCacheId("A".repeat(64)))
        assertFalse(isCacheId("a".repeat(63)))
        assertFalse(isCacheId(""))
    }

    @Test fun longKeysStillGetShortDistinctIds() {
        val a = "x".repeat(500) + "a"
        val b = "x".repeat(500) + "b"
        assertEquals(64, cacheId(a).length)
        assertEquals(64, cacheId(b).length)
        assertNotEquals(cacheId(a), cacheId(b))
        assertTrue(isCacheId(cacheId(a)))
    }
}
