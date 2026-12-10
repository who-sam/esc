package app.esc.hell.domain

import java.net.URLDecoder

/**
 * Decides whether what's typed / shown in a browser address bar (or a page's search box) is on the
 * blocked list.
 *
 * Layers, cheapest first:
 *  1. Known blocked domains (exact host or any subdomain) and host names containing an unambiguous
 *     blocked fragment ([HOST_FRAGMENTS]), also when written with look-alike digits.
 *  2. Words: whole-word matches, so "Essex" or "Middlesex" never trigger. Each word is also tried
 *     with look-alike digits undone, stretched letters squeezed, Arabic spelling variants and
 *     prefixes removed, and glued to its neighbour (a name split in two, or typed letter by letter).
 *     A few fragments are unambiguous, so they count inside longer words too.
 *  3. Pairs: an ambiguous word together with a media / people word ("pics", "girls").
 *  4. Fixed phrases and the user's own words.
 *
 * Searches for help with quitting ("... addiction") are not blocked, but site names still are, and
 * so is any search that also asks for media or people ("pics", "videos"): a help word added to such
 * a search doesn't switch the pair and phrase layers off.
 * The family DNS filter is the main wall; this catches searches and anything the DNS misses.
 */
object ContentFilter {

    /**
     * The word, site and phrase lists below are stored base64-encoded so the source stays clean.
     * [d] turns each entry back into plain text once, when esc starts.
     */
    private fun d(encoded: String): String = String(java.util.Base64.getDecoder().decode(encoded), Charsets.UTF_8)

    // Declared first: the word sets below are normalised with these while the object initialises.
    private val ARABIC_PREFIXES = listOf("وال", "بال", "فال", "كال", "لل", "ال", "و", "ب", "ف", "ل")
    private val ARABIC_MARKS = Regex("[\\u064B-\\u0652\\u0670\\u0640]") // harakat, dagger alef, tatweel

