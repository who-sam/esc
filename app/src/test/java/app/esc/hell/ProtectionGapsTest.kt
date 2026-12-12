package app.esc.hell

import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.domain.ContentFilter
import app.esc.hell.domain.GuardReason
import app.esc.hell.domain.GuardRepair
import app.esc.hell.domain.HealthItem
import app.esc.hell.domain.HealthVerdict
import app.esc.hell.domain.HealthFix
import app.esc.hell.domain.HealthStatus
import app.esc.hell.domain.NetworkRules
import app.esc.hell.domain.NetworkRules.NetworkHazardKind
import app.esc.hell.domain.PhraseBook
import app.esc.hell.domain.ProtectionHealth
import app.esc.hell.domain.TamperGuardDetector
import app.esc.hell.domain.TypedTextRules
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ProtectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The network, installer, alerts and typed-text rules added after the protection review. */
class ProtectionGapsTest {

    // --- Network: Android 8, proxies, hazards ----------------------------------------------------

    @Test
    fun dnsRuleNeedsPrivateDns() {
        assertFalse(NetworkRules.privateDnsSupported(26))
        assertFalse(NetworkRules.privateDnsSupported(27))
        assertTrue(NetworkRules.privateDnsSupported(28))
        // Android 8: no Private DNS, so a missing filter never closes Chrome.
        assertFalse(NetworkRules.dnsOffCounts(active = true, dnsOn = false, sdk = 27))
        assertTrue(NetworkRules.dnsOffCounts(active = true, dnsOn = false, sdk = 28))
        assertFalse(NetworkRules.dnsOffCounts(active = true, dnsOn = true, sdk = 34))
        assertFalse(NetworkRules.dnsOffCounts(active = false, dnsOn = false, sdk = 34))
    }

    @Test
    fun hazardWaitsForGraceAndPicksDnsFirst() {
        fun at(now: Long, dns: Long = -1, vpn: Long = -1, proxy: Long = -1) =
            NetworkRules.hazardAt(now, dns, vpn, proxy, dnsGraceMs = 60_000, vpnGraceMs = 3_000, proxyGraceMs = 3_000)
        assertNull(at(10_000))
        assertNull(at(10_000, dns = 0))
        assertEquals(NetworkHazardKind.DNS_OFF, at(60_000, dns = 0))
        assertNull(at(2_000, proxy = 0))
        assertEquals(NetworkHazardKind.PROXY_ON, at(3_000, proxy = 0))
        assertEquals(NetworkHazardKind.VPN_ON, at(3_000, vpn = 0, proxy = 0))
        assertEquals(NetworkHazardKind.DNS_OFF, at(60_000, dns = 0, vpn = 0, proxy = 0))
    }

    @Test
    fun proxySettingsAreRecognised() {
        assertTrue(NetworkRules.isProxySet("10.0.0.2", null))
        assertTrue(NetworkRules.isProxySet(null, "http://wpad/proxy.pac"))
        assertFalse(NetworkRules.isProxySet("", ""))
        assertFalse(NetworkRules.isProxySet(null, null))
        assertTrue(NetworkRules.isGlobalProxySetting("10.0.0.2:8080"))
        assertFalse(NetworkRules.isGlobalProxySetting(":0"))
        assertFalse(NetworkRules.isGlobalProxySetting(""))
        assertFalse(NetworkRules.isGlobalProxySetting(null))
    }

    // --- Guarded screens ---------------------------------------------------------------------------

    private fun screen(
        pkg: String,
        texts: List<String>,
        selfUpdateAllowed: Boolean = true,
        blockInstalls: Boolean = false,
        repairs: Set<GuardRepair> = emptySet()
    ) = TamperGuardDetector.evaluateScreen(
        packageName = pkg,
        visibleTexts = texts,
        viewIds = emptyMap(),
        phrases = PhraseBook.ENGLISH,
        stale = false,
        protectionActive = true,
        blockInstalls = blockInstalls,
        repairs = repairs,
        selfUpdateAllowed = selfUpdateAllowed
    ).guardReason

