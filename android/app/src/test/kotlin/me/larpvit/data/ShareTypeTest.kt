package me.larpvit.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** What type picked files leave the phone as, so chat apps treat photos as photos. */
class ShareTypeTest {
    @Test fun oneTypeStaysExact() = assertEquals("image/jpeg", sharedType(listOf("image/jpeg", "image/jpeg")))

    @Test fun photosOfMixedKindsAreAnyImage() = assertEquals("image/*", sharedType(listOf("image/jpeg", "image/png")))

    @Test fun photosAndPdfsAreAnything() = assertEquals("*/*", sharedType(listOf("image/jpeg", "application/pdf")))

    @Test fun aMissingTypeIsAnything() = assertEquals("*/*", sharedType(listOf("image/jpeg", "")))
}
