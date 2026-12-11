package me.larpvit.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Tiles are all but square. */
val TileShape: Shape = RoundedCornerShape(3.dp)

/** Kept for old call sites: every surface is a tile now. */
val EditorialShape: Shape = TileShape
val CardShape: Shape = TileShape

/** The ink for text inside a surface: the text colour on paper and tiles, [Inks.on] on the accent. */
@Immutable
data class ContentInk(val text: Color, val muted: Color)

val LocalContentInk = staticCompositionLocalOf<ContentInk?> { null }

@Composable
fun contentInk(): ContentInk = LocalContentInk.current ?: LocalInks.current.let { ContentInk(it.text, it.muted) }

/**
 * The basic tile (`.t`): surface ground, a hairline edge, radius 3. Tappable tiles sink a
 * touch under your finger (not with less motion). [description] is what TalkBack reads for
 * the whole tile, as one sentence; without it the tile's words are read together.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    fill: Color = LocalInks.current.surface,
    border: Boolean = true,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    description: String? = null,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    /** A halftone strip down the right edge, printed on the fill and under the content. */
    dots: Color? = null,
    dotsAlpha: Float = 1f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inks = LocalInks.current
    val motion = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateFloatAsState(if (pressed && motion) 0.975f else 1f, if (motion) RisoMotion.quick() else snap(), label = "sink")
    val onAccent = fill == inks.a
    CompositionLocalProvider(LocalContentInk provides if (onAccent) ContentInk(inks.on, inks.on) else ContentInk(inks.text, inks.muted)) {
        Column(
            modifier
                .graphicsLayer { scaleX = sink; scaleY = sink }
                .clip(TileShape)
                .background(fill)
                .then(if (dots != null) Modifier.edgeDots(dots, dotsAlpha, dotRatio = 0.22f, width = TileDotsWidth) else Modifier)
                .then(if (border) Modifier.border(1.dp, inks.rule, TileShape) else Modifier)
                .then(
                    if (onClick != null || onLongClick != null) {
                        Modifier.combinedClickable(
                            interaction, indication = null, role = Role.Button,
                            onLongClick = onLongClick?.let { l -> { haptics.heavy(); l() } },
                            onClick = { if (onClick != null) { haptics.tick(); onClick() } },
                        )
                    } else Modifier,
                )
                .semantics(mergeDescendants = true) { if (description != null) contentDescription = description }
                .padding(contentPadding)
                // Words stop short of the strip: dots never sit behind text.
                .then(if (dots != null && inks.dots) Modifier.padding(end = 12.dp) else Modifier),
            content = content,
        )
    }
}

/** Text at 160 % or more: side-by-side tiles stack so words keep whole. */
@Composable
fun isLargeText(): Boolean = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.6f

/** How wide a tile's halftone strip prints: three or four dots across. */
val TileDotsWidth = 18.dp

/** The one accent block on a screen: accent ground, `on` text, a strip of dots down its right edge. */
@Composable
fun AccentBlock(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    description: String? = null,
    dots: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val inks = LocalInks.current
    Tile(
        modifier, dots = if (dots) inks.on else null, dotsAlpha = 0.4f,
        fill = inks.a, border = false, onClick = onClick, onLongClick = onLongClick,
        description = description, contentPadding = contentPadding, content = content,
    )
}

/**
 * Halftone down the right edge (x 88 %, 12 % wide, 5 dp pitch). Never behind text: the
 * strip sits where nothing is set. Off with higher contrast.
 */
@Composable
fun Modifier.edgeDots(color: Color, alpha: Float = 1f, dotRatio: Float = 0.21f, from: Float = 0.88f, width: Dp? = null): Modifier {
    val inks = LocalInks.current
    if (!inks.dots) return this
    val brush = rememberHalftoneBrush(color, cell = 5.dp, dotRatio = dotRatio)
    return drawBehind {
        val x = if (width != null) size.width - width.toPx() else size.width * from
        drawRect(brush, topLeft = Offset(x, 0f), size = Size(size.width - x, size.height), alpha = alpha)
    }
}

