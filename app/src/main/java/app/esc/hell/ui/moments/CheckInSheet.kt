package app.esc.hell.ui.moments

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.theme.DisabledReason
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.util.formatDate
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

private const val NOTE_MAX = 140
private const val MAX_URGES = 99

/** Mood words for 1..5, shown with the number so the scale never depends on faces or colour. */
internal val MOOD_WORDS = listOf("Rough", "Low", "Okay", "Good", "Great")

/**
 * The daily check-in (S2-6) on the CHECK_IN route: mood, urges and a one-line note, saved through
 * `repo.saveCheckIn(...)` off the main thread. Calls [onDone] when saved or dismissed.
 *
 * Drawn as a modal bottom sheet, so the shell should compose it on top of the main screen rather
 * than in place of it. Opening it again the same day edits that day's check-in.
 * Contract fixed by the shell (S2-1).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckInSheet(
    repo: EscRepository,
    state: EscUiState,
    onDone: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val now = remember { repo.nowMs() }
    val todayIso = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString() }
    val existing = state.checkInFor(todayIso)
    // Pre-fill urges with the ones logged today, so a quick check-in is one tap on a mood.
    val loggedToday = remember(state.urgeLog, todayIso) {
        state.urgeLog.count { Instant.ofEpochMilli(it.atMs).atZone(ZoneId.systemDefault()).toLocalDate().toString() == todayIso }
    }

    var mood by rememberSaveable { mutableStateOf(existing?.mood ?: 0) }
    var urges by rememberSaveable { mutableStateOf(existing?.urges ?: loggedToday) }
    var note by rememberSaveable { mutableStateOf(existing?.note.orEmpty()) }

    fun close() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDone() }
    }

    fun save() {
        val m = mood.takeIf { it in 1..5 } ?: return
        val u = urges
        val n = note.trim()
        BackgroundWrites.run { repo.saveCheckIn(mood = m, urges = u, note = n) }
        close()
    }

    EscBottomSheet(
        onDismiss = onDone,
        sheetState = sheetState,
        title = if (existing?.checkedIn == true) "Today's check-in" else "Check in",
        subtitle = "${formatDate(now)}. A minute to notice how today went."
    ) {
        Question("How was today?")
        MoodPicker(mood = mood, onPick = { mood = it })
        Spacer(Modifier.height(EscSpacing.xl))

        Question("Urges today", hint = if (loggedToday > 0) "You logged $loggedToday in esc today." else null)
        UrgeStepper(value = urges, onChange = { urges = it.coerceIn(0, MAX_URGES) })
        Spacer(Modifier.height(EscSpacing.xl))

        InputBox(
            value = note,
            onValueChange = { note = it.replace('\n', ' ').take(NOTE_MAX) },
            placeholder = "One line about today",
            label = "Note (optional)",
            supportingText = "${note.length}/$NOTE_MAX. It stays on this phone.",
            imeAction = ImeAction.Done,
            onImeAction = { save() }
        )
        Spacer(Modifier.height(EscSpacing.xl))

        PrimaryButton(
            if (existing?.checkedIn == true) "Update check-in" else "Save check-in",
            onClick = { save() },
            enabled = mood in 1..5,
            modifier = Modifier.fillMaxWidth()
        )
        DisabledReason(if (mood in 1..5) null else "Pick how today was to save.")
    }
}

/** Five equal tiles, 1..5, each with a number and a word. A radio group for screen readers. */
@Composable
internal fun MoodPicker(mood: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(EscSpacing.s)
    ) {
        MOOD_WORDS.forEachIndexed { i, word ->
            val value = i + 1
            val selected = mood == value
            val bg by animateColorAsState(if (selected) c.invertedBg else c.surface, EscMotion.standardOrSnap(), label = "mood")
            val fg = if (selected) c.invertedText else c.ink
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 64.dp)
                    .clip(EscShapes.medium)
                    .background(bg)
                    .border(1.dp, if (selected) c.invertedBg else c.hairline, EscShapes.medium)
                    .selectable(selected = selected, role = Role.RadioButton) { onPick(value) }
                    .padding(vertical = EscSpacing.m, horizontal = 2.dp)
                    .clearAndSetSemantics { contentDescription = "$value of 5, $word" },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("$value", style = EscType.number, color = fg)
                Spacer(Modifier.height(2.dp))
                Text(word, style = EscType.bodySmall, color = if (selected) fg else c.inkMuted, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

/** A minus / count / plus stepper with 48dp buttons. The count is announced when it changes. */
@Composable
internal fun UrgeStepper(value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", "One fewer", enabled = value > 0) { onChange(value - 1) }
        Text(
            "$value",
            style = EscType.numberLarge,
            color = c.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(min = 96.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = if (value == 1) "1 urge" else "$value urges"
                }
        )
        StepButton("+", "One more", enabled = value < MAX_URGES) { onChange(value + 1) }
    }
}

@Composable
private fun StepButton(symbol: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = EscTheme.colors
    Box(
        Modifier
            .size(EscSpacing.touchTarget + 4.dp)
            .clip(EscShapes.pill)
            .background(if (enabled) c.surfaceSunken else Color.Transparent)
            .border(1.dp, c.hairline, EscShapes.pill)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, style = EscType.title, color = if (enabled) c.ink else c.inkFaint)
    }
}
