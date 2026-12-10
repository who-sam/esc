package app.esc.hell.domain

/**
 * Streak milestones, in whole days. The growth art has one stage per milestone, the ring on Home
 * fills toward the next one, and each is celebrated once (see `EscUiState.lastCelebratedMilestoneDays`).
 */
object Milestones {
    /** The milestone ladder. After the last one, every further year is a milestone too. */
    val DAYS: List<Int> = listOf(1, 3, 7, 14, 30, 60, 90, 180, 365)

    private const val YEAR = 365

    /** The first milestone strictly above [days]. Always exists: past a year, the next whole year. */
    fun nextMilestone(days: Int): Int {
        val d = days.coerceAtLeast(0)
        DAYS.firstOrNull { it > d }?.let { return it }
        return (d / YEAR + 1) * YEAR
    }

    /** The largest milestone reached (≤ [days]), or 0 before the first day. This is the growth stage. */
    fun stageFor(days: Int): Int {
        val d = days.coerceAtLeast(0)
        if (d >= YEAR) return (d / YEAR) * YEAR
        return DAYS.lastOrNull { it <= d } ?: 0
    }

    /** Index of [stageFor] in [DAYS] (0 = nothing yet, 1 = first day ... 9 = a year or more). */
    fun stageIndex(days: Int): Int {
        val stage = stageFor(days)
        if (stage >= YEAR) return DAYS.size
        return DAYS.indexOf(stage) + 1
    }

    /**
     * What's left to the next milestone, for display: "21 hours" before the first full day (so it
     * never rounds up to "1 day"), then "6 days". Home and Progress both use it.
     */
    fun timeToNextText(streakMs: Long): String {
        val hourMs = 60L * 60 * 1000
        val days = (streakMs.coerceAtLeast(0L) / DAY_MS).toInt()
        if (days < 1) {
            val hoursLeft = ((DAY_MS - streakMs.coerceAtLeast(0L) + hourMs - 1) / hourMs).coerceIn(1L, 24L)
            return if (hoursLeft == 1L) "1 hour" else "$hoursLeft hours"
        }
        val left = daysToNext(days)
        return if (left == 1) "1 day" else "$left days"
    }

    /** Days left until [nextMilestone]. */
    fun daysToNext(days: Int): Int = nextMilestone(days) - days.coerceAtLeast(0)

    /**
     * Progress from the current stage to the next milestone, 0f..1f. Takes fractional days so the
     * ring moves smoothly: pass `streakMs / DAY_MS.toFloat()`.
     */
    fun progressToNext(days: Float): Float {
        val d = days.coerceAtLeast(0f)
        val whole = d.toInt()
        val from = stageFor(whole)
        val to = nextMilestone(whole)
        return ((d - from) / (to - from)).coerceIn(0f, 1f)
    }

    /** [progressToNext] for a streak length in milliseconds. */
    fun progressToNext(streakMs: Long): Float = progressToNext(streakMs / DAY_MS.toFloat())

    /** A milestone not yet celebrated, given the last celebrated one, or null. */
    fun uncelebrated(days: Int, lastCelebrated: Int): Int? = stageFor(days).takeIf { it > 0 && it > lastCelebrated }

    /** A friendly name: "1 day", "1 week", "2 weeks", "30 days", "6 months", "1 year", "2 years". */
    fun label(milestone: Int): String = when {
        milestone == 1 -> "1 day"
        milestone == 7 -> "1 week"
        milestone == 14 -> "2 weeks"
        milestone == 180 -> "6 months"
        milestone >= YEAR && milestone % YEAR == 0 -> (milestone / YEAR).let { if (it == 1) "1 year" else "$it years" }
        else -> "$milestone days"
    }

    private const val DAY_MS = 24L * 60 * 60 * 1000
}
