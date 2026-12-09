package app.esc.hell.domain

/**
 * Social media feeds, closed when the user chooses to (an extra lock). Telegram counts too (its
 * channels are feeds). Other messaging apps (WhatsApp, Messenger, Discord) are left alone so chats
 * keep working.
 */
object SocialMedia {

    /** Feed apps by package, including their lite and regional builds. */
    val APPS = setOf(
        "com.twitter.android", "com.twitter.android.lite",                          // X
        "com.instagram.android", "com.instagram.lite", "com.instagram.barcelona",   // Instagram, Threads
        "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go",
        "com.ss.android.ugc.aweme", "com.lemon.lvoverseas",                         // TikTok, Douyin, Lemon8
        "com.snapchat.android",
        "com.facebook.katana", "com.facebook.lite",
        "com.reddit.frontpage", "com.laurencedawson.reddit_sync", "ml.docilealligator.infinityforreddit",
        "com.rubenmayayo.reddit", "free.reddit.news", "com.onelouder.baconreader", "me.edgan.redditslide",
        "com.tumblr", "com.pinterest", "xyz.blueskyweb.app", "org.joinmastodon.android",
        "com.vkontakte.android", "video.like", "com.kwai.video", "com.kwai.bulldog",
        "com.bereal.ft", "tv.twitch.android.app", "com.kick.mobile", "com.lemon8.android",
        "com.zhiliaoapp.musically.lite", "com.imgur.mobile", "com.ninegag.android.app",
        "com.linecorp.linevoom", "co.triller.droid", "com.weibo.international",
        // Telegram and its common third-party versions
        "org.telegram.messenger", "org.telegram.messenger.web", "org.telegram.messenger.beta",
        "org.thunderdog.challegram", "org.telegram.plus", "tw.nekomimi.nekogram", "nekox.messenger",
        "com.exteragram.messenger", "org.forkgram.messenger", "com.hanista.mobogram", "ir.ilmili.telegraph",
        "com.iMe.android", "org.telegram.bgram", "app.nicegram", "com.cloudveil.messenger"
    )

    /** Their websites, blocked in Chrome too (exact host or any subdomain). */
    val DOMAINS = listOf(
        "x.com", "twitter.com", "t.co", "instagram.com", "threads.net", "threads.com", "tiktok.com",
        "snapchat.com", "facebook.com", "fb.com", "fb.watch", "reddit.com", "redd.it", "tumblr.com",
        "pinterest.com", "pin.it", "bsky.app", "mastodon.social", "vk.com", "likee.video", "kwai.com",
        "twitch.tv", "kick.com", "9gag.com", "imgur.com", "lemon8-app.com", "bereal.com", "weibo.com",
        "t.me", "telegram.me", "telegram.org", "telegram.dog", "telesco.pe"
    )

    private val HOST_REGEX = Regex("""(?:[a-z0-9-]+\.)+[a-z]{2,24}""")

    fun isApp(pkg: String?): Boolean = pkg != null && pkg in APPS

    /** The social site named in an address-bar text, or null. */
    fun siteIn(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val lower = text.trim().lowercase()
        for (host in HOST_REGEX.findAll(lower).map { it.value }) {
            val h = host.removePrefix("www.").removePrefix("m.").removePrefix("mobile.")
            DOMAINS.firstOrNull { d -> h == d || h.endsWith(".$d") }?.let { return it }
        }
        return null
    }
}
