package me.larpvit.data

import android.content.Context
import me.larpvit.vtop.CourseOption
import me.larpvit.vtop.CurriculumCategory
import me.larpvit.vtop.CurriculumCourse
import me.larpvit.vtop.FeeLetter
import me.larpvit.vtop.Person
import me.larpvit.vtop.Receipt
import me.larpvit.vtop.SemesterGrades
import me.larpvit.vtop.SimpleTable
import me.larpvit.vtop.SpotlightItem
import me.larpvit.vtop.VtopClient
import me.larpvit.vtop.VtopMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalDate

/**
 * The "cold" parts of VTOP: fetched when you open the screen that shows them (or pull to
 * refresh there), never in background sync, and cached encrypted for offline.
 */
@Serializable
data class Campus(
    val proctor: Person? = null,
    val hodDean: List<Person> = emptyList(),
    val peopleAt: Long = 0,
    val classMessages: List<VtopMessage> = emptyList(),
    val proctorMessages: List<VtopMessage> = emptyList(),
    val messagesAt: Long = 0,
    val seenMessages: Set<Int> = emptySet(),
    val spotlight: List<SpotlightItem> = emptyList(),
    val spotlightAt: Long = 0,
    val gate: SimpleTable? = null,
    val gateFrom: String = "",
    val gateAt: Long = 0,
    val receipts: List<Receipt> = emptyList(),
    val feeLetters: List<FeeLetter> = emptyList(),
    val library: List<LibraryLine> = emptyList(),
    val moneyAt: Long = 0,
    val categories: List<CurriculumCategory> = emptyList(),
    val curriculum: List<CurriculumCourse> = emptyList(),
    val curriculumAt: Long = 0,
    val semesterGrades: Map<String, SemesterGrades> = emptyMap(),
    val gradesAt: Long = 0,
    val semesterFetchedAt: Map<String, Long> = emptyMap(),
    /** The course-page dropdown: this semester's courses and next semester's. */
    val courses: List<CourseOption> = emptyList(),
    val coursesAt: Long = 0,
    val mess: me.larpvit.vtop.MessStatus? = null,
    val messAt: Long = 0,
    val clubs: me.larpvit.vtop.ClubEvents? = null,
    val generalCertificates: List<me.larpvit.vtop.GeneralCertificate> = emptyList(),
    val clubsAt: Long = 0,
    /** Next semester's registered classes; null when VTOP shows none. */
    val registered: me.larpvit.vtop.RegisteredClasses? = null,
    val registeredAt: Long = 0,
    val signIns: List<me.larpvit.vtop.SignIn> = emptyList(),
    val signInsAt: Long = 0,
    val sports: me.larpvit.vtop.Sports? = null,
    val sportsAt: Long = 0,
    val clubDirectory: me.larpvit.vtop.ClubDirectory? = null,
    val clubDirectoryAt: Long = 0,
    val faqs: List<me.larpvit.vtop.FaqItem> = emptyList(),
    val malpractice: List<me.larpvit.vtop.MalpracticeRule> = emptyList(),
    val rulesAt: Long = 0,
    val otherExams: List<me.larpvit.vtop.ExamTable> = emptyList(),
    val otherExamsAt: Long = 0,
    val certificates: List<me.larpvit.vtop.Certificate> = emptyList(),
    val certificatesAt: Long = 0,
)

@Serializable
data class LibraryLine(val label: String, val amount: Double?)

enum class Section(val title: String, private val freshFor: Long) {
    People("Proctor, HOD and dean", 7 * DAY),
    Messages("Messages", 20 * MIN),
    Spotlight("Spot-light", 6 * HOUR),
    Gate("Gate log", 20 * MIN),
    Money("Receipts and dues", DAY),
    Curriculum("Curriculum", 14 * DAY),
    Grades("Semester grades", DAY),
    Courses("Course pages", DAY),
    Mess("Mess", DAY),
    Clubs("Club events", 20 * MIN),
    Registered("FFCS result", 20 * MIN),
    SignIns("Sign-in activity", 20 * MIN),
    Sports("Sports and gym", 6 * HOUR),
    ClubDirectory("Clubs", DAY),
    Rules("Rules", 14 * DAY),
    OtherExams("Other exams", 6 * HOUR),
    Certificates("Certificates", DAY);

