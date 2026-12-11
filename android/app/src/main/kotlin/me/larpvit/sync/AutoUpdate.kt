package me.larpvit.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import me.larpvit.R
import me.larpvit.data.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Keeps larpVIT up to date, the way SCANCORE does: it asks GitHub when you open the app (at most
 * every half hour) and every few hours in the background, downloads a newer APK by itself, and
 * says so both in the app (a card over the tabs) and as a notification, with what's new.
 * Installing is always your tap, through Android's own installer. With "Update by itself" off it
 * still tells you a version is out; the download waits for you. Dev builds (a different app id)
 * never update themselves.
 */
object AutoUpdate {
    private const val WORK = "larpvit.update"
    private const val PREFS = "larpvit.updates"
    private const val K_ON = "on"
    private const val K_CHECKED = "checked"
    private const val K_DISMISSED = "dismissed"
    private const val K_TOLD = "told"
    /** Debug builds only: pretend to be this version, to try the whole flow against a real release. */
    private const val K_PRETEND = "pretend"
    private const val CHANNEL = "updates"
    private const val NOTIFICATION = 0x0da7
    private const val SCARLET = 0xFFF65058.toInt()
    private const val OPEN_EVERY_MS = 30 * 60 * 1000L

    enum class Phase { Idle, Checking, Current, Available, Downloading, Ready, Error }

    /** Where updating stands, for the card over the tabs and Settings › About. */
    data class Status(
        val phase: Phase = Phase.Idle,
        val version: String? = null,
        val notes: List<String> = emptyList(),
        val progress: Float = 0f,
        val error: String? = null,
    )

    /** A downloaded release waiting for you to install it. */
    data class Ready(val version: String, val apk: File, val notes: List<String> = emptyList())

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _ready = MutableStateFlow<Ready?>(null)
    val ready: StateFlow<Ready?> = _ready.asStateFlow()

    /** The version whose card you closed; it stays closed until a newer one. */
    private val _dismissed = MutableStateFlow<String?>(null)
    val dismissed: StateFlow<String?> = _dismissed.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = Mutex()
    private var latest: Updates.Release? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun debuggable(context: Context) = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private fun pretend(context: Context): String? = if (debuggable(context)) prefs(context).getString(K_PRETEND, null) else null

    fun supported(context: Context) = !context.packageName.endsWith(".dev") || pretend(context) != null

    fun enabled(context: Context) = prefs(context).getBoolean(K_ON, true)

    fun current(context: Context): String =
        pretend(context) ?: runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    private fun dir(context: Context) = File(context.filesDir, "updates")

    private fun notesFile(apk: File) = File(apk.path.removeSuffix(".apk") + ".notes")

    /** At app start: pick up a download from before, drop ones already installed, and schedule the regular check. */
    fun start(context: Context) {
        if (!supported(context)) return
        _dismissed.value = prefs(context).getString(K_DISMISSED, null)
        val current = current(context)
        dir(context).listFiles().orEmpty().filter { it.name.endsWith(".apk") }.forEach { f ->
            val version = f.name.removePrefix("larpvit-").removeSuffix(".apk")
            if (Updates.isNewer(version, current) && _ready.value?.let { Updates.isNewer(version, it.version) } != false) {
                val notes = runCatching { notesFile(f).readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
                setReady(Ready(version, f, notes))
            }
        }
        // Everything else in there is an older download or a half-finished one.
        val keep = _ready.value?.apk
        dir(context).listFiles().orEmpty().forEach { f -> if (keep == null || (f != keep && f != notesFile(keep))) f.delete() }
        if (_ready.value == null) cancelNotification(context)
        schedule(context, enabled(context))
    }

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(K_ON, on).apply()
        schedule(context, on)
    }

