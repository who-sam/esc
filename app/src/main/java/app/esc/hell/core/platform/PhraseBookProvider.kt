package app.esc.hell.core.platform

import android.annotation.SuppressLint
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
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Builds a [PhraseBook] for the phone's current language by reading the system's own strings:
 * every English source phrase is found in the English string table of Settings, the package
 * installer, the framework, System UI, the VPN dialogs and Chrome, and the same resource is then
 * read in the current locale. No translation lists to maintain, and OEMs that keep AOSP strings work.
 *
 * The scan runs once per (language, app versions) on a background thread and is cached. It runs
 * in two passes: known AOSP resource names first (milliseconds), then the full string-table walk.
 *
 * While the book may not match the phone's language ([isStale]), the guard fails closed: any
 * guarded Settings page that mentions esc is backed out of (see TamperGuardDetector).
 */
object PhraseBookProvider {
    private const val TAG = "EscPhrases"
    private const val PREFS = "esc_phrasebook"
    private const val CACHE_VERSION = "v9"
    private const val RETRY_DELAY_MS = 30_000L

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
        "com.android.vpndialogs",
        "android",
        "com.android.chrome"
    )

    /**
     * The categories that protect esc itself. Once these are translated for the current language,
     * the book is good enough to stop failing closed, even while the full walk still runs.
     */
    private val CRITICAL = listOf(Category.APP_INFO, Category.DEACTIVATE, Category.A11Y_TOGGLE)

    @Volatile
    var current: PhraseBook = PhraseBook.ENGLISH
        private set

    /**
     * True until a book built for the phone's current language and app versions is in place:
     * at process start, after a language change or a Settings / Chrome update, and while a
     * rescan runs. English phones are never stale once [init] has run.
     */
    @Volatile
    var isStale: Boolean = Resources.getSystem().configuration.locales[0]?.language != "en"
        private set

    private val io = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "esc-phrases").apply { isDaemon = true } }
    private val generation = AtomicInteger()

    /** The language the current book was completed for. */
    @Volatile
    private var loadedTag: String? = null
    private const val MAX_RETRIES = 3

    /**
     * True when an install or update of [packageName] can change the strings the book is built
     * from. Package broadcasts for other apps need no rescan.
     */
    fun isSourcePackage(packageName: String?): Boolean = packageName != null && packageName in SOURCE_PACKAGES

    /** Loads the cached book at once and refreshes it in the background when it is out of date. */
    fun init(context: Context) {
        val app = context.applicationContext
        val locale = systemLocale()
        val gen = generation.incrementAndGet()
        // Fail closed from this moment on, not only once the background load starts.
        if (loadedTag != locale.toLanguageTag() && locale.language != "en") isStale = true
        io.execute { load(app, locale, gen, attempt = 0) }
    }

    private fun load(app: Context, locale: Locale, gen: Int, attempt: Int) {
        // A newer request (another language change) supersedes this one.
        if (gen != generation.get()) return
        try {
            val key = cacheKey(app, locale)
            val prefs = app.deviceProtectedContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val cached = prefs.getString(key, null)
            if (cached != null) {
                current = PhraseBook.ENGLISH + decode(cached)
                loadedTag = locale.toLanguageTag()
                isStale = false
                Log.i(TAG, "Phrase book ready for ${locale.toLanguageTag()} (cached)")
                return
            }
            if (locale.language == "en") {
                current = PhraseBook.ENGLISH
                loadedTag = locale.toLanguageTag()
                isStale = false
                prefs.edit().clear().putString(key, encode(PhraseBook.EMPTY)).apply()
                return
            }
            // Until the rescan is done, the last book still guards, added to whatever is loaded:
            // better than English only. One for the same language (only app versions changed) is
            // trusted; any other leaves the guard failing closed.
            val tag = locale.toLanguageTag()
            val sameLanguage = prefs.all.entries.firstOrNull { (k, v) -> k.startsWith("$tag|") && v is String }
            val previous = (sameLanguage ?: prefs.all.entries.firstOrNull { (_, v) -> v is String })
                ?.let { (_, v) -> runCatching { decode(v as String) }.getOrNull() }
            if (previous != null) current = current + previous
            isStale = sameLanguage == null || previous == null

            val quick = scanKnownNames(app, locale)
            current = current + quick
            if (CRITICAL.all { quick[it].isNotEmpty() }) isStale = false

            val full = quick + scan(app, locale)
            if (gen != generation.get()) return
            prefs.edit().clear().putString(key, encode(full)).apply()
            current = PhraseBook.ENGLISH + full
            loadedTag = locale.toLanguageTag()
            isStale = false
            Log.i(TAG, "Phrase book ready for ${locale.toLanguageTag()} (${full.size} translations)")
        } catch (e: Exception) {
            // Keep whatever guards now and stay stale (fail closed); retry a few times.
            Log.w(TAG, "Phrase book scan failed", e)
            if (attempt < MAX_RETRIES) {
                io.schedule({ load(app, locale, gen, attempt + 1) }, RETRY_DELAY_MS, TimeUnit.MILLISECONDS)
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
        return "${locale.toLanguageTag()}|$versions|$CACHE_VERSION"
    }

    /** English source phrase (normalised) to the categories that use it. */
    private fun wantedPhrases(): Map<String, List<Category>> {
        val wanted = HashMap<String, MutableList<Category>>()
        PhraseBook.TRANSLATION_SOURCES.forEach { (cat, list) ->
            list.forEach { wanted.getOrPut(PhraseBook.normalize(it)) { mutableListOf() }.add(cat) }
        }
        return wanted
    }

    /**
     * Fast pass: looks up the AOSP resource names in [PhraseBook.KNOWN_RESOURCE_NAMES]. Each hit
     * only counts when its English value is one of the source phrases.
     */
    @SuppressLint("DiscouragedApi") // getIdentifier is the point: it's the fast path.
    fun scanKnownNames(context: Context, locale: Locale = systemLocale()): PhraseBook {
        if (locale.language == "en") return PhraseBook.EMPTY
        val wanted = wantedPhrases()
        val found = HashMap<Category, MutableSet<String>>()
        for (pkg in SOURCE_PACKAGES) {
            val (en, loc) = resourcesFor(context, pkg, locale) ?: continue
            PhraseBook.KNOWN_RESOURCE_NAMES.values.flatten().distinct().forEach { name ->
                val id = runCatching { en.getIdentifier(name, "string", pkg) }.getOrDefault(0)
                if (id != 0) collect(id, en, loc, wanted, found)
            }
        }
        return found.toBook()
    }

    /** Full pass: every string of every source package (translations only; English is separate). */
    fun scan(context: Context, locale: Locale = systemLocale()): PhraseBook {
        if (locale.language == "en") return PhraseBook.EMPTY
        val wanted = wantedPhrases()
        val found = HashMap<Category, MutableSet<String>>()
        for (pkg in SOURCE_PACKAGES) {
            val (en, loc) = resourcesFor(context, pkg, locale) ?: continue
            val pkgId = if (pkg == "android") 0x01 else 0x7f
            try {
                forEachStringId(en, pkgId) { id -> collect(id, en, loc, wanted, found) }
            } catch (e: Exception) {
                Log.w(TAG, "scan $pkg failed", e)
            }
        }
        Log.i(TAG, "Translated ${found.values.sumOf { it.size }} phrases for ${locale.toLanguageTag()}")
        return found.toBook()
    }

    private fun collect(id: Int, en: Resources, loc: Resources, wanted: Map<String, List<Category>>, found: MutableMap<Category, MutableSet<String>>) {
        val enValue = try { en.getString(id) } catch (_: Exception) { return }
        val cats = wanted[PhraseBook.normalize(enValue)] ?: return
        val localized = try { loc.getString(id) } catch (_: Exception) { return }
        val text = PhraseBook.normalize(localized.replace("%1\$s", "esc").replace("%s", "esc"))
        if (text.isNotBlank() && text != PhraseBook.normalize(enValue)) {
            cats.forEach { found.getOrPut(it) { mutableSetOf() }.add(text) }
        }
    }

    private fun Map<Category, Set<String>>.toBook(): PhraseBook =
        entries.fold(PhraseBook.EMPTY) { book, (cat, set) -> book.with(cat, set) }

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
        Category.entries.forEach { c -> put(c.name, JSONArray(book[c].toList())) }
    }.toString()

    private fun decode(raw: String): PhraseBook {
        val o = JSONObject(raw)
        return Category.entries.fold(PhraseBook.EMPTY) { book, c ->
            val arr = o.optJSONArray(c.name) ?: return@fold book
            book.with(c, (0 until arr.length()).map { arr.getString(it) }.toSet())
        }
    }
}