    @Test
    fun updatingEscFromAFileNeedsTheCode() {
        val installer = "com.google.android.packageinstaller"
        val prompt = listOf("esc", "Do you want to update this app?", "Cancel", "Update")
        assertEquals(GuardReason.SELF_UPDATE, screen(installer, prompt, selfUpdateAllowed = false))
        // The friend code opened the loose window: esc's own update confirm stays open.
        assertNull(screen(installer, prompt, selfUpdateAllowed = true))
        // Another app's update is untouched unless app stores (and installs) are closed.
        val other = listOf("Notes", "Do you want to update this app?", "Cancel", "Update")
        assertNull(screen(installer, other, selfUpdateAllowed = false))
        assertEquals(GuardReason.SELF_UPDATE, screen(installer, other, selfUpdateAllowed = false, blockInstalls = true))
        // The uninstall prompt keeps its own reason.
        assertEquals(
            GuardReason.UNINSTALL_DIALOG,
            screen(installer, listOf("esc", "Do you want to uninstall this app?"), selfUpdateAllowed = false)
        )
    }

    @Test
    fun proxyFieldsAreClosedUnlessAlreadySet() {
        val dialog = listOf("Home Wi-Fi", "Proxy", "Manual", "Proxy hostname", "Proxy port", "Bypass proxy for")
        assertEquals(GuardReason.PROXY_SETTINGS, screen("com.android.settings", dialog))
        assertEquals(GuardReason.PROXY_SETTINGS, screen("com.android.settings", listOf("Proxy", "Proxy Auto-Config", "PAC URL")))
        // The plain edit dialog (proxy None) stays usable.
        assertNull(screen("com.android.settings", listOf("Home Wi-Fi", "Password", "Proxy", "None", "Save")))
        // A proxy is already on: the page that removes it opens.
        assertNull(screen("com.android.settings", dialog, repairs = setOf(GuardRepair.PROXY)))
    }

    @Test
    fun escNotificationControlsAreClosed() {
        val guts = mapOf("com.android.systemui:id/pkg_name" to "esc", "com.android.systemui:id/channel_name" to "Protection alerts")
        assertEquals(
            GuardReason.NOTIFICATION_CONTROLS.code,
            TamperGuardDetector.evaluateSystemDialog(listOf("esc", "Turn off notifications"), viewIds = guts)
        )
        assertEquals(
            GuardReason.NOTIFICATION_CONTROLS.code,
            TamperGuardDetector.evaluateSystemDialog(listOf("Protection alerts", "Turn off notifications"))
        )
        // Another app's controls, and esc's own notification row in the shade, are left alone.
        val other = mapOf("com.android.systemui:id/pkg_name" to "Messages", "android:id/app_name_text" to "esc")
        assertNull(TamperGuardDetector.evaluateSystemDialog(listOf("Messages", "Turn off notifications", "esc"), viewIds = other))
    }

    // --- Typed text outside Chrome -------------------------------------------------------------

    @Test
    fun onlySearchBoxesAreWiped() {
        val skip = TamperGuardDetector.MONITORED_PACKAGES
        val search = TypedTextRules.Field(viewId = "com.google.android.youtube:id/search_edit_text")
        assertEquals(TypedTextRules.Action.CLEAR_AND_BACK, TypedTextRules.actionFor("com.google.android.youtube", search, skip))
        val searchView = TypedTextRules.Field(className = "android.widget.EditText", ancestorClasses = listOf("androidx.appcompat.widget.SearchView"))
        assertEquals(TypedTextRules.Action.CLEAR_AND_BACK, TypedTextRules.actionFor("com.example.app", searchView, skip))
        // A chat box is never wiped; Messages, the dialer and Settings are never checked.
        val chat = TypedTextRules.Field(viewId = "com.whatsapp:id/entry", hint = "Message")
        assertEquals(TypedTextRules.Action.NOTICE_ONLY, TypedTextRules.actionFor("com.whatsapp", chat, skip))
        assertEquals(TypedTextRules.Action.IGNORE, TypedTextRules.actionFor("com.google.android.apps.messaging", chat, skip))
        assertEquals(TypedTextRules.Action.IGNORE, TypedTextRules.actionFor("com.google.android.dialer", search, skip))
        assertEquals(TypedTextRules.Action.IGNORE, TypedTextRules.actionFor("com.android.settings", search, skip))
        assertEquals(TypedTextRules.Action.IGNORE, TypedTextRules.actionFor("com.default.sms", chat, skip + "com.default.sms"))
    }

    @Test
    fun ownWordsMatchWholeWordsInTypedText() {
        val words = listOf("kiwi")
        assertNotNull(ContentFilter.check("my kiwi", words))
        assertNotNull(ContentFilter.check("kiwifruit", words)) // Chrome's address bar: substring, as before
        assertNull(ContentFilter.check("kiwifruit", words, customWholeWords = true))
        assertNotNull(ContentFilter.check("new kiwi today", words, customWholeWords = true))
    }