    fun fresh(at: Long) = System.currentTimeMillis() - at < freshFor
}

private const val MIN = 60_000L
private const val HOUR = 60 * MIN
private const val DAY = 24 * HOUR

/** Loads, caches and refreshes [Campus], one [Section] at a time, on the user's say-so. */
class CampusStore(private val context: Context, private val repo: Repo) {
    private val file = File(context.filesDir, "campus.enc")
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Campus> = _state

    private val _loading = MutableStateFlow<Set<Section>>(emptySet())
    val loading: StateFlow<Set<Section>> = _loading

    private val _errors = MutableStateFlow<Map<Section, String>>(emptyMap())
    val errors: StateFlow<Map<Section, String>> = _errors

    /** How far back the gate log goes: VTOP lists everything from the date it's given. */
    var gateDays = 7

    private fun load(): Campus =
        runCatching { file.takeIf { it.exists() }?.readText()?.let(Vault::decrypt)?.let { CacheJson.decodeFromString(Campus.serializer(), it) } }
            .getOrNull() ?: Campus()

    @Synchronized private fun save() {
        val c = _state.value
        runCatching { file.publishText(Vault.encrypt(CacheJson.encodeToString(Campus.serializer(), c))) }
    }

    fun markMessagesSeen(messages: List<VtopMessage>) {
        val seen = messages.map { it.hashCode() }.toSet()
        if (seen == _state.value.seenMessages) return
        _state.update { it.copy(seenMessages = seen) }
        repo.launch { save() }
    }

    fun at(section: Section, c: Campus = _state.value): Long = when (section) {
        Section.People -> c.peopleAt
        Section.Messages -> c.messagesAt
        Section.Spotlight -> c.spotlightAt
        Section.Gate -> c.gateAt
        Section.Money -> c.moneyAt
        Section.Curriculum -> c.curriculumAt
        Section.Grades -> c.gradesAt
        Section.Courses -> c.coursesAt
        Section.Mess -> c.messAt
        Section.Clubs -> c.clubsAt
        Section.Registered -> c.registeredAt
        Section.SignIns -> c.signInsAt
        Section.Sports -> c.sportsAt
        Section.ClubDirectory -> c.clubDirectoryAt
        Section.Rules -> c.rulesAt
        Section.OtherExams -> c.otherExamsAt
        Section.Certificates -> c.certificatesAt
    }

    /** Fetches [section] unless it's fresh (or [force]). Errors land in [errors], the old data stays. */
    fun refresh(section: Section, force: Boolean = false) {
        if (section in _loading.value) return
        if (!force && section.fresh(at(section))) return
        _loading.update { it + section }
        _errors.update { it - section }
        repo.launch {
            try {
                val now = System.currentTimeMillis()
                val update: (Campus) -> Campus = repo.onVtop { c -> fetch(section, c, now) }
                _state.update(update)
                save()
            } catch (e: Exception) {
                _errors.update { it + (section to repo.explain(e)) }
            } finally {
                _loading.update { it - section }
            }
        }
    }

    suspend fun refreshNow(section: Section) {
        val update: (Campus) -> Campus = repo.onVtop { c -> fetch(section, c, System.currentTimeMillis()) }
        _state.update(update)
        save()
    }