/** A flat figure (`.h`): heavy, tight, tabular. Colour defaults to the surface's text ink. */
@Composable
fun Figure(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
) {
    val ink = if (color == Color.Unspecified) contentInk().text else color
    BasicText(text, modifier, style = RisoType.display(size).copy(color = ink), maxLines = maxLines, overflow = TextOverflow.Ellipsis, softWrap = maxLines > 1)
}

/** A figure with a small raised unit after it: `80` and a muted `%`. */
@Composable
fun FigureUnit(value: String, unit: String, size: TextUnit, unitSize: TextUnit, modifier: Modifier = Modifier, color: Color = Color.Unspecified, unitColor: Color = Color.Unspecified) {
    val ink = contentInk()
    Row(modifier, verticalAlignment = Alignment.Top) {
        Figure(value, size, color = if (color == Color.Unspecified) ink.text else color)
        // The system sans sets a 1 in a full-width cell; tuck the unit into the hole it leaves.
        // From the figure's own size: large text grows big type less than small type.
        val tuck = with(androidx.compose.ui.platform.LocalDensity.current) { size.toDp() * if (value.endsWith("1")) 0.14f else 0.02f }
        Figure(unit, unitSize, Modifier.padding(top = (unitSize.value * 0.15f).dp).offset(x = -tuck), color = if (unitColor == Color.Unspecified) ink.muted else unitColor)
    }
}

