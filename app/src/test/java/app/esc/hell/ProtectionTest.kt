package app.esc.hell

import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.domain.ContentFilter
import app.esc.hell.domain.PhraseBook
import app.esc.hell.domain.TamperGuardDetector
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ProtectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionTest {

    @Test
    fun blocksKnownDomainsAndSubdomains() {
        assertNotNull(ContentFilter.check(d("cG9ybmh1Yi5jb20=")))
        assertNotNull(ContentFilter.check(d("aHR0cHM6Ly93d3cueHZpZGVvcy5jb20vdmlkZW8xMjM=")))
        assertNotNull(ContentFilter.check(d("ZGUueGhhbXN0ZXIuY29t")))
        assertNotNull(ContentFilter.check(d("bS5zcGFua2JhbmcuY29tL3RyZW5kaW5n")))
        assertNotNull(ContentFilter.check(d("c29tZXRoaW5ncG9ybi5uZXQ=")))
    }

    @Test
    fun blocksSearchesInEnglishAndArabic() {
        assertNotNull(ContentFilter.check(d("Z29vZ2xlLmNvbS9zZWFyY2g/cT1mcmVlK3Bvcm4rdmlkZW9z")))
        assertNotNull(ContentFilter.check(d("aGVudGFp")))
        assertNotNull(ContentFilter.check(d("2KfZgdmE2KfZhSDYs9mD2LM=")))
        assertNotNull(ContentFilter.check(d("aHR0cHM6Ly93d3cuZ29vZ2xlLmNvbS9zZWFyY2g/cT0lRDglQjMlRDklODMlRDglQjM=")))
        assertNotNull(ContentFilter.check(d("c2V4IHZpZGVv")))
    }

    @Test
    fun leavesNormalBrowsingAlone() {
        assertNull(ContentFilter.check("essex county council"))
        assertNull(ContentFilter.check("middlesex university"))
        assertNull(ContentFilter.check("youtube.com"))
        assertNull(ContentFilter.check("google.com/search?q=sussex+weather"))
        assertNull(ContentFilter.check("Search or type URL"))
        assertNull(ContentFilter.check("scunthorpe united"))
    }

    @Test
    fun recoverySearchesAreAllowedButSiteNamesAreNot() {
        assertNull(ContentFilter.check(d("aG93IHRvIHF1aXQgcG9ybg==")))
        assertNull(ContentFilter.check(d("cG9ybiBhZGRpY3Rpb24gaGVscA==")))
        assertNull(ContentFilter.check(d("2LnZhNin2Kwg2KfYr9mF2KfZhiDYp9io2KfYrdmK2Kk=")))
        assertNotNull(ContentFilter.check(d("cG9ybmh1YiBoZWxw")))
        assertNotNull(ContentFilter.check(d("cG9ybmh1Yi5jb20vaGVscA==")))
    }

    @Test
    fun customWordsMatchAsSubstrings() {
        assertNotNull(ContentFilter.check("instagram.com/someaccount", listOf("someaccount")))
        assertNull(ContentFilter.check("instagram.com/other", listOf("someaccount")))
    }

    @Test
    fun protectionPagesAreBlockedOnlyWhenActive() {
        val devOptions = listOf("Developer options", "Use developer options", "USB debugging")
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", devOptions, protectionActive = true).isTamperAttempt)
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", devOptions, protectionActive = false).isTamperAttempt)

        val dnsDialog = listOf("Private DNS", "Off", "Automatic", "Private DNS provider hostname", "Enter hostname of DNS provider")
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", dnsDialog, protectionActive = true).isTamperAttempt)

        val reset = listOf("Reset options", "Reset Wi-Fi, mobile & Bluetooth", "Erase all data (factory reset)")
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", reset, protectionActive = true).isTamperAttempt)
    }

    @Test
    fun ordinarySettingsListsStayOpenDuringProtection() {
        val network = listOf("Network & internet", "Internet", "SIMs", "Airplane mode", "Hotspot & tethering", "Data Saver", "VPN", "None", "Private DNS", "Automatic")
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", network, protectionActive = true).isTamperAttempt)
        val system = listOf("System", "Languages", "Gestures", "Backup", "Developer options", "Reset options", "Multiple users")
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", system, protectionActive = true).isTamperAttempt)
    }

    @Test
    fun safeModeAndBrowserPages() {
        assertTrue(TamperGuardDetector.isSafeModePrompt(listOf("Reboot to safe mode", "OK", "Cancel")))
        assertFalse(TamperGuardDetector.isSafeModePrompt(listOf("Power off", "Restart", "Emergency")))
        assertNotNull(TamperGuardDetector.evaluateBrowserPage(listOf("Use secure DNS", "Use your current service provider", "Choose another provider")))
        assertNotNull(TamperGuardDetector.evaluateBrowserPage(listOf("You’ve gone Incognito")))
        assertNull(TamperGuardDetector.evaluateBrowserPage(listOf("Privacy and security", "Use secure DNS", "Automatic")))
    }

    @Test
    fun friendCodeRoundTrip() {
        val code = SecurityUtils.generateFriendCode()
        assertEquals(23, code.length) // 20 symbols + 3 dashes
        val hash = SecurityUtils.hashSecret(SecurityUtils.normalizeFriendCode(code))
        assertTrue(SecurityUtils.verifySecret(SecurityUtils.normalizeFriendCode(code.lowercase().replace("-", " ")), hash))
        val other = SecurityUtils.generateFriendCode()
        assertFalse(SecurityUtils.verifySecret(SecurityUtils.normalizeFriendCode(other), hash))
    }

    @Test
    fun fallbackExitNeedsSevenDays() {
        val t0 = 1_000_000L
        val p = ProtectionState(active = true, exitRequestedAtMs = t0)
        assertFalse(p.isExitReady(t0 + ProtectionState.FALLBACK_EXIT_DELAY_MS - 1))
        assertTrue(p.isExitReady(t0 + ProtectionState.FALLBACK_EXIT_DELAY_MS))
        assertFalse(ProtectionState(active = true).isExitReady(t0))
    }

    @Test
    fun dnsHostRecognised() {
        assertTrue(DnsFilter.isFilterHost(DnsFilter.CLEANBROWSING.hostname))
        assertTrue(DnsFilter.isFilterHost("FAMILY.cloudflare-dns.com."))
        assertFalse(DnsFilter.isFilterHost("dns.google"))
        assertFalse(DnsFilter.isFilterHost(null))
    }

    @Test
    fun translatedPhrasesCatchArabicPages() {
        // What PhraseBookProvider would produce on an Arabic phone (strings as Pixel ships them).
        val ar = PhraseBook.ENGLISH
            .with(PhraseBook.Category.APP_INFO, setOf("فرض الإيقاف", "إلغاء التثبيت", "محو مساحة التخزين"))
            .with(PhraseBook.Category.DEV, setOf("تصحيح أخطاء usb"))
            .with(PhraseBook.Category.PRIVATE_DNS, setOf(PhraseBook.normalize("اسم مضيف مزوّد \u2068DNS\u2069 الخاص")))
            .with(PhraseBook.Category.SAFE_MODE, setOf("إعادة التشغيل في الوضع الآمن"))
            .with(PhraseBook.Category.A11Y_TOGGLE, setOf("استخدام esc"))

        val appInfo = listOf("معلومات التطبيق", "esc", "فتح", "إلغاء التثبيت", "فرض الإيقاف")
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", appInfo, phrases = ar).isTamperAttempt)
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", appInfo).isTamperAttempt)

        val dev = listOf("خيارات المطوّرين", "تصحيح أخطاء USB")
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", dev, protectionActive = true, phrases = ar).isTamperAttempt)

        // Bidi marks around the placeholder don't break matching.
        val dns = listOf("نظام أسماء النطاقات الخاص", "اسم مضيف مزوّد \u2068DNS\u2069 الخاص")
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", dns, protectionActive = true, phrases = ar).isTamperAttempt)

        assertTrue(TamperGuardDetector.isSafeModePrompt(listOf("إعادة التشغيل في الوضع الآمن"), ar))
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("esc", "استخدام esc"), phrases = ar).isTamperAttempt)

        // Ordinary Arabic Settings pages stay open.
        val apps = listOf("التطبيقات", "esc", "Chrome", "YouTube")
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", apps, protectionActive = true, phrases = ar).isTamperAttempt)
    }

    @Test
    fun dateTimePageBlockedButNotSystemList() {
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("Date & time", "Automatic date and time"), protectionActive = true).isTamperAttempt)
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("System", "Languages", "Date & time", "GMT+02:00"), protectionActive = true).isTamperAttempt)
        // Android 17 hides the switch row; the page title alone is enough.
        val page = listOf("Date & time", "Date", "Dec 8, 2026", "Time", "Time zone")
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", page, protectionActive = true, pageTitle = "Date & time").isTamperAttempt)
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("System", "Date & time"), protectionActive = true, pageTitle = "System").isTamperAttempt)
        val ar = PhraseBook.ENGLISH.with(PhraseBook.Category.DATE_TIME_TITLE, setOf("التاريخ والوقت"))
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("التاريخ", "الوقت"), protectionActive = true, phrases = ar, pageTitle = "التاريخ والوقت").isTamperAttempt)
    }

    @Test
    fun otherBrowsersRecognisedWithoutLinkQuery() {
        val none = emptySet<String>()
        assertTrue(LockdownController.isOtherBrowser("org.mozilla.firefox", none, "app.esc.hell"))
        assertTrue(LockdownController.isOtherBrowser("com.sec.android.app.sbrowser", none, "app.esc.hell"))
        assertTrue(LockdownController.isOtherBrowser("com.someone.fastbrowser", none, "app.esc.hell"))
        assertTrue(LockdownController.isOtherBrowser("com.x.y", setOf("com.x.y"), "app.esc.hell"))
        assertFalse(LockdownController.isOtherBrowser("com.android.chrome", setOf("com.android.chrome"), "app.esc.hell"))
        assertFalse(LockdownController.isOtherBrowser("com.ghisler.filebrowser", none, "app.esc.hell"))
        assertFalse(LockdownController.isOtherBrowser("com.whatsapp", none, "app.esc.hell"))
    }
}

/**
 * Test inputs that name blocked content are kept base64-encoded, so the source stays clean.
 * [d] decodes one back to the exact text the filter sees.
 */
private fun d(encoded: String): String = String(java.util.Base64.getDecoder().decode(encoded), Charsets.UTF_8)
