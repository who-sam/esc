package app.esc.hell.ui.moments

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.Patterns
import app.esc.hell.model.EscUiState
import app.esc.hell.model.SlipTrigger
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.GrowthArt
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TertiaryButton
import app.esc.hell.util.formatDurationForSpeech
import app.esc.hell.util.formatLongDuration
import java.time.Instant
import java.time.ZoneId

private const val NOTE_MAX = 280

/**
 * The calm slip reflection (S2-6) on the SLIP_REFLECT route. Nothing is recorded until the user
 * saves; then the slip goes through `repo.recordSlip(triggers, note, at)` off the main thread and a
 * short "day one" follow-up shows what has helped before. Back or Cancel leaves without saving.
 * Calls [onDone] at the end either way. Contract fixed by the shell (S2-1).
 */
@Composable
fun SlipReflectScreen(
    repo: EscRepository,
    onDone: () -> Unit
) {
    val state by repo.state.collectAsState()
    // Frozen when the screen opens, so totals and time choices don't shift while the user writes.
    val openedAt = rememberSaveable { repo.nowMs() }
    var saved by rememberSaveable { mutableStateOf(false) }

    AnimatedContent(
        targetState = saved,
        transitionSpec = { fadeIn(EscMotion.emphasized()) togetherWith fadeOut(EscMotion.standard()) },
        label = "slip"
    ) { done ->
        if (done) {
            FreshStart(state = state, onDone = onDone)
        } else {
            Reflect(
                state = state,
                openedAt = openedAt,
                onCancel = onDone,
                onSave = { triggers, note, at ->
                    saved = true
                    BackgroundWrites.run { repo.recordSlip(triggers, note, at) }
                }
            )
        }
    }
}

@Composable
private fun Reflect(
    state: EscUiState,
    openedAt: Long,
    onCancel: () -> Unit,
    onSave: (Set<SlipTrigger>, String, Long) -> Unit
) {
    val c = EscTheme.colors
    BackHandler(onBack = onCancel)
    val zone = remember { ZoneId.systemDefault() }
    val times = remember(openedAt, state.protection.cleanSinceMs) {
        slipTimeChoices(openedAt, state.protection.cleanSinceMs, zone)
    }
    var whenName by rememberSaveable { mutableStateOf(SlipWhen.NOW.name) }
    var triggerNames by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val triggers = triggerNames.split(',').mapNotNull { SlipTrigger.fromName(it) }.toSet()

    MomentScaffold(
        onClose = onCancel,
        closeLabel = "Cancel without saving",
        actions = {
            PrimaryButton(
                "Save and start again",
                onClick = {
                    val at = times[SlipWhen.valueOf(whenName)] ?: openedAt
                    onSave(triggers, note.trim(), at)
                },
                modifier = Modifier.fillMaxWidth()
            )
            TertiaryButton("Cancel", onClick = onCancel)
        }
    ) {
        MomentBadge(EscIcons.Heart)
        Spacer(Modifier.height(EscSpacing.l))
        Text(
            "One slip doesn't undo the work",
            style = EscType.headline,
            color = c.ink,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(EscSpacing.s))
        MomentBody("Be kind to yourself. Noticing what led here makes the next urge easier to spot.")
        Spacer(Modifier.height(EscSpacing.xl))

        if (state.islamicReminders) {
            // His mercy is bigger than the slip: say "astaghfirullah" and begin again.
            app.esc.hell.ui.theme.VerseCard(
                app.esc.hell.domain.Faith.rotating(app.esc.hell.domain.Faith.SLIP, openedAt, periodMs = 24 * 60 * 60 * 1000L),
                label = "Turn back to Him"
            )
            Spacer(Modifier.height(EscSpacing.xl))
        }

        StillYours(state, openedAt)
        Spacer(Modifier.height(EscSpacing.xl))

        Question("When was it?")
        ChipGroup(single = true) {
            SlipWhen.entries.filter { it in times }.forEach { w ->
                ChoiceChip(w.label, selected = whenName == w.name, single = true, onClick = { whenName = w.name })
            }
        }
        Spacer(Modifier.height(EscSpacing.xl))

        Question("What was going on?", hint = "Pick any that fit. This is optional.")
        ChipGroup {
            SlipTrigger.entries.forEach { t ->
                val on = t in triggers
                ChoiceChip(t.label, selected = on, onClick = {
                    val next = if (on) triggers - t else triggers + t
                    triggerNames = next.joinToString(",") { it.name }
                })
            }
        }
        Spacer(Modifier.height(EscSpacing.xl))

        InputBox(
            value = note,
            onValueChange = { note = it.take(NOTE_MAX) },
            placeholder = "What would you tell yourself next time?",
            label = "A note for yourself",
            supportingText = "Optional. It stays on this phone.",
            singleLine = false,
            minLines = 2,
            maxLines = 5
        )
    }
}

