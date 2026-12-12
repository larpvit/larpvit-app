package me.larpvit

import android.app.Application
import me.larpvit.data.Repo
import me.larpvit.sync.AutoUpdate
import me.larpvit.sync.BackgroundSync
import me.larpvit.sync.ClassAlarms
import me.larpvit.sync.MealAlarms
import me.larpvit.sync.Notifier
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class LarpApp : Application() {
    val repo: Repo by lazy { Repo(this) }

    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannels(this)
        LauncherIcon.watch(this)
        // Sample data, when it's on (Demo): made-up, and nothing talks to VTOP.
        Demo.maybeShow(this, repo)
        // Set the next sync again in case it was lost.
        repo.state.value.let { BackgroundSync.apply(this, it.signedIn && it.background) }
        // A download from before, and the daily check for a new release.
        AutoUpdate.start(this)
        // Long-press the icon: Snap the board, Add a point.
        runCatching { shortcuts() }
        // Before-class reminders follow the timetable, attendance and your settings.
        repo.scope.launch {
            repo.state
                .map { s -> listOf(s.signedIn && s.alerts, s.alertPrefs, s.snapshot?.timetable, s.snapshot?.attendance, s.snapshot?.calendar) }
                .distinctUntilChanged()
                .collect { ClassAlarms.reschedule(this@LarpApp) }
        }
        // The launcher icon follows the accent, whether you picked it or a backup brought it back.
        repo.scope.launch {
            repo.state
                .map { it.look.accentOf }
                .distinctUntilChanged()
                .collect { LauncherIcon.apply(this@LarpApp, it) }
        }
        // Meal reminders follow the bell on the mess menu, laundry ones the hostel screen.
        repo.scope.launch {
            repo.state
                .map { s -> listOf(s.signedIn && s.alerts, s.alertPrefs.meals, s.alertPrefs.beforeMeal, s.alertPrefs.mess, s.alertPrefs.laundry, s.alertPrefs.laundryDay, s.snapshot?.profile?.hostel) }
                .distinctUntilChanged()
                .collect { MealAlarms.reschedule(this@LarpApp) }
        }
    }

    private fun shortcuts() {
        fun item(id: String, label: Int, icon: Int, action: String) = android.content.pm.ShortcutInfo.Builder(this, id)
            .setShortLabel(getString(label))
            .setIcon(android.graphics.drawable.Icon.createWithResource(this, icon))
            .setIntent(android.content.Intent(this, MainActivity::class.java).setAction(action))
            .build()
        getSystemService(android.content.pm.ShortcutManager::class.java)?.dynamicShortcuts = listOf(
            item("snap", R.string.shortcut_snap, R.drawable.ic_short_snap, me.larpvit.ui.Capture.Snap),
            item("point", R.string.shortcut_point, R.drawable.ic_short_point, me.larpvit.ui.Capture.Write),
        )
    }
}
