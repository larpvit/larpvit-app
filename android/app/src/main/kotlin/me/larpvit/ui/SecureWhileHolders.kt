package me.larpvit.ui

import java.util.IdentityHashMap

/**
 * Reference count of the [SecureWhile] holders for each window.
 *
 * Several secure screens can be composed at once, for example a sign-in screen
 * under an OTP prompt. The window flag must stay set until the last of them
 * leaves, so a holder only reports that it was the last one on release.
 * Windows are keyed by identity, so holders on different windows never
 * keep each other's flag set or clear it early.
 */
internal object SecureWhileHolders {
    private val counts = IdentityHashMap<Any, Int>()

    /** Records one more holder for [window]. Returns true for the first holder. */
    @Synchronized
    fun acquire(window: Any): Boolean {
        val next = (counts[window] ?: 0) + 1
        counts[window] = next
        return next == 1
    }

    /**
     * Drops one holder for [window]. Returns true only when that was the last
     * holder, which is when the caller should clear the window flag. A release
     * with no matching acquire returns false and changes nothing.
     */
    @Synchronized
    fun release(window: Any): Boolean {
        val current = counts[window] ?: return false
        if (current > 1) {
            counts[window] = current - 1
            return false
        }
        counts.remove(window)
        return true
    }
}
