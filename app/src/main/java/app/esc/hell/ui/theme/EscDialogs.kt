package app.esc.hell.ui.theme

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The one confirm dialog. [text] is the plain consequence ("This can't be ended early."). Set
 * [destructive] when confirming loosens or ends something; the confirm label then turns alert red.
 * [content] adds extra UI under the text (for example a typed confirmation).
 */
@Composable
fun EscConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Cancel",
    destructive: Boolean = false,
    icon: ImageVector? = null,
    confirmEnabled: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val c = EscTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = EscShapes.large,
        tonalElevation = 0.dp,
        icon = icon?.let { { Icon(it, contentDescription = null, tint = if (destructive) c.alert else c.ink, modifier = Modifier.size(28.dp)) } },
        title = {
            Text(
                title,
                style = EscType.title.copy(fontSize = EscType.title.fontSize * 1.1f),
                color = c.ink,
                textAlign = if (icon != null) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.semantics { heading() }
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(text, style = EscType.body, color = c.inkMuted)
                if (content != null) {
                    Spacer(Modifier.height(EscSpacing.l))
                    content()
                }
            }
        },
        confirmButton = {
            TertiaryButton(
                text = confirmLabel,
                onClick = onConfirm,
                enabled = confirmEnabled,
                color = if (destructive) c.alert else c.ink
            )
        },
        dismissButton = {
            TertiaryButton(text = dismissLabel, onClick = onDismiss)
        }
    )
}

/**
 * esc's bottom sheet: opens fully, scrolls, keeps clear of the navigation bar and the keyboard.
 * [title] is a heading at the top. Swiping down or tapping the scrim calls [onDismiss].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EscBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit
) {
    val c = EscTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        shape = EscShapes.sheet,
        containerColor = c.background,
        contentColor = c.ink,
        tonalElevation = 0.dp,
        scrimColor = c.scrim,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = EscSpacing.m, bottom = EscSpacing.s)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(EscShapes.pill)
                    .background(c.inkFaint)
            )
        }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = EscSpacing.screen)
                .padding(top = EscSpacing.s, bottom = EscSpacing.xl)
        ) {
            if (title != null) {
                Text(title, style = EscType.headline.copy(fontSize = EscType.title.fontSize * 1.3f), color = c.ink, modifier = Modifier.semantics { heading() })
                if (subtitle != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(subtitle, style = EscType.body, color = c.inkMuted)
                }
                Spacer(Modifier.height(EscSpacing.l))
            }
            content()
        }
    }
}

/**
 * A full-screen wizard step: a progress bar and "Step n of m · Label", a heading title, scrolling
 * content that slides between steps, then the actions pinned at the bottom. When [primaryEnabled]
 * is false, [disabledReason] says why, right above the button.
 *
 * Titles, labels and content take the step being shown, so the outgoing step keeps its own content
 * while it slides away. Steps are 0-based; the label shows them 1-based.
 */
@Composable
fun StepScaffold(
    step: Int,
    stepCount: Int,
    stepLabel: (step: Int) -> String,
    title: (step: Int) -> String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: (step: Int) -> String? = { null },
    primaryEnabled: Boolean = true,
    disabledReason: String? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    windowInsets: WindowInsets = WindowInsets.safeDrawing,
    content: @Composable ColumnScope.(step: Int) -> Unit
) {
    val c = EscTheme.colors
    val reduced = EscMotion.reduced
    Column(
        modifier
            .fillMaxSize()
            .background(c.background)
            .windowInsetsPadding(windowInsets)
    ) {
        // Top: back + progress.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = EscSpacing.s, end = EscSpacing.screen, top = EscSpacing.s)
                // Same height with or without the back button, so titles don't jump between steps.
                .heightIn(min = EscSpacing.touchTarget),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconAction(EscIcons.Back, "Back", onClick = onBack)
            } else {
                Spacer(Modifier.width(EscSpacing.touchTarget))
            }
            Spacer(Modifier.width(EscSpacing.s))
            StepProgress(step, stepCount, Modifier.weight(1f))
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                if (reduced) {
                    fadeIn(EscMotion.standard()) togetherWith fadeOut(EscMotion.standard())
                } else {
                    val forward = targetState > initialState
                    (slideInHorizontally(EscMotion.emphasized()) { w -> if (forward) w / 4 else -w / 4 } + fadeIn(EscMotion.emphasized())) togetherWith
                        (slideOutHorizontally(EscMotion.standard()) { w -> if (forward) -w / 4 else w / 4 } + fadeOut(EscMotion.standard()))
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            label = "step"
        ) { s ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = EscSpacing.screen)
                    .padding(top = EscSpacing.xl, bottom = EscSpacing.l)
            ) {
                Text(
                    "Step ${s + 1} of $stepCount · ${stepLabel(s)}".uppercase(),
                    style = EscType.label,
                    color = c.inkMuted
                )
                Spacer(Modifier.height(EscSpacing.m))
                Text(title(s), style = EscType.headline, color = c.ink, modifier = Modifier.semantics { heading() })
                subtitle(s)?.let {
                    Spacer(Modifier.height(EscSpacing.s))
                    Text(it, style = EscType.body, color = c.inkMuted)
                }
                Spacer(Modifier.height(EscSpacing.xl))
                content(s)
            }
        }

        // Bottom actions.
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = EscSpacing.screen)
                .padding(top = EscSpacing.s, bottom = EscSpacing.l),
            verticalArrangement = Arrangement.spacedBy(EscSpacing.s)
        ) {
            if (!primaryEnabled) DisabledReason(disabledReason)
            PrimaryButton(primaryLabel, onClick = onPrimary, enabled = primaryEnabled, modifier = Modifier.fillMaxWidth())
            if (secondaryLabel != null && onSecondary != null) {
                TertiaryButton(secondaryLabel, onClick = onSecondary, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** Segmented progress: one short bar per step, filled up to the current one. */
@Composable
fun StepProgress(step: Int, stepCount: Int, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Row(
        modifier
            .heightIn(min = 4.dp)
            .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        repeat(stepCount) { i ->
            val fill by animateFloatAsState(
                when {
                    i < step -> 1f
                    i == step -> 1f
                    else -> 0f
                },
                EscMotion.emphasizedOrSnap(),
                label = "stepFill$i"
            )
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(EscShapes.pill)
                    .background(c.hairline)
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fill)
                        .clip(EscShapes.pill)
                        .background(if (i == step) c.ink else c.inkMuted)
                )
            }
        }
    }
}
