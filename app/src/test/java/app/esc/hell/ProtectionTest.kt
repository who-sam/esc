package app.esc.hell

import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.domain.ContentFilter
import app.esc.hell.domain.PhraseBook
import app.esc.hell.domain.SocialMedia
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
    fun catchesDisguisedSpellings() {
        listOf(
            d("cDBybg=="), d("cHIwbg=="), d("cCBvIHIgbg=="), d("eCBuIHggeA=="), d("eCB2aWRlb3M="), d("cG9ybiBodWI="), d("cnVsZSAzNA=="), d("cjM0"), d("eHh4eA=="), d("cG9vb3Ju"),
            d("Ym9vb2Jz"), d("aGVudGFpaQ=="), d("ZnJlZXBvcm4="), d("c2V4dmlkZW9z"), d("cG9ybm9ncmFmaWE="), d("0L/QvtGA0L3Qvg=="), d("cDBybmh1Yi5jb20="), d("cmVkZGl0LmNvbS9yL2dvbmV3aWxk")
        ).forEach { assertNotNull(it, ContentFilter.check(it)) }
    }

    @Test
    fun ambiguousWordsOnlyCountInPairs() {
        assertNotNull(ContentFilter.check(d("ZnJlZSBudWRlIHBpY3M=")))
        assertNotNull(ContentFilter.check(d("c2V4eSBnaXJscw==")))
        assertNotNull(ContentFilter.check(d("bmFrZWQgd29tZW4=")))
        assertNull(ContentFilter.check(d("bnVkZSBsaXBzdGljaw==")))
        assertNull(ContentFilter.check(d("bmFrZWQgZXllIGFzdHJvbm9teQ==")))
        assertNull(ContentFilter.check(d("c2V4IGVkdWNhdGlvbg==")))
        assertNull(ContentFilter.check(d("Ym9icyBidXJnZXJz")))
        assertNull(ContentFilter.check("java tutorial"))
        assertNull(ContentFilter.check(d("cG9yIG5vIHRlbmVyIHRpZW1wbw==")))
        assertNull(ContentFilter.check(d("ZnVuIHNmdyBtZW1lcw==")))
        assertNull(ContentFilter.check("maps.google.com/@30.04,31.23"))
    }

    @Test
    fun arabicSpellingsAndPrefixes() {
        listOf(d("2KfZhNiz2YPYsw=="), d("2YjYs9mD2LM="), d("2LPZkNmD2LM="), d("2KjYstin2LI="), d("2YHZitiv2YrZiCDYrNmG2LPZig=="), d("2LXZiNixINis2YbYs9mK2Kk="), d("2LXZiNixINiz2KfYrtmG2Kk=")).forEach {
            assertNotNull(it, ContentFilter.check(it))
        }
        listOf(d("2KfZhNis2YbYs9mK2Kkg2KfZhNmF2LXYsdmK2Kk="), d("2LXZiNixINin2YTYrNmG2LPZitip"), d("2KzZhtizINin2YTZhdmI2YTZiNiv"), d("2KfZg9mE2KfYqiDYs9in2K7Zhtip"), d("2LfZgtizINiz2KfYrtmG"), "رقص شرقي").forEach {
            assertNull(it, ContentFilter.check(it))
        }
    }

    @Test
    fun moreRecoverySearchesAllowed() {
        assertNull(ContentFilter.check(d("d2h5IGlzIHBvcm4gYmFk")))
        assertNull(ContentFilter.check(d("2K3Zg9mFINmF2LTYp9mH2K/YqSDYp9mE2KfYqNin2K3Zitip")))
        assertNull(ContentFilter.check(d("2KPYttix2KfYsSDYp9mE2KXYqNin2K3Zitip")))
        assertNotNull(ContentFilter.check(d("cG9ybmh1YiBzdG9w")))
    }

    @Test
    fun helpWordsDoNotSwitchOffThePairAndPhraseLayers() {
        // An ambiguous word with a media / people word stays blocked with a help word anywhere.
        assertNotNull(ContentFilter.check(d("bnVkZSBwaWNzIGhlbHA=")))
        assertNotNull(ContentFilter.check(d("d2h5IG51ZGUgcGljcw==")))
        assertNotNull(ContentFilter.check(d("c2V4eSBnaXJscyB3aHk=")))
        // A generic word with a media word is not a help search, whatever word is added.
        assertNotNull(ContentFilter.check(d("cG9ybiB2aWRlb3MgaGVscA==")))
        assertNotNull(ContentFilter.check(d("aGVscCBwb3JuIHZpZGVvcw==")))
        // Real help searches still go through.
        assertNull(ContentFilter.check(d("cG9ybiBhZGRpY3Rpb24=")))
        assertNull(ContentFilter.check(d("c2V4IGFkZGljdGlvbg==")))
        assertNull(ContentFilter.check(d("aG93IHRvIHF1aXQgcG9ybg==")))
    }

    @Test
    fun ownWordsCountInHelpSearchesToo() {
        assertNotNull(ContentFilter.check("how to quit someaccount", listOf("someaccount")))
        assertNull(ContentFilter.check("how to quit sugar", listOf("someaccount")))
    }

    @Test
    fun inAppSearchTitlesGetTheFullCheck() {
        assertNotNull(ContentFilter.checkInAppPage(listOf("Back", d("bnVkZSBwaWNzIC0gR29vZ2xlIFNlYXJjaA=="))))
        assertNotNull(ContentFilter.checkInAppPage(listOf(d("cG9ybiAtIEdvb2dsZSBTZWFyY2g="))))
        assertNotNull(ContentFilter.checkInAppPage(listOf(d("cG9ybmh1Yi5jb20="))))
        // Help searches and ordinary titles stay open.
        assertNull(ContentFilter.checkInAppPage(listOf(d("aG93IHRvIHF1aXQgcG9ybiAtIEdvb2dsZSBTZWFyY2g="))))
        assertNull(ContentFilter.checkInAppPage(listOf("weather tomorrow - Google Search", "Essex - Wikipedia")))
        // Words alone in an ordinary page title are not judged (only search-results titles are).
        assertNull(ContentFilter.checkInAppPage(listOf(d("c2V4IGFkZGljdGlvbg==") + " | Health News")))
        assertNotNull(ContentFilter.checkInAppPage(listOf("someaccount - Bing"), listOf("someaccount")))
    }

    @Test
    fun filterHandlesOddInput() {
        assertNull(ContentFilter.check("100% sure"))
        assertNull(ContentFilter.check("%zz%"))
        assertNull(ContentFilter.check(""))
        assertNull(ContentFilter.check(" a "))
        assertNotNull(ContentFilter.check(d("aHR0cHM6Ly93d3cuZ29vZ2xlLmNvbS9zZWFyY2g/cT0lRDglQjMlRDklODMlRDglQjM=")))
    }

    @Test
    fun finishedWaitOnlyOpensForAWhile() {
        val t0 = 1_000_000L
        val p = ProtectionState(active = true, exitRequestedAtMs = t0)
        val ready = t0 + ProtectionState.FALLBACK_EXIT_DELAY_MS
        assertTrue(p.isExitReady(ready))
        assertTrue(p.isExitReady(ready + ProtectionState.EXIT_WINDOW_MS - 1))
        assertFalse(p.isExitReady(ready + ProtectionState.EXIT_WINDOW_MS))
        assertTrue(p.isExitExpired(ready + ProtectionState.EXIT_WINDOW_MS))
        assertFalse(p.isExitExpired(ready))
    }

    @Test
    fun chromeCountsAsABrowserOnlyWhenAllAreBlocked() {
        val chrome = LockdownController.CHROME
        assertFalse(LockdownController.isOtherBrowser(chrome, setOf(chrome), "app.esc.hell"))
        assertTrue(LockdownController.isOtherBrowser(chrome, setOf(chrome), "app.esc.hell", includeChrome = true))
        assertTrue(LockdownController.isOtherBrowser("org.mozilla.firefox", emptySet(), "app.esc.hell"))
        assertFalse(LockdownController.isOtherBrowser("app.esc.hell", emptySet(), "app.esc.hell", includeChrome = true))
    }

    @Test
    fun appStoresAndGoogleAppOnlyWhenChosen() {
        assertTrue(LockdownController.isAppStore("com.android.vending"))
        assertFalse(LockdownController.isAppStore("com.whatsapp"))
        val google = LockdownController.GOOGLE_APP
        assertFalse(LockdownController.isOtherBrowser(google, emptySet(), "app.esc.hell"))
        assertTrue(LockdownController.isOtherBrowser(google, emptySet(), "app.esc.hell", includeChrome = true))
    }

    @Test
    fun geminiStaysOpenWhenEveryBrowserIsClosed() {
        val google = LockdownController.GOOGLE_APP
        val gemini = "com.google.android.apps.search.assistant.surfaces.voice.robin.main.MainActivity"
        val handOff = "com.google.android.apps.search.assistant.surfaces.voice.deeplinks.handlers.gateway.impl.MainAssistantDeeplinkAnimated"
        val search = "com.google.android.googlequicksearchbox.SearchActivity"
        assertFalse(LockdownController.isOtherBrowser(google, emptySet(), "app.esc.hell", includeChrome = true, googleScreen = gemini))
        assertFalse(LockdownController.isOtherBrowser(google, emptySet(), "app.esc.hell", includeChrome = true, googleScreen = handOff))
        assertTrue(LockdownController.isOtherBrowser(google, emptySet(), "app.esc.hell", includeChrome = true, googleScreen = search))
        assertTrue(LockdownController.isOtherBrowser(google, emptySet(), "app.esc.hell", includeChrome = true, googleScreen = null))
        assertFalse(LockdownController.isGeminiScreen("com.google.android.apps.search.assistant.surfaces.voice.robinhood.X"))
    }

    @Test
    fun installPromptBlockedOnlyWhenStoresAreClosed() {
        val install = listOf("Chrome Beta", "Do you want to install this app?", "Cancel", "Install")
        val update = listOf("esc", "Do you want to update this app?", "Cancel", "Update")
        val pkg = "com.google.android.packageinstaller"
        assertTrue(TamperGuardDetector.evaluateScreen(pkg, install, protectionActive = true, blockInstalls = true).isTamperAttempt)
        assertFalse(TamperGuardDetector.evaluateScreen(pkg, install, protectionActive = true, blockInstalls = false).isTamperAttempt)
        assertFalse(TamperGuardDetector.evaluateScreen(pkg, update, protectionActive = true, blockInstalls = true).isTamperAttempt)
    }

    @Test
    fun inAppPagesCheckSitesOnly() {
        assertNotNull(ContentFilter.checkSites(listOf("Back", d("cG9ybmh1Yi5jb20="), "Share")))
        assertNotNull(ContentFilter.checkSites(listOf(d("aHR0cHM6Ly9tLnh2aWRlb3MuY29tL3ZpZGVvMQ=="))))
        assertNull(ContentFilter.checkSites(listOf(d("SG93IHRvIHF1aXQgcG9ybiBmb3IgZ29vZA=="), "nytimes.com")))
    }

    @Test
    fun nickTheNameIsNotBlocked() {
        assertNull(ContentFilter.check(d("2YbZitmDINis2YjZhtin2LM=")))
        assertNotNull(ContentFilter.check(d("2YbZitmD")))
    }

    @Test
    fun socialPlatformsKeptOpenAreSkipped() {
        assertEquals(SocialMedia.IDS.size, SocialMedia.PLATFORMS.size)
        assertEquals("reddit", SocialMedia.platformOf("ml.docilealligator.infinityforreddit")?.id)
        assertFalse(SocialMedia.isApp("com.reddit.frontpage", keptOpen = setOf("reddit")))
        assertTrue(SocialMedia.isApp("com.instagram.android", keptOpen = setOf("reddit")))
        assertNull(SocialMedia.siteIn("https://old.reddit.com/r/all", keptOpen = setOf("reddit")))
        assertEquals("t.me", SocialMedia.siteIn("t.me/somechannel", keptOpen = setOf("reddit")))
        // Instagram and Threads are separate choices.
        assertNull(SocialMedia.siteIn("instagram.com", keptOpen = setOf("instagram")))
        assertEquals("threads.net", SocialMedia.siteIn("threads.net", keptOpen = setOf("instagram")))
        assertEquals("X (Twitter) and Reddit", SocialMedia.names(setOf("reddit", "x")))
        assertEquals("X (Twitter), Instagram, Threads and 1 more", SocialMedia.names(setOf("x", "instagram", "threads", "reddit")))
    }

    @Test
    fun socialMediaAppsAndSites() {
        assertTrue(SocialMedia.isApp("com.instagram.android"))
        assertTrue(SocialMedia.isApp("com.zhiliaoapp.musically"))
        assertFalse(SocialMedia.isApp("com.whatsapp"))
        assertTrue(SocialMedia.isApp("org.telegram.messenger"))
        assertTrue(SocialMedia.isApp("org.thunderdog.challegram"))
        assertEquals("t.me", SocialMedia.siteIn("t.me/somechannel"))
        assertEquals("telegram.org", SocialMedia.siteIn("web.telegram.org/k/"))
        assertEquals("x.com", SocialMedia.siteIn("x.com/home"))
        assertEquals("reddit.com", SocialMedia.siteIn("https://old.reddit.com/r/all"))
        assertEquals("instagram.com", SocialMedia.siteIn("m.instagram.com"))
        assertNull(SocialMedia.siteIn("netflix.com"))
        assertNull(SocialMedia.siteIn("example.com"))
        assertNull(SocialMedia.siteIn("Search Google or type URL"))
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
