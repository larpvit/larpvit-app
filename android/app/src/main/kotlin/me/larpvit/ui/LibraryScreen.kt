package me.larpvit.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.larpvit.design.InkButton
import me.larpvit.design.InkCard
import me.larpvit.design.InkChip
import me.larpvit.design.InkText
import me.larpvit.design.LocalInks
import me.larpvit.design.Mono
import me.larpvit.design.RisoType
import me.larpvit.design.feltClickable
import me.larpvit.vtop.LibraryBook
import me.larpvit.vtop.LibraryCatalog

/**
 * The campus library's catalogue: search by title, author or subject and see which copies are
 * on the shelf, in which library, under which call number. Straight to the library's own
 * site; nothing but the words you type is sent.
 */
@Composable
internal fun LibraryScreen(route: Route) {
    val repo = LocalRepo.current
    val campus = repo.state.value.campus
    RouteScreen(route, "Library") {
        campus.library?.let { LibrarySearch(it) }
    }
}

@Composable
private fun LibrarySearch(base: String) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var searched by rememberSaveable { mutableStateOf("") }
    var books by remember { mutableStateOf<List<LibraryBook>>(emptyList()) }
    var total by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun run(q: String, more: Boolean) {
        if (q.isBlank() || busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { LibraryCatalog.search(base, q, offset = if (more) books.size else 0) }
                books = if (more) (books + r.books).distinctBy { it.id } else r.books
                total = r.total
                searched = q
            } catch (e: Exception) {
                error = "The library didn't answer. Check your connection and try again."
            } finally {
                busy = false
            }
        }
    }

    SearchField(query, { query = it }, { run(query, false) }, autoFocus = searched.isEmpty())
    Spacer(Modifier.height(12.dp))
    error?.let { ErrorNote(it) { run(query, false) } }
    when {
        busy && books.isEmpty() -> Loading("Searching the catalogue")
        searched.isEmpty() -> InkText("Type a title, an author or a subject, then search.", style = RisoType.small)
        books.isEmpty() -> InkText("Nothing in the catalogue matches \"$searched\".", style = RisoType.small)
        else -> {
            SectionTitle(if (total == 1) "1 title" else "$total titles")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                books.forEach { BookCard(it) }
                if (books.size < total) {
                    InkButton(if (busy) "Loading" else "More", { run(searched, true) }, enabled = !busy, quiet = true, fillWidth = true, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun BookCard(b: LibraryBook) {
    val context = LocalContext.current
    val inks = LocalInks.current
    InkCard(
        Modifier.fillMaxWidth(),
        kind = me.larpvit.design.Kind.Assignments,
        onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(b.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
        plateOffset = 3.dp,
    ) {
        InkText(bookCase(b.title), style = RisoType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 3)
        val by = listOfNotNull(
            b.authors.joinToString(", ") { titleCase(it) }.ifBlank { null },
            b.edition.ifBlank { null }?.let { "ed. ${it.lowercase()}" },
            b.year.ifBlank { null },
        ).joinToString(" · ")
        if (by.isNotEmpty()) InkText(by, style = RisoType.small, maxLines = 2)
        if (b.where.isNotEmpty() || b.callNumber.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InkChip(if (b.available) "On the shelf" else "Out", solid = b.available)
                Mono(listOf(titleCase(b.where), b.callNumber).filter { it.isNotBlank() }.joinToString(" · "), color = if (b.available) inks.text else inks.rule, maxLines = 2)
            }
        }
    }
}

private val SmallWords = setOf("a", "an", "and", "as", "at", "by", "for", "in", "of", "on", "or", "the", "to", "with")

/** Catalogue titles come in capitals: "INTRODUCTION TO ALGORITHMS" → "Introduction to Algorithms". */
internal fun bookCase(title: String): String =
    title.trim().split(Regex("\\s+")).mapIndexed { i, w ->
        val low = w.lowercase()
        if (i > 0 && low in SmallWords) low else low.replaceFirstChar { it.titlecase() }
    }.joinToString(" ")