    val BLOCKED_DOMAINS: List<String> = listOf(
        d("cG9ybmh1Yi5jb20="), d("eHZpZGVvcy5jb20="), d("eG54eC5jb20="), d("eGhhbXN0ZXIuY29t"), d("cmVkdHViZS5jb20="), d("eW91cG9ybi5jb20="),
        d("dHViZTguY29t"), d("c3BhbmtiYW5nLmNvbQ=="), d("ZXBvcm5lci5jb20="), d("dHh4eC5jb20="), d("aHFwb3JuZXIuY29t"), d("YmVlZy5jb20="),
        d("cG9ybi5jb20="), d("eW91aml6ei5jb20="), d("dG5hZmxpeC5jb20="), d("ZHJ0dWJlci5jb20="), d("c3VucG9ybm8uY29t"), d("cG9ybnRyZXguY29t"),
        d("ZmFwZWxsby5jb20="), d("bW90aGVybGVzcy5jb20="), d("aGVhdnktci5jb20="), d("ZWZ1a3QuY29t"), d("dGh1bWJ6aWxsYS5jb20="), d("cG9ybm9uZS5jb20="),
        d("YnJhenplcnMuY29t"), d("YmFuZ2Jyb3MuY29t"), d("cmVhbGl0eWtpbmdzLmNvbQ=="), d("bmF1Z2h0eWFtZXJpY2EuY29t"), d("bW9mb3MuY29t"),
        d("b25seWZhbnMuY29t"), d("ZmFuc2x5LmNvbQ=="), d("bWFueXZpZHMuY29t"), d("Y2xpcHM0c2FsZS5jb20="), d("cG9ybnBpY3MuY29t"),
        d("Y2hhdHVyYmF0ZS5jb20="), d("c3RyaXBjaGF0LmNvbQ=="), d("Ym9uZ2FjYW1zLmNvbQ=="), d("bGl2ZWphc21pbi5jb20="), d("Y2FtNC5jb20="), d("Y2Ftc29kYS5jb20="),
        d("bXlmcmVlY2Ftcy5jb20="), d("ZmxpcnQ0ZnJlZS5jb20="), d("aW1saXZlLmNvbQ=="), d("amVya21hdGUuY29t"),
        d("cnVsZTM0Lnh4eA=="), d("cnVsZTM0LnBhaGVhbC5uZXQ="), d("Z2VsYm9vcnUuY29t"), d("ZTYyMS5uZXQ="), d("bmhlbnRhaS5uZXQ="), d("aGVudGFpaGF2ZW4ueHh4"),
        d("aGFuaW1lLnR2"), d("aGVudGFpMnJlYWQuY29t"), d("ZS1oZW50YWkub3Jn"), d("ZXhoZW50YWkub3Jn"), d("bHVzY2lvdXMubmV0"), d("Zjk1em9uZS50bw=="),
        d("bGl0ZXJvdGljYS5jb20="), d("c2V4LmNvbQ=="), d("NHR1YmUuY29t"), d("cG9ybm94by5jb20="), d("aXh4eC5jb20="), d("cG9ybmRpZy5jb20="),
        d("eHh4YnVua2VyLmNvbQ=="), d("bnV2aWQuY29t"), d("c2x1dGxvYWQuY29t"), d("dnBvcm4uY29t"), d("ZnVxLmNvbQ=="), d("cG9ybmhhdC5jb20="),
        d("cG9ybmt0dWJlLmNvbQ=="), d("eG96aWxsYS5jb20="), d("YW55c2V4LmNvbQ=="), d("Y2xpcGh1bnRlci5jb20="), d("ZXJvcHJvZmlsZS5jb20="),
        d("ZXJvbWUuY29t"), d("dGhvdGh1Yi50dg=="), d("Y29vbWVyLnN1"), d("Y29vbWVyLnBhcnR5"), d("a2Vtb25vLnN1"), d("c2ltcGNpdHkuc3U="),
        d("cmVkZ2lmcy5jb20="), d("c2Nyb2xsbGVyLmNvbQ=="), d("c3h5cHJuLmNvbQ=="), d("cG9ybnR1YmUuY29t"), d("cG9ybmVyYnJvcy5jb20="),
        d("eGhhbXN0ZXJsaXZlLmNvbQ=="), d("eHZpZGVvcy5yZWQ="), d("eHZpZGVvczIuY29t"), d("eHZpZGVvczMuY29t"), d("eG54eC50dg=="), d("eHh4LmNvbQ=="),
        d("bm9vZGxlbWFnYXppbmUuY29t"), d("ZmlrZmFwLmNvbQ=="), d("dGhlcG9ybmR1ZGUuY29t"), d("cG9ybmdhbWVzLmNvbQ=="), d("bnV0YWt1Lm5ldA=="),
        d("c3h5cHJuLm5ldA=="), d("ZGFmdHNleC5jb20="), d("cG9ybm9iYWUuY29t"), d("c2V4dmlkLnh4eA=="), d("YXpudWRlLmNvbQ=="), d("YW5jZW5zb3JlZC5jb20=")
    )

    /** Fragments that only ever appear in blocked host names. */
    private val HOST_FRAGMENTS = listOf(
        d("cG9ybg=="), d("eHh4"), d("aGVudGFp"), d("eHZpZGVv"), d("eG54eA=="), d("eGhhbXN0ZXI="), d("cmVkdHViZQ=="), d("eW91cG9ybg=="), d("YnJhenplcnM="),
        d("b25seWZhbnM="), d("bnNmdw=="), d("cnVsZTM0"), d("Y2hhdHVyYmF0ZQ=="), d("c3RyaXBjaGF0"), d("c2V4Y2Ft"), d("Y2FtZ2lybA=="), d("ZmFwZWxsbw=="),
        d("c3BhbmtiYW5n"), d("bnVkZXM="), d("bWlsZg=="), d("ZXNjb3J0"), d("eG51ZGVz"), d("c2V4dmlk"), d("bnVkaXR5")
    )

