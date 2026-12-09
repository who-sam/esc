package app.esc.hell.core.platform

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.util.Log
import app.esc.hell.domain.PhraseBook
import app.esc.hell.domain.PhraseBook.Category
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Builds a [PhraseBook] for the phone's current language by reading the system's own strings:
 * every English source phrase is found by value in the English string table of Settings,
 * the package installer, the framework, System UI and Chrome, and the same resource is then read
 * in the current locale. No translation lists to maintain, and OEMs that keep AOSP strings work.
 *
 * The scan runs once per (language, app versions) on a background thread and is cached.
 */
object PhraseBookProvider {
    private const val TAG = "EscPhrases"
    private const val PREFS = "esc_phrasebook"

    private val SOURCE_PACKAGES = listOf(
        "com.android.settings",
        "com.google.android.settings",
        "com.samsung.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.miui.securitycenter",
        "com.android.systemui",
        "android",
        "com.android.chrome"
    )

    @Volatile
    var current: PhraseBook = PhraseBook.ENGLISH
        private set

    private val io = Executors.newSingleThreadExecutor()

    /** Loads the cached book immediately and refreshes it in the background if stale. */
    fun init(context: Context) {
        val app = context.applicationContext
        val locale = systemLocale()
        io.execute {
            try {
                val key = cacheKey(app, locale)
                val prefs = app.deviceProtectedContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val cached = prefs.getString(key, null)
                current = if (cached != null) {
                    PhraseBook.ENGLISH + decode(cached)
                } else {
                    val extra = scan(app, locale)
                    prefs.edit().clear().putString(key, encode(extra)).apply()
                    PhraseBook.ENGLISH + extra
                }
                Log.i(TAG, "Phrase book ready for ${locale.toLanguageTag()} (cached=${cached != null})")
            } catch (e: Exception) {
                Log.w(TAG, "Phrase book failed, using English", e)
                current = PhraseBook.ENGLISH
            }
        }
    }

    /** The phone's language (not esc's own per-app language). */
    fun systemLocale(): Locale = Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()

    private fun cacheKey(context: Context, locale: Locale): String {
        val pm = context.packageManager
        val versions = SOURCE_PACKAGES.joinToString(",") { p ->
            runCatching {
                val info = pm.getPackageInfo(p, 0)
                if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toString() else @Suppress("DEPRECATION") info.versionCode.toString()
            }.getOrDefault("-")
        }
        return "${locale.toLanguageTag()}|$versions|v7"
    }

    /** Translations only (English is always included separately). */
    fun scan(context: Context, locale: Locale = systemLocale()): PhraseBook {
        var book = PhraseBook.ENGLISH.copy(
            appInfoActions = emptySet(), deactivateAdmin = emptySet(), accessibilityToggle = emptySet(),
            devOptions = emptySet(), privateDns = emptySet(), vpn = emptySet(), factoryReset = emptySet(),
            users = emptySet(), privateSpaceSetup = emptySet(), dateTime = emptySet(), dateTimeTitle = emptySet(), safeMode = emptySet(),
            browserSecureDns = emptySet(), incognito = emptySet(), uninstallDialog = emptySet(),
            installDialog = emptySet()
        )
        if (locale.language == "en") return book

        val wanted = HashMap<String, MutableList<Category>>()
        PhraseBook.TRANSLATION_SOURCES.forEach { (cat, list) ->
            list.forEach { wanted.getOrPut(PhraseBook.normalize(it)) { mutableListOf() }.add(cat) }
        }

        val found = HashMap<Category, MutableSet<String>>()
        for (pkg in SOURCE_PACKAGES) {
            val pair = resourcesFor(context, pkg, locale) ?: continue
            val (en, loc) = pair
            val pkgId = if (pkg == "android") 0x01 else 0x7f
            try {
                forEachStringId(en, pkgId) { id ->
                    val enValue = try { en.getString(id) } catch (_: Exception) { return@forEachStringId }
                    val cats = wanted[PhraseBook.normalize(enValue)] ?: return@forEachStringId
                    val localized = try { loc.getString(id) } catch (_: Exception) { return@forEachStringId }
                    val text = PhraseBook.normalize(localized.replace("%1\$s", "esc").replace("%s", "esc"))
                    if (text.isNotBlank() && text != PhraseBook.normalize(enValue)) {
                        cats.forEach { found.getOrPut(it) { mutableSetOf() }.add(text) }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "scan $pkg failed", e)
            }
        }
        found.forEach { (cat, set) -> book = book.with(cat, set) }
        Log.i(TAG, "Translated ${found.values.sumOf { it.size }} phrases for ${locale.toLanguageTag()}")
        return book
    }

    /**
     * English and localized Resources for a package. Each comes from its own configuration context
     * (sharing one AssetManager between two Resources makes both return the last locale set).
     */
    private fun resourcesFor(context: Context, pkg: String, locale: Locale): Pair<Resources, Resources>? = try {
        val base = if (pkg == "android") context else context.createPackageContext(pkg, 0)
        fun forLocale(l: Locale): Resources {
            val conf = Configuration(base.resources.configuration).apply { setLocale(l) }
            return base.createConfigurationContext(conf).resources
        }
        forLocale(Locale.US) to forLocale(locale)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (e: Exception) {
        Log.w(TAG, "resources for $pkg", e)
        null
    }

    /** Walks every "string" type of a package's resource table. */
    private inline fun forEachStringId(res: Resources, pkgId: Int, block: (Int) -> Unit) {
        for (type in 1..0xFF) {
            val typeBase = (pkgId shl 24) or (type shl 16)
            val typeName = (0 until 8).firstNotNullOfOrNull { e ->
                try { res.getResourceTypeName(typeBase or e) } catch (_: Exception) { null }
            } ?: continue
            if (typeName != "string") continue
            var misses = 0
            var entry = 0
            while (entry <= 0xFFFF && misses < 512) {
                val id = typeBase or entry
                val exists = try {
                    res.getResourceTypeName(id); true
                } catch (_: Exception) {
                    false
                }
                if (exists) {
                    misses = 0
                    block(id)
                } else {
                    misses++
                }
                entry++
            }
        }
    }

    private fun encode(book: PhraseBook): String = JSONObject().apply {
        Category.entries.forEach { c -> put(c.name, JSONArray(setFor(book, c).toList())) }
    }.toString()

    private fun decode(raw: String): PhraseBook {
        val o = JSONObject(raw)
        var book = PhraseBook.ENGLISH
        Category.entries.forEach { c ->
            val arr = o.optJSONArray(c.name) ?: return@forEach
            book = book.with(c, (0 until arr.length()).map { arr.getString(it) }.toSet())
        }
        return book
    }

    private fun setFor(b: PhraseBook, c: Category): Set<String> = when (c) {
        Category.APP_INFO -> b.appInfoActions
        Category.DEACTIVATE -> b.deactivateAdmin
        Category.A11Y_TOGGLE -> b.accessibilityToggle
        Category.DEV -> b.devOptions
        Category.PRIVATE_DNS -> b.privateDns
        Category.VPN -> b.vpn
        Category.RESET -> b.factoryReset
        Category.USERS -> b.users
        Category.PRIVATE_SPACE -> b.privateSpaceSetup
        Category.DATE_TIME -> b.dateTime
        Category.DATE_TIME_TITLE -> b.dateTimeTitle
        Category.SAFE_MODE -> b.safeMode
        Category.BROWSER_DNS -> b.browserSecureDns
        Category.INCOGNITO -> b.incognito
        Category.UNINSTALL -> b.uninstallDialog
        Category.INSTALL -> b.installDialog
    }
}
