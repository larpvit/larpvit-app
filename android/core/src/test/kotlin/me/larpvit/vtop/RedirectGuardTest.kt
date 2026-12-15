package me.larpvit.vtop

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class RedirectGuardTest {
    @Test fun productionClientChecksEveryHop() {
        MockWebServer().use { campus ->
            MockWebServer().use { other ->
                val base = campus.url("/vtop")
                val c = VtopClient({ null }, CaptchaSolver.constant(), base.toString())
                c.restoreSession("token\nstudent")
                for (target in listOf(other.url("/vtop/content").toString(), "/outside", "/vtop/paymentGateway",
                    base.newBuilder().username("user").build().toString())) {
                    val before = campus.requestCount
                    campus.enqueue(MockResponse().setResponseCode(307).addHeader("Location", target))
                    val failure = assertThrows(UnexpectedPage::class.java) { c.semesters() }
                    assertTrue(failure.cause is IOException)
                    assertEquals(before + 1, campus.requestCount)
                }
                assertEquals(0, other.requestCount)
            }
        }
    }

    @Test fun boundedReadsAndSessionReplacement() {
        val c = VtopClient({ null }, CaptchaSolver.constant())
        c.restoreSession("a\nb\nold=value; Path=/")
        c.restoreSession("c\nd")
        assertEquals("c\nd", c.exportSession())
        val body = okhttp3.ResponseBody.create(null, -1, okio.Buffer().writeUtf8("12345"))
        assertThrows(UnexpectedPage::class.java) { body.limitedText(4) }
    }

    @Test fun onlyCampusReadsCanFollowRedirects() {
        MockWebServer().use { campus ->
            MockWebServer().use { other ->
                val base = campus.url("/vtop/")
                val http = OkHttpClient.Builder().addInterceptor(ReadOnlyGuard(base))
                    .addNetworkInterceptor(ReadOnlyGuard(base, network = true)).build()
                fun call() = http.newCall(Request.Builder().url(base).build()).execute().use { it.code }
                fun redirect(to: String) = campus.enqueue(MockResponse().setResponseCode(302).addHeader("Location", to))
                redirect("content")
                campus.enqueue(MockResponse())
                assertEquals(200, call())
                for (path in listOf(other.url("/").toString(), "/other", "/vtopx/content", "/vtop/a;b", "/vtop/a//b", "/vtop/a%00b", "/vtop/paymentGateway", "/vtop/hostels/student/leave/3")) {
                    redirect("step")
                    redirect(path)
                    val before = campus.requestCount
                    assertThrows(IOException::class.java) { call() }
                    assertEquals(before + 2, campus.requestCount)
                }
                assertEquals(0, other.requestCount)
            }
        }
    }
}