    private fun fetch(section: Section, c: VtopClient, now: Long): (Campus) -> Campus = when (section) {
        Section.People -> {
            val p = c.proctor()
            val h = runCatching { c.hodDean() }.getOrNull()
            ({ it.copy(proctor = p, hodDean = h ?: it.hodDean, peopleAt = if (h != null) now else it.peopleAt) })
        }
        Section.Messages -> {
            val cls = c.classMessages()
            val pro = c.proctorMessages()
            ({ it.copy(classMessages = cls, proctorMessages = pro, messagesAt = now) })
        }
        Section.Spotlight -> c.spotlight().let { s -> { it.copy(spotlight = s, spotlightAt = now) } }
        Section.Gate -> {
            val from = LocalDate.now().minusDays(gateDays.toLong())
            val t = c.biometric(from)
            ({ it.copy(gate = t, gateFrom = from.toString(), gateAt = now) })
        }
        Section.Money -> {
            val r = c.receipts()
            val f = runCatching { c.feeLetters() }.getOrNull()
            val l = runCatching { c.libraryDues() }.getOrNull()?.map { (k, v) -> LibraryLine(k, v) }
            ({ it.copy(receipts = r, feeLetters = f ?: it.feeLetters, library = l ?: it.library,
                moneyAt = if (f != null && l != null) now else it.moneyAt) })
        }
        Section.Curriculum -> c.curriculum().let { (cats, courses) -> { it.copy(categories = cats, curriculum = courses, curriculumAt = now) } }
        // One semester at a time, on a tap: see [loadSemester].
        Section.Grades -> { it -> it }
        Section.Courses -> c.courseOptions().let { o -> { it.copy(courses = o, coursesAt = now) } }
        Section.Mess -> c.messChange().let { m -> { it.copy(mess = m, messAt = now) } }
        Section.Registered -> repo.state.value.snapshot?.semester?.id?.let(c::registeredClasses).let { r -> { it.copy(registered = r, registeredAt = now) } }
        Section.SignIns -> c.signIns().let { s -> { it.copy(signIns = s, signInsAt = now) } }
        Section.Sports -> c.sports().let { s -> { it.copy(sports = s, sportsAt = now) } }
        Section.ClubDirectory -> c.clubDirectory().let { d -> { it.copy(clubDirectory = d, clubDirectoryAt = now) } }
        Section.Rules -> {
            val m = c.malpractice()
            val f = c.faqs()
            ({ it.copy(malpractice = m, faqs = f, rulesAt = now) })
        }
        Section.OtherExams -> c.otherExams(repo.state.value.snapshot?.semester?.id.orEmpty()).let { t -> { it.copy(otherExams = t, otherExamsAt = now) } }
        Section.Certificates -> c.certificates().let { l -> { it.copy(certificates = l, certificatesAt = now) } }
        Section.Clubs -> {
            val e = c.clubEvents()
            val g = runCatching { c.generalCertificates() }.getOrNull()
            ({ it.copy(clubs = e, generalCertificates = g ?: it.generalCertificates, clubsAt = if (g != null) now else it.clubsAt) })
        }
    }

    /** VTOP's own results page for one semester (two requests), kept for offline. */
    fun loadSemester(semesterId: String, force: Boolean = false) {
        val have = _state.value.semesterGrades[semesterId]
        if (Section.Grades in _loading.value || (have != null && !force && Section.Grades.fresh(_state.value.semesterFetchedAt[semesterId] ?: 0))) return
        _loading.update { it + Section.Grades }
        _errors.update { it - Section.Grades }
        repo.launch {
            try {
                val g = repo.onVtop { c -> c.semesterGrades(semesterId) }
                _state.update { it.copy(semesterGrades = it.semesterGrades + (semesterId to g), gradesAt = System.currentTimeMillis(),
                    semesterFetchedAt = it.semesterFetchedAt + (semesterId to System.currentTimeMillis())) }
                save()
            } catch (e: Exception) {
                _errors.update { it + (Section.Grades to repo.explain(e)) }
            } finally {
                _loading.update { it - Section.Grades }
            }
        }
    }

    /** Debug builds' demo seed only. */
    internal fun showDemo(c: Campus) {
        _state.value = c
    }

    fun wipe() {
        file.delete()
        _state.value = Campus()
    }
}

private fun Repo.launch(block: suspend () -> Unit) = scope.launch { block() }
