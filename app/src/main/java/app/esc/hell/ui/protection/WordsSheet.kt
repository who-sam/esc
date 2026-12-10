@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.esc.hell.data.ChangeResult
import app.esc.hell.data.EscRepository
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import kotlinx.coroutines.launch

private const val MIN_WORD = 3
private const val MAX_WORD = 40

/**
 * Your own blocked words, as chips. Adding is instant. Removing while protection is on is a
 * loosening change (D5): the chip shows a lock and tapping it asks via [onNeedsApproval].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WordsSheet(
    repo: EscRepository,
    protection: ProtectionState,
    now: Long,
    onNeedsApproval: (LooseningChange) -> Unit,
    onDismiss: () -> Unit
) {
    val c = EscTheme.colors
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val removable = protection.isLooseningAllowed(now)
    val words = protection.customWords.sorted()

    fun add() {
        val w = input.trim().lowercase()
        when {
            w.length < MIN_WORD -> error = "Use at least $MIN_WORD letters."
            w in protection.customWords -> error = "“$w” is already on the list."
            else -> scope.launch {
                onIo { repo.changeCustomWords(protection.customWords + w) }
                input = ""
                error = null
                note = "Added “$w”."
            }
        }
    }

    fun remove(w: String) {
        if (!removable) return onNeedsApproval(LooseningChange.RemoveWords(setOf(w)))
        scope.launch {
            when (onIo { repo.changeCustomWords(protection.customWords - w) }) {
                ChangeResult.NeedsApproval -> onNeedsApproval(LooseningChange.RemoveWords(setOf(w)))
                else -> note = "Removed “$w”."
            }
        }
    }

    EscBottomSheet(
        onDismiss = onDismiss,
        title = "Your own blocked words",
        subtitle = "Pages close when one of these appears in Chrome's address bar or in a search box in an app. " +
            "Names, accounts, sites."
    ) {
        Row(verticalAlignment = Alignment.Top) {
            InputBox(
                value = input,
                onValueChange = { input = it.take(MAX_WORD); error = null; note = null },
                placeholder = "Add a word",
                label = "New word, $MIN_WORD letters or more",
                errorText = error,
                imeAction = ImeAction.Done,
                onImeAction = ::add,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(EscSpacing.s))
            SecondaryButton(
                text = "Add",
                icon = EscIcons.Plus,
                compact = true,
                onClick = ::add,
                modifier = Modifier.padding(top = 20.dp)
            )
        }
        note?.let {
            Text(
                it,
                style = EscType.bodySmall,
                color = c.inkMuted,
                modifier = Modifier
                    .padding(top = EscSpacing.s)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        Spacer(Modifier.height(EscSpacing.l))

        if (words.isEmpty()) {
            Text("No words yet.", style = EscType.body, color = c.inkMuted)
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(EscSpacing.s),
                verticalArrangement = Arrangement.spacedBy(EscSpacing.s)
            ) {
                words.forEach { w -> WordChip(w, locked = !removable, onClick = { remove(w) }) }
            }
        }

        if (protection.active && !removable && words.isNotEmpty()) {
            Spacer(Modifier.height(EscSpacing.l))
            Row(verticalAlignment = Alignment.Top) {
                Icon(EscIcons.Lock, contentDescription = null, tint = c.inkMuted, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                Spacer(Modifier.width(EscSpacing.s))
                Text(
                    "Locked while protection is on. Removing a word needs your friend's code, a one-time code or a 24-hour wait. Tap a word to ask.",
                    style = EscType.bodySmall,
                    color = c.inkMuted
                )
            }
        }
        Spacer(Modifier.height(EscSpacing.xl))
        PrimaryButton("Done", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun WordChip(word: String, locked: Boolean, onClick: () -> Unit) {
    val c = EscTheme.colors
    Row(
        modifier = Modifier
            .heightIn(min = EscSpacing.touchTarget)
            .clip(EscShapes.pill)
            .background(c.surfaceSunken)
            .clickable(role = Role.Button, onClickLabel = if (locked) "Ask to remove" else "Remove", onClick = onClick)
            .semantics(mergeDescendants = true) { if (locked) stateDescription = "Locked" }
            .padding(start = EscSpacing.l, end = EscSpacing.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(word, style = EscType.userText, color = c.ink)
        Spacer(Modifier.width(EscSpacing.s))
        Icon(
            if (locked) EscIcons.Lock else EscIcons.Close,
            contentDescription = null,
            tint = c.inkMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}
