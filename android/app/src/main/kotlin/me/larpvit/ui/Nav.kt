package me.larpvit.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import me.larpvit.design.rememberMotionEnabled
import java.time.LocalDate

/**
 * Screens above the tabs. Each has a string id, so the stack survives rotation and the
 * system killing the app in the background.
 */
/** A restored class date is only opened when it is a real date in a plausible year. */
internal fun classPageDateOrNull(date: String): LocalDate? =
    runCatching { LocalDate.parse(date) }.getOrNull()?.takeIf { it.year in 2000..2100 }

sealed class Route(val id: String) {
    data class Assignment(val classId: String, val code: String) : Route("a|$classId|$code")
    data class Course(val key: String) : Route("c|$key")

    /** One group of Settings (look, sync, this phone…), by [SettingsGroup] id. */
    data class SettingsPage(val group: String) : Route("set|$group")
    data object Search : Route("search")
    data object Messages : Route("messages")
    data object Spotlight : Route("spotlight")
    data object Events : Route("events")
    data object People : Route("people")
    data object Money : Route("money")
    data object Gate : Route("gate")
    data object Curriculum : Route("curriculum")
    data object SemesterGrades : Route("grades")
    data object Hostel : Route("hostel")
    data object Downloads : Route("downloads")
    data object Settings : Route("settings")
    data object Notifications : Route("notifications")
    data object Bonafide : Route("bonafide")
    data object CourseFeedback : Route("feedback")
    data object PaperSeeing : Route("paperseeing")
    data object Activities : Route("activities")
    data object Allocation : Route("allocation")
    data object FfcsResult : Route("ffcsresult")
    data object Look : Route("look")
    data object LeavePlanner : Route("leave")
    data object EditHome : Route("edithome")
    data object CourseNames : Route("coursenames")
    data object Corrections : Route("corrections")
    data object ExamBoard : Route("examboard")
    data class FreeGap(val date: Long, val start: Int, val end: Int) : Route("gap|$date|$start|$end")
    data class Overview(val code: String) : Route("overview|$code")
    data class FriendWeek(val friend: Long) : Route("friend|$friend")
    data object Friends : Route("friends")
    data object Planner : Route("planner")
    data object MessMenu : Route("messmenu")
    data object FacultyReviews : Route("facultyreviews")
    data object Circulars : Route("circulars")
    data object Windows : Route("windows")
    data object Projects : Route("projects")
    data object Rules : Route("rules")
    data object OtherExams : Route("otherexams")
    data object Certificates : Route("certificates")
    data object Sports : Route("sports")
    data object Emergency : Route("emergency")
    data object Moodle : Route("moodle")
    data object ClubDirectory : Route("clubdirectory")
    data object SignIns : Route("signins")
    data object Map : Route("map")
    data object Library : Route("library")
    data object You : Route("you")
    data object Find : Route("find")
    data object Backup : Route("backup")
    data object Trash : Route("trash")
    data object Mascot : Route("mascot")

    /**
     * One meeting of a class, for its points and files: course code, date (ISO) and start
     * minute. [then] opens straight into a capture: "snap" the camera, "write" a point.
     */
    data class ClassPage(val code: String, val date: String, val start: Int, val then: String = "") :
        Route("cls|$code|$date|$start" + if (then.isNotEmpty()) "|$then" else "")

    /** A course's points and files from [from] to [until] (ISO dates, [from] may be empty): what an exam covers. */
    data class Revision(val code: String, val from: String, val until: String, val exam: String) : Route("rev|$code|$from|$until|$exam")

    /** A room on a floor plan: building id ("sjt"), floor label ("2") and room ("210"). */
    data class Floor(val building: String, val floor: String, val room: String) : Route("floor|$building|$floor|$room")

    /** One teacher's reviews, by No8AM's id. */
    data class FacultyReview(val facultyId: String) : Route("fr|$facultyId")

    /** A PDF to read in the app. Each part is encoded, as a key or title can hold anything. */
    data class PdfView(val key: String, val path: String, val title: String) :
        Route("pdf|" + listOf(key, path, title).joinToString("|") { java.net.URLEncoder.encode(it, "UTF-8") })

