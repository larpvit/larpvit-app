package me.larpvit.vtop

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * VIT-AP's emailed sign-in code, against a scripted VTOP only: the password goes through,
 * VTOP shows its code form, and the code (multipart, as VTOP's page sends it) finishes the
 * sign-in. Never run against the real VTOP.
 */
class LoginOtpTest {
    private val server = MockWebServer()
    private val stubImage = ImageDecoder { Pixels(200, 40, IntArray(200 * 40) { -1 }) }
    private var loginPosts = 0
    private var resends = 0
    private var expired = false
    private val bodies = mutableListOf<String>()

    private val loginPage = """<html><body><form id="vtopLoginForm"><input type="hidden" name="_csrf" value="login-csrf">
        <div id="captchaBlock"><img src="data:image/png;base64,AAAA"></div></form></body></html>"""
    private val otpPage = """<html><body><form id="securityOtpForm"><input type="hidden" name="_csrf" value="otp-csrf">
        <input name="otpCode" maxlength="6"></form></body></html>"""

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                return when (path) {
                    "/vtop/open/page" -> page("""<form id="stdForm"><input name="_csrf" value="open-csrf"></form>""")
                        .addHeader("Set-Cookie", "JSESSIONID=pre; Path=/")
                    "/vtop/prelogin/setup" -> page(loginPage)
                    "/vtop/login" -> {
                        loginPosts++
                        page(otpPage)
                    }
                    "/vtop/validateSecurityOtp" -> {
                        val body = request.body.readUtf8()
                        bodies += body
                        when {
                            expired -> json("""{"status":"EXPIRED","message":"OTP expired"}""")
                            "123456" in body && "otp-csrf" in body -> json("""{"status":"SUCCESS","redirectUrl":"$redirect"}""")
                            else -> json("""{"status":"INVALID","message":"Invalid OTP"}""")
                        }
                    }
                    "/vtop/resendSecurityOtp" -> {
                        resends++
                        json("""{"status":"SUCCESS"}""")
                    }
                    "/vtop/content" -> page("""<input type="hidden" id="authorizedIDX" value="REGNO"><input name="_csrf" value="content-csrf">""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun page(html: String) = MockResponse().setBody(html).addHeader("Content-Type", "text/html")
    private fun json(text: String) = MockResponse().setBody(text).addHeader("Content-Type", "application/json")
    private var redirect = "/vtop/content"

    @Test fun codeCannotLeaveCampus() {
        val c = client()
        signInToCode(c)
        redirect = "https://other.invalid/vtop/content"
        org.junit.Assert.assertThrows(UnexpectedPage::class.java) { c.submitLoginOtp("123456") }
        org.junit.Assert.assertNull(c.session)
    }

    private fun client() = VtopClient(stubImage, CaptchaSolver.constant(), server.url("/vtop").toString(), pause = {})

    private fun signInToCode(c: VtopClient) {
        try {
            c.login("REGNO", "pw")
            fail("expected LoginOtpRequired")
        } catch (_: LoginOtpRequired) {
        }
    }

    @Test
    fun theCodeFormStopsTheSignInWithoutTryingAgain() {
        val c = client()
        signInToCode(c)
        assertEquals(1, loginPosts)
        assertEquals("otp-csrf", c.pendingOtp)
        assertNull(c.session)
    }

    @Test
    fun aWrongCodeIsSaidSoAndTheRightOneSignsIn() {
        val c = client()
        signInToCode(c)
        try {
            c.submitLoginOtp("111111")
            fail("expected LoginOtpWrong")
        } catch (_: LoginOtpWrong) {
        }
        val s = c.submitLoginOtp(" 123 456 ")
        assertEquals(VtopSession("content-csrf", "REGNO"), s)
        assertNull(c.pendingOtp)
        assertEquals(1, loginPosts)
        assertTrue(bodies.last().contains("name=\"otpCode\"") && bodies.last().contains("123456"))
    }

    @Test
    fun anExpiredCodeSaysSoAndANewOneCanBeAskedFor() {
        val c = client()
        signInToCode(c)
        expired = true
        try {
            c.submitLoginOtp("123456")
            fail("expected LoginOtpExpired")
        } catch (_: LoginOtpExpired) {
        }
        c.resendLoginOtp()
        assertEquals(1, resends)
        assertEquals(1, loginPosts)
    }

    @Test
    fun noCodeWithoutASignInWaitingOnOne() {
        try {
            client().submitLoginOtp("123456")
            fail("expected LoginOtpExpired")
        } catch (_: LoginOtpExpired) {
        }
    }
}
