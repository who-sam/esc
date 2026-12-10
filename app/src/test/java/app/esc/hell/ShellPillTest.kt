package app.esc.hell

import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.shell.pillFor
import app.esc.hell.ui.shell.protectionBadgeFor
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The top-bar pill and the tab dot use the same colour as the Home card for the same state. */
class ShellPillTest {
    private fun device(guard: Boolean = true, dns: Boolean = true) = DeviceHealth(
        guardOn = guard, adminOn = true, forceLockGranted = true, deviceOwner = false,
        privateDnsHost = if (dns) DnsFilter.CLOUDFLARE_FAMILY.hostname else null,
        batteryUnrestricted = true, notificationsAllowed = true, secureLockScreen = true,
        adbEnabled = false, adbWifiEnabled = false, vpnActive = false, guardOnShortcut = false,
        hibernationExempt = true, extraProfiles = 0, otherBrowsers = emptySet(), hiddenBrowsers = emptySet(),
        checkedAtMs = 0L
    )

    private val on = ProtectionState(active = true, hasFriendCode = true, dnsFilter = DnsFilter.CLOUDFLARE_FAMILY)

    private fun pill(d: DeviceHealth?, p: ProtectionState = on) = EscUiState(protection = p).let { s ->
        val h = if (d == null) DeviceHealthState.preview(device(), p).also { it.device = null } else DeviceHealthState.preview(d, p)
        s to pillFor(s, h)
    }

    @Test fun guardOffIsRed() {
        val (s, p) = pill(device(guard = false))
        assertEquals(StatusTone.ALERT, p.tone)
        assertEquals(StatusTone.ALERT, protectionBadgeFor(s, p))
    }

    @Test fun lesserProblemsStayAmber() {
        val (s, p) = pill(device(dns = false))
        assertEquals(StatusTone.ATTENTION, p.tone)
        assertEquals(StatusTone.ATTENTION, protectionBadgeFor(s, p))
    }

    @Test fun offHasNoTabDot() {
        val (s, p) = pill(device(), ProtectionState())
        assertEquals(StatusTone.ALERT, p.tone)
        assertNull(protectionBadgeFor(s, p))
    }
}
