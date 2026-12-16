package me.larpvit.data

import android.content.Context
import me.larpvit.search.Fuzzy
import me.larpvit.vtop.CourseMaterials
import me.larpvit.vtop.CourseOption
import me.larpvit.vtop.Material
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** One course page as last fetched. */
@Serializable
data class CachedCourse(val course: CourseOption, val page: CourseMaterials, val at: Long)

/** A material with the course it's on, for lists and search. */
data class MaterialRow(val course: CourseOption, val material: Material, val moduleTitle: String, val mine: Boolean) {
    val key: String get() = "mat:" + material.fileId
    val day: LocalDate? get() = runCatching { LocalDate.parse(material.date, DateTimeFormatter.ofPattern("dd-MM-yyyy")) }.getOrNull()

    /** The subject code, with embedded courses' labs told apart: "BCSE101E", "BCSE101E lab". */
    val subject: String get() = course.code + if (isLabCode(course.type)) " lab" else ""

    /** The uploader as a comparable name, so "Dr. Asha Raman" and "ASHA RAMAN" are one person. */
    val faculty: String = facultyKey(material.uploader)
}

/** What search narrows by on top of the typed query. Null means any. */
data class MaterialFilter(
    val subject: String? = null,
    val faculty: String? = null,
    val module: String? = null,
    val mineOnly: Boolean = false,
    val savedOnly: Boolean = false,
)

/** A value to filter by and how many files it would leave. [detail] is the course name, [mine] your own faculty. */
data class FilterOption(val id: String, val count: Int, val detail: String = "", val mine: Boolean = false)

/** The best [hits] of [total], and what each filter could still be set to. */
class MaterialResults(
    val hits: List<Fuzzy.Hit<MaterialRow>> = emptyList(),
    val total: Int = 0,
    val subjects: List<FilterOption> = emptyList(),
    val faculties: List<FilterOption> = emptyList(),
    val modules: List<FilterOption> = emptyList(),
)

/**
 * [query] and [filter] together. Each filter's options count what the query and the other
 * filters leave, so no option is a dead end; the one that's set stays listed even at zero.
 */
fun searchMaterials(index: Fuzzy.Index<MaterialRow>, query: String, filter: MaterialFilter, saved: Set<String>, limit: Int = 150): MaterialResults {
    val all = index.search(query, limit = Int.MAX_VALUE) { r -> (!filter.mineOnly || r.mine) && (!filter.savedOnly || r.key in saved) }
    fun subjectFits(r: MaterialRow) = filter.subject == null || r.subject == filter.subject
    fun facultyFits(r: MaterialRow) = filter.faculty == null || r.faculty == filter.faculty
    fun moduleFits(r: MaterialRow) = filter.module == null || r.material.module == filter.module
    fun List<FilterOption>.keeping(id: String?) = if (id == null || any { it.id == id }) this else this + FilterOption(id, 0)

    val rows = all.map { it.item }
    val hits = all.filter { subjectFits(it.item) && facultyFits(it.item) && moduleFits(it.item) }
    return MaterialResults(
        hits.take(limit),
        hits.size,
        subjects = rows.filter { facultyFits(it) && moduleFits(it) }.groupBy { it.subject }
            .map { (id, list) -> FilterOption(id, list.size, detail = list.first().course.name) }
            .keeping(filter.subject).sortedBy { it.id },
        faculties = rows.filter { subjectFits(it) && moduleFits(it) && it.faculty.isNotEmpty() }.groupBy { it.faculty }
            .map { (id, list) -> FilterOption(id, list.size, mine = list.any { it.mine }) }
            .keeping(filter.faculty).sortedWith(compareByDescending<FilterOption> { it.mine }.thenBy { it.id }),
        modules = rows.filter { subjectFits(it) && facultyFits(it) && it.material.module.isNotBlank() }.groupBy { it.material.module }
            .map { (id, list) -> FilterOption(id, list.size) }
            .keeping(filter.module).sortedBy { it.id.toIntOrNull() ?: Int.MAX_VALUE },
    )
}

/**
 * Course pages: the list of materials per course (cached encrypted, so they show
 * offline), which of them are your own faculty's, downloads, and search across them all.
 */
class MaterialsStore(private val context: Context, private val repo: Repo, val files: FileStore) {
    private val dir = File(context.filesDir, "course-pages").apply { mkdirs() }

    private val _pages = MutableStateFlow(loadAll())
    val pages: StateFlow<Map<String, CachedCourse>> = _pages

    private val _loading = MutableStateFlow<Set<String>>(emptySet())
    val loading: StateFlow<Set<String>> = _loading

    private val _errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val errors: StateFlow<Map<String, String>> = _errors

    private fun fileFor(key: String) = File(dir, cacheId(key) + ".enc")

    private fun loadAll(): Map<String, CachedCourse> =
        dir.listFiles().orEmpty().filter { it.extension == "enc" }.sortedBy { it.lastModified() }.mapNotNull { f ->
            val cached = runCatching { Vault.decrypt(f.readText())?.let { CacheJson.decodeFromString(CachedCourse.serializer(), it) } }.getOrNull() ?: return@mapNotNull null
            // Files named before the SHA-256 cacheId (the old hashCode
            // name) are orphaned: nothing looks them up, so decrypting
            // them on every launch is waste. Move each one to its
            // hashed name, or drop it if that copy already exists.
            val target = fileFor(cached.course.key)
            if (f.name != target.name) {
                if (target.exists()) f.delete() else f.renameTo(target)
            }
            cached
        }.associateBy { it.course.key }

