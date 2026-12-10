package me.larpvit.ui

import kotlinx.coroutines.flow.MutableStateFlow
import me.larpvit.data.Snapshot
import me.larpvit.data.captureTarget
import me.larpvit.data.weekOf
import java.time.LocalDateTime

/**
 * Quick capture from outside the app: Snap the board and Add a point, from the quick
 * settings tiles, the launcher's long-press menu and the widget. Each lands on the class
 * that's on (or just ended, or next) with the camera or the field already open.
 */
object Capture {
    const val Snap = "me.larpvit.action.SNAP"
    const val Write = "me.larpvit.action.POINT"

    /** "snap" or "write", waiting for the app to be open and unlocked. */
    val pending = MutableStateFlow<String?>(null)

    fun fromAction(action: String?): String? = when (action) {
        Snap -> "snap"
        Write -> "write"
        else -> null
    }

    /** Opens the capture on the right class; with no classes at all, the week. */
    fun open(kind: String, snapshot: Snapshot, nav: Nav) {
        val at = captureTarget(weekOf(snapshot), LocalDateTime.now(), snapshot.calendar)
        if (at == null) {
            nav.tab(Tab.Week)
            return
        }
        nav.tab(Tab.Today)
        nav.go(Route.ClassPage(at.code, at.date.toString(), at.start, kind))
    }
}
