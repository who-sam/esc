package app.esc.hell.domain

/**
 * Which typed text the guard acts on outside Chrome. Searches are closed (the field is cleared and
 * the guard backs out); anything else (a message, a note, a contact name) is never wiped: at most a
 * notice shows. Messages, the phone app, contacts and Settings are left alone entirely.
 */
object TypedTextRules {

    /** What to do with a blocked entry typed into a field. */
    enum class Action { IGNORE, NOTICE_ONLY, CLEAR_AND_BACK }

    /** The parts of the edited field the decision needs. */
    data class Field(
        val viewId: String? = null,
        val className: String? = null,
        val hint: String? = null,
        /** Class names of a few parents, nearest first. */
        val ancestorClasses: List<String> = emptyList()
    )

    /** Messages, phone and contacts apps (the defaults on this phone are added at runtime). */
    val PERSONAL_PACKAGES = setOf(
        "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging",
        "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer",
        "com.google.android.contacts", "com.android.contacts", "com.samsung.android.app.contacts"
    )

    /** Apps that are a search box and nothing else. */
    private val SEARCH_APPS = setOf("com.google.android.googlequicksearchbox")

    private val SEARCH_ID_WORDS = listOf("search", "query", "omnibox", "find")
    private val SEARCH_CLASS_WORDS = listOf("searchview", "searchautocomplete", "searchbar", "searchedittext")

    /** The field is a search box: by view ID, class, a parent search view, or an English "Search" hint. */
    fun isSearchField(pkg: String, field: Field?): Boolean {
        if (pkg in SEARCH_APPS) return true
        if (field == null) return false
        val id = field.viewId?.substringAfter(":id/")?.lowercase().orEmpty()
        if (SEARCH_ID_WORDS.any { id.contains(it) }) return true
        val classes = (listOfNotNull(field.className) + field.ancestorClasses).map { it.lowercase() }
        if (classes.any { c -> SEARCH_CLASS_WORDS.any { c.contains(it) } }) return true
        val hint = field.hint?.lowercase().orEmpty()
        return hint.contains("search")
    }

    /**
     * @param skipPackages Settings and other guarded system apps, plus the phone's default messages
     *   and phone apps, where nothing typed is ever touched.
     */
    fun actionFor(pkg: String, field: Field?, skipPackages: Set<String>): Action = when {
        pkg in skipPackages || pkg in PERSONAL_PACKAGES -> Action.IGNORE
        isSearchField(pkg, field) -> Action.CLEAR_AND_BACK
        else -> Action.NOTICE_ONLY
    }
}
