package app.esc.hell.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.esc.hell.core.platform.isDeviceSecure
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.Milestones
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.moments.CheckInSheet
import app.esc.hell.ui.moments.MilestoneScreen
import app.esc.hell.ui.moments.SlipReflectScreen
import app.esc.hell.ui.onboarding.UnlockScreen
import app.esc.hell.ui.settings.SettingsScreen
import app.esc.hell.ui.setup.SetupFlow
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.state.rememberDeviceHealth
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.urge.UrgeFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The root of esc's UI: picks the screen (urge helper, setup, unlock gate, tabs, or a moment),
 * builds the one [DeviceHealthState] every screen shares, and applies requests from outside
 * (notifications, tile, widget, shortcut, notice overlay).
 *
 * Full-screen routes (urge, setup, unlock, settings, slip, milestone) are drawn edge to edge and
 * handle their own window insets.
 *
 * @param launchRequest a pending request from the launching intent; [onLaunchRequestHandled] is
 *   called once it has been applied.
 * @param isChangingConfigurations true while the activity is being recreated (rotation, dark mode),
 *   so leaving the screen for that reason doesn't lock esc again.
 * @param onExitApp leaves esc (back from the first setup step on first run).
 */
@Composable
fun EscShell(
    repo: EscRepository,
    state: EscUiState,
    launchRequest: LaunchRequest?,
    onLaunchRequestHandled: () -> Unit,
    isChangingConfigurations: () -> Boolean,
    onExitApp: () -> Unit,
    modifier: Modifier = Modifier,
    navigator: ShellNavigator = rememberShellNavigator()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var resumeTick by remember { mutableIntStateOf(0) }
    var deviceSecure by remember { mutableStateOf(context.isDeviceSecure()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        deviceSecure = context.isDeviceSecure()
        resumeTick++
        // Advances the phone-on clock and applies due changes; it writes to storage, so off the main thread.
        scope.launch(Dispatchers.IO) { repo.tickMonotonic() }
    }

    // Lock again when esc leaves the screen, unless it is only being recreated, or esc itself just
    // opened a system screen or share sheet (coming back from those shouldn't ask again).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (!isChangingConfigurations() && repo.nowMs() > repo.skipNextUnlockUntilMs) navigator.unlocked = false
    }

    val health = rememberDeviceHealth(resumeTick, state.protection)

    LaunchedEffect(launchRequest) {
        if (launchRequest != null) {
            navigator.handle(launchRequest, state.onboardingDone)
            onLaunchRequestHandled()
        }
    }

    val gateApplies = state.requireDeviceUnlock && deviceSecure
    // With no gate there is nothing to pass, so count as unlocked: a screen lock set up later (for
    // example during setup) then doesn't lock esc in the middle of what the user is doing.
    LaunchedEffect(gateApplies) { if (!gateApplies) navigator.unlocked = true }
    val route = navigator.route(state.onboardingDone, needsUnlock = gateApplies && !navigator.unlocked)

    MilestoneTrigger(state = state, navigator = navigator, now = repo::nowMs, enabled = route == RootRoute.MAIN && navigator.overlay == null)

    val routeStates = rememberSaveableStateHolder()
    // Keep a route's saved state (step, scroll, typed text) only while it is still wanted, so a
    // closed screen opens fresh next time, but setup survives the urge helper popping up over it.
    val wanted = RootRoute.entries.filter { navigator.wants(it, state.onboardingDone) }.toSet()
    LaunchedEffect(wanted) {
        RootRoute.entries.filterNot { it in wanted }.forEach { routeStates.removeState(it.name) }
    }
    val fade = EscMotion.standardOrSnap<Float>()
    Box(
        modifier
            .fillMaxSize()
            .background(EscTheme.colors.background)
    ) {
        AnimatedContent(
            targetState = route,
            transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
            modifier = Modifier.fillMaxSize(),
            label = "root"
        ) { target ->
            routeStates.SaveableStateProvider(target.name) {
                RouteContent(
                    route = target,
                    repo = repo,
                    state = state,
                    health = health,
                    navigator = navigator,
                    onExitApp = onExitApp
                )
            }
        }
    }
}