    /** The shared-element key this route's screen grows out of. */
    val sharedKey: String get() = "route:$id"

    companion object {
        // Lazy: the first screen object touched starts this class, so eagerly it would see that object as null.
        private val plain by lazy { listOf(Search, Messages, Spotlight, Events, People, Money, Gate, Curriculum, SemesterGrades, Hostel, Downloads, Settings, Notifications, Bonafide, CourseFeedback, PaperSeeing, Activities, Allocation, FfcsResult, Look, LeavePlanner, EditHome, CourseNames, Corrections, ExamBoard, Friends, Planner, MessMenu, FacultyReviews, Circulars, Windows, Projects, Rules, OtherExams, Certificates, Sports, Emergency, Moodle, ClubDirectory, SignIns, Map, Library, You, Find, Backup, Trash, Mascot) }

        fun parse(id: String): Route? {
            plain.firstOrNull { it.id == id }?.let { return it }
            val p = id.split('|')
            return when (p.firstOrNull()) {
                "a" -> if (p.size >= 3) Assignment(p[1], p[2]) else null
                "c" -> if (p.size >= 2) Course(id.removePrefix("c|")) else null
                "set" -> if (p.size >= 2) SettingsPage(p[1]) else null
                "overview" -> p.getOrNull(1)?.let { Overview(it) }
                "friend" -> p.getOrNull(1)?.toLongOrNull()?.let { FriendWeek(it) }
                "gap" -> runCatching { FreeGap(p[1].toLong(), p[2].toInt(), p[3].toInt()) }.getOrNull()
                "fr" -> if (p.size >= 2) FacultyReview(p[1]) else null
                "floor" -> if (p.size == 4) Floor(p[1], p[2], p[3]) else null
                "rev" -> if (p.size == 5) Revision(p[1], p[2], p[3], p[4]) else null
                "cls" -> if (p.size in 4..5) p[3].toIntOrNull()?.takeIf { it in 0..1439 }?.takeIf { classPageDateOrNull(p[2]) != null }?.let { ClassPage(p[1], p[2], it, p.getOrNull(4).orEmpty()) } else null
                "pdf" -> if (p.size == 4) p.drop(1).map { java.net.URLDecoder.decode(it, "UTF-8") }.let { PdfView(it[0], it[1], it[2]) } else null
                else -> null
            }
        }

        val StackSaver = listSaver<SnapshotStateList<Route>, String>(
            save = { s -> s.map { it.id } },
            restore = { ids -> ids.mapNotNull(::parse).toMutableStateList() },
        )
    }
}

/** Opening and closing screens. */
class Nav(private val stack: SnapshotStateList<Route>, private val onTab: (Int) -> Unit) {
    // Keep only screen labels for this session, never query text or note contents.
    var recentPlaces: List<String> = emptyList()
        private set

    fun recordPlace(label: String) {
        recentPlaces = (listOf(label) + recentPlaces).distinct().take(3)
    }

    val top: Route? get() = stack.lastOrNull()

    fun go(route: Route) {
        if (stack.lastOrNull() != route) stack.add(route)
    }

    fun back(): Boolean {
        if (stack.isEmpty()) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** Closes every screen and shows tab [index]. */
    fun tab(index: Int) {
        stack.clear()
        onTab(index)
    }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("no Nav") }

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalShared = compositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * The container transform: an element marked with [key] in a list and the screen marked
 * with the same key grow into each other. Nothing when animations are off.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCard(key: String): Modifier {
    val shared = LocalShared.current ?: return this
    val anim = LocalAnimScope.current ?: return this
    if (!rememberMotionEnabled()) return this
    return with(shared) {
        this@sharedCard.sharedBounds(
            rememberSharedContentState(key),
            anim,
            // Fade through: the old content clears fast, then the new one prints in as it grows.
            enter = fadeIn(tween(240, delayMillis = 80)),
            exit = fadeOut(tween(90)),
            boundsTransform = { _, _ -> spring(dampingRatio = 0.86f, stiffness = 420f) },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }
}
