package me.larpvit.ui

import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import me.larpvit.design.Caption
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.larpvit.data.Repo
import me.larpvit.data.Snapshot
import me.larpvit.data.UiState
import me.larpvit.design.AccentBlock
import me.larpvit.design.Figure
import me.larpvit.design.IconBox
import me.larpvit.design.InkButton
import me.larpvit.design.LocalInks
import me.larpvit.design.Logo
import me.larpvit.design.Mono
import me.larpvit.design.NavItem
import me.larpvit.design.PrintingSheet
import me.larpvit.design.RisoIcon
import me.larpvit.design.RisoNavBar
import me.larpvit.design.RisoTheme
import me.larpvit.design.TitleBar
import me.larpvit.design.Words
import me.larpvit.design.rememberHaptics
import me.larpvit.design.rememberMotionEnabled
import kotlinx.coroutines.delay

/** The screen's side margin. */
internal val Gutter = 16.dp

/** Tab indexes, in nav order. */
internal object Tab {
    const val Today = 0
    const val Attendance = 1
    const val Study = 2
    const val Week = 3
    const val Campus = 4
}

internal val Tabs = listOf(
    NavItem("Today", RisoIcon.Today),
    NavItem("Attendance", RisoIcon.Attendance),
    NavItem("Study", RisoIcon.Academics),
    NavItem("Week", RisoIcon.Week),
    NavItem("Campus", RisoIcon.Campus),
)

