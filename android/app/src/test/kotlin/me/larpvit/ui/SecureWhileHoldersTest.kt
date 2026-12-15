package me.larpvit.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureWhileHoldersTest {
    @Test
    fun nestedHoldersOnlyClearOnTheLastRelease() {
        val window = Any()
        assertTrue(SecureWhileHolders.acquire(window))
        assertFalse(SecureWhileHolders.acquire(window))
        // The inner screen leaving must not clear the flag for the outer one.
        assertFalse(SecureWhileHolders.release(window))
        assertTrue(SecureWhileHolders.release(window))
    }

    @Test
    fun holdersOnDifferentWindowsAreIndependent() {
        val first = Any()
        val second = Any()
        assertTrue(SecureWhileHolders.acquire(first))
        assertTrue(SecureWhileHolders.acquire(second))
        assertTrue(SecureWhileHolders.release(first))
        assertTrue(SecureWhileHolders.release(second))
    }

    @Test
    fun releaseWithoutAcquireDoesNotPoisonTheNextHolder() {
        val window = Any()
        assertFalse(SecureWhileHolders.release(window))
        assertTrue(SecureWhileHolders.acquire(window))
        assertTrue(SecureWhileHolders.release(window))
        assertFalse(SecureWhileHolders.release(window))
        assertTrue(SecureWhileHolders.acquire(window))
        assertTrue(SecureWhileHolders.release(window))
    }
}
