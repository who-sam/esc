package app.esc.hell.ui.shell

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import app.esc.hell.ui.theme.EscIcons

/** The three tabs of the main screen. Settings is reached from the top bar, not a tab. */
enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("Home", EscIcons.Home),
    PROTECTION("Protection", EscIcons.Shield),
    PROGRESS("Progress", EscIcons.Insights)
}

/**
 * Screens opened on top of the tabs. Only one is open at a time; opening another replaces it.
 * [CHECK_IN] is drawn over the tabs (it is a sheet); the others replace them.
 */
enum class Overlay { SETTINGS, SETUP, SLIP_REFLECT, MILESTONE, CHECK_IN }

/** What the root of the app shows, after the unlock gate is applied. */
enum class RootRoute { URGE, SETUP, UNLOCK, MAIN, SETTINGS, SLIP_REFLECT, MILESTONE }

/**
 * A request from outside the UI (notice overlay, notification, Quick Settings tile, widget or
 * launcher shortcut), read from the launching intent. The actions and extras match
 * `core.surface.EscLaunch`, which builds those intents.
 */
enum class LaunchRequest(val extra: String, val action: String) {
    /** The urge helper. Never behind the unlock gate. */
    URGE("open_urge", "app.esc.hell.action.OPEN_URGE"),

    /** Today's check-in, after the unlock gate. */
    CHECK_IN("open_checkin", "app.esc.hell.action.OPEN_CHECKIN"),

    /** The Protection tab (health checklist), after the unlock gate. */
    HEALTH("open_health", "app.esc.hell.action.OPEN_HEALTH");

    companion object {
        /**
         * The request carried by [intent], if any: either its action, or a boolean extra. Extras
         * from shortcut XML arrive as the string "true", so both forms are accepted.
         */
        fun from(intent: Intent?): LaunchRequest? {
            if (intent == null) return null
            entries.firstOrNull { it.action == intent.action }?.let { return it }
            val extras = intent.extras ?: return null
            return entries.firstOrNull { request ->
                @Suppress("DEPRECATION")
                when (val v = runCatching { extras.get(request.extra) }.getOrNull()) {
                    is Boolean -> v
                    is String -> v.equals("true", ignoreCase = true)
                    else -> false
                }
            }
        }
    }
}

/**
 * Navigation state of the shell. Survives configuration changes and process death.
 *
 * [unlocked] is whether the phone's own unlock was passed in this visit; the activity clears it
 * when esc leaves the screen.
 */
@Stable
class ShellNavigator internal constructor(
    tab: MainTab = MainTab.HOME,
    overlay: Overlay? = null,
    milestoneDays: Int = 0,
    urgeOpen: Boolean = false,
    unlocked: Boolean = false
) {
    var tab by mutableStateOf(tab)
    var overlay by mutableStateOf(overlay)
        private set
    var milestoneDays by mutableIntStateOf(milestoneDays)
        private set
    var urgeOpen by mutableStateOf(urgeOpen)
    var unlocked by mutableStateOf(unlocked)

    fun open(target: Overlay) {
        overlay = target
    }

    fun openMilestone(days: Int) {
        milestoneDays = days
        overlay = Overlay.MILESTONE
    }

    fun closeOverlay() {
        overlay = null
    }

    /** Applies a request from a notification, tile, widget, shortcut or the notice overlay. */
    fun handle(request: LaunchRequest, onboardingDone: Boolean) {
        when (request) {
            LaunchRequest.URGE -> urgeOpen = true
            // Before setup is done there is no check-in or health to show; setup comes first.
            LaunchRequest.CHECK_IN -> if (onboardingDone && overlay != Overlay.SETUP) {
                urgeOpen = false
                overlay = Overlay.CHECK_IN
            }
            LaunchRequest.HEALTH -> if (onboardingDone && overlay != Overlay.SETUP) {
                urgeOpen = false
                overlay = null
                tab = MainTab.PROTECTION
            }
        }
    }

    /**
     * The screen to show. The urge helper is never gated. Setup comes before the unlock gate only
     * on first run (there is nothing to protect yet); every other screen waits behind it.
     */
    fun route(onboardingDone: Boolean, needsUnlock: Boolean): RootRoute = when {
        urgeOpen -> RootRoute.URGE
        !onboardingDone -> RootRoute.SETUP
        needsUnlock -> RootRoute.UNLOCK
        else -> when (overlay) {
            Overlay.SETUP -> RootRoute.SETUP
            Overlay.SETTINGS -> RootRoute.SETTINGS
            Overlay.SLIP_REFLECT -> RootRoute.SLIP_REFLECT
            Overlay.MILESTONE -> RootRoute.MILESTONE
            Overlay.CHECK_IN, null -> RootRoute.MAIN
        }
    }

    /**
     * Whether [route] is still open somewhere in the stack, so its saved screen state is worth
     * keeping. The main screen always is; the unlock screen only while it is showing.
     */
    fun wants(route: RootRoute, onboardingDone: Boolean): Boolean = when (route) {
        RootRoute.MAIN -> true
        RootRoute.URGE -> urgeOpen
        RootRoute.SETUP -> !onboardingDone || overlay == Overlay.SETUP
        RootRoute.UNLOCK -> !unlocked
        RootRoute.SETTINGS -> overlay == Overlay.SETTINGS
        RootRoute.SLIP_REFLECT -> overlay == Overlay.SLIP_REFLECT
        RootRoute.MILESTONE -> overlay == Overlay.MILESTONE
    }

    companion object {
        val Saver: Saver<ShellNavigator, Any> = listSaver(
            save = { listOf(it.tab.name, it.overlay?.name.orEmpty(), it.milestoneDays, it.urgeOpen, it.unlocked) },
            restore = { v ->
                ShellNavigator(
                    tab = MainTab.entries.firstOrNull { it.name == v[0] } ?: MainTab.HOME,
                    overlay = Overlay.entries.firstOrNull { it.name == v[1] },
                    milestoneDays = v[2] as Int,
                    urgeOpen = v[3] as Boolean,
                    unlocked = v[4] as Boolean
                )
            }
        )
    }
}

@Composable
fun rememberShellNavigator(): ShellNavigator = rememberSaveable(saver = ShellNavigator.Saver) { ShellNavigator() }
