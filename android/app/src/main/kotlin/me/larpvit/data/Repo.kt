package me.larpvit.data

import androidx.compose.ui.graphics.toArgb
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import me.larpvit.sync.BackgroundSync
import me.larpvit.sync.Notifier
import me.larpvit.widget.NowWidget
import me.larpvit.vtop.BadCredentials
import me.larpvit.vtop.CaptchaFailed
import me.larpvit.vtop.ImageDecoder
import me.larpvit.vtop.LoginOtpRequired
import me.larpvit.vtop.Offline
import me.larpvit.vtop.Pixels
import me.larpvit.vtop.RecaptchaRequired
import me.larpvit.vtop.SessionExpired
import me.larpvit.vtop.UnexpectedPage
import me.larpvit.vtop.VtopClient
import me.larpvit.vtop.VtopException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class UiState(
    val signedIn: Boolean = false,
    val regNo: String? = null,
    /** Your campus: which VTOP, whose slot times, and whether the campus map is yours. */
    val campus: me.larpvit.vtop.Campus = me.larpvit.vtop.Campus.Vellore,
    val snapshot: Snapshot? = null,
    /** What's happening right now ("Solving captcha · try 2"), or null when idle. */
    val busy: String? = null,
    val error: String? = null,
    /** VTOP has emailed a code and won't finish signing in without it; nothing signs in again meanwhile. */
    val otpWait: Boolean = false,
    /** Signed in to the campus Moodle (its username and password kept, encrypted). */
    val moodleSignedIn: Boolean = false,
    /** Stage → ms of the last sync, for the timing readout. */
    val timings: List<Pair<String, Long>> = emptyList(),
    /** Your accent, contrast, motion, Home's blocks and picture. */
    val look: Look = Look(),
    val dumpPages: Boolean = false,
    /** The profile mascot, as [me.larpvit.ui.Mascot.encode] writes it. */
    val mascot: String = "",
    /** Sync every few hours while the app is closed. */
    val background: Boolean = true,
    /** Post notifications from background syncs. */
    val alerts: Boolean = true,
    /** "7:51 pm · ok" for the last background run, or null if there hasn't been one. */
    val lastBackground: String? = null,
    val reminders: List<Reminder> = emptyList(),
    /** 0 follows the system, 1 paper, 2 night print. */
    val theme: Int = 0,
    /** Ask for fingerprint, face or screen lock when opening the app. */
    val appLock: Boolean = false,
    /** What to notify about, and when (thresholds, muted courses, before-class reminders). */
    val alertPrefs: AlertPrefs = AlertPrefs(),
    /** When Home's photo last changed, so the picture reloads it. */
    val pictureAt: Long = 0,
    /** Your names for courses, by course code. Already applied to [snapshot] as [Repo.state] gives it. */
    val aliases: Map<String, String> = emptyMap(),
    /** Your short codes for courses (PHY, DSA), by course code and type. */
    val codes: Map<String, String> = emptyMap(),
    /** Days VTOP has you absent for that you say you attended. */
    val corrections: List<Correction> = emptyList(),
    /** Friends' weeks, from the codes they shared. */
    val friends: List<Friend> = emptyList(),
    /** The name your shared week carries. */
    val shareName: String = "",
    /** Next semester's timetable plan: the semester it's for and the classes picked. */
    val plan: Pair<String, List<PlanPick>> = "" to emptyList(),
    /** FFCS smart mode: the subjects you want and how you like your days. */
    val smart: SmartSetup = SmartSetup(),
    /** FFCS plans kept under a name. */
    val savedPlans: List<SavedPlan> = emptyList(),
)

/**
 * The app's single source of truth. Credentials, the VTOP session and the data cache are
 * all sealed with [Vault] before they touch storage; nothing leaves the phone except
 * requests to your campus's VTOP.
 */
class Repo(private val context: Context) {
    private val prefs = context.getSharedPreferences("larpvit", Context.MODE_PRIVATE)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    // Look changes are read, changed and saved as one step, so two at once can't lose one.
    private val lookLock = Any()
    private var client = newClient(me.larpvit.vtop.Campus.of(prefs.getString(K_CAMPUS, null)))

