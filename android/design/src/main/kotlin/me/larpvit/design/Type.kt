package me.larpvit.design

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** Bundled fonts (OFL, see `design/FONTS.md`); everything else is the phone's own sans. */
object RisoFonts {
    /** Labels, chips and button text: Syne Mono. It has one weight, so every weight maps to it (no fake bold). */
    val Mono = FontFamily(
        Font(R.font.syne_mono, FontWeight.Normal),
        Font(R.font.syne_mono, FontWeight.Medium),
        Font(R.font.syne_mono, FontWeight.SemiBold),
        Font(R.font.syne_mono, FontWeight.Bold),
    )

    val Sans: FontFamily = FontFamily.SansSerif

    /** The sans's cap height as a fraction of the em (Roboto: 1456 / 2048). */
    const val DisplayCapRatio = 0.711f
}

/**
 * The Riso grid's type. Figures and headings are the sans at its heaviest, set tight
 * (`.h`: 900, −0.045em, line-height 0.9); labels are Syne Mono in small caps-like
 * uppercase (`.m`: 11, +0.08em). Body text is the plain sans. Every size is in sp, so it
 * all grows with the phone's font size.
 */
object RisoType {
    private const val Tabular = "tnum"
    private val Tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

    /** A figure or a heading: 80 the big figure, 34 a tab title, 28–30 tile figures, 16 chips. */
    fun display(size: TextUnit) = TextStyle(
        fontFamily = RisoFonts.Sans,
        fontWeight = FontWeight.Black,
        fontSize = size,
        lineHeight = 0.9.em,
        letterSpacing = (-0.045).em,
        fontFeatureSettings = Tabular,
        lineHeightStyle = Tight,
    )

    /** Reading text: 15. */
    val body: TextStyle
        get() = TextStyle(fontFamily = RisoFonts.Sans, fontSize = 15.sp, lineHeight = 1.4.em, fontFeatureSettings = Tabular)

    /** Captions under a title: 12, in the muted ink (callers set the colour). */
    val small: TextStyle get() = body.copy(fontSize = 12.sp, lineHeight = 1.35.em)

    /** Row and tile titles: course names, assignment names. 16 bold. */
    val title: TextStyle get() = body.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 1.25.em, letterSpacing = (-0.01).em)

    /** Mono labels. Callers uppercase the string (InkText(label = true) and [Mono] do). */
    val label: TextStyle
        get() = TextStyle(
            fontFamily = RisoFonts.Mono,
            fontWeight = FontWeight.Normal,
            fontSize = 11.sp,
            lineHeight = 1.3.em,
            letterSpacing = 0.08.em,
            fontFeatureSettings = Tabular,
        )

    /** Button and segment text: mono 600, 12. */
    val button: TextStyle get() = label.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.06.em)

    /** Nav labels and pin labels: sans 500, 11. */
    val tab: TextStyle get() = body.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 1.2.em)
}

/**
 * Crops display text to its ink: from cap height above the first baseline down to the
 * last baseline, so a big figure lines up with the box it sits in. Descenders still draw.
 */
fun Modifier.trimToCaps(fontSize: TextUnit, capRatio: Float = RisoFonts.DisplayCapRatio): Modifier =
    layout { measurable, constraints ->
        val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Int.MAX_VALUE))
        val first = p[FirstBaseline]
        val last = p[LastBaseline]
        if (first == AlignmentLine.Unspecified) {
            return@layout layout(p.width, p.height) { p.place(0, 0) }
        }
        val top = first - (fontSize.toPx() * capRatio).roundToInt()
        layout(p.width, last - top) { p.place(0, -top) }
    }