    /** Fragments that count even inside a longer word (extra letters before or after, other languages). */
    private val WORD_FRAGMENTS = listOf(
        d("cG9ybg=="), d("0L/QvtGA0L0="), d("eHZpZGVv"), d("eG54eA=="), d("eGhhbXN0ZXI="), d("aGVudGFp"), d("b25seWZhbnM="), d("YnJhenplcnM="), d("Y2hhdHVyYmF0ZQ=="),
        d("c3RyaXBjaGF0"), d("c3BhbmtiYW5n"), d("bnNmdw=="), d("eW91aml6eg=="), d("cmVkZ2lmcw==")
    )

    /** Whole words (any script). Stored normalised, see [normalizeWord]. */
    private val BLOCKED_WORDS: Set<String> = setOf(
        d("cG9ybg=="), d("cG9ybm8="), d("cG9ybnM="), d("cG9ybm9ncmFwaHk="), d("cG9ybm9ncmFwaGlj"), d("cG9ybmh1Yg=="), d("cHJvbg=="),
        d("eHh4"), d("aGVudGFp"), d("bnNmdw=="), d("eHZpZGVvcw=="), d("eHZpZGVv"), d("eG54eA=="), d("eGhhbXN0ZXI="), d("cmVkdHViZQ=="), d("eW91cG9ybg=="), d("b25seWZhbnM="),
        d("b25seWZhbg=="), d("ZmFuc2x5"), d("YnJhenplcnM="), d("cnVsZTM0"), d("cjM0"), d("bnVkZXM="), d("bnVkaXR5"), d("bWlsZg=="), d("Ymxvd2pvYg=="), d("aGFuZGpvYg=="),
        d("cHVzc3k="), d("Ym9vYnM="), d("Ym9vYmllcw=="), d("dGl0cw=="), d("dGl0dHk="), d("dGl0dGllcw=="), d("Y3Vtc2hvdA=="), d("Y3JlYW1waWU="), d("Z2FuZ2Jhbmc="),
        d("dGhyZWVzb21l"), d("c3RyaXBjaGF0"), d("Y2hhdHVyYmF0ZQ=="), d("Ym9uZ2FjYW1z"), d("bGl2ZWphc21pbg=="), d("Y2Ftc29kYQ=="), d("bXlmcmVlY2Ftcw=="),
        d("Y2FtZ2lybA=="), d("Y2FtZ2lybHM="), d("Y2Ftd2hvcmU="), d("c2V4Y2Ft"), d("c2V4Y2Ftcw=="), d("ZXJvdGlj"), d("ZXJvdGljYQ=="), d("aGVudGFpaGF2ZW4="),
        d("bmhlbnRhaQ=="), d("c2V4dGluZw=="), d("ZmFw"), d("ZmFwcGluZw=="), d("amF2"), d("Z29uZXdpbGQ="), d("dXBza2lydA=="), d("bmlwc2xpcA=="), d("c3RlcHNpcw=="),
        d("YnVra2FrZQ=="), d("ZGVlcHRocm9hdA=="), d("c3BhbmtiYW5n"), d("ZXBvcm5lcg=="), d("eW91aml6eg=="), d("bW90aGVybGVzcw=="), d("cmVkZ2lmcw=="), d("ZXJvbWU="),
        d("eGhhbXN0ZXJsaXZl"), d("YmVlZw=="), d("dG5hZmxpeA=="), d("c2V4dmlkZW8="), d("c2V4dmlkZW9z"), d("c2V4bW92aWU="), d("c2V4bW92aWVz"), d("ZnJlZXNleA=="),
        d("c2V4Y2hhdA=="), d("bGl2ZXNleA=="), d("aG90c2V4"), d("c2V4dGFwZQ=="), d("c2V4eQ==") + d("dmlkZW8="),
        // Other languages
        d("0L/QvtGA0L3Qvg=="), d("0L/QvtGA0L3Rg9GF0LA="), d("dGV0YXM="), d("Zm9sbGFuZG8="), d("c2lracWf"), d("c2lraXM="), d("bmFja3Q=") + d("YmlsZGVy"),
        // Arabic (normalised: plain alef, ه for ة, ي for ى)
        d("2LPZg9iz"), d("2LPZg9iz2Yo="), d("2YbZitmD"), d("2YbZitin2YPZhw=="), d("2YXZhtmK2YjZgw=="), d("2YXZhtmK2YjZg9mH"), d("2KfYqNin2K3Zig=="), d("2KfYqNin2K3ZitmH"), d("2KjZiNix2YY="), d("2KjZiNix2YbZiA=="), d("2LnYp9ix2YrYp9iq"),
        d("2LnYp9ix2YrZhw=="), d("2LPYrdin2YI="), d("2LTYsdmF2YjYt9mH"), d("2LTYsdin2YXZiti3"), d("2YLYrdio2Yc="), d("2YXYqtmG2KfZg9mH"), d("2KjYstin2LI="), d("2LfZitiy"), d("2YPYsw=="), d("2LLYqA=="), d("2KfZgdmE2KfZhQ==") + d("2LPZg9iz")
    ).map(::normalizeWord).toSet()

