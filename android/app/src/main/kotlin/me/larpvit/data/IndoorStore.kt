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
import java.io.File

/**
 * Floor plans for TT, SJT and PRP (Atlas by VinnovateIT). The room index and every plan ship in
 * the app (assets/indoor), so rooms resolve and plans open offline. Nothing is downloaded.
 */
class IndoorStore(private val context: Context) {
    private val lock = Mutex()
    private val loaded = HashMap<String, IndoorBuilding>()

    private fun asset(name: String) = context.assets.open("indoor/$name.json").bufferedReader().use { it.readText() }

    /** The buildings with plans and every room in them. */
    val index: List<IndoorEntry> by lazy {
        // Older versions kept downloaded plans here; they're never read again.
        File(context.filesDir, "indoor").takeIf { it.exists() }?.deleteRecursively()
        runCatching { Indoor.parseIndex(asset("index")) }.getOrDefault(emptyList())
    }

    /** Where a VTOP venue is inside, when its building has plans. */
    fun find(venue: String): IndoorSpot? = Indoor.find(index, venue)

    /** A building's plan, read from the app once and kept in memory. */
    suspend fun building(id: String): IndoorBuilding = lock.withLock {
        loaded[id] ?: withContext(Dispatchers.IO) { Indoor.parseBuilding(asset(id)).also { loaded[id] = it } }
    }
}
