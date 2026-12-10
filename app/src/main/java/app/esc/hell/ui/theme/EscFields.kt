package app.esc.hell.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp

/**
 * esc's text field: a sunken box with a placeholder. Typed text follows its own script direction
 * (Arabic stays right-to-left inside the box). Set [mono] for codes: uppercase keyboard, no
 * autocorrect, mono digits.
 *
 * [label] sits above the box and is what screen readers announce. Use [errorText] to show a
 * problem below it; [supportingText] for a quiet hint. For codes, pass
 * `visualTransformation = CodeGroupingTransformation()` to show hyphenated groups.
 */
@Composable
fun InputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    mono: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    label: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    autoCorrect: Boolean = !mono,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val c = EscTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val base = if (mono) EscType.number else EscType.body
    val style = base.copy(color = if (enabled) c.ink else c.inkMuted, textDirection = TextDirection.Content)
    val borderColor by animateColorAsState(
        when {
            errorText != null -> c.alert
            focused -> c.ink.copy(alpha = 0.6f)
            else -> Color.Transparent
        },
        EscMotion.standardOrSnap(),
        label = "inputBorder"
    )

    Column(modifier.fillMaxWidth()) {
        if (label != null) {
            Text(label, style = EscType.bodySmall, color = c.inkMuted)
            Spacer(Modifier.height(6.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = style,
            cursorBrush = SolidColor(c.ink),
            interactionSource = interaction,
            visualTransformation = visualTransformation,
            keyboardOptions = KeyboardOptions(
                capitalization = if (mono) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences,
                autoCorrectEnabled = autoCorrect,
                keyboardType = keyboardType,
                imeAction = imeAction
            ),
            keyboardActions = if (onImeAction != null) KeyboardActions(onAny = { onImeAction() }) else KeyboardActions.Default,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { if (errorText != null) error(errorText) },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(EscShapes.medium)
                        .background(c.surfaceSunken)
                        .border(1.4.dp, borderColor, EscShapes.medium)
                        .padding(horizontal = EscSpacing.l, vertical = 15.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    // Placeholder uses inkMuted, not inkFaint: it carries real information.
                    if (value.isEmpty()) Text(placeholder, style = style.copy(color = c.inkMuted))
                    inner()
                }
            }
        )
        when {
            errorText != null -> Text(
                errorText,
                style = EscType.bodySmall,
                color = c.alert,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            supportingText != null -> Text(
                supportingText,
                style = EscType.bodySmall,
                color = c.inkMuted,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}
