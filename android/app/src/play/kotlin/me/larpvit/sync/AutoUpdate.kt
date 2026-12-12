package me.larpvit.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Play build: Google Play does the updates, so this never checks, downloads or installs
 * anything. Same shape as the GitHub build's updater (src/github) so the screens compile.
 */
object AutoUpdate {
    enum class Phase { Idle, Checking, Current, Available, Downloading, Ready, Error }

    data class Status(
        val phase: Phase = Phase.Idle,
        val version: String? = null,
        val notes: List<String> = emptyList(),
        val progress: Float = 0f,
        val error: String? = null,
    )

    val status: StateFlow<Status> = MutableStateFlow(Status()).asStateFlow()
    val dismissed: StateFlow<String?> = MutableStateFlow<String?>(null).asStateFlow()

    fun supported(context: Context) = false

    fun enabled(context: Context) = false

    fun current(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    /** A phone that moved over from the GitHub APK may still have its update check scheduled. */
    fun start(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork("larpvit.update")
    }

    fun setEnabled(context: Context, on: Boolean) = Unit

    fun onAppOpen(context: Context) = Unit

    suspend fun check(context: Context, quiet: Boolean = false): Nothing? = null

    fun downloadNow(context: Context) = Unit

    fun install(context: Context) = Unit

    fun dismiss(context: Context, version: String) = Unit
}

/** Kept so WorkManager can still find the class for a check scheduled by the GitHub APK; it does nothing. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()
}