    /** Multi-word phrases matched on the normalised text. */
    private val BLOCKED_PHRASES = listOf(
        d("c2V4IHZpZGVv"), d("c2V4IHZpZGVvcw=="), d("c2V4IHRhcGU="), d("c2V4IG1vdmll"), d("c2V4IG1vdmllcw=="), d("c2V4IHNjZW5l"), d("c2V4IHNjZW5lcw=="),
        d("ZnJlZSBzZXg="), d("c2V4IGNoYXQ="), d("c2V4IGNhbQ=="), d("bGl2ZSBzZXg="), d("aG90IGdpcmxzIG5ha2Vk"), d("Z2lybHMgbmFrZWQ="), d("bGVha2VkIG51ZGVz"),
        d("b25seSBmYW5z"), d("YWR1bHQgdmlkZW8="), d("YWR1bHQgdmlkZW9z"), d("YWR1bHQgbW92aWU="), d("YWR1bHQgbW92aWVz"), d("eHh4IHZpZGVv"),
        d("cnVsZSAzNA=="), d("ZGljayBwaWNz"), d("ZGljayBwaWM="), d("amVyayBvZmY="),
        d("2KfZgdmE2KfZhSDYs9mD2LM="), d("2YXZgtin2LfYuSDYs9mD2LM="), d("2YHZitiv2YrZiCDYs9mD2LM="), d("2LXZiNixINiz2YPYsw=="), d("2YbZitmDINiz2KfYrtmG")
    ).map { p -> p.split(' ').joinToString(" ", transform = ::normalizeWord) }

    /** Ambiguous words: they only count next to a word from [PAIR_SUBJECTS] (with "pics" yes, with "lipstick" no). */
    private val PAIR_TRIGGERS = setOf(
        d("bnVkZQ=="), d("bmFrZWQ="), d("c2V4eQ=="), d("dG9wbGVzcw=="), d("c2V4"), d("czN4"), d("c2V4ZQ=="), d("0YHQtdC60YE="), d("bmFja3Q="), d("bmFja3Rl"), d("ZGVzbnVkYQ=="), d("ZGVzbnVkYXM="),
        d("4KS44KWH4KSV4KWN4KS4"), d("2KzZhtiz"), d("2KzZhtiz2Yo="), d("2KzZhtiz2YrZhw=="), d("2LnYp9ix2Yo="), d("2LnYsdmK2KfZhg=="), d("2LnYsdmK2KfZhtmH"), d("2LPYp9iu2YY="), d("2LPYp9iu2YbZhw=="), d("2LPZg9iz2YrZhw==")
    ).map(::normalizeWord).toSet()

