package me.larpvit.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float = 0f) =
    if (r == 0f) "M$x ${y}h${w}v${h}h${-w}z"
    else "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}h${-(w - 2 * r)}a$r $r 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a$r $r 0 0 1 $r ${-r}z"

/**
 * Line icons on a 24-unit grid, stroke 1.8 with round ends, drawn at 20 dp: the set from
 * the mockups. Each is SVG path data, so the desktop app draws the very same shapes.
 */
enum class RisoIcon(vararg val d: String) {
    // The five tabs.
    Today(circle(12f, 12f, 4f), "M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"),
    Attendance(rect(3f, 3f, 18f, 18f, 2f), "M8 12l3 3 5-6"),
    Academics("M2 5h6a4 4 0 0 1 4 4v11a3 3 0 0 0-3-3H2zM22 5h-6a4 4 0 0 0-4 4v11a3 3 0 0 1 3-3h7z"),
    Week(rect(3f, 4f, 18f, 17f, 2f), "M8 2v4M16 2v4M3 10h18"),
    Campus("M4 21V4a1 1 0 0 1 1-1h9a1 1 0 0 1 1 1v17M15 9h4a1 1 0 0 1 1 1v11M2 21h20M8 7h3M8 11h3M8 15h3"),

    Search(circle(11f, 11f, 7f), "M21 21l-5-5"),
    Food("M5 2v7a3 3 0 0 0 6 0V2M8 2v20M17 2c-2 2-3 5-3 8h4v12"),
    Leave(rect(3f, 4f, 18f, 17f, 2f), "M3 10h18M9 14l6 5M15 14l-6 5"),
    Marks("M4 20V10M10 20V4M16 20v-7M22 20H2"),
    Plus("M12 5v14M5 12h14"),
    Minus("M5 12h14"),
    Share(circle(18f, 5f, 3f), circle(6f, 12f, 3f), circle(18f, 19f, 3f), "M8.6 13.5l6.8 4M15.4 6.5l-6.8 4"),
    Camera("M3 8a2 2 0 0 1 2-2h2l2-2h6l2 2h2a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z", circle(12f, 13f, 4f)),
    Picture(rect(3f, 3f, 18f, 18f, 2f), circle(9f, 9f, 2f), "M21 15l-5-5L5 21"),
    Clip("M21 11l-9 9a6 6 0 0 1-8.5-8.5l9-9a4 4 0 0 1 5.7 5.7l-9 9a2 2 0 0 1-2.8-2.8l8.3-8.3"),
    Scan("M3 7V5a2 2 0 0 1 2-2h2M17 3h2a2 2 0 0 1 2 2v2M21 17v2a2 2 0 0 1-2 2h-2M7 21H5a2 2 0 0 1-2-2v-2M7 12h10"),
    Note("M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z", "M14 3v6h6M8 13h8M8 17h5"),
    Bell("M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4"),
    Pin("M9 3h6l-1 6 4 4H6l4-4zM12 13v8"),
    Tick("M5 12l5 5 9-10"),
    Eye("M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z", circle(12f, 12f, 3f)),
    EyeOff("M2 12s4-7 10-7c2 0 3.8.7 5.3 1.7M22 12s-4 7-10 7c-2 0-3.8-.7-5.3-1.7M3 3l18 18"),
    Spark("M12 3l2 6 6 2-6 2-2 6-2-6-6-2 6-2z"),
    Moon("M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"),
    Back("M15 5l-7 7 7 7"),
    Next("M9 5l7 7-7 7"),
    Drag("M4 8h16M4 16h16"),
    Cloud("M7 18a5 5 0 0 1-.5-10 6 6 0 0 1 11.3 2A4 4 0 0 1 17 18z"),
    Pencil("M4 20h4L19 9l-4-4L4 16zM14 6l4 4"),

