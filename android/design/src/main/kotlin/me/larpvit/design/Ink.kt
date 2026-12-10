package me.larpvit.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp

/**
 * What a card is about. Kept so screens can say what they show; every kind prints the same now,
 * since colour is for meaning only (the accent marks what needs you).
 */
enum class Kind(val title: String, val note: String) {
    Classes("Classes", "Now and next, the week, your teachers"),
    Attendance("Attendance", "Percentages, at-risk courses, VTOP remarks"),
    Assignments("Assignments", "What's due, uploads, course materials"),
    Exams("Exams and marks", "Exam dates, marks, grades and GPA"),
    Reminders("Reminders", "Your own reminders and points"),
    Events("Events", "Club events and certificates"),
    People("Messages and people", "Proctor, messages, faculty, Spot-light"),
    Vtop("VTOP pages", "Hostel, requests and records"),
}

/**
 * The five accents. Each is tested for contrast twice: as a figure on its paper, and under
 * [Inks.on] text as a block. Night ones are toned down so they don't glow on near-black.
 */
enum class Accent(val label: String, val night: Color, val day: Color) {
    Red("Red", Color(0xFFD44A3F), Color(0xFFC8261E)),
    Blue("Blue", Color(0xFF5A86D0), Color(0xFF2D5FB0)),
    Green("Green", Color(0xFF4E9C6C), Color(0xFF2E7A4C)),
    Ochre("Ochre", Color(0xFFC98A2E), Color(0xFF9A600C)),
    Violet("Violet", Color(0xFF9474D0), Color(0xFF6A48A8)),
    ;

    companion object {
        fun of(name: String?): Accent = entries.firstOrNull { it.name == name } ?: Red
    }
}

/**
 * The Riso grid's inks: cream paper by day, near-black at night, a couple of grey steps for
 * tiles, warm off-white or ink-black text, and one accent. Colour carries meaning only.
 *
 * [a] is the accent; [on] is text and dots printed on it. [blue] is the second ink, for
 * halftone strips and hostels on the map. [hostel], [food], [green] and [service] tell
 * kinds of place apart on the map, always together with a shape.
 */
@Immutable
data class Inks(
    val dark: Boolean,
    val accent: Accent,
    val paper: Color,
    val surface: Color,
    val raised: Color,
    val text: Color,
    val muted: Color,
    val rule: Color,
    val a: Color,

    val on: Color,
    val page: Color,
    val hostel: Color,
    val food: Color,
    val green: Color,
    val service: Color,
    /** Higher contrast: no halftone anywhere, firmer rules and captions. */
    val contrast: Boolean = false,
) {
    /** The second ink: your accent pulled toward the captions, for dots, "you" and the logo's square. */
    val second: Color get() = lerp(a, muted, if (dark) 0.5f else 0.42f)

    /** The quieter ink, for old call sites that printed in a second colour. */
    val b: Color get() = muted

    /** Halftone is decoration; it goes when you ask for higher contrast. */
    val dots: Boolean get() = !contrast

    /** Inks never mix: everything prints on top. */
    val blend: BlendMode get() = BlendMode.SrcOver

    val name: String get() = accent.label
}

object Larp {
    private val NightPaper = Color(0xFF111112)
    private val DayPaper = Color(0xFFEFE8DA)

    fun inks(dark: Boolean, accent: Accent = Accent.Red, contrast: Boolean = false): Inks {
        val base = if (dark) {
            Inks(
                dark = true, accent = accent,
                paper = NightPaper, surface = Color(0xFF1B1B1D), raised = Color(0xFF26262A),
                text = Color(0xFFECEAE4), muted = Color(0xFF9A978F), rule = Color(0xFF2E2E33),
                a = accent.night, on = Color(0xFFF7F2E8), page = Color(0xFF0A0A0B),
                hostel = Color(0xFF5B7FA8), food = Color(0xFFC99A4E), green = Color(0xFF6F9160), service = Color(0xFF9A86B8),
            )
        } else {
            Inks(
                dark = false, accent = accent,
                paper = DayPaper, surface = Color(0xFFE5DCC9), raised = Color(0xFFD9CDB5),
                text = Color(0xFF141311), muted = Color(0xFF5A564E), rule = Color(0xFFCDBFA6),
                a = accent.day, on = Color(0xFFFFF8EE), page = Color(0xFFE2D9C6),
                hostel = Color(0xFF3D6795), food = Color(0xFFA8701E), green = Color(0xFF4C6E3C), service = Color(0xFF6A5690),
            )
        }
        if (!contrast) return base
        // Captions a step nearer the text, rules you can see without looking for them.
        return base.copy(
            contrast = true,
            muted = lerp(base.muted, base.text, 0.4f),
            rule = base.text.copy(alpha = 0.4f).compositeOver(base.paper),
        )
    }
}

val LocalInks = staticCompositionLocalOf { Larp.inks(dark = false) }
