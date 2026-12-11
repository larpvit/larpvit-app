package me.larpvit.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.larpvit.map.CampusMap
import me.larpvit.map.CampusMapParser
import java.io.File

/**
 * The campus map: buildings, paths, places, PRP room ranges and a walking graph, all shipped in
 * the app (assets/campus-map) and edited there. Nothing is downloaded, ever; the map works the
 * first time, offline.
 */
class MapStore(private val context: Context, private val scope: CoroutineScope) {
    data class State(val map: CampusMap? = null, val error: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    /** Reads the map once, off the main thread. */
    fun ensure() {
        if (_state.value.map != null) return
        scope.launch(Dispatchers.IO) {
            // Older versions kept a downloaded copy here; it's never read again.
            File(context.filesDir, "campus-map").takeIf { it.exists() }?.deleteRecursively()
            runCatching {
                fun asset(name: String) = context.assets.open("campus-map/$name.json").bufferedReader().use { it.readText() }
                CampusMapParser.parse(asset("campus"), asset("geo"), asset("graph"))
            }.onSuccess { map -> _state.value = State(map) }
                .onFailure { e -> _state.update { it.copy(error = "Couldn't read the campus map (${e.javaClass.simpleName}).") } }
        }
    }
}
