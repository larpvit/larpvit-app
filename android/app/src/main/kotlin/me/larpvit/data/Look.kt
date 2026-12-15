package me.larpvit.data

import me.larpvit.design.Accent
import me.larpvit.design.Inks
import me.larpvit.design.Larp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The blocks Home is made of, in the order they print by default. Each can move or hide. */
enum class HomeBlock(val id: String, val title: String) {
    Attendance("attendance", "Picture and attendance"),
    Courses("courses", "Courses"),
    Tiles("tiles", "Now, due, exams"),
    Pinned("pinned", "Pinned"),
    Classes("classes", "Ongoing Classes"),
    Reminders("reminders", "Upcoming Reminders"),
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
    val breakHints: Boolean = false,
    val inkedBar: Boolean = false,
    val courseColors: Map<String, Int> = emptyMap(),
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
            // 0.7.0 split the class and deadline tiles and moved the class above attendance.
            val splitDefault = listOf("tiles", "attendance", "courses", "deadlines", "next", "pinned")
            val retired = setOf("deadlines", "next")
            val order = if (saved.home == splitDefault) Look().home else saved.home - retired
            val added = listOf(HomeBlock.Classes.id, HomeBlock.Reminders.id)
            val migrated = if (HomeBlock.Pinned.id in order && added.none { it in order }) {
                order.flatMap { if (it == HomeBlock.Pinned.id) listOf(it) + added else listOf(it) }
            } else order
            return saved.copy(home = migrated, hidden = saved.hidden - retired)
        }
    }
}

private val LookJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
