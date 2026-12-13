package me.larpvit.data

import me.larpvit.design.Accent
import me.larpvit.design.Inks
import me.larpvit.design.Larp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The blocks Home is made of, in the order they print by default. Each can move or hide. */
enum class HomeBlock(val id: String, val title: String) {
    Tiles("tiles", "Class ticket"),
    Attendance("attendance", "Picture and attendance"),
    Courses("courses", "Courses"),
    Deadlines("deadlines", "Due dates and exams"),
    Next("next", "Following class"),
    Pinned("pinned", "Pinned"),
    ;

    companion object {
        fun of(id: String): HomeBlock? = entries.firstOrNull { it.id == id }
    }
}

/** A screen you can pin to Home: its id, label and icon name (see the UI's pin table). */
object Pins {
    val Default = listOf("mess", "leave", "marks")
    const val Max = 4
}

/**
 * How larpVIT looks and moves for you: the accent, contrast, motion and haptics, what Home
 * holds and in what order, its picture, and where the app opens.
 */
@Serializable
data class Look(
    val accent: String = Accent.Red.name,
    /** Higher contrast: no halftone, firmer rules and captions. */
    val contrast: Boolean = false,
    /** Less motion: true less, false full, null as the phone has it. */
    val lessMotion: Boolean? = null,
    /** Haptics: false none, null as the phone has it. */
    val haptics: Boolean? = null,
    /** Opens on Today (0) or Week (3). */
    val start: Int = 0,
    /** Home's blocks in order, by [HomeBlock.id]; [hidden] are left off. */
    val home: List<String> = HomeBlock.entries.map { it.id },
    val hidden: Set<String> = emptySet(),
    /** Pinned shortcuts on Home, by pin id, at most [Pins.Max]. */
    val pins: List<String> = Pins.Default,
    /** Home's picture: your photo when true (kept on the phone), else a print in your accent. */
    val photo: Boolean = false,
    /** Which print, when there's no photo. */
    val print: Int = 0,
    /** Which part of a tall photo shows: 0 the top, 1 the bottom. */
    val focus: Float = 0.5f,
    /** Points and class pages can't be screenshotted or shown in Recents. */
    val hideNotes: Boolean = false,
    /** Text size on top of the phone's own: 1 is as the phone has it. */
    val textScale: Float = 1f,
    /** The tab bar's outline as a hand-inked line rather than cut corners. */
    val inkedBar: Boolean = false,
) {
    val accentOf: Accent get() = Accent.of(accent)

    fun inks(dark: Boolean): Inks = Larp.inks(dark, accentOf, contrast)

    /** Home's blocks to show, in your order, with any new block added at the end. */
    val blocks: List<HomeBlock>
        get() = (home.mapNotNull(HomeBlock::of) + HomeBlock.entries).distinct().filter { it.id !in hidden }

    fun toJson(): String = LookJson.encodeToString(serializer(), this)

    companion object {
        const val Prints = 4

        fun fromJson(s: String?): Look {
            val saved = s?.let { runCatching { LookJson.decodeFromString(serializer(), it) }.getOrNull() } ?: return Look()
            // Older customised layouts kept the ticket and deadlines together.
            val ticket = HomeBlock.Tiles.id
            val due = HomeBlock.Deadlines.id
            if (due in saved.home) {
                // Old default layouts omitted the home key even when the combined tile was hidden.
                return if (ticket in saved.hidden && s?.contains("\"home\"") == false) saved.copy(hidden = saved.hidden + due) else saved
            }
            val order = saved.home.toMutableList()
            order.add(order.indexOf(ticket) + 1, due)
            return saved.copy(home = order, hidden = if (ticket in saved.hidden) saved.hidden + due else saved.hidden)
        }
    }
}

private val LookJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
