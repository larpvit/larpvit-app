package me.larpvit.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.larpvit.map.Indoor
import me.larpvit.map.IndoorBuilding
import me.larpvit.map.IndoorEntry
import me.larpvit.map.IndoorSpot
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Floor plans for TT, SJT and PRP (Atlas by VinnovateIT, via vit-map). The room index ships in
 * the app, so venues resolve offline; a building's plan (200–450 KB) is fetched the first time
 * it's opened, kept on the phone and refreshed monthly. Plain GETs of static files: nothing
 * about you is sent.
 */
class IndoorStore(private val context: Context) {
    private val dir get() = File(context.filesDir, "indoor").apply { mkdirs() }
    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS).build() }
    private val lock = Mutex()
    private val loaded = HashMap<String, IndoorBuilding>()

    /** The buildings with plans and every room in them. */
    val index: List<IndoorEntry> by lazy {
        runCatching {
            val text = File(dir, "index.json").takeIf { it.length() > 0 }?.readText()
                ?: context.assets.open("indoor/index.json").bufferedReader().use { it.readText() }
            Indoor.parseIndex(text)
        }.getOrDefault(emptyList())
    }

    /** Where a VTOP venue is inside, when its building has plans. */
    fun find(venue: String): IndoorSpot? = Indoor.find(index, venue)

    /** A building's plan: from memory, this phone, or vit-map. Throws when it can't be had. */
    suspend fun building(id: String): IndoorBuilding = lock.withLock {
        loaded[id]?.let { return it }
        withContext(Dispatchers.IO) {
            val file = File(dir, "$id.json")
            val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < MONTH
            val text = if (fresh) file.readText() else runCatching { fetch(id) }.getOrElse { e ->
                if (file.exists()) file.readText() else throw e
            }
            Indoor.parseBuilding(text).also { loaded[id] = it }
        }
    }

    private fun fetch(id: String): String {
        val text = http.newCall(Request.Builder().url("$BASE/$id.json").build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("The map server said ${r.code}.")
            r.body?.string().orEmpty()
        }
        Indoor.parseBuilding(text) // a broken download never replaces a good copy
        val tmp = File(dir, "$id.part")
        tmp.writeText(text)
        tmp.renameTo(File(dir, "$id.json").also { it.delete() })
        return text
    }

    fun wipe() {
        dir.deleteRecursively()
        loaded.clear()
    }

    companion object {
        private const val BASE = "https://vit-map.vercel.app/data/indoor"
        private const val MONTH = 30L * 24 * 3_600_000
    }
}