    // --- Health rows -------------------------------------------------------------------------------

    private fun device(
        owner: Boolean = false,
        dnsHost: String? = DnsFilter.CLOUDFLARE_FAMILY.hostname,
        adb: Boolean = false,
        dnsSupported: Boolean = true,
        alerts: Boolean = true,
        proxy: Boolean = false,
        blocksDebugging: Boolean = true
    ) = DeviceHealth(
        guardOn = true, adminOn = true, forceLockGranted = true, deviceOwner = owner,
        privateDnsHost = dnsHost, batteryUnrestricted = true, notificationsAllowed = true, secureLockScreen = true,
        adbEnabled = adb, adbWifiEnabled = false, vpnActive = false, guardOnShortcut = false,
        hibernationExempt = true, extraProfiles = 0, otherBrowsers = emptySet(), hiddenBrowsers = emptySet(),
        checkedAtMs = 0L, privateDnsSupported = dnsSupported, proxyActive = proxy, alertsChannelOn = alerts,
        lockdownBlocksDebugging = blocksDebugging
    )

    private val on = ProtectionState(active = true, hasFriendCode = true, dnsFilter = DnsFilter.CLOUDFLARE_FAMILY)

    @Test
    fun healthOnOldAndroidDoesNotAskForPrivateDns() {
        val h = ProtectionHealth.from(device(dnsHost = null, dnsSupported = false), on)
        assertEquals(HealthStatus.OPTIONAL, h[HealthItem.DNS]!!.status)
        assertNull(h[HealthItem.DNS]!!.fix)
        assertEquals(HealthStatus.FAIL, ProtectionHealth.from(device(dnsHost = null), on)[HealthItem.DNS]!!.status)
    }

    @Test
    fun sideloadedEscWarnsAboutBankingAppsWithoutCountingAsAGap() {
        val sideloaded = ProtectionHealth.from(device().copy(storeInstalled = false), on)
        val row = sideloaded[HealthItem.BANKING_APPS]!!
        assertEquals(HealthStatus.OPTIONAL, row.status)
        assertEquals(HealthFix.BANKING_STEPS, row.fix)
        assertEquals(HealthVerdict.FullyProtected, sideloaded.verdict)
        assertNull(ProtectionHealth.from(device(), on)[HealthItem.BANKING_APPS])
        assertNull(ProtectionHealth.from(device().copy(storeInstalled = null), on)[HealthItem.BANKING_APPS])
    }

    @Test
    fun missingEscLockOffersTheInstallInsteadOfTheAdminScreen() {
        val row = ProtectionHealth.from(device().copy(lockInstalled = false, adminOn = false), on)[HealthItem.UNINSTALL_PROTECTION]!!
        assertEquals(HealthStatus.FAIL, row.status)
        assertEquals(HealthFix.INSTALL_LOCK, row.fix)
        val off = ProtectionHealth.from(device().copy(adminOn = false), on)[HealthItem.UNINSTALL_PROTECTION]!!
        assertEquals(HealthFix.UNINSTALL_PROTECTION, off.fix)
        assertEquals(HealthStatus.OK, ProtectionHealth.from(device(), on)[HealthItem.UNINSTALL_PROTECTION]!!.status)
    }

    @Test
    fun debuggingUnderFullLockdownIsAFailure() {
        assertEquals(HealthStatus.FAIL, ProtectionHealth.from(device(owner = true, adb = true), on)[HealthItem.USB_DEBUGGING]!!.status)
        assertEquals(HealthStatus.ATTENTION, ProtectionHealth.from(device(adb = true), on)[HealthItem.USB_DEBUGGING]!!.status)
        val testBuild = ProtectionHealth.from(device(owner = true, blocksDebugging = false), on)[HealthItem.FULL_LOCKDOWN]!!
        assertTrue(testBuild.detail.contains("leaves USB debugging on"))
    }

    @Test
    fun mutedAlertsAndProxiesShowOnTheHealthList() {
        val muted = ProtectionHealth.from(device(alerts = false), on)
        assertEquals(HealthStatus.ATTENTION, muted[HealthItem.NOTIFICATIONS]!!.status)
        assertTrue(muted[HealthItem.NOTIFICATIONS]!!.detail.contains("alerts are off"))
        assertNull(ProtectionHealth.from(device(), on)[HealthItem.PROXY])
        assertEquals(HealthStatus.ATTENTION, ProtectionHealth.from(device(proxy = true), on)[HealthItem.PROXY]!!.status)
    }
}
