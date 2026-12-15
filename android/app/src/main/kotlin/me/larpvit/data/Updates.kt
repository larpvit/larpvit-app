package me.larpvit.data

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * larpVIT's own updates, from GitHub's releases API: the same public JSON anyone can fetch,
 * so nothing about you is sent. The APK is checked against the SHA-256 GitHub lists for
 * it, and Android itself refuses one that isn't signed with the same key as this app.
 */
object Updates {
    private const val LATEST = "https://api.github.com/repos/larpvit/larpvit-app/releases/latest"

    /** [apk] is the download link and [sha256] its hash, when the release has an APK; [notes] its changelog lines. */
    data class Release(val version: String, val url: String, val apk: String?, val sha256: String?, val notes: List<String> = emptyList(), val size: Long = 0)

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    /** The latest published release; throws on network or API errors. Blocking. */
    fun latest(): Release {
        val req = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").build()
        http.newCall(req).execute().use { res ->
            check(res.isSuccessful) { "GitHub answered ${res.code}" }
            val source = checkNotNull(res.body).source()
            check(!source.request(2L * 1024 * 1024 + 1)) { "Release metadata too large" }
            return parse(source.readUtf8())
        }
    }

    private fun apkUrl(version: String) = "https://github.com/larpvit/larpvit-app/releases/download/v$version/larpvit-$version.apk"

    fun parse(json: String): Release {
        val o = JSONObject(json)
        val version = o.getString("tag_name").removePrefix("v")
        require(version.matches(Regex("[0-9]{1,9}[.][0-9]{1,9}[.][0-9]{1,9}"))) { "Invalid release version" }
        val assets = o.optJSONArray("assets")
        val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
            .firstOrNull { it.optString("name") == "larpvit-$version.apk" &&
                it.optString("browser_download_url") == apkUrl(version) }
        return Release(
            version = version,
            url = "https://github.com/larpvit/larpvit-app/releases/tag/v$version",
            apk = apk?.optString("browser_download_url")?.ifBlank { null },
            sha256 = apk?.optString("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
            notes = notes(o.optString("body")),
            size = apk?.optLong("size") ?: 0,
        )
    }

    /** The release's "- " lines without their markdown: what's new, one change a line. */
    fun notes(body: String): List<String> =
        body.lineSequence().map { it.trim() }.filter { it.startsWith("- ") }
            .map { it.removePrefix("- ").replace("**", "").replace("`", "").trim() }
            .filter { it.isNotEmpty() }.toList()

    /**
     * Downloads [release]'s APK to [into], through a temporary file so a half-finished
     * download never looks ready. Throws if it fails or the hash doesn't match. Blocking.
     */
    fun download(release: Release, into: File, progress: (Float) -> Unit = {}): File {
        val url = checkNotNull(release.apk) { "This release has no APK" }
        check(url == apkUrl(release.version) && release.version.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+"))) { "Unexpected release URL" }
        val limit = 256L * 1024 * 1024
        into.parentFile?.mkdirs()
        val part = File(into.path + ".part")
        val sha = MessageDigest.getInstance("SHA-256")
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { res ->
                check(res.isSuccessful) { "GitHub answered ${res.code}" }
                val body = checkNotNull(res.body)
                val total = body.contentLength().takeIf { it > 0 } ?: release.size
                check(total <= limit) { "Update too large" }
                var got = 0L
                part.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            check(got + n <= limit) { "Update too large" }
                            sha.update(buf, 0, n)
                            out.write(buf, 0, n)
                            got += n
                            if (total > 0) progress((got.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            val got = sha.digest().joinToString("") { "%02x".format(it) }
            if (release.sha256 != null && !got.equals(release.sha256, ignoreCase = true)) {
                part.delete()
                error("The download didn't match GitHub's checksum")
            }
            check(part.renameTo(into) || (into.delete() && part.renameTo(into))) { "Couldn't save the download" }
            return into
        } finally { part.delete() }
    }

    /** "0.10.0" is newer than "0.9.2"; anything after a '-' is ignored. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
