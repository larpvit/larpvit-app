package me.larpvit.data

import android.content.Context
import me.larpvit.map.CampusMap
import me.larpvit.map.CampusMapParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The campus map's data: public static files (OpenStreetMap buildings,
 * paths and places, PRP room ranges, a walking graph). Fetched when the map
 * is first opened, about 600 KB, then kept on the phone and refreshed weekly; a snapshot ships
 * in the app for a first open when the site can't be reached. Nothing
 * about you is sent: they're plain GETs of static files.
 */
class MapStore(private val context: Context, private val scope: CoroutineScope) {
    data class State(val map: CampusMap? = null, val loading: Boolean = false, val error: String? = null, val at: Long = 0)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private val dir get() = File(context.filesDir, "campus-map").apply { mkdirs() }
    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }

    /** Loads the cached copy (or fetches the first one); refreshes in the background once it's a week old. */
    fun ensure() {
        val s = _state.value
        if (s.loading) return
        if (s.map != null && System.currentTimeMillis() - s.at < WEEK) return
        _state.update { it.copy(loading = true, error = null) }
        scope.launch(Dispatchers.IO) {
            // This phone's copy; failing that, the snapshot shipped in the app (dated 0, so a fetch is still tried).
            val cached = runCatching { read() }.getOrNull() ?: runCatching { bundled() }.getOrNull()
            if (cached != null) _state.update { it.copy(map = cached.first, at = cached.second) }
            val stale = cached == null || System.currentTimeMillis() - cached.second > WEEK
            if (stale) fetch(quiet = cached != null) else _state.update { it.copy(loading = false) }
        }
    }

    /** Pull to refresh: fetch the files again now. */
    fun refresh() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }
        scope.launch(Dispatchers.IO) { fetch(quiet = false) }
    }

    private fun read(): Pair<CampusMap, Long>? {
        val files = Files.map { File(dir, "$it.json") }
        if (!files.all { it.exists() && it.length() > 0 }) return null
        val map = CampusMapParser.parse(files[0].readText(), files[1].readText(), files[2].readText())
        return map to files.minOf { it.lastModified() }
    }

    /**
     * The map as shipped in the app (assets/campus-map, refreshed by tools/refresh-map-snapshot.sh):
     * a first open still has a map when vit-map can't be reached.
     */
    private fun bundled(): Pair<CampusMap, Long> {
        fun asset(name: String) = context.assets.open("campus-map/$name.json").bufferedReader().use { it.readText() }
        return CampusMapParser.parse(asset("campus"), asset("geo"), asset("graph")) to 0L
    }

    private fun fetch(quiet: Boolean) {
        try {
            val texts = Files.map { name ->
                http.newCall(Request.Builder().url("$BASE/$name.json").build()).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("The map server said ${r.code}.")
                    r.body?.string().orEmpty()
                }
            }
            // Parse first: a broken download never replaces a good copy.
            val map = CampusMapParser.parse(texts[0], texts[1], texts[2])
            Files.zip(texts).forEach { (name, text) ->
                val tmp = File(dir, "$name.part")
                tmp.writeText(if (name == "campus") withoutMenusAndCabins(text) else text)
                tmp.renameTo(File(dir, "$name.json").also { it.delete() })
            }
            _state.value = State(map = map, at = System.currentTimeMillis())
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    loading = false,
                    error = if (quiet && it.map != null) null else "Couldn't fetch the campus map (${e.javaClass.simpleName}). Check your connection.",
                )
            }
        }
    }

    /** vit-map's campus file also holds mess menus and faculty cabins; neither is kept. */
    private fun withoutMenusAndCabins(text: String): String = runCatching {
        val o = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        kotlinx.serialization.json.JsonObject(o - setOf("mess", "faculty")).toString()
    }.getOrDefault(text)

    fun wipe() {
        dir.deleteRecursively()
        _state.value = State()
    }

    companion object {
        private const val BASE = "https://vit-map.vercel.app/data"
        private val Files = listOf("campus", "geo", "graph")
        private const val WEEK = 7 * 24 * 3_600_000L
    }
}