/** Lifetime and month totals: what a slip does not take away. */
@Composable
private fun StillYours(state: EscUiState, now: Long) {
    val p = state.protection
    val lifetimeMs = state.lifetime.cleanMs(p, now)
    val month = remember(state.slips, state.lifetime.trackedSinceMs, now) {
        Patterns.thisMonth(state.slips, state.lifetime.trackedSinceMs, now)
    }
    val urges = state.lifetime.urgesResisted
    EscCard {
        SectionLabel("Still yours")
        Spacer(Modifier.height(EscSpacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(EscSpacing.l)) {
            MiniStat(
                value = formatLongDuration(lifetimeMs),
                caption = "Clean time in total",
                spoken = "${formatDurationForSpeech(lifetimeMs)} clean in total",
                modifier = Modifier.weight(1f)
            )
            MiniStat(
                value = if (month.trackedDays > 0) "${month.cleanDays}/${month.trackedDays}" else "0",
                caption = "Clean days this month",
                spoken = "${month.cleanDays} clean days of ${month.trackedDays} this month",
                modifier = Modifier.weight(1f)
            )
            MiniStat(
                value = "$urges",
                caption = "Urges ridden out",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(EscSpacing.m))
        Text(
            "Your streak starts again. These totals stay.",
            style = EscType.bodySmall,
            color = EscTheme.colors.inkMuted
        )
    }
}

/** After saving: day one, with what has helped before. */
@Composable
private fun FreshStart(state: EscUiState, onDone: () -> Unit) {
    val c = EscTheme.colors
    BackHandler(onBack = onDone)
    val topTool = remember(state.urgeLog) { Patterns.toolCounts(state.urgeLog).entries.firstOrNull() }
    MomentScaffold(
        contentAlignment = Alignment.CenterHorizontally,
        actions = { PrimaryButton("Continue", onClick = onDone, modifier = Modifier.fillMaxWidth()) }
    ) {
        Spacer(Modifier.height(EscSpacing.xl))
        GrowthArt(days = 0, size = 150.dp, contentDescription = "")
        Spacer(Modifier.height(EscSpacing.xl))
        Text(
            "Day one starts now",
            style = EscType.headline,
            color = c.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(EscSpacing.s))
        MomentBody(
            "Saved. Your clean time, your calendar and every urge you rode out are all still here.",
            center = true
        )
        Spacer(Modifier.height(EscSpacing.xl))
        EscCard {
            SectionLabel("For next time", color = c.growth)
            Spacer(Modifier.height(EscSpacing.s))
            Column(verticalArrangement = Arrangement.spacedBy(EscSpacing.s)) {
                if (topTool != null) {
                    val times = if (topTool.value == 1) "once" else "${topTool.value} times"
                    Text("${topTool.key.label} has helped you $times. Try it first when the next urge comes.", style = EscType.body, color = c.ink)
                } else {
                    Text("When the next urge comes, open urge help before anything else. Even one minute of breathing changes the moment.", style = EscType.body, color = c.ink)
                }
            }
        }
    }
}

/** When the slip happened. Each choice maps to a recent time, never before the streak began. */
internal enum class SlipWhen(val label: String, val startHour: Int, val anchorHour: Int) {
    NOW("Just now", 0, 0),
    MORNING("This morning", 5, 9),
    AFTERNOON("This afternoon", 12, 15),
    EVENING("This evening", 17, 20),
    NIGHT("Last night", 22, 23)
}

/**
 * The time each choice stands for. "Just now" is always there. A part of today counts once it has
 * begun, at its usual hour or now, whichever is earlier. "Last night" is 11 pm yesterday. Choices
 * before the current streak began are left out, so a slip never lands before the previous one.
 */
internal fun slipTimeChoices(now: Long, cleanSinceMs: Long, zone: ZoneId): Map<SlipWhen, Long> {
    val nowZ = Instant.ofEpochMilli(now).atZone(zone)
    val today = nowZ.toLocalDate()
    val out = linkedMapOf(SlipWhen.NOW to now)
    for (w in SlipWhen.entries) {
        val ms = when (w) {
            SlipWhen.NOW -> continue
            SlipWhen.NIGHT -> today.minusDays(1).atTime(w.anchorHour, 0).atZone(zone).toInstant().toEpochMilli()
            else -> {
                val start = today.atTime(w.startHour, 0).atZone(zone).toInstant().toEpochMilli()
                if (start > now) continue
                minOf(today.atTime(w.anchorHour, 0).atZone(zone).toInstant().toEpochMilli(), now)
            }
        }
        if (ms in cleanSinceMs..now) out[w] = ms
    }
    return out
}