    /** Fetches [course]'s page unless it's under six hours old (or [force]). */
    fun load(course: CourseOption, force: Boolean = false) {
        val key = course.key
        val have = _pages.value[key]
        if (key in _loading.value) return
        if (!force && have != null && System.currentTimeMillis() - have.at < 6 * 3_600_000L) return
        _loading.update { it + key }
        _errors.update { it - key }
        repo.scope.launch {
            try {
                val page = repo.onVtop { c -> c.courseMaterials(course) }
                val cached = CachedCourse(course, page, System.currentTimeMillis())
                fileFor(key).publishText(Vault.encrypt(CacheJson.encodeToString(CachedCourse.serializer(), cached)))
                _pages.update { it + (key to cached) }
            } catch (e: Exception) {
                _errors.update { it + (key to repo.explain(e)) }
            } finally {
                _loading.update { it - key }
            }
        }
    }

    /** Bound the number of course pages queued by a single search. */
    fun loadMissing(courses: List<CourseOption>) = courses.distinctBy { it.key }.take(128).forEach { load(it) }

    /**
     * Your faculty for [course], as uppercase names (the timetable's) and employee ids (the
     * faculty cards'). Lab and theory can have different teachers, so the type has to fit.
     */
    fun myFaculty(course: CourseOption, snapshot: Snapshot?): Pair<Set<String>, Set<String>> {
        val tt = snapshot?.timetable.orEmpty().filter { it.courseCode.equals(course.code, ignoreCase = true) }
        val lab = isLabCode(course.type)
        val matched = tt.filter { isLabType(it.courseType) == lab }.ifEmpty { tt }
        val names = matched.map { facultyKey(it.faculty) }.filter { it.isNotEmpty() }.toSet()
        val ids = snapshot?.faculty.orEmpty().filter { facultyKey(it.name) in names }.map { it.empId }.toSet()
        return names to ids
    }

    /** Rows for one course, your faculty's first, then newest first. */
    fun rows(cached: CachedCourse, snapshot: Snapshot?): List<MaterialRow> {
        val (names, ids) = myFaculty(cached.course, snapshot)
        val course = cached.course.let { it.copy(name = repo.state.value.aliases.courseName(it.code, it.name)) }
        return cached.page.materials.distinctBy { it.fileId }.map { m ->
            val mine = (m.uploaderId.isNotEmpty() && m.uploaderId in ids) || facultyKey(m.uploader) in names
            MaterialRow(course, m, cached.page.modules[m.module].orEmpty(), mine)
        }.sortedWith(compareByDescending<MaterialRow> { it.mine }.thenByDescending { it.day })
    }

    fun allRows(snapshot: Snapshot?): List<MaterialRow> = _pages.value.values.flatMap { rows(it, snapshot) }

    /** A search index over [rows]: title over module over faculty over course. Build it off the main thread. */
    fun index(rows: List<MaterialRow>): Fuzzy.Index<MaterialRow> = Fuzzy.Index(rows, SearchFields) { r ->
        listOf(
            r.material.title,
            listOf("Module ${r.material.module}", r.moduleTitle).filter { it.isNotBlank() && it != "Module " }.joinToString(" "),
            r.material.uploader,
            "${r.course.code} ${r.course.name} ${r.material.kind}",
        )
    }

    // ---- recent searches ---------------------------------------------------------------

    private val prefs = context.getSharedPreferences("larpvit", Context.MODE_PRIVATE)
    private val _recent = MutableStateFlow(
        prefs.getString(K_RECENT, null)?.let(Vault::decrypt)
            ?.let { runCatching { CacheJson.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }.orEmpty(),
    )
    val recent: StateFlow<List<String>> = _recent

    fun remember(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        _recent.update { (listOf(q) + it.filterNot { r -> r.equals(q, ignoreCase = true) }).take(8) }
        prefs.edit().putString(K_RECENT, Vault.encrypt(CacheJson.encodeToString(ListSerializer(String.serializer()), _recent.value))).apply()
    }

    fun forgetRecent() {
        _recent.value = emptyList()
        prefs.edit().remove(K_RECENT).apply()
    }

    /** Debug builds' demo seed only. */
    internal fun showDemo(pages: List<CachedCourse>) {
        _pages.value = pages.associateBy { it.course.key }
    }

    fun wipe() {
        dir.deleteRecursively()
        dir.mkdirs()
        _pages.value = emptyMap()
        forgetRecent()
    }

    companion object {
        private const val K_RECENT = "recentSearches"
        const val TITLE = "title"
        const val MODULE = "module"
        const val FACULTY = "faculty"
        const val COURSE = "course"
        val SearchFields = listOf(Fuzzy.Field(TITLE, 3f), Fuzzy.Field(MODULE, 2f), Fuzzy.Field(FACULTY, 1.5f), Fuzzy.Field(COURSE, 1.5f))
    }
}