/** A mono label (`.m`): 11, uppercase, spaced. Muted unless told otherwise. */
@Composable
fun Mono(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, maxLines: Int = 1, align: TextAlign = TextAlign.Start) {
    val ink = if (color == Color.Unspecified) contentInk().muted else color
    BasicText(text.uppercase(), modifier, style = RisoType.label.copy(color = ink, textAlign = align), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Plain words: 15 by default. */
@Composable
fun Words(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 15.sp,
    bold: Boolean = false,
    medium: Boolean = false,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Start,
) {
    val ink = if (color == Color.Unspecified) contentInk().text else color
    BasicText(
        text, modifier,
        style = RisoType.body.copy(
            fontSize = size, color = ink, textAlign = align,
            fontWeight = when { bold -> androidx.compose.ui.text.font.FontWeight.Bold; medium -> androidx.compose.ui.text.font.FontWeight.Medium; else -> null },
            lineHeight = if (size <= 13.sp) (size.value * 1.35f).sp else (size.value * 1.4f).sp,
        ),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

/** Muted small words: 12. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, maxLines: Int = 2, color: Color = Color.Unspecified) =
    Words(text, modifier, size = 12.sp, color = if (color == Color.Unspecified) contentInk().muted else color, maxLines = maxLines)

/** The 2 dp rule in the text ink that opens a list. */
@Composable
fun HeavyRule(modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxWidth().height(2.dp).background(LocalInks.current.text))
}

/**
 * A section head: a heavy title, led by a small paper-cut chip in the accent when [number] is
 * given (the chip stands in for a number; its value is not shown), with an optional quiet action
 * at the right ("EDIT", "ALL").
 */
@Composable
fun SectionHead(
    title: String,
    modifier: Modifier = Modifier,
    number: String? = null,
    size: TextUnit = 18.sp,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val inks = LocalInks.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (number != null) {
            Box(Modifier.size(10.dp).graphicsLayer { rotationZ = -8f }.background(inks.a))
            Spacer(Modifier.width(12.dp))
        }
        Figure(title, size, Modifier.weight(1f).semantics { heading() })
        if (action != null) {
            Box(
                Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                    .then(if (onAction != null) Modifier.combinedClickableNoRipple(onAction) else Modifier),
                contentAlignment = Alignment.CenterEnd,
            ) { Mono(action) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.combinedClickableNoRipple(onClick: () -> Unit): Modifier {
    // A press sinks the piece a touch and clicks under the finger.
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val motion = rememberMotionEnabled()
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateFloatAsState(if (pressed && motion) 0.92f else 1f, if (motion) RisoMotion.quick() else snap(), label = "sink")
    return graphicsLayer { scaleX = sink; scaleY = sink }
        .combinedClickable(interaction, indication = null, role = Role.Button) { haptics.tick(); onClick() }
}

/**
 * A row in a ruled list: 14 dp above and below, a hairline under it. Tappable rows take the
 * whole width. Put a [Mono] number at the start for numbered indexes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RuledRow(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    description: String? = null,
    padding: Dp = 14.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(
                        remember { MutableInteractionSource() }, indication = null, role = Role.Button,
                        onLongClick = onLongClick?.let { l -> { haptics.heavy(); l() } },
                        onClick = { if (onClick != null) { haptics.tick(); onClick() } },
                    )
                } else Modifier,
            )
            .semantics(mergeDescendants = true) { if (description != null) contentDescription = description }
            .drawBehind { drawRect(inks.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .padding(vertical = padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/**
 * Equal-width segments (ALL · THEORY · LAB): the open one is printed solid in the text ink,
 * the rest are tiles. 44 tall, mono 600 12.
 */
@Composable
fun Segments(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, gap: Dp = 6.dp) {
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val ground by animateColorAsState(if (on) inks.text else inks.surface, label = "seg")
            Box(
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(TileShape)
                    .background(ground)
                    .then(if (on) Modifier else Modifier.border(1.dp, inks.rule, TileShape))
                    .selectable(on, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { haptics.tick(); onSelect(i) }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(label.uppercase(), style = RisoType.button.copy(color = if (on) inks.paper else inks.text, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * A square icon button (`.ib`): 44, a hairline edge, radius 3. [round] makes it the avatar's
 * circle. The touch target reaches 48 on its own: Compose widens small tap targets.
 */
@Composable
fun IconBox(
    icon: RisoIcon,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = Color.Transparent,
    tint: Color = LocalInks.current.text,
    border: Boolean = true,
    size: Dp = 44.dp,
) {
    val inks = LocalInks.current
    Box(
        modifier
            .size(size)
            .clip(TileShape)
            .background(fill)
            .then(if (border) Modifier.border(1.dp, inks.rule, TileShape) else Modifier)
            .combinedClickableNoRipple(onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { IconGlyph(icon, tint) }
}

/** You: your initial in a raised circle, opening the You screen. */
@Composable
fun Avatar(initial: String, onClick: () -> Unit, modifier: Modifier = Modifier, description: String = "You and settings") {
    val inks = LocalInks.current
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(inks.raised)
            .border(1.dp, inks.rule, CircleShape)
            .combinedClickableNoRipple(onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Figure(initial.take(1).uppercase(), 15.sp, color = inks.text) }
}

/** A pinned shortcut (`.pin`): icon over a short label, 56 tall, in a tile. */
@Composable
fun PinButton(icon: RisoIcon, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    val inks = LocalInks.current
    Tile(
        modifier.defaultMinSize(minHeight = 56.dp),
        onClick = onClick, onLongClick = onLongClick, description = label,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            IconGlyph(icon, inks.text)
            BasicText(label, style = RisoType.tab.copy(color = inks.text, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The wordmark: `larp` in the text ink, `VIT` in the accent. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, size: TextUnit = 20.sp) {
    val inks = LocalInks.current
    BasicText(
        buildAnnotatedString {
            append("larp")
            withStyle(SpanStyle(color = inks.a)) { append("VIT") }
        },
        modifier.semantics { contentDescription = "larpVIT" },
        style = RisoType.display(size).copy(color = inks.text),
        maxLines = 1,
    )
}

/** A tab's title bar: the title at 34 and its buttons at the right. */
@Composable
fun TitleBar(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Figure(title, 34.sp, Modifier.weight(1f).semantics { heading() })
        actions()
    }
}

/** A small stat chip in a grid: figure 16 over a mono code. [hot] prints it on the accent. */
@Composable
fun StatChip(figure: String, label: String, modifier: Modifier = Modifier, hot: Boolean = false, onClick: (() -> Unit)? = null, description: String? = null) {
    val inks = LocalInks.current
    Tile(
        modifier, fill = if (hot) inks.a else inks.surface, border = !hot, onClick = onClick, description = description,
        contentPadding = PaddingValues(vertical = 6.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Figure(figure, 16.sp)
            Spacer(Modifier.height(3.dp))
            Mono(label)
        }
    }
}

/**
 * Attended or not, oldest first: filled squares for present, hollow accent squares for
 * absent. Never colour alone: a missed class is a different shape.
 */
@Composable
fun AttendanceStrip(present: List<Boolean>, modifier: Modifier = Modifier) {
    val inks = LocalInks.current
    Row(modifier.fillMaxWidth().height(14.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        present.forEach { here ->
            Box(
                Modifier
                    .weight(1f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .then(if (here) Modifier.background(inks.text) else Modifier.border(2.dp, inks.a, RoundedCornerShape(1.dp))),
            )
        }
    }
}

/** A bottom-tab entry. */
data class NavItem(val label: String, val icon: RisoIcon)

/**
 * The five tabs: icon over label, equal widths, a hairline on top. The open tab's label is
 * in the text ink and its icon in the accent; the rest are muted.
 */
@Composable
fun RisoNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val inks = LocalInks.current
    val haptics = rememberHaptics()
    Row(
        modifier
            .fillMaxWidth()
            .background(inks.paper)
            .drawBehind { drawRect(inks.rule, size = Size(size.width, 1.dp.toPx())) }
            .padding(start = 6.dp, end = 6.dp, bottom = 10.dp),
    ) {
        items.forEachIndexed { i, item ->
            val on = i == selected
            val label by animateColorAsState(if (on) inks.text else inks.muted, label = "tabText")
            val icon by animateColorAsState(if (on) inks.a else inks.muted, label = "tabIcon")
            Column(
                Modifier
                    .weight(1f)
                    .selectable(on, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { haptics.tick(); onSelect(i) }
                    .padding(top = 8.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                IconGlyph(item.icon, icon)
                // Five labels share the width: past 130 % they stop growing, so they never run together.
                val d = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides Density(d.density, minOf(d.fontScale, 1.3f))) {
                    BasicText(item.label, style = RisoType.tab.copy(color = label, textAlign = TextAlign.Center), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A switch in the Riso grid: a square track, the knob a solid block; on is the accent. */
@Composable
fun Toggle(on: Boolean, modifier: Modifier = Modifier) {
    val inks = LocalInks.current
    val motion = rememberMotionEnabled()
    val x by animateFloatAsState(if (on) 1f else 0f, if (motion) RisoMotion.quick() else snap(), label = "toggle")
    val track by animateColorAsState(if (on) inks.a else inks.surface, label = "track")
    Box(
        modifier
            .size(44.dp, 26.dp)
            .clip(TileShape)
            .background(track)
            .border(1.dp, if (on) inks.a else inks.rule, TileShape)
            .drawBehind {
                val pad = 3.dp.toPx()
                val knob = size.height - pad * 2
                val left = pad + (size.width - pad * 2 - knob) * x
                drawRect(if (on) inks.on else inks.muted, Offset(left, pad), Size(knob, knob))
            },
    )
}

/** A settings-style row: title and a caption on the left, whatever control at the right. */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    icon: RisoIcon? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val inks = LocalInks.current
    RuledRow(modifier.defaultMinSize(minHeight = 48.dp), onClick = onClick, padding = 12.dp) {
        if (icon != null) IconGlyph(icon, inks.text)
        Column(Modifier.weight(1f)) {
            Words(title, size = 15.sp, medium = true)
            if (caption != null) Caption(caption, Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}
