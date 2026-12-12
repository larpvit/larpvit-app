package me.larpvit.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import me.larpvit.LarpApp
import me.larpvit.data.Alert
import me.larpvit.data.AlertChannel
import me.larpvit.data.classReminders
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Before-class reminders, as alarms: the next day and a half of classes, set again after
 * each one fires, after every sync, when the settings change and after a reboot. Nothing
 * is fetched; the alarm only posts what the timetable already says.
 */
object ClassAlarms {
    private const val ACTION = "me.larpvit.CLASS_REMINDER"
    private const val PREFS = "larpvit.classAlarms"
    private const val MAX = 16

    /** Whether reminders can go off at the exact minute; without it they come up to five minutes early. */
    fun exactAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() != false

    /** Android's "Alarms and reminders" switch for larpVIT. */
    fun askExact(context: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        val intent = android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + context.packageName))
        runCatching { context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun reschedule(context: Context) {
        val app = context.applicationContext as LarpApp
        val st = app.repo.state.value
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        repeat(store.getInt("count", 0)) { am.cancel(pending(context, it, null)) }
        val snapshot = st.snapshot
        val due = if (st.signedIn && st.alerts && snapshot != null) {
            classReminders(snapshot, st.alertPrefs, LocalDateTime.now()).take(MAX)
        } else {
            emptyList()
        }
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        due.forEachIndexed { i, r ->
            val at = r.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = pending(context, i, r.alert)
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                // Without exact alarms, a short window that ends at the reminder time.
                am.setWindow(AlarmManager.RTC_WAKEUP, at - 5 * 60_000L, 5 * 60_000L, pi)
            }
        }
        store.edit().putInt("count", due.size).apply()
    }

    private fun pending(context: Context, index: Int, alert: Alert?): PendingIntent {
        val intent = Intent(context, ClassReminderReceiver::class.java).setAction(ACTION)
        alert?.let { intent.putExtra("key", it.key).putExtra("title", it.title).putExtra("text", it.text) }
        return PendingIntent.getBroadcast(context, index, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

class ClassReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra("key")
        if (key != null) {
            val st = (context.applicationContext as LarpApp).repo.state.value
            if (st.signedIn && st.alerts) {
                Notifier.post(
                    context,
                    listOf(Alert(AlertChannel.Classes, key, intent.getStringExtra("title").orEmpty(), intent.getStringExtra("text").orEmpty())),
                )
            }
        }
        // After a reminder, a reboot or a time change: set the next ones.
        ClassAlarms.reschedule(context)
    }
}