/** Root: the welcome and sign-in until there are credentials, then the five tabs. */
@Composable
fun AppScreen(repo: Repo, locked: Boolean = false, onUnlock: () -> Unit = {}) {
    val state by repo.state.collectAsState()
    val dark = when (state.theme) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    // Bar icons follow the paper: dark icons on cream, light ones at night.
    val activity = LocalContext.current as? ComponentActivity
    LaunchedEffect(dark) {
        val bars = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT) else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        activity?.enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
    }
    val inks = state.look.inks(dark)
    // Where you are lives up here, so a change of look keeps you on the same screen.
    val tab = rememberSaveable { mutableIntStateOf(state.look.start) }
    val stack = rememberSaveable(saver = Route.StackSaver) { mutableStateListOf<Route>() }
    LaunchedEffect(state.signedIn) {
        if (!state.signedIn) {
            stack.clear()
            tab.intValue = state.look.start
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val scaled = remember(density, state.look.textScale) { androidx.compose.ui.unit.Density(density.density, density.fontScale * state.look.textScale) }
    CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides scaled) {
    RisoTheme(inks, lessMotion = state.look.lessMotion, haptics = state.look.haptics) {
        Box(Modifier.fillMaxSize().background(inks.paper)) {
            if (locked && state.signedIn) {
                LockScreen(onUnlock)
                return@Box
            }
            var welcome by rememberSaveable { mutableStateOf(!repo.welcomed) }
            Crossfade(if (state.signedIn) 0 else if (welcome) 1 else 2, label = "signedIn") { screen ->
                when (screen) {
                    0 -> Main(state, repo, tab, stack)
                    1 -> WelcomeScreen(state, repo) {
                        repo.welcomed = true
                        welcome = false
                    }
                    // The code prompt and the sample data read the repo from here.
                    else -> CompositionLocalProvider(LocalRepo provides repo) { SignInScreen(state, repo::signIn, onLook = { welcome = true }) }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Main(state: UiState, repo: Repo, tabState: MutableIntState, stack: SnapshotStateList<Route>) {
    var tab by tabState
    val nav = remember(stack) { Nav(stack) { tab = it } }
    val motion = rememberMotionEnabled()
    // Each tab keeps its scroll and segment state while a screen is on top of it.
    val holder = rememberSaveableStateHolder()
    // Once, after the first data is on screen: notifications, background sync, course names.
    var setup by rememberSaveable { mutableStateOf(!repo.setupDone) }

    // Snap the board or Add a point, from a tile or the launcher: once the data is here.
    val capture by Capture.pending.collectAsState()
    LaunchedEffect(capture, state.snapshot != null) {
        val kind = capture ?: return@LaunchedEffect
        val snapshot = state.snapshot ?: return@LaunchedEffect
        Capture.pending.value = null
        Capture.open(kind, snapshot, nav)
    }

    BackHandler(enabled = stack.isNotEmpty() || tab != state.look.start) {
        if (stack.isNotEmpty()) nav.back() else tab = state.look.start
    }

    // The tab bar floats over the screens; they scroll their last rows clear of it.
    val barSpace = me.larpvit.design.NavBarHeight + me.larpvit.design.NavBarGap +
        androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    CompositionLocalProvider(LocalNav provides nav, LocalRepo provides repo, me.larpvit.design.LocalNavBarSpace provides barSpace) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                AnimatedVisibility(state.error != null) {
                    ErrorBanner(state.error.orEmpty(), onRetry = repo::sync, onDismiss = repo::dismissError, Modifier.windowInsetsPadding(WindowInsets.statusBars))
                }
                Box(Modifier.weight(1f)) {
                    val snapshot = state.snapshot
                    if (snapshot == null) {
                        Box(Modifier.padding(bottom = barSpace)) { FirstSync(state.busy) }
                    } else {
                        SharedTransitionLayout {
                            AnimatedContent(
                                targetState = stack.lastOrNull(),
                                contentKey = { it?.id ?: "tabs" },
                                transitionSpec = {
                                    if (!motion) EnterTransition.None togetherWith ExitTransition.None
                                    else fadeIn(tween(200, delayMillis = 60)) togetherWith fadeOut(tween(90))
                                },
                                label = "route",
                            ) { route ->
                                CompositionLocalProvider(LocalShared provides this@SharedTransitionLayout, LocalAnimScope provides this) {
                                    if (route == null) {
                                        holder.SaveableStateProvider("tabs") { TabHost(tab, state, snapshot, repo, motion, holder) }
                                    } else {
                                        holder.SaveableStateProvider(route.id) {
                                            // The few screens with their own layout (no shared scroll) stop above the bar.
                                            val own = route is Route.ClassPage || route is Route.Floor || route is Route.PdfView || route == Route.Map
                                            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(bottom = if (own) barSpace else 0.dp)) { RouteHost(route) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (stack.isEmpty()) UpdateCard(Modifier.align(Alignment.BottomCenter).padding(bottom = barSpace))
                }
            }
            // The bar ticks on its own taps.
            RisoNavBar(
                Tabs, tab, { nav.tab(it) },
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 12.dp, end = 12.dp, bottom = me.larpvit.design.NavBarGap),
                inked = state.look.inkedBar,
                // A screen above the tabs isn't any tab: none stays up.
                down = stack.isNotEmpty(),
            )
            // The scanner covers everything, bars included, while it's open.
            ScannerHost()
            if (setup && state.snapshot != null) {
                BackHandler { }
                SetupScreen(state, repo) {
                    repo.setupDone = true
                    setup = false
                }
            }
        }
    }
}

/** The five tabs under one pull-to-sync, switching with a short slide. */
@Composable
private fun TabHost(tab: Int, state: UiState, snapshot: Snapshot, repo: Repo, motion: Boolean, holder: SaveableStateHolder) {
    // Only a sync you pulled for shows at the top; the others say so on Today's date line.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(state.busy) { if (state.busy == null) pulled = false }
    PullBox(pulled && state.busy != null, onRefresh = {
        pulled = true
        repo.sync()
    }, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                if (!motion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 460f)) { dir * it / 12 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(150)) { -dir * it / 16 } + fadeOut(tween(120)))
                }
            },
            label = "tab",
        ) { t ->
            holder.SaveableStateProvider("tab$t") {
                when (t) {
                    Tab.Today -> TodayScreen(state, snapshot)
                    Tab.Attendance -> AttendanceTab(snapshot)
                    Tab.Study -> AcademicsTab(snapshot)
                    Tab.Week -> WeekTab(snapshot)
                    else -> CampusTab(state, snapshot)
                }
            }
        }
    }
}

@Composable
private fun RouteHost(route: Route) = when (route) {
    is Route.Assignment -> AssignmentScreen(route)
    is Route.Course -> CourseScreen(route)
    is Route.SettingsPage -> SettingsPageScreen(route)
    Route.Search -> SearchScreen(route)
    Route.Messages -> MessagesScreen(route)
    Route.Spotlight -> SpotlightScreen(route)
    Route.Events -> EventsScreen(route)
    Route.People -> PeopleScreen(route)
    Route.Money -> MoneyScreen(route)
    Route.Gate -> GateScreen(route)
    Route.Curriculum -> CurriculumScreen(route)
    Route.SemesterGrades -> SemesterGradesScreen(route)
    Route.Hostel -> HostelScreen(route)
    Route.Downloads -> DownloadsScreen(route)
    Route.Settings -> YouScreen(route)
    Route.Notifications -> NotificationsScreen(route)
    Route.Bonafide -> BonafideScreen(route)
    Route.CourseFeedback -> CourseFeedbackScreen(route)
    Route.PaperSeeing -> PaperSeeingScreen(route)
    Route.Activities -> ActivitiesScreen(route)
    Route.Allocation -> AllocationScreen(route)
    Route.FfcsResult -> FfcsResultScreen(route)
    Route.Look -> LookScreen(route)
    Route.LeavePlanner -> LeavePlannerScreen(route)
    Route.EditHome -> EditHomeScreen(route)
    Route.CourseNames -> CourseNamesScreen(route)
    Route.Corrections -> CorrectionsScreen(route)
    Route.ExamBoard -> ExamBoardScreen(route)
    is Route.Overview -> CourseOverview(route)
    is Route.FriendWeek -> FriendsScreen(route)
    is Route.FreeGap -> FriendsScreen(route)
    Route.Friends -> FriendsScreen(route)
    Route.Planner -> PlannerScreen(route)
    Route.MessMenu -> MessMenuScreen(route)
    Route.FacultyReviews -> FacultyReviewsScreen(route)
    Route.Circulars -> CircularsScreen(route)
    Route.Windows -> WindowsScreen(route)
    Route.Projects -> ProjectsScreen(route)
    Route.Rules -> RulesScreen(route)
    Route.OtherExams -> OtherExamsScreen(route)
    Route.Certificates -> CertificatesScreen(route)
    Route.Sports -> SportsScreen(route)
    Route.Emergency -> EmergencyScreen(route)
    Route.Moodle -> MoodleScreen(route)
    Route.ClubDirectory -> ClubDirectoryScreen(route)
    Route.SignIns -> SignInsScreen(route)
    Route.Map -> MapScreen(route)
    Route.Library -> LibraryScreen(route)
    Route.You -> YouScreen(route)
    Route.Mascot -> MascotScreen(route)
    Route.Find -> FindScreen(route)
    Route.Backup -> BackupScreen(route)
    Route.Trash -> TrashScreen(route)
    is Route.ClassPage -> ClassPageScreen(route)
    is Route.Revision -> RevisionScreen(route)
    is Route.Floor -> me.larpvit.ui.map.FloorPlanScreen(route)
    is Route.FacultyReview -> FacultyReviewScreen(route)
    is Route.PdfView -> PdfScreen(route)
}

/** A tab's head: its title at 34 and the search button, as every tab but Today has it. */
@Composable
internal fun TabTitle(title: String, modifier: Modifier = Modifier, extra: @Composable () -> Unit = {}) {
    val nav = LocalNav.current
    TitleBar(title, modifier) {
        extra()
        IconBox(RisoIcon.Search, "Search everything", { nav.go(Route.Find) })
    }
}

/** "just now", "12 min ago", "3 h ago", "2 days ago"; ticks over once a minute. */
@Composable
internal fun ago(at: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(at) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000)
        }
    }
    val min = (now - at) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 48 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} days ago"
    }
}

