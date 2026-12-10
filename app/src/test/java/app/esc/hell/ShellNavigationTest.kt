package app.esc.hell

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.core.surface.EscLaunch
import app.esc.hell.ui.shell.LaunchRequest
import app.esc.hell.ui.shell.MainTab
import app.esc.hell.ui.shell.Overlay
import app.esc.hell.ui.shell.RootRoute
import app.esc.hell.ui.shell.ShellNavigator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Root routing and launch requests of the shell (no UI). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ShellNavigationTest {

    @Test
    fun routesFollowOnboardingUnlockAndRequests() {
        val nav = ShellNavigator()
        assertEquals(RootRoute.SETUP, nav.route(onboardingDone = false, needsUnlock = true))
        assertEquals(RootRoute.UNLOCK, nav.route(onboardingDone = true, needsUnlock = true))
        assertEquals(RootRoute.MAIN, nav.route(onboardingDone = true, needsUnlock = false))

        // The urge helper is never behind setup or the unlock gate.
        nav.handle(LaunchRequest.URGE, onboardingDone = false)
        assertEquals(RootRoute.URGE, nav.route(onboardingDone = false, needsUnlock = true))
        nav.urgeOpen = false

        nav.handle(LaunchRequest.CHECK_IN, onboardingDone = false)
        assertNull(nav.overlay)
        nav.handle(LaunchRequest.CHECK_IN, onboardingDone = true)
        assertEquals(Overlay.CHECK_IN, nav.overlay)
        assertEquals(RootRoute.MAIN, nav.route(onboardingDone = true, needsUnlock = false))
        assertEquals(RootRoute.UNLOCK, nav.route(onboardingDone = true, needsUnlock = true))

        nav.handle(LaunchRequest.HEALTH, onboardingDone = true)
        assertNull(nav.overlay)
        assertEquals(MainTab.PROTECTION, nav.tab)

        nav.open(Overlay.SETUP)
        nav.handle(LaunchRequest.HEALTH, onboardingDone = true)
        assertEquals("setup is not interrupted", Overlay.SETUP, nav.overlay)
    }

    @Test
    fun launchRequestsAreReadFromExtrasAndActions() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(LaunchRequest.URGE, LaunchRequest.from(Intent().putExtra("open_urge", true)))
        assertEquals(LaunchRequest.CHECK_IN, LaunchRequest.from(Intent().putExtra("open_checkin", "true")))
        assertEquals(LaunchRequest.HEALTH, LaunchRequest.from(Intent("app.esc.hell.action.OPEN_HEALTH")))
        assertNull(LaunchRequest.from(Intent().putExtra("open_urge", false)))
        assertNull(LaunchRequest.from(Intent(Intent.ACTION_MAIN)))
        assertNull(LaunchRequest.from(null))
        for ((destination, request) in listOf(
            EscLaunch.Destination.URGE to LaunchRequest.URGE,
            EscLaunch.Destination.CHECK_IN to LaunchRequest.CHECK_IN,
            EscLaunch.Destination.HEALTH to LaunchRequest.HEALTH
        )) {
            assertEquals(request, LaunchRequest.from(EscLaunch.intent(ctx, destination)))
        }
        assertNull(LaunchRequest.from(EscLaunch.intent(ctx, EscLaunch.Destination.HOME)))
        assertTrue(LaunchRequest.entries.all { it.extra.startsWith("open_") })
        assertFalse(LaunchRequest.entries.any { it.action.isBlank() })
    }
}