    private fun schedule(context: Context, on: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!on) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(3, TimeUnit.HOURS, 1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(Random.nextLong(10, 60), TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.HOURS)
            .build()
        // UPDATE, not KEEP: a phone already scheduled on an older interval moves to this one.
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** When the app comes to the front: a quiet check, at most every half hour. */
    fun onAppOpen(context: Context) {
        if (!supported(context)) return
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        if (now - prefs(app).getLong(K_CHECKED, 0) < OPEN_EVERY_MS) return
        scope.launch {
            runCatching { check(app, quiet = true) }
                .onFailure { Log.i("larpVIT", "update check failed: ${it.javaClass.simpleName}") }
        }
    }

    /**
     * Asks GitHub, and downloads a newer release when updating by itself is on (or [download] is
     * set). Returns the version now ready, or null. [quiet] keeps "checking" and "up to date" off
     * screen, for the checks you didn't ask for. Throws on network or download errors.
     */
    suspend fun check(context: Context, quiet: Boolean = false, download: Boolean = enabled(context)): Ready? = withContext(Dispatchers.IO) {
        busy.withLock {
            if (!quiet) _status.update { it.copy(phase = Phase.Checking, error = null) }
            val release = try {
                Updates.latest()
            } catch (e: Exception) {
                if (!quiet) _status.update { it.copy(phase = Phase.Error, error = "Couldn't reach GitHub. Try again later.") }
                throw e
            }
            prefs(context).edit().putLong(K_CHECKED, System.currentTimeMillis()).apply()
            latest = release
            if (!Updates.isNewer(release.version, current(context)) || release.apk == null) {
                if (_ready.value == null) _status.value = Status(if (quiet) Phase.Idle else Phase.Current)
                return@withLock null
            }
            _ready.value?.takeIf { it.version == release.version && it.apk.exists() }?.let { return@withLock it }
            if (!download) {
                _status.value = Status(Phase.Available, release.version, release.notes)
                tell(context, release.version, release.notes, ready = false)
                return@withLock null
            }
            fetch(context, release)
        }
    }

    /** Downloads the release found last (the card's Download, with updating by itself off). */
    fun downloadNow(context: Context) {
        val app = context.applicationContext
        scope.launch {
            busy.withLock {
                val release = latest ?: runCatching { Updates.latest() }.getOrNull() ?: return@withLock
                runCatching { fetch(app, release) }
            }
        }
    }

    private fun fetch(context: Context, release: Updates.Release): Ready {
        _status.value = Status(Phase.Downloading, release.version, release.notes, 0f)
        try {
            dir(context).listFiles().orEmpty().forEach { it.delete() }
            val apk = Updates.download(release, File(dir(context), "larpvit-${release.version}.apk")) { p ->
                _status.update { if (it.phase == Phase.Downloading) it.copy(progress = p) else it }
            }
            runCatching { notesFile(apk).writeText(release.notes.joinToString("\n")) }
            val r = Ready(release.version, apk, release.notes)
            setReady(r)
            tell(context, r.version, r.notes, ready = true)
            return r
        } catch (e: Exception) {
            _status.value = Status(Phase.Error, release.version, release.notes, error = "Couldn't download ${release.version}. Try again later.")
            throw e
        }
    }

    private fun setReady(r: Ready) {
        _ready.value = r
        _status.value = Status(Phase.Ready, r.version, r.notes, 1f)
    }

    /** Close the card for this version; a newer one shows it again. */
    fun dismiss(context: Context, version: String) {
        prefs(context).edit().putString(K_DISMISSED, version).apply()
        _dismissed.value = version
    }

    /** Hands the downloaded APK to Android's installer, or first to "Install unknown apps" if larpVIT isn't allowed yet. */
    fun install(context: Context) {
        val r = _ready.value ?: return
        val intent = if (!context.packageManager.canRequestPackageInstalls()) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
        } else {
            installIntent(context, r)
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun installIntent(context: Context, r: Ready): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.files", r.apk), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** A notification, once a version: "is out" when found, "is ready" when downloaded. */
    private fun tell(context: Context, version: String, notes: List<String>, ready: Boolean) {
        val key = "$version:${if (ready) "ready" else "out"}"
        if (prefs(context).getString(K_TOLD, null) == key) return
        if (!Notifier.permitted(context)) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        // Ready: Android's installer itself, so one tap installs. Out: the app, where the card downloads it.
        val target = _ready.value?.takeIf { ready }?.let { installIntent(context, it) }
            ?: context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return
        val tap = PendingIntent.getActivity(
            context, 0, target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val what = notes.firstOrNull() ?: if (ready) "Tap to install" else "Open larpVIT to update"
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_larpvit)
            .setColor(SCARLET)
            .setContentTitle(if (ready) "larpVIT $version is ready" else "larpVIT $version is out")
            .setContentText(what)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    (notes.take(4).joinToString("\n") { "· $it" }.ifEmpty { what }) + if (ready) "\nTap to install." else "",
                ),
            )
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION, n)
            prefs(context).edit().putString(K_TOLD, key).apply()
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }

    private fun cancelNotification(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION)
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!AutoUpdate.supported(applicationContext) || !AutoUpdate.enabled(applicationContext)) return Result.success()
        return try {
            val ready = AutoUpdate.check(applicationContext, quiet = true)
            Log.i("larpVIT", "update check: " + (ready?.version ?: "up to date"))
            Result.success()
        } catch (e: Exception) {
            Log.i("larpVIT", "update check failed: ${e.javaClass.simpleName}")
            Result.retry()
        }
    }
}
