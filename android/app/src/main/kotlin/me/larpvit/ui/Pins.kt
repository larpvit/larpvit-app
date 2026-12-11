package me.larpvit.ui

import me.larpvit.data.Repo
import me.larpvit.design.RisoIcon
import me.larpvit.vtop.Campus

/** Study's sections, in tab order. */
internal object StudyTab {
    const val Notes = 0
    const val Marks = 1
    const val Tasks = 2
    const val Exams = 3
    const val Grades = 4
    const val Files = 5
    const val Faculty = 6
}

/** A screen you can pin to Home: its label, icon, and how to get there. */
internal class Pin(
    val id: String,
    val label: String,
    val icon: RisoIcon,
    val open: (Nav, Repo) -> Unit,
    /** Whether your campus has this screen at all. */
    val on: (Campus) -> Boolean = { true },
)

private fun study(section: Int): (Nav, Repo) -> Unit = { nav, repo ->
    repo.academicsFocus.value = section
    nav.tab(Tab.Study)
}

private fun route(r: Route): (Nav, Repo) -> Unit = { nav, _ -> nav.go(r) }

/** Every screen that can be pinned, in the order Edit Home offers them. */
internal val AllPins = listOf(
    Pin("mess", "Mess", RisoIcon.Food, route(Route.MessMenu)) { it.hasMess },
    Pin("library", "Library", RisoIcon.Book, route(Route.Library)) { it.library != null },
    Pin("leave", "Leave", RisoIcon.Leave, route(Route.LeavePlanner)),
    Pin("marks", "Marks", RisoIcon.Marks, study(StudyTab.Marks)),
    Pin("notes", "Points", RisoIcon.Note, study(StudyTab.Notes)),
    Pin("tasks", "Tasks", RisoIcon.Assignments, study(StudyTab.Tasks)),
    Pin("exams", "Exams", RisoIcon.Exams, study(StudyTab.Exams)),
    Pin("grades", "Grades", RisoIcon.Grades, study(StudyTab.Grades)),
    Pin("files", "Files", RisoIcon.Materials, study(StudyTab.Files)),
    Pin("map", "Map", RisoIcon.Map, route(Route.Map)) { it.hasMap },
    Pin("hostel", "Hostel", RisoIcon.Hostel, route(Route.Hostel)),
    Pin("friends", "Friends", RisoIcon.People, route(Route.Friends)),
    Pin("ffcs", "FFCS", RisoIcon.Grid, route(Route.Planner)),
    Pin("messages", "Messages", RisoIcon.Bubble, route(Route.Messages)),
    Pin("events", "Events", RisoIcon.Flag, route(Route.Events)),
    Pin("downloads", "Downloads", RisoIcon.Download, route(Route.Downloads)),
    Pin("feedback", "Feedback", RisoIcon.Pencil, route(Route.CourseFeedback)),
)

/** The pins your campus has, in Edit Home's order. */
internal fun pinsFor(campus: Campus): List<Pin> = AllPins.filter { it.on(campus) }

internal fun pinOf(id: String, campus: Campus): Pin? = AllPins.firstOrNull { it.id == id && it.on(campus) }

/** What Home shows for your pins: a campus with no mess sheets gets the library in the mess's place. */
internal fun homePins(ids: List<String>, campus: Campus): List<Pin> =
    ids.map { if (it == "mess" && !campus.hasMess && "library" !in ids) "library" else it }.mapNotNull { pinOf(it, campus) }
