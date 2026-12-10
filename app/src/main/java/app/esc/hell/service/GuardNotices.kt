package app.esc.hell.service

import app.esc.hell.core.policy.LockdownController

/**
 * What the overlay notice says when the guard closes an app or a page. Short, neutral, periods
 * only, and never names blocked content. "The hard stop" is the panic switch.
 */
internal object GuardNotices {
    const val BLOCKED_TITLE = "Not this one"
    const val BLOCKED_TEXT = "That's on esc's blocked list, so it's closed. The urge peaks and then fades. Give it 15 minutes."

    private const val HARD_STOP = "The hard stop is on, so this stays closed until it ends. Your apps for calls and messages still work."

    fun offTitle(label: String) = "$label is off"

    /** An app store was closed. [byPanic]: the store lock itself is off, the hard stop closed it. */
    fun storeText(byPanic: Boolean) =
        if (byPanic) HARD_STOP else "You chose to keep app stores closed while protection is on. Your apps still work."

    fun socialText(byPanic: Boolean) =
        if (byPanic) HARD_STOP else "You chose to keep social media and Telegram closed while protection is on."

    fun browserText(pkg: String, blockAll: Boolean, byPanic: Boolean) = when {
        pkg in LockdownController.HIDDEN_SPACE_APPS ->
            "While protection is on, hidden spaces and app clones stay closed. A browser could hide there."
        blockAll && byPanic -> HARD_STOP
        blockAll -> "You chose to keep every browser closed while protection is on, Chrome too."
        else -> "While protection is on, Chrome is the only browser. It has the filter."
    }

    /** A social site in Chrome's address bar. */
    fun socialSiteText(byPanic: Boolean) = socialText(byPanic)
}
