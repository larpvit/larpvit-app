package me.larpvit.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How a set of class meetings leaves the phone. */
enum class ShareAs(val title: String, val note: String) {
    Pdf("One PDF", "Points first, then every photo and page"),
    Files("Files as they are", "Photos and PDFs, with the points as text"),
    Text("Text only", "Just the points"),
}

/** One class meeting with what it holds, ready to share. */
data class ClassMeeting(val course: String, val name: String, val date: String, val start: Int, val points: List<Point>, val files: List<Attachment>) {
    val day: LocalDate get() = LocalDate.parse(date)
}

private val DayText = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** The meetings' points as plain lines, under a heading per meeting. */
fun meetingsText(meetings: List<ClassMeeting>): String = meetings.joinToString("\n\n") { m ->
    buildString {
        append(m.name).append(" · ").append(m.day.format(DayText)).append(", ").append(clock(m.start))
        m.points.filter { !it.done }.forEach { append("\n• ").append(it.text) }
        m.points.filter { it.done }.forEach { append("\n✓ ").append(it.text) }
        if (m.files.isNotEmpty()) append("\n").append(m.files.size).append(if (m.files.size == 1) " file" else " files")
    }
}

private fun uriOf(context: Context, file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)

private fun exports(context: Context): File = File(context.cacheDir, "exports").apply { mkdirs() }