    private fun newClient(campus: me.larpvit.vtop.Campus): VtopClient {
        me.larpvit.vtop.SlotTimes.campus = campus
        return VtopClient(BitmapDecoder, baseUrl = campus.base, netLog = if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) { s -> android.util.Log.i("larpVIT-net", s) } else null)
    }

    private val _state = MutableStateFlow(UiState())

    /**
     * What everything outside reads: labs counted in sessions and your course names in place of VTOP's.
     * Inside, [_state] keeps VTOP's own, which is what gets saved.
     */
    @OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
    val state: StateFlow<UiState> = object : StateFlow<UiState> {
        // Worked out on read, never lagging behind: the app reads this the moment it starts.
        override val value: UiState get() = _state.value.withNames()
        override val replayCache: List<UiState> get() = listOf(value)
        override suspend fun collect(collector: kotlinx.coroutines.flow.FlowCollector<UiState>): Nothing =
            _state.collect { collector.emit(it.withNames()) }
    }

    // The last state worked out, and what it became: reads between changes cost nothing.
    @Volatile private var shown: Pair<UiState, UiState>? = null

    /** Labs in sessions where VTOP counted both periods, then your names for courses. */
    private fun UiState.withNames(): UiState {
        shown?.let { (from, to) -> if (from === this) return to }
        // A campus without a bundled slot table times its classes by the grid VTOP showed.
        me.larpvit.vtop.SlotTimes.learn(snapshot?.slotGrid.orEmpty())
        val out = copy(snapshot = snapshot?.withLabSessions()?.withCorrections(corrections)?.let { if (aliases.isEmpty()) it else it.withAliases(aliases) })
        shown = this to out
        return out
    }

    /** Your points, photos and files against each class, on this phone only. */
    val points by lazy { PointsStore(context, scope) }

    /** Downloaded files, kept for offline. */
    val files by lazy { FileStore(context) }

    /** Records fetched when their screen opens: proctor, messages, receipts, curriculum… */
    val campus by lazy { CampusStore(context, this) }

    val materials by lazy { MaterialsStore(context, this, files) }

    /** Assignment uploads in progress, and their OTP step. */
    val uploads by lazy { Uploads(this) }

    /** The document scanner's session (photos to PDF). */
    val scanner by lazy { me.larpvit.scan.Scanner(context, scope) }

    /** The campus map: buildings, paths, places and PRP rooms, cached on the phone. */
    val maps by lazy { MapStore(context, scope) }
    val chennaiMap by lazy { MapStore(context, scope, chennai = true) }
    val indoor by lazy { IndoorStore(context) }

    /** No8AM's faculty ratings and reviews, shipped in the app. */
    val facultyReviews by lazy { FacultyReviewStore(context) }

    /** A venue another screen asked the map to show ("SJT-401", a cabin); the map clears it. */
    val mapFocus = MutableStateFlow<String?>(null)

    /** Asked for from elsewhere (a Home shortcut): which Academics section to open (0 marks … 5 faculty). */
    val academicsFocus = MutableStateFlow<Int?>(null)

    /** Asked for from elsewhere (a Home chip): which course Attendance opens, by row key. */
    val attendanceFocus = MutableStateFlow<String?>(null)

    /** A teacher for Academics' Faculty section to find as it opens. */
    val facultyFocus = MutableStateFlow<String?>(null)

    init {
        runCatching {
            Backup.recover(context.filesDir) { look, codes, aliases ->
                check(prefs.edit().putString(K_LOOK, look.toJson()).putString(K_CODES, aliasesToJson(codes))
                    .putString(K_ALIASES, aliasesToJson(aliases)).commit())
            }
        }.onFailure { Log.w(TAG, "Restore recovery incomplete: " + it.javaClass.simpleName) }
        scope.launch { context.getExternalFilesDir(null)?.let { File(it, "vtop-pages").deleteRecursively() } }
        val creds = credentials()
        _state.value = UiState(
            signedIn = creds != null,
            regNo = creds?.first,
            campus = me.larpvit.vtop.Campus.of(prefs.getString(K_CAMPUS, null)),
            snapshot = prefs.getString(K_CACHE, null)?.let(Vault::decrypt)?.let(Snapshot::fromJson),
            look = Look.fromJson(prefs.getString(K_LOOK, null)),
            dumpPages = prefs.getBoolean(K_DUMP, false),
            mascot = prefs.getString(K_MASCOT, "").orEmpty(),
            background = prefs.getBoolean(K_BACKGROUND, true),
            alerts = prefs.getBoolean(K_ALERTS, true),
            lastBackground = prefs.getString(K_LAST_BG, null),
            reminders = prefs.getString(K_REMINDERS, null)?.let(Vault::decrypt)?.let(::remindersFromJson).orEmpty(),
            theme = prefs.getInt(K_THEME, 0),
            appLock = prefs.getBoolean(K_LOCK, false),
            otpWait = prefs.getBoolean(K_OTP_WAIT, false),
            moodleSignedIn = prefs.contains(K_MOODLE_CREDS),
            alertPrefs = AlertPrefs.fromJson(prefs.getString(K_ALERT_PREFS, null)),
            pictureAt = picturePhoto.lastModified(),
            aliases = aliasesFromJson(prefs.getString(K_ALIASES, null)),
            codes = aliasesFromJson(prefs.getString(K_CODES, null)),
            corrections = correctionsFromJson(prefs.getString(K_CORRECTIONS, null)?.let(Vault::decrypt)),
            friends = friendsFromJson(prefs.getString(K_FRIENDS, null)?.let(Vault::decrypt)),
            shareName = prefs.getString(K_SHARE_NAME, null)?.let(Vault::decrypt).orEmpty(),
            plan = planFromJson(prefs.getString(K_PLAN, null)?.let(Vault::decrypt)),
            smart = smartFromJson(prefs.getString(K_SMART, null)?.let(Vault::decrypt)),
            savedPlans = savedPlansFromJson(prefs.getString(K_SAVED_PLANS, null)?.let(Vault::decrypt)),
        )
        prefs.getString(K_SESSION, null)?.let(Vault::decrypt)?.let(client::restoreSession)
    }

    /** Sync on open when the data is more than 15 minutes old. */
    fun onAppOpen() {
        val s = _state.value
        if (!s.signedIn || s.busy != null) return
        val age = System.currentTimeMillis() - (s.snapshot?.syncedAt ?: 0)
        if (age > 15 * 60_000) scope.launch { lock.withLock { syncLocked(everything = false) } }
    }

    fun signIn(regNo: String, password: String, campus: me.larpvit.vtop.Campus = _state.value.campus) {
        if (_state.value.busy != null) return
        scope.launch {
            lock.withLock {
                _state.update { it.copy(busy = "Connecting to VTOP", error = null) }
                if (campus != _state.value.campus) {
                    // Another VTOP: a fresh client, and the slot times that go with it.
                    client = newClient(campus)
                    prefs.edit().putString(K_CAMPUS, campus.id).apply()
                    _state.update { it.copy(campus = campus) }
                }
                try {
                    pendingCreds = null
                    setOtpWait(false)
                    try {
                        client.login(regNo, password, onProgress = ::showLoginProgress)
                    } catch (e: LoginOtpRequired) {
                        // Held in memory only, until the code is in: a closed app starts over.
                        pendingCreds = regNo to password
                        setOtpWait(true)
                        _state.update { it.copy(busy = null) }
                        return@withLock
                    }
                    prefs.edit()
                        .putString(K_CREDS, Vault.encrypt(regNo.trim().uppercase() + "\n" + password))
                        .apply()
                    saveSession()
                    _state.update { it.copy(signedIn = true, regNo = regNo.trim().uppercase()) }
                    BackgroundSync.apply(context, _state.value.background)
                    syncLocked()
                } catch (e: Exception) {
                    _state.update { it.copy(busy = null, error = message(e)) }
                }
            }
        }
    }

    /** The code VTOP emailed: finishes the sign-in it's waiting on, then syncs. */
    fun submitOtp(code: String) {
        if (_state.value.busy != null) return
        scope.launch {
            lock.withLock {
                _state.update { it.copy(busy = "Checking the code", error = null) }
                try {
                    client.submitLoginOtp(code)
                    setOtpWait(false)
                    pendingCreds?.let { (regNo, password) ->
                        prefs.edit().putString(K_CREDS, Vault.encrypt(regNo.trim().uppercase() + "\n" + password)).apply()
                        _state.update { it.copy(signedIn = true, regNo = regNo.trim().uppercase()) }
                        BackgroundSync.apply(context, _state.value.background)
                    }
                    pendingCreds = null
                    saveSession()
                    syncLocked()
                } catch (e: Exception) {
                    _state.update { it.copy(busy = null, error = message(e)) }
                }
            }
        }
    }

    /**
     * Another code: VTOP's resend while the sign-in it belongs to is still open here, else
     * a fresh sign-in (which is what makes VTOP send one).
     */
    fun resendOtp() {
        if (_state.value.busy != null) return
        scope.launch {
            lock.withLock {
                _state.update { it.copy(busy = "Asking for a new code", error = null) }
                try {
                    if (client.pendingOtp != null) {
                        client.resendLoginOtp()
                    } else {
                        val creds = pendingCreds ?: credentials() ?: return@withLock
                        try {
                            client.login(creds.first, creds.second, onProgress = ::showLoginProgress)
                            // Let straight in this time: no code needed after all.
                            setOtpWait(false)
                            saveSession()
                            if (pendingCreds == null) {
                                syncLocked()
                                return@withLock
                            }
                            prefs.edit().putString(K_CREDS, Vault.encrypt(creds.first.trim().uppercase() + "\n" + creds.second)).apply()
                            _state.update { it.copy(signedIn = true, regNo = creds.first.trim().uppercase()) }
                            pendingCreds = null
                            syncLocked()
                            return@withLock
                        } catch (_: LoginOtpRequired) {
                        }
                    }
                    _state.update { it.copy(busy = null, error = "VTOP is sending a new code to your email.") }
                } catch (e: Exception) {
                    _state.update { it.copy(busy = null, error = message(e)) }
                } finally {
                    _state.update { it.copy(busy = null) }
                }
            }
        }
    }

    /** Leaves the code screen of a first sign-in, back to the username and password. */
    fun cancelOtp() {
        pendingCreds = null
        client.clearSession()
        setOtpWait(false)
        _state.update { it.copy(error = null) }
    }

    private fun setOtpWait(on: Boolean) {
        prefs.edit().putBoolean(K_OTP_WAIT, on).apply()
        _state.update { it.copy(otpWait = on) }
    }

    /** A username and password VTOP took, waiting on its emailed code before they're kept. */
    @Volatile private var pendingCreds: Pair<String, String>? = null

    /** Signs in again for a sync, but never while VTOP waits on a code: that would void it. */
    private fun relogin(creds: Pair<String, String>) {
        if (_state.value.otpWait) throw LoginOtpRequired()
        try {
            client.login(creds.first, creds.second, onProgress = ::showLoginProgress)
        } catch (e: LoginOtpRequired) {
            setOtpWait(true)
            throw e
        }
    }

    fun sync() {
        if (!_state.value.signedIn) return
        scope.launch { lock.withLock { syncLocked() } }
    }

    /** Pins [id]; choosing the current semester unpins, so next semester still takes over when it starts. */
    fun chooseSemester(id: String) {
        prefs.edit().apply { if (id == prefs.getString(K_CUR_SEM, null)) remove(K_SEMESTER) else putString(K_SEMESTER, id) }.apply()
        sync()
    }

    fun setLook(l: Look) = synchronized(lookLock) {
        prefs.edit().putString(K_LOOK, l.toJson()).apply()
        _state.update { it.copy(look = l) }
        NowWidget.refresh(context)
    }

    fun updateLook(change: (Look) -> Look) = synchronized(lookLock) { setLook(change(_state.value.look)) }

    fun setAppLock(on: Boolean) {
        prefs.edit().putBoolean(K_LOCK, on).apply()
        _state.update { it.copy(appLock = on) }
    }

    fun setTheme(theme: Int) {
        prefs.edit().putInt(K_THEME, theme).apply()
        _state.update { it.copy(theme = theme) }
        NowWidget.refresh(context)
    }

    /** Sample data only (see Demo): shows [snapshot] as if signed in, with no account. */
    internal fun showDemo(snapshot: Snapshot) {
        _state.update { it.copy(signedIn = true, regNo = "DEMO", snapshot = snapshot) }
    }

    /** Sample data only: a pretend VTOP inside the app that [onVtop] uses instead (DemoVtop). */
    @Volatile
    internal var demoClient: VtopClient? = null

    fun setMascot(code: String) {
        prefs.edit().putString(K_MASCOT, code).apply()
        _state.update { it.copy(mascot = code) }
    }

    /** Home's photo, kept on this phone only (it stays when you sign out). */
    val picturePhoto: File get() = File(context.filesDir, "look/picture.jpg")

    /** Every course this semester by code, with VTOP's own name (not yours): for the names screen. */
    fun vtopCourses(): List<Pair<String, String>> = _state.value.snapshot?.coursesForAliases().orEmpty()

    private var renaming: kotlinx.coroutines.Job? = null

    /** Your short code for the course [key] (its code); blank brings back the suggestion. */
    fun setCode(key: String, short: String) {
        val next = (_state.value.codes + (key to short.trim().uppercase().take(6))).filterValues { it.isNotBlank() }
        prefs.edit().putString(K_CODES, aliasesToJson(next)).apply()
        _state.update { it.copy(codes = next) }
        NowWidget.refresh(context)
    }

    /** Your name for the course [code]; blank brings back VTOP's. */
    fun setAlias(code: String, name: String) {
        val next = (_state.value.aliases + (code to name.trim())).filterValues { it.isNotBlank() }
        prefs.edit().putString(K_ALIASES, aliasesToJson(next)).apply()
        _state.update { it.copy(aliases = next) }
        NowWidget.refresh(context)
        // This runs on every keystroke; the phone's calendar waits for the typing to stop.
        renaming?.cancel()
        renaming = scope.launch {
            kotlinx.coroutines.delay(2_000)
            state.value.snapshot?.let { PhoneCalendar.refresh(context, it.classEvents(java.time.LocalDate.now()), _state.value.look.inks(false).a.toArgb()) }
        }
    }

    /** A restore from a .larpvit file: your look, short codes and course names, all at once. */
    fun restoreYours(look: Look, codes: Map<String, String>, aliases: Map<String, String>) {
        // A restored look is held to the same palette and Home migration as a loaded one.
        val kept = look.sanitized()
        synchronized(lookLock) {
            check(prefs.edit().putString(K_LOOK, kept.toJson()).putString(K_CODES, aliasesToJson(codes)).putString(K_ALIASES, aliasesToJson(aliases)).commit()) { "Could not save settings." }
            _state.update { it.copy(look = kept, codes = codes, aliases = aliases, pictureAt = picturePhoto.lastModified()) }
        }
        NowWidget.refresh(context)
    }

    /** When you last saved a backup file, or 0. */
    var backedUpAt: Long
        get() = prefs.getLong(K_BACKED_UP, 0)
        set(v) = prefs.edit().putLong(K_BACKED_UP, v).apply()

    /** Takes the picked image as Home's picture: scaled to at most 1600 px and saved as a JPEG. */
    suspend fun setPicturePhoto(uri: android.net.Uri): Boolean = withContext(Dispatchers.IO) {
        val ok = runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
            val raw = context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching false
            val scaled = me.larpvit.scan.Render.fit(raw, 1600)
            picturePhoto.parentFile?.mkdirs()
            picturePhoto.outputStream().use { scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
            scaled.recycle()
            true
        }.getOrDefault(false)
        if (ok) {
            updateLook { it.copy(photo = true, focus = 0.5f) }
            _state.update { it.copy(pictureAt = picturePhoto.lastModified()) }
        }
        ok
    }

    fun removePicturePhoto() {
        picturePhoto.delete()
        updateLook { it.copy(photo = false) }
        _state.update { it.copy(pictureAt = 0) }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    /**
     * Runs [block] for something you opened or tapped (a download, a course page, an
     * upload): after any sync in progress, on the saved session, signing in again once if
     * it expired (unless [retry] is false, for steps that can't be repeated on a new session).
     */
    suspend fun <T> onVtop(retry: Boolean = true, block: (VtopClient) -> T): T = withContext(Dispatchers.IO) {
        demoClient?.let { c -> return@withContext lock.withLock { block(c) } }
        lock.withLock {
            val creds = credentials() ?: throw SessionExpired()
            val wasBusy = _state.value.busy
            try {
                (if (retry) withSession(creds) { block(client) } else block(client)).also { saveSession() }
            } finally {
                // A sign-in on the way shows its steps up top; put the bar back as it was.
                if (wasBusy == null) _state.update { it.copy(busy = null) }
            }
        }
    }

    /** The home page feeds now (pull to refresh on events, say), not waiting for the daily turn. */
    suspend fun refreshFeeds() {
        val now = System.currentTimeMillis()
        val f = onVtop { c ->
            HomeFeeds(
                remarks = c.remarks(), remarksAt = now,
                feedback = c.feedbackStatus(), events = c.events(), proctorNote = c.proctorNote(),
                registration = c.registrationSchedule(), dailyAt = now,
            )
        }
        updateSnapshot {
            it.copy(
                feeds = f.copy(
                    classGroups = it.feeds.classGroups, circulars = it.feeds.circulars, projects = it.feeds.projects, windows = it.feeds.windows,
                    watchAt = it.feeds.watchAt, assignmentSig = it.feeds.assignmentSig, assignmentsAt = it.feeds.assignmentsAt,
                    timetableAt = it.feeds.timetableAt, gradesAt = it.feeds.gradesAt,
                ),
            )
        }
        scheduleRegistrationReminders(f)
    }

    /** Circulars, faculty projects and what's open, now: opening one of those screens for the first time, or a pull. */
    suspend fun refreshWatched() {
        val (circulars, projects, windows) = onVtop { c ->
            var firstFailure: VtopException? = null
            fun <T> read(block: () -> T): T? = try {
                block()
            } catch (e: SessionExpired) {
                throw e
            } catch (e: BadCredentials) {
                throw e
            } catch (e: VtopException) {
                if (firstFailure == null) firstFailure = e
                null
            }
            val circulars = read { c.circulars() }
            val projects = read { c.facultyProjects() }
            val windows = read { c.openWindows() }
            // All three failing is the old error, not a quiet refresh that keeps stale lists.
            // A failed one alone is null, so withWatched keeps its last good list, as in sync.
            if (circulars == null && projects == null && windows == null) firstFailure?.let { throw it }
            Triple(circulars, projects, windows)
        }
        val now = System.currentTimeMillis()
        updateSnapshot { it.copy(feeds = it.feeds.withWatched(circulars, projects, windows, now)) }
    }

    /** Night slips and leave, now (after applying, say). */
    suspend fun refreshHostel() {
        val h = onVtop { c -> c.hostelRequests() }
        updateSnapshot { it.copy(hostel = h, hostelAt = System.currentTimeMillis()) }
    }

    private fun updateSnapshot(change: (Snapshot) -> Snapshot) {
        _state.update { s -> s.copy(snapshot = s.snapshot?.let(change)) }
        _state.value.snapshot?.let { prefs.edit().putString(K_CACHE, Vault.encrypt(it.toJson())).apply() }
        NowWidget.refresh(context)
    }

    /** What to tell you about a failure, in plain words. */
    fun explain(e: Throwable): String = if (e is Exception) message(e) else "Something went wrong."

    /** One course's assignments after an upload or a cancelled one. */
    fun updateAssignments(classId: String, items: List<me.larpvit.vtop.Assignment>) {
        if (items.isEmpty()) return
        _state.update { s ->
            val snap = s.snapshot ?: return@update s
            s.copy(snapshot = snap.copy(assignments = snap.assignments.map { if (it.classId == classId) it.copy(items = items) else it }))
        }
        _state.value.snapshot?.let { prefs.edit().putString(K_CACHE, Vault.encrypt(it.toJson())).apply() }
        NowWidget.refresh(context)
    }

    /** The calendar's class group: [id] by hand, or null to go back to detecting it from attendance. */
    fun setCalendarGroup(id: String?) {
        val sem = _state.value.snapshot?.semester?.id ?: return
        prefs.edit().apply {
            if (id == null) remove(K_CAL_MANUAL + sem) else putString(K_CAL_MANUAL + sem, id)
            remove(K_CAL_GROUP + sem)
        }.apply()
        _state.update { s -> s.copy(snapshot = s.snapshot?.copy(calendarAt = 0)) }
        sync()
    }

    /** The group chosen by hand for this semester, or null when it's detected. */
    fun manualCalendarGroup(): String? = _state.value.snapshot?.semester?.id?.let { prefs.getString(K_CAL_MANUAL + it, null) }

    fun addReminder(title: String, date: java.time.LocalDate) =
        saveReminders(_state.value.reminders + Reminder(System.currentTimeMillis(), title.trim(), date))

    fun removeReminder(id: Long) = saveReminders(_state.value.reminders.filterNot { it.id == id })

    /** Marks a day VTOP has you absent for as attended (or on duty); again with the same day unmarks it. */
    fun toggleCorrection(course: String, date: String, slot: String, onDuty: Boolean) {
        val now = _state.value.corrections
        val id = "$course|$date|$slot"
        val next = if (now.any { it.id == id }) now.filterNot { it.id == id } else now + Correction(course, date, slot, onDuty, System.currentTimeMillis())
        prefs.edit().putString(K_CORRECTIONS, Vault.encrypt(correctionsToJson(next))).apply()
        _state.update { it.copy(corrections = next) }
    }

    fun revisionActions(term: String): Map<String, String> {
        val text = prefs.getString("revision.$term", null)?.let(Vault::decrypt) ?: return emptyMap()
        val obj = org.json.JSONObject(text)
        return obj.keys().asSequence().associateWith { obj.getString(it) }
    }

    fun saveRevisionActions(term: String, actions: Map<String, String>) {
        prefs.edit().putString("revision.$term", Vault.encrypt(org.json.JSONObject(actions).toString())).apply()
    }

    /** Adds the week in [code] (a QR code or a pasted message); false if there's no week in it. */
    fun addFriend(code: String, replaceId: Long? = null): Boolean {
        val (name, classes) = WeekCode.decode(code) ?: return false
        if (classes.isEmpty() || classes.any { me.larpvit.vtop.SlotTimes.meetings(it.slot).isEmpty() }) return false
        val now = _state.value.friends
        val old = now.find { it.id == replaceId }
        if (replaceId != null && old == null) return false
        val stamp = System.currentTimeMillis()
        val id = old?.id ?: maxOf(stamp, (now.maxOfOrNull { it.id } ?: 0L) + 1)
        val base = old?.name ?: name
        var label = base
        var i = 2
        while (label.equals("You", true) || now.any { it.id != id && it.name.equals(label, true) }) label = "$base ${i++}"
        saveFriends(now.filterNot { it.id == id } + Friend(id, label, classes, old?.groups.orEmpty(), stamp, name.endsWith(" · plan")))
        return true
    }

    fun renameFriend(id: Long, name: String): Boolean {
        val now = _state.value.friends
        if (name.isBlank() || name.equals("You", true) || now.any { it.id != id && it.name.equals(name, true) }) return false
        saveFriends(now.map { if (it.id == id) it.copy(name = name) else it })
        return true
    }

    fun saveGroup(group: String, ids: List<Long>) = saveFriends(_state.value.friends.map {
        it.copy(groups = if (it.id in ids) it.groups + group else it.groups - group)
    })

    fun removeFriend(id: Long) = saveFriends(_state.value.friends.filterNot { it.id == id })

    private fun saveFriends(list: List<Friend>) {
        prefs.edit().putString(K_FRIENDS, Vault.encrypt(friendsToJson(list))).apply()
        _state.update { it.copy(friends = list) }
    }

    fun setShareName(name: String) {
        prefs.edit().putString(K_SHARE_NAME, Vault.encrypt(name)).apply()
        _state.update { it.copy(shareName = name) }
    }

    /** Keeps [picks] under [name]; the same name again replaces the old one. */
    fun savePlan(name: String, semester: String, picks: List<PlanPick>) {
        val label = name.trim().ifEmpty { "Plan" }.take(40)
        val next = _state.value.savedPlans.filterNot { it.name.equals(label, ignoreCase = true) } +
            SavedPlan(System.currentTimeMillis(), label, semester, picks)
        saveSavedPlans(next)
    }

    fun deleteSavedPlan(id: Long) = saveSavedPlans(_state.value.savedPlans.filterNot { it.id == id })

    private fun saveSavedPlans(list: List<SavedPlan>) {
        prefs.edit().putString(K_SAVED_PLANS, Vault.encrypt(savedPlansToJson(list))).apply()
        _state.update { it.copy(savedPlans = list) }
    }

    fun setSmart(s: SmartSetup) {
        prefs.edit().putString(K_SMART, Vault.encrypt(smartToJson(s))).apply()
        _state.update { it.copy(smart = s) }
    }

    /** Each course's allotted classes as read this session (code → classes), so the planner asks VTOP once. */
    val allocated = java.util.concurrent.ConcurrentHashMap<String, List<PlanPick>>()

    /** [code]'s allotted classes: from this session's copy, or from VTOP. */
    suspend fun allottedClasses(code: String, title: String): List<PlanPick> =
        allocated[code] ?: allocationOptions(onVtop { c -> c.allocationClasses(code) }, code, title).also { allocated[code] = it }

    fun setPlan(semester: String, picks: List<PlanPick>) {
        prefs.edit().putString(K_PLAN, Vault.encrypt(planToJson(semester, picks))).apply()
        _state.update { it.copy(plan = semester to picks) }
    }

    private fun saveReminders(list: List<Reminder>) {
        val sorted = list.sortedBy { it.date }
        prefs.edit().putString(K_REMINDERS, Vault.encrypt(sorted.toJson())).apply()
        _state.update { it.copy(reminders = sorted) }
        NowWidget.refresh(context)
    }

    fun setBackground(on: Boolean) {
        prefs.edit().putBoolean(K_BACKGROUND, on).apply()
        _state.update { it.copy(background = on) }
        BackgroundSync.apply(context, on && _state.value.signedIn)
    }

    fun setAlertPrefs(p: AlertPrefs) {
        prefs.edit().putString(K_ALERT_PREFS, p.toJson()).apply()
        _state.update { it.copy(alertPrefs = p) }
    }

    fun setAlerts(on: Boolean) {
        prefs.edit().putBoolean(K_ALERTS, on).apply()
        _state.update { it.copy(alerts = on) }
    }

    /** Whether the app has already asked for notification permission (it asks once). */
    var askedForNotifications: Boolean
        get() = prefs.getBoolean(K_ASKED, false)
        set(v) = prefs.edit().putBoolean(K_ASKED, v).apply()

    /** The welcome page (look and mascot) was seen once; after that, signing in goes straight to the form. */
    var welcomed: Boolean
        get() = prefs.getBoolean(K_WELCOMED, false)
        set(v) = prefs.edit().putBoolean(K_WELCOMED, v).apply()

    /** The setup after the first sync is done. Anyone who used larpVIT before it existed counts as done. */
    var setupDone: Boolean
        get() = prefs.getBoolean(K_SETUP, askedForNotifications)
        set(v) = prefs.edit().putBoolean(K_SETUP, v).apply()

    /**
     * A sync for the background worker: waits for any sync already running, then runs one.
     * Returns the snapshot before it, the one after, and the failure if there was one.
     */
    suspend fun syncForBackground(): Triple<Snapshot?, Snapshot?, Exception?> = lock.withLock {
        if (!_state.value.signedIn) return@withLock Triple(null, null, null)
        val before = _state.value.snapshot
        val error = syncLocked(everything = false)
        val time = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("EEE h:mm a", java.util.Locale.ENGLISH))
        val result = "$time · " + if (error == null) "ok" else message(error).substringBefore('.').lowercase()
        prefs.edit().putString(K_LAST_BG, result).apply()
        _state.update { it.copy(lastBackground = result) }
        Triple(before, _state.value.snapshot, error)
    }

    fun setDumpPages(on: Boolean) {
        prefs.edit().putBoolean(K_DUMP, on).apply()
        if (!on) dumpDir().deleteRecursively()
        _state.update { it.copy(dumpPages = on) }
    }

    /**
     * Logs out of VTOP, then forgets everything: credentials, session, cache, dumps, key.
     * Only the look survives (ink pair and mascot); neither says anything about you.
     */
    fun signOut() {
        scope.launch {
            lock.withLock {
                runCatching { client.logout() }
                client.clearSession()
                // Leaving the sample data, if that's what this was.
                File(context.filesDir, "demo").delete()
                demoClient = null
                moodle?.clear()
                moodle = null
                val look = prefs.getString(K_LOOK, null)
                val mascot = prefs.getString(K_MASCOT, "").orEmpty()
                val theme = prefs.getInt(K_THEME, 0)
                val where = _state.value.campus
                prefs.edit().clear().putString(K_LOOK, look).putString(K_MASCOT, mascot).putInt(K_THEME, theme).putString(K_CAMPUS, where.id)
                    .putBoolean(K_WELCOMED, true).apply()
                Notifier.forget(context)
                PhoneCalendar.turnOff(context)
                me.larpvit.sync.Reminders.cancelAll(context)
                dumpDir().deleteRecursively()
                me.larpvit.ui.clearFacultyCards()
                files.wipe()
                campus.wipe()
                materials.wipe()
                scanner.close()
                Vault.deleteKey()
                BackgroundSync.apply(context, false)
                _state.value = UiState(campus = where, look = Look.fromJson(look), mascot = mascot, theme = theme, pictureAt = picturePhoto.lastModified())
                NowWidget.refresh(context)
            }
        }
    }

    // ---- sync ----------------------------------------------------------------------

    /**
     * Returns the failure, or null when the sync went through. With [everything] off (opening
     * the app, background sync) what rarely changes is only read every few hours; a pull to
     * refresh reads it all.
     */
    private suspend fun syncLocked(everything: Boolean = true): Exception? {
        val creds = credentials() ?: return null
        client.timings.clear()
        _state.update { it.copy(busy = "Syncing", error = null) }
        try {
            // VTOP has long since dropped a session this idle, so don't spend a request finding out.
            if (System.currentTimeMillis() - prefs.getLong(K_SESSION_AT, 0) > 60 * 60_000L) {
                relogin(creds)
                saveSession()
            }
            var semesters = withSession(creds) {
                _state.update { it.copy(busy = "Reading semesters") }
                client.semesters()
            }
            if (semesters.isEmpty()) {
                // A half-dead session (e.g. one cut off mid-request when the phone froze the app)
                // can get a page without the list instead of a login page. Start fresh once.
                Log.i(TAG, "no semesters on the saved session; signing in again")
                relogin(creds)
                saveSession()
                semesters = client.semesters()
            }
            if (semesters.isEmpty()) throw UnexpectedPage("VTOP didn't list any semesters.")
            _state.update { it.copy(busy = "Fetching attendance") }
            // Your current semester, worked out about once a day, even with another one pinned.
            val read = mutableMapOf<String, List<me.larpvit.vtop.AttendanceRow>>()
            val current = semesters.firstOrNull { it.id == currentSemesterId() }
                ?: currentSemester(semesters) { s -> withSession(creds) { client.attendance(s.id) }.also { read[s.id] = it } }
                    .also { prefs.edit().putString(K_CUR_SEM, it.id).putLong(K_CUR_SEM_AT, System.currentTimeMillis()).apply() }
            val pinned = prefs.getString(K_SEMESTER, null)
            if (pinned == current.id) prefs.edit().remove(K_SEMESTER).apply()
            val semester = semesters.firstOrNull { it.id == pinned } ?: current
            val found = read[semester.id]
            val old = _state.value.snapshot?.takeIf { it.semester.id == semester.id }

            // Attendance first, and shown as soon as it lands.
            val attendance = found ?: withSession(creds) { client.attendance(semester.id) }
            dump("attendance", creds.first)
            val partial = Snapshot(
                semester, semesters, attendance, old?.timetable.orEmpty(),
                old?.syncedAt ?: 0L,
                Snapshot.diff(old, attendance).ifEmpty { old?.changes.orEmpty() },
                marks = old?.marks.orEmpty(),
                exams = old?.exams.orEmpty(),
                slotGrid = old?.slotGrid ?: _state.value.snapshot?.slotGrid.orEmpty(),
                grades = _state.value.snapshot?.grades,
                assignments = old?.assignments.orEmpty(),
                history = old?.history.orEmpty(),
                profile = _state.value.snapshot?.profile,
                profileAt = _state.value.snapshot?.profileAt ?: 0,
                hostel = _state.value.snapshot?.hostel,
                hostelAt = _state.value.snapshot?.hostelAt ?: 0,
                calendar = old?.calendar,
                calendarAt = old?.calendarAt ?: 0,
                faculty = old?.faculty.orEmpty(),
                facultyAt = old?.facultyAt ?: 0,
                facultyTriedAt = old?.facultyTriedAt ?: 0,
                pendingHistory = old?.pendingHistory.orEmpty(),
                feeds = _state.value.snapshot?.feeds ?: HomeFeeds(),
                moodle = _state.value.snapshot?.moodle.orEmpty(),
                moodleAt = _state.value.snapshot?.moodleAt ?: 0,
            )
            val timetableFresh = !everything && old != null && old.timetable.isNotEmpty() &&
                System.currentTimeMillis() - partial.feeds.timetableAt < CoolFor
            var full = if (timetableFresh) {
                partial
            } else {
                _state.update { it.copy(busy = "Fetching timetable") }
                val (timetable, grid) = withSession(creds) { client.timetableWithGrid(semester.id) }
                dump("timetable", creds.first)
                partial.copy(timetable = timetable, slotGrid = grid.ifBlank { partial.slotGrid }, feeds = partial.feeds.copy(timetableAt = System.currentTimeMillis()))
            }
            _state.update { it.copy(snapshot = full) }

            // Day-by-day history, only for courses whose count moved (or that have none yet):
            // usually a request or two instead of one per course.
            val before = old?.attendance.orEmpty().associateBy { it.key }
            val history = old?.history.orEmpty().filterKeys { k -> attendance.any { it.key == k } }.toMutableMap()
            val stale = attendance.filter { row ->
                val prev = before[row.key]
                row.detail.usable && (row.key in full.pendingHistory || row.key !in history || prev == null || prev.attended != row.attended || prev.total != row.total)
            }
            val pending = mutableSetOf<String>()
            stale.forEachIndexed { i, row ->
                section("Attendance history ${i + 1}/${stale.size}", "history", creds, full) { client.attendanceDetail(row, semester.id) }
                    ?.let { history[row.key] = it } ?: run { pending += row.key }
            }
            full = full.copy(history = history, pendingHistory = pending)

            // Academics: each section on its own, so one odd page keeps its old data
            // instead of failing the sync. Session expiry still re-logs in (withSession).
            full = section("Fetching marks", "marks", creds, full) { client.marks(semester.id) }
                ?.let { full.copy(marks = it) } ?: full.copy(marks = old?.marks.orEmpty())
            full = section("Fetching exams", "exams", creds, full) { client.exams(semester.id) }
                ?.let { full.copy(exams = it) } ?: full.copy(exams = old?.exams.orEmpty())
            // One request says whether anything moved; only then one more per course. Every few hours
            // regardless, since marks and files on assignments past their date don't show in that list.
            val signature = section("Checking assignments", "upcoming", creds, full) { client.assignmentsSignature() }
            val settled = signature != null && old != null && old.semester.id == semester.id && old.assignments.isNotEmpty() &&
                signature == old.feeds.assignmentSig && System.currentTimeMillis() - old.feeds.assignmentsAt < 6 * 3_600_000L
            if (settled) {
                full = full.copy(assignments = old!!.assignments, feeds = full.feeds.copy(assignmentSig = old.feeds.assignmentSig, assignmentsAt = old.feeds.assignmentsAt))
            } else {
                val read = section("Fetching assignments", "assignments", creds, full) { client.assignments(semester.id) }
                full = full.copy(
                    assignments = read ?: old?.assignments.orEmpty(),
                    feeds = if (read != null && signature != null) full.feeds.copy(assignmentSig = signature, assignmentsAt = System.currentTimeMillis()) else full.feeds,
                )
            }
            // Grade history spans semesters, so keep it even when the semester changed.
            val knownGrades = _state.value.snapshot?.grades
            full = if (!everything && knownGrades != null && System.currentTimeMillis() - full.feeds.gradesAt < CoolFor) {
                full.copy(grades = knownGrades)
            } else {
                section("Fetching grades", "grades", creds, full) { client.gradeHistory() }
                    ?.let { full.copy(grades = it, feeds = full.feeds.copy(gradesAt = System.currentTimeMillis())) }
                    ?: full.copy(grades = knownGrades)
            }
            // Cool data: profile at most daily, hostel requests every few hours (hostellers only).
            val now = System.currentTimeMillis()
            if (full.profile == null || now - full.profileAt > 24 * 3_600_000L) {
                section("Fetching profile", "profile", creds, full) { client.profile() }?.let { p ->
                    full = full.copy(profile = p, profileAt = now)
                    // First time only: dress the mascot by VTOP's gender until you pick one yourself.
                    if (prefs.getString(K_MASCOT, null) == null && p.gender.equals("female", ignoreCase = true)) {
                        setMascot(me.larpvit.ui.Mascot.Default.copy(hair = 3).encode())
                    }
                }
            }
            if (full.profile?.hostel != null && now - full.hostelAt > 3 * 3_600_000L) {
                section("Fetching hostel requests", "hostel", creds, full) { client.hostelRequests() }
                    ?.let { full = full.copy(hostel = it, hostelAt = now) }
            }

            // VTOP's home page: attendance remarks (debarment) every sync, one request; the
            // pending feedback, club events, proctor's note and registration window about daily.
            var feeds = full.feeds
            section("Reading attendance remarks", "remarks", creds, full) { client.remarks() }
                ?.let { feeds = feeds.copy(remarks = it, remarksAt = now) }
            if (now - feeds.dailyAt > 20 * 3_600_000L) {
                val feedback = section("Reading feedback status", "feedback", creds, full) { client.feedbackStatus() }
                val events = section("Reading club events", "events", creds, full) { client.events() }
                val note = section("Reading the proctor's note", "proctor", creds, full) { listOfNotNull(client.proctorNote()) }
                val registration = section("Reading the registration schedule", "registration", creds, full) { client.registrationSchedule() }
                feeds = feeds.copy(
                    feedback = feedback ?: feeds.feedback,
                    events = events ?: feeds.events,
                    proctorNote = if (note != null) note.firstOrNull() else feeds.proctorNote,
                    registration = registration ?: feeds.registration,
                    dailyAt = if (listOf(feedback, events, note, registration).all { it != null }) now else feeds.dailyAt,
                )
            }
            // Circulars, faculty projects and what's open for registration: daily, for the alerts.
            if (now - feeds.watchAt > 20 * 3_600_000L) {
                val circulars = section("Reading circulars", "circulars", creds, full) { client.circulars() }
                val projects = section("Reading faculty projects", "projects", creds, full) { client.facultyProjects() }
                val windows = section("Checking what's open on VTOP", "windows", creds, full) { client.openWindows() }
                feeds = feeds.withWatched(circulars, projects, windows, now)
            }
            full = full.copy(feeds = feeds)
            // Moodle's deadlines, when you've signed in to it: its own sign-in, and a failure keeps the last list.
            if (everything || now - full.moodleAt > 30 * 60_000L) {
                runCatching { readMoodle() }.onSuccess { list -> if (list != null) full = full.copy(moodle = list, moodleAt = now) }
                    .onFailure { Log.i(TAG, "moodle: ${it.javaClass.simpleName}") }
            }
            scheduleRegistrationReminders(feeds)

            // The academic calendar from VTOP, for your class group (freshers' Saturdays differ),
            // every few days; if VTOP's fails, the last one read stays.
            if (full.calendar?.semesterId != semester.id || full.calendar?.group.isNullOrEmpty() || now - full.calendarAt > 3 * 24 * 3_600_000L) {
                _state.update { it.copy(snapshot = full, busy = "Fetching calendar") }
                val cal = section("Fetching calendar", "calendar", creds, full) { vtopCalendar(semester.id, full) }
                cal?.let { full = full.copy(calendar = it, calendarAt = now) }
                if (groupsSeen.isNotEmpty()) full = full.copy(feeds = full.feeds.copy(classGroups = groupsSeen))
            }
            if (full.timetable.isNotEmpty() && facultyRefreshDue(full.facultyAt, full.facultyTriedAt, now)) {
                // Each of your teachers through VTOP's own faculty search: the hit whose name
                // matches (or the only hit), then its card. A search that ran but found no
                // card is an empty list here, while a failed search is null, so the attempt
                // stamp below only lands when every search actually ran. One unfindable
                // teacher then waits for the weekly refresh instead of making every sync
                // search everyone again; a search that failed still retries next sync.
                val names = full.timetable.map { it.faculty }.filter { facultyKey(it).length >= 3 }.distinctBy { facultyKey(it) }.take(128)
                val searched = names.mapIndexed { i, name ->
                    section("Faculty ${i + 1}/${names.size}", "faculty", creds, full) {
                        val hits = client.searchFaculty(facultyKey(name))
                        val hit = hits.singleOrNull { facultyKey(it.name) == facultyKey(name) } ?: hits.singleOrNull()
                        listOfNotNull(hit?.let { client.faculty(it.empId) })
                    }
                }
                val cards = searched.filterNotNull().flatten()
                full = full.copy(
                    faculty = pruneFacultyCards(cards, full.faculty, full.timetable.map { it.faculty }),
                    facultyAt = if (cards.size == names.size) now else full.facultyAt,
                    facultyTriedAt = if (searched.all { it != null }) now else full.facultyTriedAt,
                )
            }

            // Since you last looked: new marks first, then attendance moves; else keep the last list.
            val changes = scheduleChanges(old, full) + Snapshot.marksDiff(old?.marks, full.marks) + Snapshot.diff(old, attendance)
            full = full.copy(syncedAt = System.currentTimeMillis(), changes = changes.ifEmpty { old?.changes.orEmpty() })
            prefs.edit().putString(K_CACHE, Vault.encrypt(full.toJson())).apply()
            saveSession()
            Log.i(TAG, "sync ok: " + client.timings.joinToString { "${it.first}=${it.second}ms" })
            _state.update { it.copy(snapshot = full, busy = null, timings = client.timings.toList()) }
            NowWidget.refresh(context)
            // Your classes in the phone's calendar, when that's on: rewritten from now with the latest timetable and calendar.
            PhoneCalendar.refresh(context, full.withAliases(_state.value.aliases).classEvents(java.time.LocalDate.now()), _state.value.look.inks(false).a.toArgb())
            return null
        } catch (e: Exception) {
            Log.w(TAG, "sync failed: ${e.javaClass.simpleName}")
            _state.update { it.copy(busy = null, error = message(e), timings = client.timings.toList()) }
            return e
        }
    }

    /** One optional section of the sync: shows [label], returns null if it failed for any reason but auth. */
    private suspend fun <T> section(
        label: String,
        dumpName: String,
        creds: Pair<String, String>,
        shown: Snapshot,
        block: () -> T,
    ): T? {
        _state.update { it.copy(snapshot = shown, busy = label) }
        return try {
            withSession(creds, block).also { dump(dumpName, creds.first) }
        } catch (e: BadCredentials) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$dumpName failed: ${e.javaClass.simpleName}")
            null
        }
    }

    /** Runs [block] on the saved session; if VTOP says it expired, signs in again once. */
    private suspend fun <T> withSession(creds: Pair<String, String>, block: () -> T): T {
        if (client.session != null) {
            try {
                return block()
            } catch (_: SessionExpired) {
            }
        }
        relogin(creds)
        saveSession()
        return block()
    }

    private fun showLoginProgress(p: VtopClient.Progress) {
        val text = when (p) {
            VtopClient.Progress.Connecting -> "Connecting to VTOP"
            is VtopClient.Progress.Captcha -> if (p.attempt == 1) "Solving captcha" else "Solving captcha · try ${p.attempt}"
            VtopClient.Progress.Verifying -> "Signing in"
            is VtopClient.Progress.Dodging -> "Google captcha, retrying · ${p.attempt}/${p.of}"
        }
        _state.update { it.copy(busy = text) }
    }

    /**
     * VTOP's calendar for the student's class group. VTOP doesn't say which group you're in,
     * but your attendance does: a Saturday class listed as "THU" only fits a group whose
     * calendar has that Saturday on Thursday's order. Candidates are tried in order, fetching
     * only the months with such evidence, and the first that fits every class wins; the choice
     * is kept per semester. With no evidence yet, General is used and checked again later.
     */
    private fun vtopCalendar(semesterId: String, shown: Snapshot): AcademicCalendar? {
        val groups = client.classGroups(semesterId)
        groupsSeen = groups
        if (groups.isEmpty()) return null
        val names = groups.associate { it.id to it.name }
        // A group picked by hand in Account wins over the detected one.
        val saved = prefs.getString(K_CAL_MANUAL + semesterId, null)?.takeIf { it in names }
            ?: prefs.getString(K_CAL_GROUP + semesterId, null)?.takeIf { it in names }
        val chosen = saved ?: run {
            val evidence = shown.observedDayOrders().filter { (d, order) -> d.dayOfWeek.value != order }
            val candidates = listOf("ALL", "ALL03", "ALL04", "ALL10", "ALL02", "ALL09", "ALL06").filter { it in names }
            if (evidence.isEmpty()) return@run null
            val months = evidence.keys.map { it.format(java.time.format.DateTimeFormatter.ofPattern("MMM-yyyy", java.util.Locale.ENGLISH)).uppercase() }.toSet()
            candidates.firstOrNull { id ->
                val cal = AcademicCalendar.fromVtop(semesterId, names.getValue(id), client.calendar(semesterId, id, months))
                evidence.all { (d, order) -> cal.timetableDay(d) == order }
            }?.also { prefs.edit().putString(K_CAL_GROUP + semesterId, it).apply() }
        } ?: "ALL".takeIf { it in names } ?: groups.first().id
        val cells = client.calendar(semesterId, chosen)
        return if (cells.isEmpty()) null else AcademicCalendar.fromVtop(semesterId, names[chosen].orEmpty(), cells)
    }

    /** The class groups the last calendar fetch saw, for choosing one by hand. */
    private var groupsSeen: List<me.larpvit.vtop.ClassGroup> = emptyList()

    /**
     * A local reminder 30 minutes before each registration window opens. No network:
     * WorkManager just posts the notification at that time.
     */
    private fun scheduleRegistrationReminders(feeds: HomeFeeds) {
        if (!_state.value.alerts) return
        val now = java.time.LocalDateTime.now()
        feeds.registration.forEach { w ->
            val start = w.start ?: return@forEach
            if (start.isAfter(now)) me.larpvit.sync.Reminders.registration(context, w)
        }
    }

    /** The current semester found within the last day; null to look again. */
    private fun currentSemesterId(): String? {
        val at = prefs.getLong(K_CUR_SEM_AT, 0)
        return if (System.currentTimeMillis() - at < 24 * 3_600_000L) prefs.getString(K_CUR_SEM, null) else null
    }

    private fun saveSession() {
        client.exportSession()?.let { prefs.edit().putString(K_SESSION, Vault.encrypt(it)).putLong(K_SESSION_AT, System.currentTimeMillis()).apply() }
    }

    // ---- Moodle ------------------------------------------------------------------------

    @Volatile private var moodle: me.larpvit.vtop.MoodleClient? = null

    /** The campus Moodle's client, its session restored; null where larpVIT knows no Moodle. */
    private fun moodleClient(): me.larpvit.vtop.MoodleClient? {
        val base = _state.value.campus.moodle ?: return null
        moodle?.let { return it }
        return me.larpvit.vtop.MoodleClient(base).also { c ->
            prefs.getString(K_MOODLE_SESSION, null)?.let(Vault::decrypt)?.let(c::restoreSession)
            moodle = c
        }
    }

    private fun moodleCredentials(): Pair<String, String>? {
        val plain = prefs.getString(K_MOODLE_CREDS, null)?.let(Vault::decrypt) ?: return null
        val i = plain.indexOf('\n')
        return if (i <= 0) null else plain.substring(0, i) to plain.substring(i + 1)
    }

    /** Due from a week ago (overdue, still open) to two months on; signs in again once if Moodle dropped the session. Null when not signed in. Blocking. */
    private fun readMoodle(): List<me.larpvit.vtop.MoodleDeadline>? {
        val creds = moodleCredentials() ?: return null
        val c = moodleClient() ?: return null
        val now = System.currentTimeMillis() / 1000
        fun read() = c.deadlines(now - 7 * 86_400, now + 60 * 86_400)
        val list = try {
            if (c.sesskey == null) c.login(creds.first, creds.second)
            read()
        } catch (e: me.larpvit.vtop.MoodleSignedOut) {
            c.login(creds.first, creds.second)
            read()
        }
        c.exportSession()?.let { prefs.edit().putString(K_MOODLE_SESSION, Vault.encrypt(it)).apply() }
        return list
    }

    /** Signs in to the campus Moodle and reads what's due; the error to show, or null. */
    suspend fun moodleSignIn(username: String, password: String): String? = withContext(Dispatchers.IO) {
        val c = moodleClient() ?: return@withContext "larpVIT doesn't know your campus's Moodle."
        try {
            c.login(username, password)
            prefs.edit().putString(K_MOODLE_CREDS, Vault.encrypt(username.trim() + "\n" + password)).apply()
            _state.update { it.copy(moodleSignedIn = true) }
            moodleRefresh()
        } catch (e: me.larpvit.vtop.MoodleLoginFailed) {
            e.message
        } catch (e: Exception) {
            Log.i(TAG, "moodle sign-in: ${e.javaClass.simpleName}")
            "Couldn't reach Moodle. Check your connection and try again."
        }
    }

    /** Reads Moodle's deadlines now; the error to show, or null. */
    suspend fun moodleRefresh(): String? = withContext(Dispatchers.IO) {
        try {
            val list = readMoodle() ?: return@withContext null
            updateSnapshot { it.copy(moodle = list, moodleAt = System.currentTimeMillis()) }
            null
        } catch (e: me.larpvit.vtop.MoodleLoginFailed) {
            "Moodle no longer takes your saved password. Sign out of Moodle here and in again."
        } catch (e: Exception) {
            Log.i(TAG, "moodle: ${e.javaClass.simpleName}")
            "Couldn't reach Moodle. Check your connection and try again."
        }
    }

    /** Forgets the Moodle username, password, session and deadlines. */
    fun moodleSignOut() {
        moodle?.clear()
        moodle = null
        prefs.edit().remove(K_MOODLE_CREDS).remove(K_MOODLE_SESSION).apply()
        _state.update { it.copy(moodleSignedIn = false) }
        updateSnapshot { it.copy(moodle = emptyList(), moodleAt = 0) }
    }

    private fun credentials(): Pair<String, String>? {
        val plain = prefs.getString(K_CREDS, null)?.let(Vault::decrypt) ?: return null
        val i = plain.indexOf('\n')
        return if (i <= 0) null else plain.substring(0, i) to plain.substring(i + 1)
    }

    // ---- debug dumps ---------------------------------------------------------------

    /** App-specific external storage, so a saved page can be pulled over USB (adb) to fix a parser. */
    private fun dumpDir() = File(context.cacheDir, "vtop-pages")

    /**
     * Opt-in (Account → "Save VTOP pages"): keeps the last raw page of each kind so a
     * parser can be fixed against the real markup. Username and CSRF tokens are
     * replaced before writing; the page may still show your name and courses.
     */
    /** [dump] for pages opened outside a sync (the upload form). */
    internal fun dumpLast(name: String) = _state.value.regNo?.let { dump(name, it) }

    private fun dump(name: String, regNo: String) {
        if (!_state.value.dumpPages) return
        runCatching {
            val scrubbed = client.diagnosticPage(regNo) ?: return
            dumpDir().mkdirs()
            File(dumpDir(), "$name.html").writeText(scrubbed)
        }
    }

    private fun message(e: Exception): String = when (e) {
        is BadCredentials -> "VTOP said the username or password is wrong."
        is LoginOtpRequired -> "VTOP emailed you a code to finish signing in. Type it in here."
        is RecaptchaRequired -> "VTOP kept asking for Google's \"I'm not a robot\" check instead of its usual " +
            "letter captcha, even after several retries. Only a person can tick that box; try again in a few minutes."
        is CaptchaFailed -> "Couldn't read VTOP's captcha after several tries. Try again."
        is Offline -> "Couldn't reach VTOP. Check your connection."
        is VtopException -> e.message ?: "VTOP returned something unexpected."
        else -> "Something went wrong (${e.javaClass.simpleName})."
    }

    companion object {
        private const val TAG = "larpVIT"
        private const val K_CREDS = "creds"
        private const val K_MOODLE_CREDS = "moodleCreds"
        private const val K_MOODLE_SESSION = "moodleSession"
        private const val K_SESSION = "session"
        private const val K_CACHE = "cache"
        private const val K_SEMESTER = "semesterPin"
        private const val K_SESSION_AT = "sessionAt"
        private const val K_OTP_WAIT = "otpWait"
        private const val CoolFor = 6 * 3_600_000L
        private const val K_LOOK = "look"
        private const val K_DUMP = "dump"
        private const val K_MASCOT = "mascot"
        private const val K_ALIASES = "aliases"
        private const val K_CODES = "codes"
        private const val K_CORRECTIONS = "corrections"
        private const val K_FRIENDS = "friends"
        private const val K_SHARE_NAME = "share_name"
        private const val K_PLAN = "timetable_plan"
        private const val K_SMART = "ffcs_smart"
        private const val K_SAVED_PLANS = "ffcs_saved"
        private const val K_BACKGROUND = "background"
        private const val K_ALERTS = "alerts"
        private const val K_ASKED = "askedNotifications"
        private const val K_WELCOMED = "welcomed"
        private const val K_SETUP = "setupDone"
        private const val K_LAST_BG = "lastBackground"
        private const val K_REMINDERS = "reminders"
        private const val K_THEME = "theme"
        private const val K_BACKED_UP = "backedUpAt"
        private const val K_LOCK = "appLock"
        private const val K_CAMPUS = "campus"
        private const val K_ALERT_PREFS = "alertPrefs"
        private const val K_CAL_GROUP = "calendarGroup:"
        private const val K_CAL_MANUAL = "calendarGroupManual:"
        private const val K_CUR_SEM = "currentSemesterHeld"
        private const val K_CUR_SEM_AT = "currentSemesterHeldAt"
    }
}

private object BitmapDecoder : ImageDecoder {
    override fun decode(bytes: ByteArray): Pixels? {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return Pixels(bmp.width, bmp.height, px).also { bmp.recycle() }
    }
}
