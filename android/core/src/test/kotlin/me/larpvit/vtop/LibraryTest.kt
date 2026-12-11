package me.larpvit.vtop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {
    private val base = "https://library.example"

    private fun row(id: Int, title: String, author: String, availability: String) = """
        <div id="title_summary_$id" class="title_summary">
        <a href="/cgi-bin/koha/opac-detail.pl?biblionumber=$id" class="title">$title </a><span class="byAuthor">by</span>
        <ul class="author resource_list"><li><a href="#">$author</a></li></ul>
        <div class="results_summary edition"><span class="label">Edition: </span>3RD</div>
        <div class="results_summary publisher"><span class="label">Publication details: </span>
          <span class="publisher_name">PHI LEARNING</span> <span class="publisher_date"></span>; <span class="publisher_date">2009</span></div>
        <div class="results_summary availability"><span class="label">Availability: </span>$availability</div>
        </div>
    """

    @Test
    fun results() {
        val html = "<p>Your search returned 54 results.</p>" +
            row(4363, "INTRODUCTION TO ALGORITHMS", "CORMEN THOMAS H", "<strong>Not available: </strong>SCOPE SCHOOL LIBRARY: In transit (1).") +
            row(4367, "INTRODUCTION TO ALGORITHMS", "\"CORMEN THOMAS H\"", "Items available for loan: SCOPE SCHOOL LIBRARY (1) Call number: 005.1 COR .")
        val r = LibraryCatalog.parse(html, base)
        assertEquals(54, r.total)
        val (out, shelf) = r.books
        assertEquals("INTRODUCTION TO ALGORITHMS", out.title)
        assertEquals(listOf("CORMEN THOMAS H"), out.authors)
        assertEquals("3RD", out.edition)
        assertEquals("2009", out.year)
        assertFalse(out.available)
        assertEquals("SCOPE SCHOOL LIBRARY: In transit (1)", out.where)
        assertTrue(shelf.available)
        assertEquals("SCOPE SCHOOL LIBRARY (1)", shelf.where)
        assertEquals("005.1 COR", shelf.callNumber)
        // Some catalogue authors come in quotes.
        assertEquals(listOf("CORMEN THOMAS H"), shelf.authors)
        assertEquals("$base/cgi-bin/koha/opac-detail.pl?biblionumber=4367", shelf.url)
    }

    @Test
    fun oneHitLandsOnItsPage() {
        val r = LibraryCatalog.parse("<h1 class=\"title\">THERMAL PHYSICS</h1><span class=\"author\"><a>KITTEL</a></span>", base, "$base/cgi-bin/koha/opac-detail.pl?biblionumber=7")
        assertEquals(1, r.total)
        assertEquals("THERMAL PHYSICS", r.books.single().title)
        assertEquals(listOf("KITTEL"), r.books.single().authors)
    }

    @Test
    fun nothing() = assertEquals(0, LibraryCatalog.parse("<p>No results found!</p>", base).total)
}
