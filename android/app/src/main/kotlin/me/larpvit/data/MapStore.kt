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

/** Both maps work offline. Chennai also accepts explicit, signed data updates. */
class MapStore(private val context: Context, private val scope: CoroutineScope, private val chennai: Boolean = false) {
    data class State(
        val map: CampusMap? = null, val error: String? = null, val version: Int = 1,
        val models: File? = null, val checking: Boolean = false, val message: String? = null,
    )

    private val updates by lazy { ChennaiUpdates(context) }

    fun checkForUpdates() {
        val current = state.value
        if (!chennai || current.map == null || current.checking) return
        if (!_state.compareAndSet(current, current.copy(checking = true, message = null))) return
        scope.launch(Dispatchers.IO) {
            _state.value = runCatching { updates.refresh(current) }
                .getOrElse { current.copy(message = "Update unavailable. Your offline map is still ready.") }
        }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private var loading: kotlinx.coroutines.Job? = null

    /** Reads the map once, off the main thread. */

    @Synchronized fun ensure() {
        if (_state.value.map != null || loading?.isActive == true) return
        loading = scope.launch(Dispatchers.IO) {
            if (chennai) updates.offline()?.let { _state.value = it; return@launch }
            // Older versions kept a downloaded copy here; it's never read again.
            if (!chennai) File(context.filesDir, "campus-map").takeIf { it.exists() }?.deleteRecursively()
            runCatching {
                val directory = if (chennai) "campus-chennai" else "campus-map"
                fun asset(name: String) = context.assets.open("$directory/$name.json").bufferedReader().use { it.readText() }
                CampusMapParser.parse(asset("campus"), asset("geo"), if (chennai) null else asset("graph"))
            }.onSuccess { map -> _state.value = State(map, version = if (chennai) ChennaiUpdates.BUNDLED else 1) }
                .onFailure { e -> _state.update { it.copy(error = "Couldn't read the campus map (${e.javaClass.simpleName}).") } }
        }
    }
}
