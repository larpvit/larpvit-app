package me.larpvit.vtop

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * The campus Moodle against a scripted one only: the web sign-in form with its login token,
 * then the dashboard timeline's call. Never run against the real Moodle.
 */
class MoodleTest {
    private val server = MockWebServer()
    private val posts = mutableListOf<String>()
    private var sessionGone = false

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                return when {
                    url.encodedPath == "/login/index.php" && request.method == "GET" ->
                        page("""<form id="login"><input type="hidden" name="logintoken" value="tok123"><input name="username"></form>""")
                            .addHeader("Set-Cookie", "MoodleSession=pre; Path=/")
                    url.encodedPath == "/login/index.php" -> {
                        val body = request.body.readUtf8()
                        posts += body
                        if ("password=right" in body && "logintoken=tok123" in body) {
                            MockResponse().setResponseCode(303).addHeader("Location", "/my/").addHeader("Set-Cookie", "MoodleSession=in; Path=/")
                        } else {
                            MockResponse().setResponseCode(303).addHeader("Location", "/login/index.php?error=1")
                        }
                    }
                    url.encodedPath == "/my/" -> page("""<script>M.cfg = {"wwwroot":"x","sesskey":"KEY42","sessiontimeout":"7200"};</script>""")
                    url.encodedPath == "/lib/ajax/service.php" -> {
                        posts += request.body.readUtf8()
                        if (sessionGone || url.queryParameter("sesskey") != "KEY42") {
                            page("""[{"error":true,"exception":{"message":"Your session has most likely timed out.","errorcode":"servicerequireslogin"}}]""")
                        } else {
                            page(
                                """[{"error":false,"data":{"events":[
                                {"id":7,"name":"Lab record is due","activityname":"Lab record","course":{"fullname":"Data Structures"},"timesort":1765900000,"url":"https://lms/mod/assign/view.php?id=7","modulename":"assign","action":{"name":"Add submission"}},
                                {"id":5,"name":"Quiz 1 closes","activityname":"","course":{"shortname":"BCSE202L"},"timesort":1765800000,"url":"","modulename":"quiz","action":null}
                                ],"firstid":5,"lastid":7}}]""",
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun page(body: String) = MockResponse().setBody(body)

    private fun client() = MoodleClient(server.url("/").toString())

    @Test
    fun signsInWithTheFormsTokenAndReadsTheTimeline() {
        val c = client()
        c.login("21BCE1234", "right")
        assertEquals("KEY42", c.sesskey)
        val list = c.deadlines(1765000000, 1766000000)
        assertEquals(listOf(5L, 7L), list.map { it.id })
        assertEquals("Quiz 1 closes", list[0].name)
        assertEquals("BCSE202L", list[0].course)
        assertEquals("Lab record", list[1].name)
        assertEquals("Add submission", list[1].action)
        assertTrue(posts.last().contains("core_calendar_get_action_events_by_timesort") && posts.last().contains("\"timesortfrom\":1765000000"))
    }

    @Test
    fun aWrongPasswordSaysSo() {
        try {
            client().login("21BCE1234", "wrong")
            fail("signed in")
        } catch (e: MoodleLoginFailed) {
            assertEquals("Moodle didn't take that username and password.", e.message)
        }
    }

    @Test
    fun anEndedSessionIsToldApartAndTheSavedOneComesBack() {
        val c = client()
        c.login("21BCE1234", "right")
        val saved = c.exportSession()!!
        val again = client().apply { restoreSession(saved) }
        assertEquals(2, again.deadlines(0, 1766000000).size)
        sessionGone = true
        try {
            again.deadlines(0, 1766000000)
            fail("read with an ended session")
        } catch (_: MoodleSignedOut) {
        }
    }
}
