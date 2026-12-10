package me.larpvit.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import me.larpvit.LarpApp
import me.larpvit.data.Alert
import me.larpvit.data.AlertChannel
import me.larpvit.vtop.RegistrationWindow
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Local reminders at a set time (30 minutes before registration opens). Nothing is
 * fetched: the worker only posts the notification. WorkManager may run it a few
 * minutes late when the phone is dozing.
 */
object Reminders {
    private const val TAG = "larpvit.reminder"

    fun registration(context: Context, w: RegistrationWindow) {
        val start = w.start ?: return
        val at = start.minusMinutes(30)
        val wait = Duration.between(LocalDateTime.now(), at).toMillis().coerceAtLeast(0)
        val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
        val data = workDataOf(
            "key" to "regsoon:$start",
            "title" to "Registration opens at ${start.format(clock)}",
            "text" to listOfNotNull(w.semester.ifBlank { null }, w.end?.let { "until ${it.format(clock)}" }).joinToString(" · "),
        )
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(wait, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("$TAG.$start", ExistingWorkPolicy.KEEP, request)
    }

    /** A point's reminder at [at]; again with the same [id] moves it. */
    fun point(context: Context, id: String, title: String, text: String, at: LocalDateTime) {
        val wait = Duration.between(LocalDateTime.now(), at).toMillis().coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(wait, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("key" to "point:$id:$at", "title" to title, "text" to text, "points" to true))
            .addTag(POINTS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("$POINTS.$id", ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelPoint(context: Context, id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("$POINTS.$id")
    }

    private const val POINTS = "larpvit.point"

    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as LarpApp).repo
        val mine = inputData.getBoolean("points", false)
        // Your own reminders ring even signed out; VTOP's need an account and alerts on.
        if (!mine && (!repo.state.value.signedIn || !repo.state.value.alerts)) return Result.success()
        val key = inputData.getString("key") ?: return Result.success()
        Notifier.post(
            applicationContext,
            listOf(Alert(if (mine) AlertChannel.Points else AlertChannel.Notices, key, inputData.getString("title").orEmpty(), inputData.getString("text").orEmpty())),
        )
        return Result.success()
    }
}
