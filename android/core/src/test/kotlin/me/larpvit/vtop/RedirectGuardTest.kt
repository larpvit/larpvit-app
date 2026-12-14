package me.larpvit.vtop

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class RedirectGuardTest {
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
                for (path in listOf(other.url("/").toString(), "/vtop/paymentGateway", "/vtop/hostels/student/leave/3")) {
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
