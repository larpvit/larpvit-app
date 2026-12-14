package me.larpvit.vtop

/**
 * The VIT campus you study at. Each runs its own VTOP (the same pages, another address) and
 * its own slot timetable; Chennai has a preview map and Vellore also has floor plans. VIT-AP and
 * Bhopal have no bundled slot table: their class times come from the grid on your
 * timetable page ([SlotGrid]).
 */
enum class Campus(
    val id: String,
    val label: String,
    val base: String,
    /** The library's public catalogue, where it's open without a library login. */
    val library: String? = null,
    /** The campus Moodle, for its deadlines (a separate sign-in from VTOP). */
    val moodle: String? = null,
) {
    Vellore("vellore", "Vellore", "https://vtop.vit.ac.in/vtop"),
    Chennai("chennai", "Chennai", "https://vtopcc.vit.ac.in/vtop", library = "https://webopaccc.vit.ac.in", moodle = "https://lms.vit.ac.in"),
    Ap("ap", "VIT-AP", "https://vtop.vitap.ac.in/vtop"),
    Bhopal("bhopal", "Bhopal", "https://vtop.vitbhopal.ac.in/vtop");

    /** Whether the bundled campus map is this campus's. */
    val hasMap: Boolean get() = this == Vellore || this == Chennai

    /** Whether the bundled mess sheets are this campus's. */
    val hasMess: Boolean get() = this == Vellore

    companion object {
        fun of(id: String?): Campus = entries.firstOrNull { it.id == id } ?: Vellore
    }
}
