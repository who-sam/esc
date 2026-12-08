package app.esc.hell.domain

import java.net.URLDecoder

/**
 * Decides whether what's typed / shown in a browser address bar is on the blocked list.
 *
 * Three layers, cheapest first:
 *  1. Known blocked domains (exact host or any subdomain).
 *  2. Host names containing an unambiguous blocked fragment ([HOST_FRAGMENTS]).
 *  3. Search terms / words: whole-word matches only, so "Essex" or "Middlesex" never trigger.
 *
 * The family DNS filter is the main wall; this catches searches and anything the DNS misses.
 */
object ContentFilter {

    /**
     * The word, site and phrase lists below are stored base64-encoded so the source stays clean.
     * [d] turns each entry back into plain text once, when esc starts.
     */
    private fun d(encoded: String): String = String(java.util.Base64.getDecoder().decode(encoded), Charsets.UTF_8)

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
        d("eGhhbXN0ZXJsaXZlLmNvbQ=="), d("eHZpZGVvcy5yZWQ="), d("eHZpZGVvczIuY29t"), d("eHZpZGVvczMuY29t"), d("eG54eC50dg=="), d("eHh4LmNvbQ==")
    )

    /** Fragments that only ever appear in blocked host names. */
    private val HOST_FRAGMENTS = listOf(
        d("cG9ybg=="), d("eHh4"), d("aGVudGFp"), d("eHZpZGVv"), d("eG54eA=="), d("eGhhbXN0ZXI="), d("cmVkdHViZQ=="), d("eW91cG9ybg=="), d("YnJhenplcnM="),
        d("b25seWZhbnM="), d("bnNmdw=="), d("cnVsZTM0"), d("Y2hhdHVyYmF0ZQ=="), d("c3RyaXBjaGF0"), d("c2V4Y2Ft"), d("Y2FtZ2lybA=="), d("ZmFwZWxsbw=="),
        d("c3BhbmtiYW5n"), d("bnVkZXM="), d("bWlsZg=="), d("ZXNjb3J0")
    )

    /** Whole words (any script). */
    private val BLOCKED_WORDS = setOf(
        d("cG9ybg=="), d("cG9ybm8="), d("cG9ybnM="), d("cG9ybm9ncmFwaHk="), d("cG9ybmh1Yg=="), d("eHh4"), d("aGVudGFp"), d("bnNmdw=="), d("eHZpZGVvcw=="), d("eHZpZGVv"),
        d("eG54eA=="), d("eGhhbXN0ZXI="), d("cmVkdHViZQ=="), d("eW91cG9ybg=="), d("b25seWZhbnM="), d("ZmFuc2x5"), d("YnJhenplcnM="), d("cnVsZTM0"),
        d("bnVkZXM="), d("bnVkaXR5"), d("bWlsZg=="), d("Ymxvd2pvYg=="), d("aGFuZGpvYg=="), d("cHVzc3k="), d("Ym9vYnM="), d("dGl0cw=="), d("dGl0dGllcw=="),
        d("Y3Vtc2hvdA=="), d("Y3JlYW1waWU="), d("Z2FuZ2Jhbmc="), d("dGhyZWVzb21l"), d("c3RyaXBjaGF0"), d("Y2hhdHVyYmF0ZQ=="), d("Y2FtZ2lybA=="), d("Y2FtZ2lybHM="),
        d("ZXJvdGlj"), d("ZXJvdGljYQ=="), d("aGVudGFpaGF2ZW4="), d("bmhlbnRhaQ=="), d("c2V4dGluZw=="), d("ZmFw"), d("ZmFwcGluZw=="), d("amF2"),
        // Arabic
        d("2LPZg9iz"), d("2YbZitmD"), d("2KfYqNin2K3Zig=="), d("2KXYqNin2K3Zig=="), d("2KfYqNin2K3Zitip"), d("2KXYqNin2K3Zitip"), d("2KfYqNin2K3ZitmH"), d("2KXYqNin2K3ZitmH"), d("2KjZiNix2YY="), d("2KjZiNix2YbZiA=="),
        d("2LnYp9ix2YrYp9iq"), d("2LnYp9ix2YrYqQ=="), d("2LPYrdin2YI="), d("2LTYsdmF2YjYt9ip"), d("2LTYsdin2YXZiti3"), d("2YLYrdio2Kk="), d("2YXYqtmG2KfZg9ip")
    )

    /** Multi-word phrases matched on the normalised text. */
    private val BLOCKED_PHRASES = listOf(
        d("c2V4IHZpZGVv"), d("c2V4IHZpZGVvcw=="), d("c2V4IHRhcGU="), d("c2V4IG1vdmll"), d("c2V4IG1vdmllcw=="), d("c2V4IHNjZW5l"), d("c2V4IHNjZW5lcw=="),
        d("ZnJlZSBzZXg="), d("c2V4IGNoYXQ="), d("c2V4IGNhbQ=="), d("bGl2ZSBzZXg="), d("aG90IGdpcmxzIG5ha2Vk"), d("Z2lybHMgbmFrZWQ="), d("bGVha2VkIG51ZGVz"),
        d("b25seSBmYW5z"), d("YWR1bHQgdmlkZW8="), d("YWR1bHQgdmlkZW9z"), d("YWR1bHQgbW92aWU="), d("eHh4IHZpZGVv"),
        d("2KfZgdmE2KfZhSDYs9mD2LM="), d("2YXZgtin2LfYuSDYs9mD2LM="), d("2YHZitiv2YrZiCDYs9mD2LM="), d("2LXZiNixINiz2YPYsw=="), d("2YbZitmDINiz2KfYrtmG")
    )

    /** Searching for help to quit must never be blocked (domains still are). */
    private val RECOVERY_WORDS = setOf(
        "addiction", "addicted", "addict", "quit", "quitting", "stop", "stopping", "recovery", "recover",
        "nofap", "help", "therapy", "therapist", "relapse", "urge", "urges", "rehab", "overcome", "effects",
        "ادمان", "إدمان", "الادمان", "الإدمان", "علاج", "اقلاع", "الإقلاع", "الاقلاع", "التخلص", "ترك", "توبة", "التوبة"
    )

    /** Words someone looking for help would use; only these are exempt in a recovery search. */
    private val GENERIC_WORDS = setOf(
        d("cG9ybg=="), d("cG9ybm8="), d("cG9ybnM="), d("cG9ybm9ncmFwaHk="), d("bnNmdw=="), d("bnVkaXR5"), d("ZXJvdGlj"), d("ZXJvdGljYQ=="), d("c2V4dGluZw=="), d("ZmFw"),
        d("ZmFwcGluZw=="), d("2KfYqNin2K3Zig=="), d("2KXYqNin2K3Zig=="), d("2KfYqNin2K3Zitip"), d("2KXYqNin2K3Zitip"), d("2KfYqNin2K3ZitmH"), d("2KXYqNin2K3ZitmH"), d("2KjZiNix2YY="), d("2KjZiNix2YbZiA=="), d("2LPZg9iz")
    )

    private val HOST_REGEX = Regex("""(?:[a-z0-9-]+\.)+[a-z]{2,24}""")
    private val WORD_SPLIT = Regex("""[^\p{L}\p{N}]+""")

    /**
     * @return a short reason when [text] is on the blocked list, else null.
     * [extraWords] are the user's own words; they match as substrings (the user chose them).
     */
    fun check(text: String?, extraWords: Collection<String> = emptyList()): String? {
        if (text.isNullOrBlank()) return null
        val raw = text.trim().lowercase()
        if (raw.length < 2) return null
        val decoded = try {
            URLDecoder.decode(raw.replace("%(?![0-9a-f]{2})".toRegex(), "%25"), "UTF-8")
        } catch (_: Exception) {
            raw
        }

        for (host in HOST_REGEX.findAll(decoded).map { it.value }) {
            val h = host.removePrefix("www.").removePrefix("m.")
            if (BLOCKED_DOMAINS.any { d -> h == d || h.endsWith(".$d") }) return "domain:$h"
            val labels = h.substringBeforeLast('.')
            if (HOST_FRAGMENTS.any { labels.contains(it) }) return "host:$h"
        }

        val words = decoded.split(WORD_SPLIT).filter { it.isNotEmpty() }
        val isRecoverySearch = words.any { it in RECOVERY_WORDS }
        words.firstOrNull { it in BLOCKED_WORDS && !(isRecoverySearch && it in GENERIC_WORDS) }
            ?.let { return "word:$it" }
        if (isRecoverySearch) return null

        val normalised = " " + words.joinToString(" ") + " "
        BLOCKED_PHRASES.firstOrNull { normalised.contains(" $it ") }?.let { return "phrase:$it" }

        extraWords.map { it.trim().lowercase() }
            .filter { it.length >= 3 }
            .firstOrNull { decoded.contains(it) }
            ?.let { return "custom:$it" }

        return null
    }
}
