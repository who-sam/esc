package app.esc.hell.ui.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.IconAction
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TertiaryButton

internal const val MAX_WHY = 600
internal const val MAX_REASON = 300
internal const val MAX_REASONS = 10

/**
 * Edits the why-note and the extra reasons. Swiping the sheet away keeps what was written, like
 * Save. [onSave] receives trimmed text; the caller persists it off the main thread.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WhySheet(
    protection: ProtectionState,
    onSave: (whyNote: String, reasons: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val c = EscTheme.colors
    var why by rememberSaveable { mutableStateOf(protection.whyNote) }
    var reasons by rememberSaveable { mutableStateOf(protection.reasons) }
    var draft by rememberSaveable { mutableStateOf("") }

    fun cleanReasons(): List<String> =
        (reasons + draft).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_REASONS)

    fun changed(): Boolean = why.trim() != protection.whyNote.trim() || cleanReasons() != protection.reasons

    fun save() = onSave(why.trim(), cleanReasons())

    fun addDraft() {
        val t = draft.trim()
        if (t.isNotEmpty() && t !in reasons && reasons.size < MAX_REASONS) reasons = reasons + t
        draft = ""
    }

    EscBottomSheet(
        onDismiss = { if (changed()) save() else onDismiss() },
        title = "Why I'm quitting",
        subtitle = "Shown on Home and every time you open urge help."
    ) {
        InputBox(
            value = why,
            onValueChange = { why = it.take(MAX_WHY) },
            label = "In your own words",
            placeholder = "e.g. I want to be present with people. I want my energy back.",
            singleLine = false,
            minLines = 4,
            supportingText = "${why.length} / $MAX_WHY",
            modifier = Modifier.heightIn(min = 120.dp)
        )

        Spacer(Modifier.height(EscSpacing.xl))
        SectionLabel("More reasons")
        Spacer(Modifier.height(EscSpacing.xs))
        Text(
            "Short lines work best. Home shows one at a time.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
        Spacer(Modifier.height(EscSpacing.s))
        reasons.forEachIndexed { i, reason ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    reason,
                    style = EscType.userText,
                    color = c.ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(EscSpacing.s))
                IconAction(
                    icon = EscIcons.Close,
                    contentDescription = "Remove reason: $reason",
                    onClick = { reasons = reasons.filterIndexed { j, _ -> j != i } },
                    tint = c.inkMuted
                )
            }
            Hairline()
        }
        if (reasons.size < MAX_REASONS) {
            Spacer(Modifier.height(EscSpacing.s))
            InputBox(
                value = draft,
                onValueChange = { draft = it.take(MAX_REASON) },
                label = "Add a reason",
                placeholder = "e.g. Sleep properly again",
                imeAction = ImeAction.Done,
                onImeAction = { addDraft() }
            )
            TertiaryButton(
                "Add",
                onClick = { addDraft() },
                enabled = draft.isNotBlank(),
                icon = EscIcons.Plus,
                color = c.ink
            )
        } else {
            Spacer(Modifier.height(EscSpacing.s))
            Text("That's $MAX_REASONS reasons, the most there's room for.", style = EscType.bodySmall, color = c.inkMuted)
        }

        Spacer(Modifier.height(EscSpacing.xl))
        PrimaryButton("Save", onClick = { save() }, modifier = Modifier.fillMaxWidth())
    }
}
