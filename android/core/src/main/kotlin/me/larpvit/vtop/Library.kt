package me.larpvit.vtop

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.util.concurrent.TimeUnit

/** One title in the library catalogue, with where its copies are. */
data class LibraryBook(
    val id: String,
    val title: String,
    val authors: List<String>,
    val edition: String,
    val publisher: String,
    val year: String,
    /** "SCOPE SCHOOL LIBRARY (1)", or what's keeping it ("In transit (1)"). */
    val where: String,
    /** A copy you could borrow now. */
    val available: Boolean,
    val callNumber: String,
    /** The catalogue's page for it, to open in a browser. */
    val url: String,
)

data class LibraryResults(val total: Int, val books: List<LibraryBook>)

/**
 * A campus library's public catalogue (Koha). Search needs no sign-in and sends nothing but
 * the words you type; it only ever reads. Vellore's catalogue asks for a library login, so
 * only campuses with an open one have [Campus.library].
 */
object LibraryCatalog {
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /** Blocking: run it off the main thread. [offset] pages through [total][LibraryResults.total]. */
    fun search(base: String, query: String, offset: Int = 0, count: Int = 20): LibraryResults {
        val url = "$base/cgi-bin/koha/opac-search.pl".toHttpUrl().newBuilder()
            .addQueryParameter("idx", "kw")
            .addQueryParameter("q", query.trim())
            .addQueryParameter("offset", offset.toString())
            .addQueryParameter("count", count.toString())
            .build()
        http.newCall(Request.Builder().url(url).get().build()).execute().use { res ->
            if (!res.isSuccessful) throw java.io.IOException("The library answered ${res.code}")
            return parse(res.body?.limitedText().orEmpty(), base, res.request.url.toString())
        }
    }

    /** A results page; a search with one hit lands on that title's own page, read here as one result. */
    fun parse(html: String, base: String, finalUrl: String = ""): LibraryResults {
        val doc = Jsoup.parse(html)
        val rows = doc.select("div[id^=title_summary_]")
        if (rows.isEmpty()) {
            val id = Regex("biblionumber=(\\d+)").find(finalUrl)?.groupValues?.get(1)
            val title = doc.selectFirst("h1.title, h2.title")?.text()?.trim().orEmpty()
            if (id == null || title.isEmpty()) return LibraryResults(0, emptyList())
            val authors = doc.select("span.author a, ul.author a").map { it.text().trim() }.filter { it.isNotEmpty() }.distinct()
            return LibraryResults(1, listOf(LibraryBook(id, title, authors, "", "", "", "", false, "", detail(base, id))))
        }
        val books = rows.map { row ->
            val id = row.id().removePrefix("title_summary_")
            val availability = row.selectFirst(".results_summary.availability")?.text().orEmpty()
                .removePrefix("Availability:").trim()
            val available = availability.startsWith("Items available", ignoreCase = true)
            val where = availability.substringAfter(':', availability).substringBefore("Call number").trim().trimEnd('.', ' ')
            val call = availability.substringAfter("Call number:", "").trim().trimEnd('.', ' ')
            LibraryBook(
                id = id,
                title = row.selectFirst("a.title")?.text()?.trim().orEmpty(),
                authors = row.select("ul.author li").map { it.text().trim().trim('"').trim() }.filter { it.isNotEmpty() },
                edition = row.selectFirst(".results_summary.edition")?.text().orEmpty().substringAfter(':', "").trim(),
                publisher = row.selectFirst(".publisher_name")?.text()?.trim().orEmpty(),
                year = row.select(".publisher_date").map { it.text().trim() }.firstOrNull { it.isNotEmpty() }.orEmpty(),
                where = where,
                available = available,
                callNumber = call,
                url = detail(base, id),
            )
        }
        val total = Regex("returned ([\\d,]+) results").find(doc.text())?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
        return LibraryResults(total ?: books.size, books)
    }

    private fun detail(base: String, id: String) = "$base/cgi-bin/koha/opac-detail.pl?biblionumber=" + java.net.URLEncoder.encode(id, "UTF-8")
}
