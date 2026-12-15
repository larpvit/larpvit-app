package me.larpvit.vtop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Something due on Moodle: what, for which course, when (seconds since 1970), and its page. */
data class MoodleDeadline(
    val id: Long,
    val name: String,
    val course: String,
    val due: Long,
    val url: String,
    /** Moodle's module: "assign", "quiz", "forum"… */
    val kind: String,
    /** What Moodle's timeline says to do ("Add submission"), or empty. */
    val action: String,
)

/** Moodle turned the username or password down. */
class MoodleLoginFailed(message: String = "Moodle didn't take that username and password.") : Exception(message)

/** The Moodle session ended; sign in again. */
class MoodleSignedOut : Exception("Moodle signed you out.")

/**
 * A campus Moodle, read the way its dashboard reads it: sign in with the web form, then ask
 * for the timeline's upcoming deadlines (the same call the dashboard makes). VIT's Moodle has
 * the mobile app's web services turned off, so there's no token sign-in. Only reads: the
 * sign-in form and that one call are the only things it ever sends.
 */
class MoodleClient(baseUrl: String) {
    private val base: HttpUrl = baseUrl.trimEnd('/').toHttpUrl()
    private val cookies = Jar()
    private val http = OkHttpClient.Builder()
        .cookieJar(cookies)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    /** Moodle's per-session key, which every call after sign-in carries. */
    var sesskey: String? = null
        private set

    /** Blocking. Throws [MoodleLoginFailed] when the form comes back with an error. */
    fun login(username: String, password: String) {
        cookies.clear()
        sesskey = null
        val page = text(Request.Builder().url(url("/login/index.php")).get().build()).second
        val token = Regex("""name="logintoken"\s+value="([^"]*)"""").find(page)?.groupValues?.get(1).orEmpty()
        val form = FormBody.Builder()
            .add("anchor", "")
            .add("logintoken", token)
            .add("username", username.trim())
            .add("password", password)
            .build()
        val (at, body) = text(Request.Builder().url(url("/login/index.php")).post(form).build())
        if (at.encodedPath.startsWith("/login/")) {
            val why = Regex("""id="loginerrormessage"[^>]*>([^<]+)<""").find(body)?.groupValues?.get(1)?.trim()
            throw MoodleLoginFailed(if (why.isNullOrBlank() || why.contains("invalid", ignoreCase = true)) "Moodle didn't take that username and password." else why)
        }
        sesskey = sesskeyIn(body) ?: sesskeyIn(text(Request.Builder().url(url("/my/")).get().build()).second)
            ?: throw IOException("Moodle signed you in but didn't give a session key.")
    }

    /** What's due from [from] to [to] (seconds since 1970), soonest first. Throws [MoodleSignedOut] when the session has ended. */
    fun deadlines(from: Long, to: Long): List<MoodleDeadline> {
        val key = sesskey ?: throw MoodleSignedOut()
        val call = """[{"index":0,"methodname":"core_calendar_get_action_events_by_timesort","args":{"limitnum":50,"timesortfrom":$from,"timesortto":$to,"limittononsuspendedevents":true}}]"""
        val target = url("/lib/ajax/service.php").newBuilder()
            .addQueryParameter("sesskey", key)
            .addQueryParameter("info", "core_calendar_get_action_events_by_timesort")
            .build()
        val (_, body) = text(Request.Builder().url(target).post(call.toRequestBody("application/json".toMediaType())).build())
        return parseDeadlines(body)
    }

    /** Cookies and the session key as an opaque string; the app encrypts it before storing. */
    fun exportSession(): String? = sesskey?.let { (listOf(it) + cookies.export()).joinToString("\n") }

    fun restoreSession(saved: String) {
        val lines = saved.split('\n')
        if (lines.isEmpty() || lines[0].isBlank()) return
        sesskey = lines[0]
        cookies.import(lines.drop(1), base)
    }

    fun clear() {
        cookies.clear()
        sesskey = null
    }

    private fun url(path: String): HttpUrl = (base.toString().trimEnd('/') + path).toHttpUrl()

    /** The final address after redirects, and the body. */
    private fun text(req: Request): Pair<HttpUrl, String> = http.newCall(req).execute().use { res ->
        if (!res.isSuccessful) throw IOException("Moodle answered ${res.code}")
        res.request.url to (res.body?.limitedText() ?: "")
    }

    private class Jar : CookieJar {
        private val store = mutableMapOf<String, Cookie>()

        @Synchronized
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            cookies.forEach { store["${it.domain}|${it.path}|${it.name}"] = it }
        }

        @Synchronized
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            store.values.removeAll { it.expiresAt < now }
            return store.values.filter { it.matches(url) }
        }

        @Synchronized
        fun export(): List<String> = store.values.map { it.toString() }

        @Synchronized
        fun import(lines: List<String>, base: HttpUrl) {
            lines.mapNotNull { Cookie.parse(base, it) }.forEach { store["${it.domain}|${it.path}|${it.name}"] = it }
        }

        @Synchronized
        fun clear() = store.clear()
    }

    companion object {
        internal fun sesskeyIn(html: String): String? = Regex(""""sesskey":"([A-Za-z0-9]+)"""").find(html)?.groupValues?.get(1)

        /** The timeline call's answer as deadlines; [MoodleSignedOut] when Moodle says the session is gone. */
        internal fun parseDeadlines(body: String): List<MoodleDeadline> {
            val first = runCatching { Json.parseToJsonElement(body).jsonArray.first().jsonObject }.getOrNull()
                ?: throw if (body.contains("login", ignoreCase = true)) MoodleSignedOut() else IOException("Moodle's answer couldn't be read.")
            if ((first["error"] as? JsonPrimitive)?.booleanOrNull == true) {
                val ex = first["exception"] as? JsonObject
                val code = (ex?.get("errorcode") as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (code in setOf("servicerequireslogin", "invalidsesskey", "requireloginerror") || code.contains("login")) throw MoodleSignedOut()
                throw IOException((ex?.get("message") as? JsonPrimitive)?.contentOrNull ?: "Moodle said no.")
            }
            val events = (first["data"] as? JsonObject)?.get("events") as? JsonArray ?: return emptyList()
            return events.take(500).mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
                val course = o["course"] as? JsonObject
                val action = o["action"] as? JsonObject
                MoodleDeadline(
                    id = (o["id"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null,
                    name = (s("activityname")?.takeIf { it.isNotBlank() } ?: s("name").orEmpty()).trim(),
                    course = ((course?.get("fullname") ?: course?.get("shortname")) as? JsonPrimitive)?.contentOrNull.orEmpty().trim(),
                    due = (o["timesort"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 1L..253402300799L } ?: return@mapNotNull null,
                    url = s("url").orEmpty(),
                    kind = s("modulename").orEmpty(),
                    action = (action?.get("name") as? JsonPrimitive)?.contentOrNull.orEmpty(),
                )
            }.sortedBy { it.due }
        }
    }
}