@Composable
private fun RouteContent(
    route: RootRoute,
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    navigator: ShellNavigator,
    onExitApp: () -> Unit
) {
    when (route) {
        RootRoute.URGE -> {
            BackHandler { navigator.urgeOpen = false }
            UrgeFlow(repo = repo, state = state, onClose = { navigator.urgeOpen = false })
        }

        RootRoute.SETUP -> {
            val firstRun = !state.onboardingDone
            SetupFlow(
                repo = repo,
                state = state,
                health = health,
                onFinished = {
                    if (!state.onboardingDone) repo.setOnboardingDone()
                    // Whoever finished setup has just been using esc: don't ask to unlock right away.
                    navigator.unlocked = true
                    navigator.tab = MainTab.HOME
                    navigator.closeOverlay()
                },
                onExit = { if (firstRun) onExitApp() else navigator.closeOverlay() }
            )
        }

        RootRoute.UNLOCK -> UnlockScreen(onUnlocked = { navigator.unlocked = true })

        RootRoute.SETTINGS -> SettingsScreen(
            repo = repo,
            state = state,
            health = health,
            onBack = navigator::closeOverlay
        )

        RootRoute.SLIP_REFLECT -> {
            BackHandler(onBack = navigator::closeOverlay)
            SlipReflectScreen(repo = repo, onDone = navigator::closeOverlay)
        }

        RootRoute.MILESTONE -> {
            val days = navigator.milestoneDays
            val done = {
                repo.markMilestoneCelebrated(days)
                navigator.closeOverlay()
            }
            BackHandler(onBack = done)
            MilestoneScreen(days = days, onDone = done, islamic = state.islamicReminders)
        }

        RootRoute.MAIN -> Box(Modifier.fillMaxSize()) {
            MainScaffold(
                repo = repo,
                state = state,
                health = health,
                tab = navigator.tab,
                onTab = { navigator.tab = it },
                onOpenSettings = { navigator.open(Overlay.SETTINGS) },
                onOpenUrge = { navigator.urgeOpen = true },
                onOpenSetup = { navigator.open(Overlay.SETUP) },
                onOpenCheckIn = { navigator.open(Overlay.CHECK_IN) },
                onSlip = { navigator.open(Overlay.SLIP_REFLECT) }
            )
            // The check-in is a sheet over the tabs rather than a screen of its own. Registered
            // after the tabs' back handler, so back closes the check-in first.
            if (navigator.overlay == Overlay.CHECK_IN) {
                BackHandler(onBack = navigator::closeOverlay)
                CheckInSheet(repo = repo, state = state, onDone = navigator::closeOverlay)
            }
        }
    }
}

/**
 * Opens the milestone celebration once per milestone: when the current streak has reached a
 * milestone above the last one celebrated. Checks on the main screen only (never over setup, the
 * urge helper or another moment), and again every minute in case a milestone passes while esc is open.
 */
@Composable
private fun MilestoneTrigger(state: EscUiState, navigator: ShellNavigator, now: () -> Long, enabled: Boolean) {
    val p = state.protection
    LaunchedEffect(enabled, p.active, p.cleanSinceMs, state.lastCelebratedMilestoneDays) {
        if (!enabled || !p.active) return@LaunchedEffect
        // Let the main screen settle first, so the celebration doesn't flash in during a transition.
        delay(MILESTONE_SETTLE_MS)
        while (true) {
            val due = Milestones.uncelebrated(p.currentStreakDays(now()), state.lastCelebratedMilestoneDays)
            if (due != null) {
                navigator.openMilestone(due)
                return@LaunchedEffect
            }
            delay(MILESTONE_RECHECK_MS)
        }
    }
}

private const val MILESTONE_SETTLE_MS = 600L
private const val MILESTONE_RECHECK_MS = 60_000L