    Close("M6 6l12 12M18 6L6 18"),
    Flash("M13 2L4 14h7l-1 8 9-12h-7z"),
    FlashOff("M13 2L9 7.5M7 10.5L4 14h7l-1 8 4-5.3M16 13l3-4h-5.5M3 3l18 18"),
    Trash("M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"),
    Shuffle("M16 3h5v5M4 20L21 3M21 16v5h-5M15 15l6 6M4 4l5 5"),
    Undo("M9 14L4 9l5-5M4 9h11a5 5 0 0 1 0 10h-3"),
    Settings("M4 6h9M17 6h3M4 12h3M11 12h9M4 18h11M19 18h1", circle(15f, 6f, 2f), circle(9f, 12f, 2f), circle(17f, 18f, 2f)),
    Profile(circle(12f, 8f, 4f), "M4 21a8 8 0 0 1 16 0"),
    People(circle(9f, 8f, 3.5f), "M2 20a7 7 0 0 1 14 0M16 4.5a3.5 3.5 0 0 1 0 7M18 14a6 6 0 0 1 4 6"),
    Faculty(circle(12f, 7f, 3.5f), "M5 21a7 7 0 0 1 14 0M12 14v3"),
    Map("M3 6l6-3 6 3 6-3v15l-6 3-6-3-6 3zM9 3v15M15 6v15"),
    Place("M12 21s-7-6-7-12a7 7 0 0 1 14 0c0 6-7 12-7 12z", circle(12f, 9f, 2.5f)),
    Locate(circle(12f, 12f, 4f), "M12 2v4M12 18v4M2 12h4M18 12h4"),
    Layers("M12 3l9 5-9 5-9-5zM3 13l9 5 9-5"),
    Floors("M12 3l9 4-9 4-9-4zM3 12l9 4 9-4M3 17l9 4 9-4"),
    Route(circle(6f, 18f, 2.5f), circle(18f, 6f, 2.5f), "M8.5 18H15a3 3 0 0 0 0-6H9a3 3 0 0 1 0-6h6.5"),
    Download("M12 3v12M7 10l5 5 5-5M4 15v5h16v-5"),
    Upload("M12 15V3M7 8l5-5 5 5M4 15v5h16v-5"),
    Assignments("M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z", "M14 3v6h6"),
    Materials("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
    Clock(circle(12f, 12f, 9f), "M12 7v5l3 2"),
    Exams("M9 3h6v3H9zM7 4.5H5V21h14V4.5h-2M9 13l2 2 4-4"),
    Grades("M8 4h8v5a4 4 0 0 1-8 0zM8 6H5a3 3 0 0 0 3 4M16 6h3a3 3 0 0 1-3 4M12 13v4M8 21h8M10 17h4v4"),
    Trophy("M8 4h8v5a4 4 0 0 1-8 0zM8 6H5a3 3 0 0 0 3 4M16 6h3a3 3 0 0 1-3 4M12 13v4M8 21h8M10 17h4v4"),
    Megaphone("M3 10v4h3l7 5V5L6 10zM17 9a4 4 0 0 1 0 6M19.5 6.5a8 8 0 0 1 0 11"),
    Bubble("M4 5h16v11H9l-5 4z"),
    Flag("M5 21V4M5 4h12l-2 4 2 4H5"),
    Mail(rect(3f, 5f, 18f, 14f, 2f), "M3 7l9 6 9-6"),
    Phone("M5 3h4l2 5-3 2a11 11 0 0 0 6 6l2-3 5 2v4a2 2 0 0 1-2 2A17 17 0 0 1 3 5a2 2 0 0 1 2-2z"),
    Lock(rect(5f, 11f, 14f, 10f, 2f), "M8 11V7a4 4 0 0 1 8 0v4"),
    Gate("M3 21V8l9-5 9 5v13M7 21v-9h10v9M12 12v9"),
    Receipt("M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6M9 12h6M9 16h3"),
    Tag("M3 12V4a1 1 0 0 1 1-1h8l9 9-9 9z", circle(8f, 8f, 1.5f)),
    Certificate(rect(3f, 4f, 18f, 12f, 1f), "M7 8h10M7 12h6", circle(17f, 17f, 3f), "M15.5 19.5L15 23l2-1 2 1-.5-3.5"),
    Home("M3 11l9-8 9 8M5 9v12h14V9"),
    More(circle(5f, 12f, 1f), circle(12f, 12f, 1f), circle(19f, 12f, 1f)),
    Grid(rect(3f, 3f, 7f, 7f), rect(14f, 3f, 7f, 7f), rect(3f, 14f, 7f, 7f), rect(14f, 14f, 7f, 7f)),
    List("M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01"),
    Day(rect(3f, 4f, 18f, 17f, 2f), "M3 10h18", rect(7f, 13f, 4f, 4f)),
    Sync("M20 11a8 8 0 0 0-14.9-3M4 4v4h4M4 13a8 8 0 0 0 14.9 3M20 20v-4h-4"),
    External("M14 4h6v6M20 4l-9 9M18 14v6H4V6h6"),
    Filter("M3 5h18l-7 8v6l-4 2v-8z"),
    Info(circle(12f, 12f, 9f), "M12 11v6M12 7.5v.01"),
    Hostel("M3 18V6M3 14h18v4M21 14v-3a3 3 0 0 0-3-3h-7v6", circle(7f, 11f, 2f)),
    Sport(circle(12f, 12f, 9f), "M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18M3.5 9h17M3.5 15h17"),
    Wallet(rect(3f, 6f, 18f, 14f, 2f), "M3 10h18M16 15h2"),
    Printer("M7 9V3h10v6M7 17H4v-8h16v8h-3M7 14h10v7H7z"),
    TextSize("M3 19l5-13 5 13M5 14h6M15 19v-5a3 3 0 0 1 6 0v5M15 16.5h6"),
    Contrast(circle(12f, 12f, 9f), "M12 3v18M12 7h4M12 11h6M12 15h6M12 19h3"),
    Motion("M3 12h4l2-6 4 12 2-6h6"),
    Haptics(rect(8f, 3f, 8f, 18f, 2f), "M4 8v8M20 8v8"),
    Keys(rect(2f, 6f, 20f, 12f, 2f), "M6 10h.01M10 10h.01M14 10h.01M18 10h.01M7 14h10"),
    Palette(circle(12f, 12f, 9f), circle(8f, 10f, 1f), circle(12f, 7.5f, 1f), circle(16f, 10f, 1f), "M12 21a2 2 0 0 1 0-4h3a3 3 0 0 0 3-3"),
    Link("M10 14a4 4 0 0 0 6 0l3-3a4 4 0 0 0-6-6l-1 1M14 10a4 4 0 0 0-6 0l-3 3a4 4 0 0 0 6 6l1-1"),
    Widget(rect(3f, 3f, 8f, 8f, 1f), rect(13f, 3f, 8f, 8f, 1f), rect(3f, 13f, 18f, 8f, 1f)),
    Book("M4 4h11a3 3 0 0 1 3 3v14H7a3 3 0 0 1-3-3z", "M4 18a3 3 0 0 1 3-3h11"),
    ;

    /** The shapes as one path, in grid units. */
    val path: Path by lazy {
        // toPath() rewinds the path it's given, so each piece is parsed alone and added.
        val out = Path()
        d.forEach { out.addPath(PathParser().parsePathString(it).toPath()) }
        out
    }
}

private val IconStroke = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** One line icon at 20 dp (the mockups' `svg.i`), in [color]. Decorative: say what it does on its button. */
@Composable
fun IconGlyph(icon: RisoIcon, color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) { drawPath(icon.path, color, style = IconStroke) }
    }
}