    private val PAIR_SUBJECTS = setOf(
        "video", "videos", "vid", "vids", "clip", "clips", "movie", "movies", "film", "films", "pic", "pics",
        "photo", "photos", "picture", "pictures", "image", "images", "gif", "gifs", "girl", "girls", "woman",
        "women", "teen", "teens", "babe", "babes", "celeb", "celebs", "celebrity", "celebrities", "actress",
        "actresses", "leak", "leaked", "leaks", "cam", "cams", "chat", "live", "tape", "scene", "scenes",
        "selfie", "selfies", "snapchat", "telegram", "hd", "free", "hot",
        "видео", "фото", "девушки", "bilder", "fotos", "chicas",
        "فيديو", "فديو", "فيديوهات", "افلام", "فلم", "فيلم", "مقاطع", "مقطع", "صور", "بنات", "بنت", "نساء",
        "نسوان", "مشاهد", "رقص", "لايف"
    ).map(::normalizeWord).toSet()

    /** Searching for help to quit must never be blocked (domains and site names still are). */
    private val RECOVERY_WORDS = setOf(
        "addiction", "addicted", "addict", "addictive", "quit", "quitting", "stop", "stopping", "recovery",
        "recover", d("bm9mYXA="), "help", "therapy", "therapist", "relapse", "urge", "urges", "rehab", "overcome",
        "effects", "harm", "harms", "harmful", "dangers", "dangerous", "brain", "science", "research",
        "study", "studies", "why", "blocker", "filter",
        "ادمان", "الادمان", "علاج", "اقلاع", "الاقلاع", "التخلص", "ترك", "توبه", "التوبه", "اضرار", "حكم",
        "خطر", "مخاطر", "تعافي", "التعافي", "اقلع"
    ).map(::normalizeWord).toSet()

    /** Words someone looking for help would use; only these are exempt in a recovery search. */
    private val GENERIC_WORDS = setOf(
        d("cG9ybg=="), d("cG9ybm8="), d("cG9ybnM="), d("cG9ybm9ncmFwaHk="), d("cG9ybm9ncmFwaGlj"), d("cG9ybm9ncmFmaWE="), d("cG9ybm9ncmFwaGll"), d("cG9ybm9ncmFmaWU="),
        d("0L/QvtGA0L3Qvg=="), d("0L/QvtGA0L3QvtCz0YDQsNGE0LjRjw=="), d("bnNmdw=="), d("bnVkaXR5"), d("ZXJvdGlj"), d("ZXJvdGljYQ=="), d("c2V4dGluZw=="), d("ZmFw"), d("ZmFwcGluZw=="),
        d("2KfYqNin2K3Zig=="), d("2KfYqNin2K3ZitmH"), d("2KfZhNin2KjYp9it2YrZhw=="), d("2KfZhNin2KjYp9it2Yo="), d("2KjZiNix2YY="), d("2KjZiNix2YbZiA=="), d("2LPZg9iz"), d("2KfZhNin2KjYp9it2YrYp9iq"), d("2KfYqNin2K3Zitin2Ko=")
    ).map(::normalizeWord).toSet()

