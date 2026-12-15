package me.larpvit.vtop

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

/** One watched window failing must not fail the rest of the reading. */
class WatchedWindowsTest {
    /** Window paths that drop instead of answering, as a lost connection does. */
    private var dropped = setOf<String>()

    /** Window paths that answer 404, as VTOP does once the session has ended. */
    private var gone = setOf<String>()

    // Answered in-process through the same seam the sample-data mode uses, so no socket.
    private val answer = Interceptor { chain ->
        val request = chain.request()
        val path = request.url.encodedPath
        when {
            dropped.any { path.endsWith(it) } -> throw IOException("dropped")
            gone.any { path.endsWith(it) } -> Response.Builder().request(request)
                .protocol(Protocol.HTTP_1_1).code(404).message("Not Found")
                .body("".toResponseBody(null)).build()
            else -> Response.Builder().request(request)
                .protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("<h3>Registration</h3><form>Pick a course</form>".toResponseBody("text/html".toMediaType()))
                .build()
        }
    }

    private fun client() = VtopClient(
        { null }, CaptchaSolver.constant(), "https://vtop.larpvit.invalid/vtop", pause = {}, fake = answer,
    ).also { it.restoreSession("csrf\nREGNO") }

    @Test
    fun oneFailingWindowIsLeftOutAndTheRestAreRead() {
        dropped = setOf("/academics/mooc/studentRegistration")
        val windows = client().openWindows()
        assertEquals(Portal.Windows.map { it.first } - "mooc", windows.map { it.id })
    }

    @Test
    fun everyWindowFailingIsAFailedReadingNotAnEmptyOne() {
        dropped = Portal.Windows.map { it.third }.toSet()
        assertThrows(Offline::class.java) { client().openWindows() }
    }

    @Test
    fun anExpiredSessionStillStopsTheReading() {
        gone = setOf("/academics/mooc/studentRegistration")
        assertThrows(SessionExpired::class.java) { client().openWindows() }
    }
}