@Composable
private fun ErrorBanner(text: String, onRetry: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.padding(horizontal = Gutter, vertical = 6.dp)) {
        AccentBlock(Modifier.fillMaxWidth(), dots = false) {
            Mono("Sync stopped")
            Spacer(Modifier.height(4.dp))
            Words(text, size = 14.sp, bold = true)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InkButton("Retry", onRetry, Modifier.weight(1f), fillWidth = true)
                InkButton("Dismiss", onDismiss, Modifier.weight(1f), fillWidth = true, quiet = true)
            }
        }
    }
}

/**
 * A new larpVIT, said over the tabs until you install it or close the card: "ready" once it's
 * downloaded, "out" when updating by itself is off. Tapping the words opens Settings › About,
 * where what's new is listed.
 */
@Composable
private fun UpdateCard(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val nav = LocalNav.current
    val inks = LocalInks.current
    val s by me.larpvit.sync.AutoUpdate.status.collectAsState()
    val closed by me.larpvit.sync.AutoUpdate.dismissed.collectAsState()
    val phase = s.phase
    val shown = s.version != null && s.version != closed &&
        phase in setOf(me.larpvit.sync.AutoUpdate.Phase.Ready, me.larpvit.sync.AutoUpdate.Phase.Available, me.larpvit.sync.AutoUpdate.Phase.Downloading)
    AnimatedVisibility(
        shown,
        modifier,
        enter = androidx.compose.animation.slideInVertically { it } + fadeIn(),
        exit = androidx.compose.animation.slideOutVertically { it } + fadeOut(),
    ) {
        Box(Modifier.padding(horizontal = Gutter, vertical = 10.dp)) {
            me.larpvit.design.InkCard(Modifier.fillMaxWidth(), plate = inks.a, fill = inks.raised, contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(size = 34.dp, description = null)
                    Spacer(Modifier.width(12.dp))
                    Column(
                        Modifier.weight(1f).clickable { nav.go(Route.SettingsPage("about")) },
                    ) {
                        Words(
                            when (phase) {
                                me.larpvit.sync.AutoUpdate.Phase.Ready -> "larpVIT ${s.version} is ready"
                                me.larpvit.sync.AutoUpdate.Phase.Downloading -> "Downloading ${s.version} · ${(s.progress * 100).toInt()}%"
                                else -> "larpVIT ${s.version} is out"
                            },
                            size = 15.sp,
                            bold = true,
                        )
                        Caption(s.notes.firstOrNull() ?: "See what's new", maxLines = 1)
                    }
                    Spacer(Modifier.width(8.dp))
                    when (phase) {
                        me.larpvit.sync.AutoUpdate.Phase.Ready -> InkButton("Install", { me.larpvit.sync.AutoUpdate.install(context) }, accent = true)
                        me.larpvit.sync.AutoUpdate.Phase.Available -> InkButton("Download", { me.larpvit.sync.AutoUpdate.downloadNow(context) }, accent = true)
                        else -> {}
                    }
                    me.larpvit.design.IconBox(RisoIcon.Close, "Later", { s.version?.let { me.larpvit.sync.AutoUpdate.dismiss(context, it) } }, border = false, size = 40.dp)
                }
                if (phase == me.larpvit.sync.AutoUpdate.Phase.Downloading) {
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().padding(end = 8.dp).height(3.dp).background(inks.rule)) {
                        Box(Modifier.fillMaxWidth(s.progress.coerceIn(0f, 1f)).height(3.dp).background(inks.a))
                    }
                }
            }
        }
    }
}

