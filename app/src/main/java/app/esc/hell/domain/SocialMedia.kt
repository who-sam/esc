package app.esc.hell.domain

/**
 * Social media feeds, closed when the user chooses to (an extra lock). Telegram counts too (its
 * channels are feeds). Other messaging apps (WhatsApp, Messenger, Discord) are left alone so chats
 * keep working.
 *
 * The lock works per [Platform]: the user can keep some open. A platform added in a later version
 * is closed by default, because only the ones kept open are stored.
 */
object SocialMedia {

    /** One service: its apps (lite, regional and third-party builds too) and its sites. */
    data class Platform(val id: String, val title: String, val packages: Set<String>, val domains: List<String>)

    val PLATFORMS: List<Platform> = listOf(
        Platform("x", "X (Twitter)", setOf("com.twitter.android", "com.twitter.android.lite"), listOf("x.com", "twitter.com", "t.co")),
        Platform("instagram", "Instagram", setOf("com.instagram.android", "com.instagram.lite"), listOf("instagram.com")),
        Platform("threads", "Threads", setOf("com.instagram.barcelona"), listOf("threads.net", "threads.com")),
        Platform(
            "tiktok", "TikTok",
            setOf(
                "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go",
                "com.zhiliaoapp.musically.lite", "com.ss.android.ugc.aweme"
            ),
            listOf("tiktok.com")
        ),
        Platform("snapchat", "Snapchat", setOf("com.snapchat.android"), listOf("snapchat.com")),
        Platform("facebook", "Facebook", setOf("com.facebook.katana", "com.facebook.lite"), listOf("facebook.com", "fb.com", "fb.watch")),
        Platform(
            "reddit", "Reddit",
            setOf(
                "com.reddit.frontpage", "com.laurencedawson.reddit_sync", "ml.docilealligator.infinityforreddit",
                "com.rubenmayayo.reddit", "free.reddit.news", "com.onelouder.baconreader", "me.edgan.redditslide"
            ),
            listOf("reddit.com", "redd.it")
        ),
        Platform(
            "telegram", "Telegram",
            setOf(
                "org.telegram.messenger", "org.telegram.messenger.web", "org.telegram.messenger.beta",
                "org.thunderdog.challegram", "org.telegram.plus", "tw.nekomimi.nekogram", "nekox.messenger",
                "com.exteragram.messenger", "org.forkgram.messenger", "com.hanista.mobogram", "ir.ilmili.telegraph",
                "com.iMe.android", "org.telegram.bgram", "app.nicegram", "com.cloudveil.messenger"
            ),
            listOf("t.me", "telegram.me", "telegram.org", "telegram.dog", "telesco.pe")
        ),
        Platform("pinterest", "Pinterest", setOf("com.pinterest"), listOf("pinterest.com", "pin.it")),
        Platform("tumblr", "Tumblr", setOf("com.tumblr"), listOf("tumblr.com")),
        Platform("twitch", "Twitch", setOf("tv.twitch.android.app"), listOf("twitch.tv")),
        Platform("kick", "Kick", setOf("com.kick.mobile"), listOf("kick.com")),
        Platform("bluesky", "Bluesky", setOf("xyz.blueskyweb.app"), listOf("bsky.app")),
        Platform("mastodon", "Mastodon", setOf("org.joinmastodon.android"), listOf("mastodon.social")),
        Platform("bereal", "BeReal", setOf("com.bereal.ft"), listOf("bereal.com")),
        Platform("lemon8", "Lemon8", setOf("com.lemon.lvoverseas", "com.lemon8.android"), listOf("lemon8-app.com")),
        Platform("likee", "Likee", setOf("video.like"), listOf("likee.video")),
        Platform("kwai", "Kwai", setOf("com.kwai.video", "com.kwai.bulldog"), listOf("kwai.com")),
        Platform("vk", "VK", setOf("com.vkontakte.android"), listOf("vk.com")),
        Platform("weibo", "Weibo", setOf("com.weibo.international"), listOf("weibo.com")),
        Platform("imgur", "Imgur", setOf("com.imgur.mobile"), listOf("imgur.com")),
        Platform("9gag", "9GAG", setOf("com.ninegag.android.app"), listOf("9gag.com")),
        Platform("linevoom", "LINE VOOM", setOf("com.linecorp.linevoom"), emptyList()),
        Platform("triller", "Triller", setOf("co.triller.droid"), emptyList())
    )

    val IDS: Set<String> = PLATFORMS.map { it.id }.toSet()

    /** Every feed app by package. */
    val APPS: Set<String> = PLATFORMS.flatMap { it.packages }.toSet()

    /** Every feed site (exact host or any subdomain). */
    val DOMAINS: List<String> = PLATFORMS.flatMap { it.domains }

    private val byPackage: Map<String, Platform> = PLATFORMS.flatMap { p -> p.packages.map { it to p } }.toMap()

    private val HOST_REGEX = Regex("""(?:[a-z0-9-]+\.)+[a-z]{2,24}""")

    fun byId(id: String): Platform? = PLATFORMS.firstOrNull { it.id == id }

    fun platformOf(pkg: String?): Platform? = pkg?.let { byPackage[it] }

    /** [pkg] is a feed app whose platform isn't in [keptOpen]. */
    fun isApp(pkg: String?, keptOpen: Set<String> = emptySet()): Boolean =
        platformOf(pkg)?.let { it.id !in keptOpen } == true

    /** The social site named in an address-bar text (skipping platforms in [keptOpen]), or null. */
    fun siteIn(text: String?, keptOpen: Set<String> = emptySet()): String? {
        if (text.isNullOrBlank()) return null
        val lower = text.trim().lowercase()
        for (host in HOST_REGEX.findAll(lower).map { it.value }) {
            val h = host.removePrefix("www.").removePrefix("m.").removePrefix("mobile.")
            for (p in PLATFORMS) {
                if (p.id in keptOpen) continue
                p.domains.firstOrNull { d -> h == d || h.endsWith(".$d") }?.let { return it }
            }
        }
        return null
    }

    /** "X, Instagram and 3 more", naming [ids] in list order. */
    fun names(ids: Set<String>, max: Int = 3): String {
        val titles = PLATFORMS.filter { it.id in ids }.map { it.title }
        return when {
            titles.isEmpty() -> "none"
            titles.size == 1 -> titles[0]
            titles.size <= max -> titles.dropLast(1).joinToString(", ") + " and " + titles.last()
            else -> titles.take(max).joinToString(", ") + " and ${titles.size - max} more"
        }
    }
}