    /** Look-alike digits and symbols (0 for o, 1 for i, 3 for e, @ for a...). */
    private val LEET = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '@' to 'a', '$' to 's')


    private val HOST_REGEX = Regex("""(?:[a-z0-9-]+\.)+[a-z]{2,24}""")
    private val STRAY_PERCENT = Regex("%(?![0-9a-f]{2})")

    /**
     * A page title of the form "<query> - <search engine>" (an app's built-in browser shows the
     * results page title, and with it what was searched).
     */
    private val SEARCH_TITLE = Regex(
        """^(.{2,160}?)\s+[-–—|·]\s+(?:google(?: search)?|bing|duckduckgo|yahoo(?: search)?|yandex|ecosia|brave search|startpage(?: search)?|qwant|search)$""",
        RegexOption.IGNORE_CASE
    )
    private val WORD_SPLIT = Regex("""[^\p{L}\p{N}@$]+""")
    private val ONLY_X = Regex("x{3,}")

    /** Everyday word pairs that glue into a blocked word ("por no" in Spanish). */
    private val BIGRAM_IGNORE = setOf(d("cG9ybm8="))

    /** Blocked words keyed by their squeezed form (repeated letters collapsed), for stretched spellings. */
    private val SQUEEZED_BLOCKED: Set<String> =
        (BLOCKED_WORDS + WORD_FRAGMENTS).map(::squeeze).filter { it.length >= 3 }.toSet()

    /** Lowercase; Arabic letters unified (أ إ آ -> ا, ة -> ه, ى -> ي) and diacritics removed. */
    fun normalizeWord(w: String): String = w.lowercase()
        .replace(ARABIC_MARKS, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ة', 'ه').replace('ى', 'ي')

    private fun squeeze(w: String): String {
        val sb = StringBuilder(w.length)
        for (ch in w) if (sb.isEmpty() || sb.last() != ch) sb.append(ch)
        return sb.toString()
    }

    private fun deLeet(w: String): String =
        if (w.any { it in LEET } && w.any { it.isLetter() }) w.map { LEET[it] ?: it }.joinToString("") else w

    private fun isArabic(w: String) = w.isNotEmpty() && w[0] in '؀'..'ۿ'

    /** Spellings to try for one word: as typed, digits undone, Arabic prefixes removed. */
    private fun variants(w: String): Set<String> {
        val out = LinkedHashSet<String>()
        val clean = w.filter { it != '@' && it != '$' }
        out += clean
        out += deLeet(w)
        if (isArabic(w)) {
            ARABIC_PREFIXES.firstOrNull { w.startsWith(it) && w.length - it.length >= 3 }?.let { out += w.removePrefix(it) }
        }
        return out.filter { it.isNotEmpty() }.toSet()
    }

    /** [recovery]: a help search without media / people words, where generic words are exempt. */
    private fun wordHit(word: String, recovery: Boolean): String? {
        for (v in variants(word)) {
            if (recovery && v in GENERIC_WORDS) return null
            if (v in BLOCKED_WORDS) return v
            if (ONLY_X.matches(v)) return v
            WORD_FRAGMENTS.firstOrNull { v.contains(it) }?.let { return v }
            if (v != squeeze(v) && squeeze(v) in SQUEEZED_BLOCKED) return v
        }
        return null
    }

    /** Blocked sites named anywhere in [text]: known domains, and host names with a blocked fragment. */
    private fun siteHit(text: String): String? {
        for (host in HOST_REGEX.findAll(text).map { it.value }) {
            val h = host.removePrefix("www.").removePrefix("m.")
            if (BLOCKED_DOMAINS.any { d -> h == d || h.endsWith(".$d") }) return "domain:$h"
            val labels = h.substringBeforeLast('.')
            val unLeet = deLeet(labels)
            if (HOST_FRAGMENTS.any { labels.contains(it) || unLeet.contains(it) }) return "host:$h"
        }
        return null
    }

    /**
     * Sites only, for text that isn't typed by the user (the address or title bar of an app's
     * built-in browser), where words alone would misfire on ordinary pages.
     */
    fun checkSites(texts: Collection<String>): String? =
        texts.firstNotNullOfOrNull { t -> if (t.length > 300) null else siteHit(t.trim().lowercase()) }

    /**
     * Texts of a page open inside another app: blocked sites ([checkSites]), plus the full check on
     * search-results titles ("<query> - Google Search"), which carry what was searched.
     */
    fun checkInAppPage(texts: Collection<String>, extraWords: Collection<String> = emptyList()): String? {
        checkSites(texts)?.let { return it }
        for (t in texts) {
            if (t.length > 200) continue
            val query = SEARCH_TITLE.matchEntire(t.trim())?.groupValues?.get(1) ?: continue
            check(query, extraWords)?.let { return "title:$it" }
        }
        return null
    }

    private fun containsWholeWord(text: String, word: String): Boolean =
        Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(word) + "(?![\\p{L}\\p{N}])").containsMatchIn(text)

    /** The blocked Arabic word [NICK] is also the name Nick: followed by a surname it isn't a search. */
    private fun markNames(words: List<String>): List<String> = words.mapIndexed { i, w ->
        if (w == NICK && words.getOrNull(i + 1) in NICK_SURNAMES) "nick" else w
    }

    private val NICK = d("2YbZitmD")
    private val NICK_SURNAMES = setOf(
        "جوناس", "كيج", "فيوري", "كارتر", "نولتي", "كيريوس", "كيرغيوس", "جونز", "رايت", "اوفرمان", "كانون",
        "كاسافيتس", "فروست", "ماسون", "هورنبي", "اولسن", "ديسوزا", "فالدو", "ستاندل", "جبلي"
    ).map(::normalizeWord).toSet()

    /**
     * @return a short reason when [text] is on the blocked list, else null.
     * [extraWords] are the user's own words; they match as substrings (the user chose them), or
     * only as whole words when [customWholeWords] (text typed outside a browser, where a short word
     * would otherwise hit inside ordinary words and names).
     */
    fun check(text: String?, extraWords: Collection<String> = emptyList(), customWholeWords: Boolean = false): String? {
        if (text.isNullOrBlank()) return null
        val raw = text.trim().lowercase()
        if (raw.length < 2) return null
        val decoded = try {
            URLDecoder.decode(raw.replace(STRAY_PERCENT, "%25"), "UTF-8")
        } catch (_: Exception) {
            raw
        }

        siteHit(decoded)?.let { return it }

        val words = decoded.replace(ARABIC_MARKS, "").split(WORD_SPLIT).filter { it.isNotEmpty() }.map(::normalizeWord)
            .let(::markNames)
        val unLeetWords = words.map(::deLeet)
        val hasSubject = unLeetWords.any { it in PAIR_SUBJECTS }
        // A help search is only exempt when it asks for no media / people: "<word> addiction" is
        // help, "<word> pics help" is not.
        val recovery = !hasSubject && words.any { w -> variants(w).any { it in RECOVERY_WORDS } }

        words.firstNotNullOfOrNull { wordHit(it, recovery) }?.let { return "word:$it" }

        // Words split up: a name typed in two parts, or letter by letter with spaces or dots.
        for (i in 0 until words.size - 1) {
            val pair = words[i] + words[i + 1]
            if (pair in BIGRAM_IGNORE) continue
            if (pair in BLOCKED_WORDS && !(recovery && pair in GENERIC_WORDS)) return "word:$pair"
        }
        var i = 0
        while (i < words.size) {
            var j = i
            while (j < words.size && words[j].length == 1) j++
            if (j - i >= 3) {
                val joined = words.subList(i, j).joinToString("")
                wordHit(joined, recovery)?.let { return "word:$it" }
            }
            i = maxOf(j, i + 1)
        }

        // The user's own words count in every search: they chose them.
        extraWords.map { it.trim().lowercase() }
            .filter { it.length >= 3 }
            .firstOrNull { if (customWholeWords) containsWholeWord(decoded, it) else decoded.contains(it) }
            ?.let { return "custom:$it" }

        if (recovery) return null

        if (hasSubject && unLeetWords.any { it in PAIR_TRIGGERS }) {
            return "pair:" + unLeetWords.first { it in PAIR_TRIGGERS }
        }

        val normalised = " " + words.joinToString(" ") + " "
        BLOCKED_PHRASES.firstOrNull { normalised.contains(" $it ") }?.let { return "phrase:$it" }

        return null
    }
}