/** The first sync's steps. */
private val FirstStages = listOf("Connecting to VTOP", "Solving the captcha", "Signing in", "Reading semesters", "Fetching attendance")

private fun stageOf(busy: String?): Int {
    val b = busy?.lowercase() ?: return 0
    return when {
        "attendance" in b -> 4
        "semester" in b -> 3
        "signing in" in b -> 2
        "captcha" in b -> 1
        else -> 0
    }
}

/** Signed in, nothing cached yet: the first sync, stage by stage. */
@Composable
private fun FirstSync(busy: String?) {
    var reached by remember { mutableIntStateOf(0) }
    LaunchedEffect(busy) { reached = maxOf(reached, stageOf(busy)) }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = Gutter),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo(size = 64.dp)
        Spacer(Modifier.height(20.dp))
        Figure("Getting your term.", 34.sp, maxLines = 2)
        Spacer(Modifier.height(20.dp))
        if (busy == null) {
            Words("Waiting to sync. Pull down to try again.", color = LocalInks.current.muted)
        } else {
            PrintingSheet(FirstStages, reached, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            Mono(busy, maxLines = 2)
        }
    }
}

/** Scrollable tab body with the standard margins. */
@Composable
internal fun TabColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Gutter)
            .padding(top = 12.dp, bottom = 24.dp + me.larpvit.design.LocalNavBarSpace.current),
        content = content,
    )
}

/** A heading inside a screen's body. */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier, number: String? = null) {
    me.larpvit.design.SectionHead(text, modifier.padding(top = 18.dp, bottom = 8.dp), number = number, size = 20.sp)
}

/** Shown while the app lock is on and you haven't unlocked yet. */
@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = Gutter),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo(size = 64.dp)
        Spacer(Modifier.height(20.dp))
        Figure("Locked.", 40.sp)
        Spacer(Modifier.height(20.dp))
        InkButton("Unlock", onUnlock, fillWidth = true, modifier = Modifier.fillMaxWidth())
    }
}

/** Reserve the footer's measured height and leave the floating bar unobstructed. */
@Composable
internal fun WithSummary(summary: @Composable () -> Unit, content: @Composable () -> Unit) {
    val space = me.larpvit.design.LocalNavBarSpace.current
    Column(Modifier.fillMaxSize().padding(bottom = space)) {
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(me.larpvit.design.LocalNavBarSpace provides 0.dp) { content() }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 6.dp)) {
            me.larpvit.design.Rule()
            summary()
        }
    }
}

@Composable
internal fun currentMinute(): java.time.LocalDateTime =
    androidx.compose.runtime.produceState(java.time.LocalDateTime.now()) {
        while (true) {
            kotlinx.coroutines.delay(60000L - System.currentTimeMillis() % 60000L)
            value = java.time.LocalDateTime.now()
        }
    }.value
