package app.esc.hell.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.WorkerThread
import app.esc.hell.core.friend.FriendMessenger.WhatsAppResult

/**
 * Sends one WhatsApp message to the friend on screen, then deletes it on this side ("Delete for
 * me") so it can't be deleted for everyone later. Runs on the guard's worker thread, polling the
 * screen, with a full-screen cover so a tap can't get in the way. WhatsApp's own "Undo" is kept
 * out of reach by closing WhatsApp for a few seconds afterwards.
 */
@WorkerThread
internal class WhatsAppSender(
    private val service: AccessibilityService,
    private val worker: Handler,
    /** Leaves WhatsApp: back to esc when the message was sent from esc, else to the home screen. */
    private val leave: (returnToEsc: Boolean) -> Unit
) {
    private enum class Step { TYPE, SEND, WAIT_SENT, SELECT, DELETE, CONFIRM, UNDO_GUARD }

    private class Job(
        val pkg: String,
        val number: String,
        val text: String,
        val returnToEsc: Boolean,
        val callback: (WhatsAppResult) -> Unit
    )

    private val main = Handler(Looper.getMainLooper())
    private var job: Job? = null
    private var step = Step.TYPE
    private var startedUptime = 0L
    private var stepUptime = 0L
    private var tries = 0
    /** Our text's bubbles on screen before Send, and whether the newest one was seen still going out. */
    private var matchingBefore = 0
    private var sawFresh = false
    private var result: WhatsAppResult? = null
    private var cover: View? = null

    val active: Boolean get() = job != null

    private val tick = Runnable { runCatching { advance() }.onFailure { Log.w(TAG, "step failed", it); end(result ?: WhatsAppResult.NOT_SENT) } }

    fun start(pkg: String, number: String, text: String, returnToEsc: Boolean, callback: (WhatsAppResult) -> Unit): Boolean {
        if (job != null || number.isBlank()) return false
        job = Job(pkg, number, text, returnToEsc, callback)
        result = null
        startedUptime = SystemClock.uptimeMillis()
        go(Step.TYPE)
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=" + Uri.encode(number) + "&text=" + Uri.encode(text))
        val open = Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { service.startActivity(open) }.isFailure) {
            end(WhatsAppResult.NOT_SENT)
            return true
        }
        showCover()
        worker.postDelayed(tick, POLL_MS)
        return true
    }

    private fun go(next: Step) {
        Log.d(TAG, "step $next")
        step = next
        stepUptime = SystemClock.uptimeMillis()
        tries = 0
    }

    private fun advance() {
        val j = job ?: return
        val now = SystemClock.uptimeMillis()
        val inStep = now - stepUptime
        if (step != Step.UNDO_GUARD && now - startedUptime > TOTAL_TIMEOUT_MS) {
            // Past "sent", it went out: only the delete on this side is missing.
            end(if (step >= Step.WAIT_SENT) WhatsAppResult.SENT_NOT_REMOVED else WhatsAppResult.NOT_SENT)
            return
        }
        when (step) {
            Step.TYPE -> {
                val entry = find(j, "entry")
                Log.d(TAG, "entry=${entry != null} windows=${roots(j).size}")
                if (entry != null) {
                    if (clean(typed(entry)) != clean(j.text)) {
                        entry.performAction(
                            AccessibilityNodeInfo.ACTION_SET_TEXT,
                            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, j.text) }
                        )
                    }
                    go(Step.SEND)
                } else if (inStep > OPEN_TIMEOUT_MS) {
                    end(WhatsAppResult.NOT_SENT)
                    return
                }
            }

            Step.SEND -> {
                val entry = find(j, "entry")
                Log.d(TAG, "send: typed=${typed(entry)?.length} button=${find(j, "send") != null} tries=$tries")
                if (tries > 0 && clean(typed(entry)) != clean(j.text)) {
                    go(Step.WAIT_SENT) // The text left the box: it was sent. The bubble check confirms it.
                } else {
                    val send = find(j, "send") ?: findByDescription(j, SEND_WORDS)
                    if (send != null && clean(typed(entry)) == clean(j.text) && tries < 4) {
                        if (tries == 0) {
                            matchingBefore = matchingRows(j)
                            sawFresh = false
                        }
                        send.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        tries++
                    } else if (inStep > STEP_TIMEOUT_MS) {
                        end(WhatsAppResult.NOT_SENT)
                        return
                    }
                }
            }

            Step.WAIT_SENT -> {
                // The newest bubble must be the one just sent, not an older one with the same text:
                // seen on its clock or as just "Sent", or one more such bubble than before.
                val row = lastOwnRow(j)
                val status = row?.let { statusOf(j, it) }
                val pending = status != null && PENDING_WORDS.any { status.contains(it, ignoreCase = true) }
                if (pending || status.equals("Sent", ignoreCase = true) || (row != null && matchingRows(j) > matchingBefore)) sawFresh = true
                val sent = status != null && SENT_WORDS.any { status.equals(it, ignoreCase = true) }
                when {
                    row != null && sawFresh && sent -> go(Step.SELECT)
                    row != null && sawFresh && !pending && inStep > UNKNOWN_STATUS_WAIT_MS -> go(Step.SELECT)
                    !sawFresh && inStep > STEP_TIMEOUT_MS -> return end(WhatsAppResult.SENT_NOT_REMOVED)
                    // Still on the clock: deleting now could cancel it. It goes out once online.
                    inStep > SENT_TIMEOUT_MS -> return end(WhatsAppResult.SENT_NOT_REMOVED)
                }
            }

            Step.SELECT -> {
                val row = lastOwnRow(j) ?: return end(WhatsAppResult.SENT_NOT_REMOVED)
                if (row.isSelected || findByDescription(j, DELETE_WORDS) != null) {
                    go(Step.DELETE)
                } else if (tries < 3) {
                    row.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
                    tries++
                } else {
                    return end(WhatsAppResult.SENT_NOT_REMOVED)
                }
            }

            Step.DELETE -> {
                val delete = find(j, "menuitem_delete") ?: findByDescription(j, DELETE_WORDS)
                if (delete != null && tries < 3) {
                    delete.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    tries++
                    go(Step.CONFIRM)
                } else if (inStep > STEP_TIMEOUT_MS) {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    return end(WhatsAppResult.SENT_NOT_REMOVED)
                }
            }

            Step.CONFIRM -> {
                val button = deleteForMeButton(j)
                if (button != null) {
                    button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    result = WhatsAppResult.SENT_AND_REMOVED
                    leave(j.returnToEsc)
                    go(Step.UNDO_GUARD)
                } else if (inStep > STEP_TIMEOUT_MS) {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    return end(WhatsAppResult.SENT_NOT_REMOVED)
                }
            }

            Step.UNDO_GUARD -> {
                // WhatsApp offers "Undo" for a few seconds: keep it closed until that's gone.
                if (inStep > UNDO_GUARD_MS) return end(WhatsAppResult.SENT_AND_REMOVED)
                if (inStep > COVER_AFTER_DELETE_MS) hideCover()
                if (inStep > COVER_AFTER_DELETE_MS && isOnScreen(j)) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
        }
        worker.postDelayed(tick, POLL_MS)
    }

    private fun end(outcome: WhatsAppResult) {
        val j = job ?: return
        worker.removeCallbacks(tick)
        job = null
        hideCover()
        Log.i(TAG, "WhatsApp message: $outcome")
        if (outcome != WhatsAppResult.SENT_AND_REMOVED && isOnScreen(j)) leave(j.returnToEsc)
        j.callback(outcome)
    }

    // --- Reading WhatsApp's screen ---------------------------------------------------------------

    private fun roots(j: Job): List<AccessibilityNodeInfo> =
        runCatching { service.windows.mapNotNull { w -> w.root?.takeIf { it.packageName?.toString() == j.pkg } } }.getOrDefault(emptyList())

    private fun isOnScreen(j: Job): Boolean = roots(j).isNotEmpty()

    private fun find(j: Job, id: String): AccessibilityNodeInfo? =
        roots(j).firstNotNullOfOrNull { r -> runCatching { r.findAccessibilityNodeInfosByViewId("${j.pkg}:id/$id").firstOrNull { it.isVisibleToUser } }.getOrNull() }

    private fun findByDescription(j: Job, words: List<String>): AccessibilityNodeInfo? {
        for (root in roots(j)) {
            val hit = walk(root) { n ->
                val d = n.contentDescription?.toString()?.trim()
                n.isVisibleToUser && d != null && words.any { d.equals(it, ignoreCase = true) }
            }
            if (hit != null) return hit
        }
        return null
    }

    /** The newest message row, when it's ours and shows [Job.text]. */
    private fun lastOwnRow(j: Job): AccessibilityNodeInfo? {
        val rows = roots(j).flatMap { r -> runCatching { r.findAccessibilityNodeInfosByViewId("${j.pkg}:id/conversation_row_text") }.getOrDefault(emptyList()) }
        val last = rows.filter { it.isVisibleToUser }.maxByOrNull { Rect().also(it::getBoundsInScreen).bottom } ?: return null
        val body = runCatching { last.findAccessibilityNodeInfosByViewId("${j.pkg}:id/message_text").firstOrNull()?.text?.toString() }.getOrNull()
        return last.takeIf { matches(body, j.text) && statusOf(j, it) != null }
    }

    /** What's typed in the box; an empty box reports its hint ("Message") as text. */
    private fun typed(entry: AccessibilityNodeInfo?): String? {
        entry ?: return null
        val text = entry.text?.toString() ?: return ""
        val hint = entry.hintText?.toString()
        return if (entry.isShowingHintText || (hint != null && text == hint)) "" else text
    }

    /** Our own bubbles on screen that show [Job.text]. */
    private fun matchingRows(j: Job): Int =
        roots(j).flatMap { r -> runCatching { r.findAccessibilityNodeInfosByViewId("${j.pkg}:id/conversation_row_text") }.getOrDefault(emptyList()) }
            .count { row ->
                val body = runCatching { row.findAccessibilityNodeInfosByViewId("${j.pkg}:id/message_text").firstOrNull()?.text?.toString() }.getOrNull()
                row.isVisibleToUser && matches(body, j.text) && statusOf(j, row) != null
            }

    private fun statusOf(j: Job, row: AccessibilityNodeInfo): String? =
        runCatching { row.findAccessibilityNodeInfosByViewId("${j.pkg}:id/status").firstOrNull()?.contentDescription?.toString() }.getOrNull()

    /**
     * "Delete for me" in WhatsApp's delete dialog, never "Delete for everyone". By its words when
     * they are known; otherwise by place: with three buttons (everyone, me, cancel) the middle one,
     * with two (me, cancel) the first.
     */
    private fun deleteForMeButton(j: Job): AccessibilityNodeInfo? {
        val buttons = (1..3).mapNotNull { i -> findAndroidButton(j, i)?.let { i to it } }.toMap()
        if (buttons.isEmpty()) return null
        fun label(n: AccessibilityNodeInfo) = n.text?.toString()?.trim().orEmpty()
        buttons.values.firstOrNull { b -> DELETE_FOR_ME_WORDS.any { label(b).equals(it, ignoreCase = true) } }?.let { return it }
        val pick = when {
            buttons.size >= 3 -> buttons[2]
            buttons.size == 2 -> buttons[1]
            else -> null
        } ?: return null
        return pick.takeIf { b -> EVERYONE_WORDS.none { label(b).contains(it, ignoreCase = true) } }
    }

    private fun findAndroidButton(j: Job, i: Int): AccessibilityNodeInfo? =
        roots(j).firstNotNullOfOrNull { r -> runCatching { r.findAccessibilityNodeInfosByViewId("android:id/button$i").firstOrNull { it.isVisibleToUser } }.getOrNull() }

    private fun walk(node: AccessibilityNodeInfo, depth: Int = 0, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (test(node)) return node
        if (depth > 40) return null
        for (i in 0 until node.childCount) {
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            walk(child, depth + 1, test)?.let { return it }
        }
        return null
    }

    // --- The cover -------------------------------------------------------------------------------

    private fun showCover() = main.post {
        if (cover != null) return@post
        val context: Context = service
        val view = FrameLayout(context).apply {
            setBackgroundColor(Color.argb(235, 12, 12, 14))
            isClickable = true
            addView(
                TextView(context).apply {
                    text = "Sending your message to your friend…\nesc removes it from your chat after it's sent."
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    gravity = Gravity.CENTER
                    setPadding(64, 0, 64, 0)
                },
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            )
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        if (runCatching { service.getSystemService(WindowManager::class.java).addView(view, params) }.isSuccess) cover = view
    }

    private fun hideCover() = main.post {
        val view = cover ?: return@post
        cover = null
        runCatching { service.getSystemService(WindowManager::class.java).removeView(view) }
    }

    companion object {
        private const val TAG = "esc.whatsapp"
        private const val POLL_MS = 250L
        private const val TOTAL_TIMEOUT_MS = 60_000L
        private const val OPEN_TIMEOUT_MS = 15_000L
        private const val STEP_TIMEOUT_MS = 6_000L
        private const val SENT_TIMEOUT_MS = 25_000L
        private const val UNKNOWN_STATUS_WAIT_MS = 4_000L
        private const val COVER_AFTER_DELETE_MS = 1_000L
        private const val UNDO_GUARD_MS = 8_000L

        private val SEND_WORDS = listOf("Send", "إرسال")
        private val DELETE_WORDS = listOf("Delete", "حذف")
        private val SENT_WORDS = listOf("Sent", "Delivered", "Read", "Played", "تم الإرسال", "تم التسليم", "تمت القراءة", "مقروءة", "مُرسلة", "تم التوصيل")
        private val PENDING_WORDS = listOf("Pending", "Sending", "قيد الانتظار", "جارٍ الإرسال", "جار الإرسال")
        private val DELETE_FOR_ME_WORDS = listOf("Delete for me", "الحذف لديّ", "الحذف لدي", "حذف لدي", "حذف لديّ")
        private val EVERYONE_WORDS = listOf("everyone", "الجميع", "للجميع")

        private val INVISIBLE = "​‌‍‎‏⁠﻿"

        /** Text without spaces or invisible marks, as WhatsApp pads its bubbles. */
        internal fun clean(s: String?): String = s.orEmpty().filterNot { it.isWhitespace() || it in INVISIBLE }

        /** The bubble's [body] shows [text] (long text may be cut short with "Read more"). */
        internal fun matches(body: String?, text: String): Boolean {
            val b = clean(body)
            val t = clean(text)
            if (t.isEmpty()) return false
            return b == t || (t.length > 60 && b.startsWith(t.take(60)))
        }
    }
}
