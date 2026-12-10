package app.esc.hell.domain

import android.view.accessibility.AccessibilityNodeInfo

/** A text field on screen, for checks that don't depend on the phone's language. */
data class EditableField(val viewId: String?, val text: String?, val hint: String?)

/**
 * What one window shows, collected in a single breadth-first walk (each child is a binder call, so
 * a window is walked once per evaluation and every rule reads this).
 *
 * @property texts visible texts and content descriptions, top of the window first.
 * @property viewIds view resource IDs (`pkg:id/name`) mapped to their text ("" when none). The
 *   first node with an ID wins.
 * @property pageTitle the page's title bar text (collapsing toolbar / action bar), if found.
 */
data class NodeScan(
    val texts: List<String> = emptyList(),
    val viewIds: Map<String, String> = emptyMap(),
    val editableFields: List<EditableField> = emptyList(),
    val hasWebView: Boolean = false,
    val pageTitle: String? = null
) {
    operator fun plus(other: NodeScan) = NodeScan(
        texts = texts + other.texts,
        viewIds = other.viewIds + viewIds,
        editableFields = editableFields + other.editableFields,
        hasWebView = hasWebView || other.hasWebView,
        pageTitle = pageTitle ?: other.pageTitle
    )

    companion object {
        val EMPTY = NodeScan()
    }
}

/** Walks accessibility node trees. Call off the main thread: every child fetch may cross a binder. */
object ScreenScanner {
    private const val MAX_TEXT = 300
    private const val MAX_CHILDREN = 40

    /**
     * One walk of [root], at most [maxNodes] nodes. Texts longer than [MAX_TEXT] are skipped (a
     * page's body text is never what a rule looks for).
     */
    fun scan(root: AccessibilityNodeInfo?, maxNodes: Int = 260): NodeScan {
        if (root == null) return NodeScan.EMPTY
        val texts = ArrayList<String>(48)
        val ids = LinkedHashMap<String, String>()
        val fields = ArrayList<EditableField>(2)
        var hasWebView = false
        var title: String? = null
        // Pairs of (node, parent is a toolbar): a toolbar's TextView child is the page title.
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Boolean>>()
        queue.add(root to false)
        var visited = 0
        while (queue.isNotEmpty() && visited < maxNodes) {
            val (node, inToolbar) = queue.removeFirst()
            visited++
            val text = runCatching { node.text?.toString()?.trim() }.getOrNull()
            val desc = runCatching { node.contentDescription?.toString()?.trim() }.getOrNull()
            val id = runCatching { node.viewIdResourceName }.getOrNull()
            val cls = runCatching { node.className?.toString() }.getOrNull()
            if (!text.isNullOrEmpty() && text.length <= MAX_TEXT) texts += text
            if (!desc.isNullOrEmpty() && desc.length <= MAX_TEXT) texts += desc
            if (cls == "android.webkit.WebView") hasWebView = true
            if (id != null && id !in ids) ids[id] = text.orEmpty()
            if (runCatching { node.isEditable }.getOrDefault(false)) {
                val hint = runCatching { node.hintText?.toString() }.getOrNull()
                fields += EditableField(id, text, hint)
            }
            val isToolbar = id != null && (id.endsWith(":id/action_bar") || id.endsWith(":id/toolbar"))
            if (title == null) {
                if (id != null && id.endsWith(":id/collapsing_toolbar") && !desc.isNullOrBlank()) title = desc
                else if (inToolbar && cls == "android.widget.TextView" && !text.isNullOrBlank()) title = text
            }
            val count = runCatching { node.childCount }.getOrDefault(0).coerceAtMost(MAX_CHILDREN)
            for (i in 0 until count) {
                runCatching { node.getChild(i) }.getOrNull()?.let { queue.add(it to isToolbar) }
            }
        }
        return NodeScan(texts, ids, fields, hasWebView, title)
    }
}