/** Opens one of a point's files in whatever app takes its type. False if none can. */
fun openAttachment(context: Context, store: PointsStore, a: Attachment): Boolean {
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(context, store.fileOf(a)), a.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(view)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/**
 * Hands [meetings] to the phone's share sheet [as] one PDF, the files as they are, or text.
 * Returns false when there was nothing to send.
 */
suspend fun shareMeetings(context: Context, store: PointsStore, meetings: List<ClassMeeting>, as_: ShareAs, title: String): Boolean {
    if (meetings.isEmpty()) return false
    val text = meetingsText(meetings)
    val send = when (as_) {
        ShareAs.Text -> Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        ShareAs.Files -> {
            val files = meetings.flatMap { it.files }
            val uris = ArrayList(files.map { uriOf(context, store.fileOf(it)) })
            if (uris.isEmpty()) {
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            } else {
                // Only photos goes out as image/*, so chat apps offer to send them as photos.
                Intent(Intent.ACTION_SEND_MULTIPLE).setType(sharedType(files.map { it.mime }))
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    // Points ride along as the caption; files alone go without one.
                    .also { i -> if (meetings.any { it.points.isNotEmpty() }) i.putExtra(Intent.EXTRA_TEXT, text) }
                    .also { i -> i.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } } }
            }
        }
        ShareAs.Pdf -> {
            val out = File(exports(context), safeName(title) + ".pdf")
            try {
                val skipped = withContext(Dispatchers.IO) { writePdf(store, meetings, title, out) }
                if (skipped > 0) {
                    val what = if (skipped == 1) "A PDF could not be read in full, so it was skipped." else "$skipped PDFs could not be read in full, so they were skipped."
                    android.widget.Toast.makeText(context, "$what The rest is in this PDF.", android.widget.Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.widget.Toast.makeText(context, "Couldn't make this PDF. Try fewer pages or files.", android.widget.Toast.LENGTH_LONG).show()
                return false
            }
            val uri = uriOf(context, out)
            Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
                .also { it.clipData = ClipData.newRawUri(null, uri) }
        }
    }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    return true
}

// The narrowest type covering every file: one exact type, a whole family such as any image,
// or anything at all for a mix.
internal fun sharedType(mimes: List<String>): String {
    val types = mimes.map { it.ifBlank { "*/*" }.lowercase() }.distinct()
    if (types.size == 1) return types[0]
    val families = types.map { it.substringBefore('/') }.distinct()
    return if (families.size == 1 && families[0] != "*") families[0] + "/*" else "*/*"
}

private fun safeName(s: String) = s.replace(Regex("""[\\/:*?"<>|]"""), "-").trim().ifEmpty { "Points" }

/** A4 in points. */
private const val PageW = 595
private const val PageH = 842
private const val Margin = 48

/**
 * One PDF: for each meeting a page of its points, then its photos (one to a page, fitted)
 * and the pages of its PDFs, redrawn. Other files are listed by name.
 * A PDF attachment that cannot be read is skipped rather than failing the whole share;
 * the count of those is returned so the caller can say so. Page limit failures still throw.
 */
internal fun writePdf(store: PointsStore, meetings: List<ClassMeeting>, title: String, out: File): Int {
    val doc = PdfDocument()
    var number = 0
    var skippedPdfs = 0
    fun page(draw: (android.graphics.Canvas) -> Unit) {
        require(number < 200) { "Share fewer than 200 pages at once." }
        val p = doc.startPage(PdfDocument.PageInfo.Builder(PageW, PageH, ++number).create())
        p.canvas.drawColor(Color.WHITE)
        try { draw(p.canvas) } finally { doc.finishPage(p) }
    }
    val head = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); color = Color.BLACK }
    val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; typeface = Typeface.MONOSPACE; color = Color.DKGRAY; letterSpacing = 0.08f }
    val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; typeface = Typeface.SANS_SERIF; color = Color.BLACK }
    val width = PageW - Margin * 2

    fun layout(text: String, paint: TextPaint) = StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.25f).build()

    try {
        meetings.forEach { m ->
            // The points, as many pages as they take.
            val lines = m.points.filter { !it.done }.map { "•  " + it.text } + m.points.filter { it.done }.map { "✓  " + it.text }
            val others = m.files.filter { !it.image && it.mime != "application/pdf" }.map { "▢  " + it.name }
            val queue = (lines + others).iterator()
            var current = if (queue.hasNext()) layout(queue.next(), body) else null
            var line = 0
            var first = true
            do {
                page { c ->
                    var y = Margin.toFloat()
                    if (first) {
                        c.drawText("${m.day.format(DayText).uppercase()} · ${clock(m.start)}", Margin.toFloat(), y + 10f, small)
                        y += 22f
                        val h = layout(m.name, head)
                        c.save(); c.translate(Margin.toFloat(), y); h.draw(c); c.restore()
                        y += h.height + 18f
                    }
                    while (true) {
                        val l = current ?: break
                        val top = l.getLineTop(line)
                        val end = pageEnd(line, l.lineCount, (PageH - Margin - y).toInt(), l::getLineTop)
                        if (end == line) {
                            check(first || y > Margin) { "Text does not fit the page." }
                            break
                        }
                        val height = l.getLineTop(end) - top
                        c.save()
                        c.translate(Margin.toFloat(), y)
                        c.clipRect(0, 0, width, height)
                        c.translate(0f, -top.toFloat())
                        l.draw(c)
                        c.restore()
                        y += height + 8f
                        if (end < l.lineCount) { line = end; break }
                        line = 0
                        current = if (queue.hasNext()) layout(queue.next(), body) else null
                    }
                    if (number == 1) c.drawText(title.uppercase(), Margin.toFloat(), (PageH - 24).toFloat(), small)
                }
                first = false
            } while (current != null)

            m.files.forEach { a ->
                val file = store.fileOf(a)
                if (!file.exists()) return@forEach
                when {
                    a.image -> imagePage(file)?.let { bmp -> page { c -> drawFitted(c, bmp); bmp.recycle() } }
                    a.mime == "application/pdf" -> {
                        try {
                            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                                PdfRenderer(fd).use { r ->
                                    require(r.pageCount <= 200 - number) { "Too many PDF pages." }
                                    for (i in 0 until r.pageCount) {
                                        r.openPage(i).use { p ->
                                            val scale = minOf(2f, 1600f / maxOf(1, p.width, p.height))
                                            val bmp = Bitmap.createBitmap((p.width * scale).toInt().coerceAtLeast(1), (p.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                                            bmp.eraseColor(Color.WHITE)
                                            p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                            page { c -> drawFitted(c, bmp) }
                                            bmp.recycle()
                                        }
                                    }
                                }
                            }
                        } catch (_: java.io.IOException) {
                            // Corrupt or unreadable: skip this attachment, keep the rest of
                            // the share. The page limit above is an IllegalArgumentException
                            // and still propagates, as does any other failure.
                            skippedPdfs++
                        }
                    }
                }
            }
        }
        out.outputStream().use { doc.writeTo(it) }
    } finally {
        doc.close()
    }
    return skippedPdfs
}

/** A photo at no more than 2000 px on its long side, to keep the PDF small. */
private fun imagePage(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2
    val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    // Camera shots carry their turn in EXIF; put it right.
    val turn = runCatching {
        when (android.media.ExifInterface(file.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
            6 -> 90f
            3 -> 180f
            8 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    if (turn == 0f) return bmp
    val m = android.graphics.Matrix().apply { postRotate(turn) }
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
}

private fun drawFitted(c: android.graphics.Canvas, bmp: Bitmap) {
    val box = RectF(Margin / 2f, Margin / 2f, PageW - Margin / 2f, PageH - Margin / 2f)
    val s = minOf(box.width() / bmp.width, box.height() / bmp.height)
    val w = bmp.width * s
    val h = bmp.height * s
    val dst = RectF(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2)
    c.drawBitmap(bmp, Rect(0, 0, bmp.width, bmp.height), dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
}

internal fun pageEnd(start: Int, count: Int, available: Int, top: (Int) -> Int): Int {
    var end = start
    while (end < count && top(end + 1) - top(start) <= available) end++
    return end
}
