package app.esc.hell.ui.protection

import app.esc.hell.core.crypto.SecurityUtils

/**
 * Counter, placeholder and hint text for code fields. When a field takes both a friend code (20)
 * and a one-time code (10), it can't know which one is being typed until it passes 10 characters,
 * so it names both instead of counting toward 10.
 */
internal object CodeEntryText {
    val BOTH = listOf(SecurityUtils.ONE_TIME_CODE_LENGTH, SecurityUtils.FRIEND_CODE_LENGTH)

    /** Groups of five X for the longest accepted code, the same in every code field. */
    fun placeholder(lengths: List<Int>): String = List(lengths.max() / 5) { "XXXXX" }.joinToString("-")

    fun counter(length: Int, lengths: List<Int>): String {
        val sorted = lengths.distinct().sorted()
        val max = sorted.last()
        if (sorted.size == 1 || length > sorted[sorted.size - 2]) return "$length of $max characters"
        val both = "Friend code: ${SecurityUtils.FRIEND_CODE_LENGTH} characters. One-time code: ${SecurityUtils.ONE_TIME_CODE_LENGTH}."
        return if (length == 0) both else "$length typed. $both"
    }

    /** Why the submit button is off while the code is incomplete. */
    fun incomplete(lengths: List<Int>): String =
        if (lengths.distinct().size > 1) "A friend code has ${SecurityUtils.FRIEND_CODE_LENGTH} characters, a one-time code ${SecurityUtils.ONE_TIME_CODE_LENGTH}."
        else "Enter all ${lengths.max()} characters."
}
