package app.esc.hell.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.HealthVerdict
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.home.HomeTab
import app.esc.hell.ui.progress.ProgressTab
import app.esc.hell.ui.protection.ProtectionTab
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.IconAction
import app.esc.hell.ui.theme.LocalReducedMotion
import app.esc.hell.ui.theme.StatusPill
import app.esc.hell.ui.theme.StatusTone

/**
 * The main screen: top bar (wordmark, protection pill, Settings), the current tab, and the tab bar.
 * Each tab keeps its own saved state (scroll position, open cards) while another tab is shown.
 *
 * Draws edge to edge and handles the system bar insets itself; tab content gets the space between
 * the top bar and the tab bar with those insets already consumed. While the keyboard is up the tab
 * bar steps aside so text fields in a tab stay visible.
 */
@Composable
fun MainScaffold(
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    tab: MainTab,
    onTab: (MainTab) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUrge: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenCheckIn: () -> Unit,
    onSlip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    val tabStates = rememberSaveableStateHolder()
    val pill = pillFor(state, health)
    // The keyboard's actual height, not isImeVisible: that reads "visible" until the first insets
    // arrive, which would hide the tab bar on the first frame (and in tests).
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    // Back from Protection or Progress goes Home first; back from Home leaves the app as usual.
    BackHandler(enabled = tab != MainTab.HOME) { onTab(MainTab.HOME) }

    Column(
        modifier
            .fillMaxSize()
            .background(c.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    ) {
        TopBar(
            pill = pill,
            onPill = { onTab(MainTab.PROTECTION) },
            onOpenSettings = onOpenSettings
        )

        val reduced = LocalReducedMotion.current
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    if (imeVisible) {
                        Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))
                    } else {
                        Modifier.consumeWindowInsets(WindowInsets.navigationBars)
                    }
                )
        ) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeThrough(reduced) },
                modifier = Modifier.fillMaxSize(),
                label = "tabs"
            ) { t ->
                tabStates.SaveableStateProvider(t.name) {
                    when (t) {
                        MainTab.HOME -> HomeTab(
                            repo = repo,
                            state = state,
                            health = health,
                            onOpenUrge = onOpenUrge,
                            onOpenProtection = { onTab(MainTab.PROTECTION) },
                            onOpenSetup = onOpenSetup,
                            onOpenCheckIn = onOpenCheckIn,
                            onSlip = onSlip
                        )

                        MainTab.PROTECTION -> ProtectionTab(
                            repo = repo,
                            state = state,
                            health = health,
                            onOpenSetup = onOpenSetup
                        )

                        MainTab.PROGRESS -> ProgressTab(repo = repo, state = state)
                    }
                }
            }
        }

        if (!imeVisible) {
            TabBar(
                selected = tab,
                onTab = onTab,
                protectionBadge = protectionBadgeFor(state, pill)
            )
        }
    }
}

/** What the top-bar pill shows. */
internal data class PillState(val tone: StatusTone, val text: String)

/** PROTECTED / NEEDS ATTENTION / OFF, or a neutral "Checking" before the first probe. */
internal fun pillFor(state: EscUiState, health: DeviceHealthState): PillState {
    // Off needs no probe: show it straight away instead of "Checking".
    if (!state.protection.active) return PillState(StatusTone.ALERT, "Off")
    return when (val v = health.health?.verdict) {
        null -> PillState(StatusTone.NEUTRAL, "Checking")
        HealthVerdict.FullyProtected -> PillState(StatusTone.OK, "Protected")
        // Red when a core layer (guard, uninstall protection) is off, as on the Home card.
        is HealthVerdict.Attention -> PillState(if (v.critical) StatusTone.ALERT else StatusTone.ATTENTION, "Needs attention")
        HealthVerdict.Off -> PillState(StatusTone.ALERT, "Off")
    }
}

/** The Protection tab's dot: the pill's colour while protection is on and something needs a look. */
internal fun protectionBadgeFor(state: EscUiState, pill: PillState): StatusTone? =
    pill.tone.takeIf { state.protection.active && (it == StatusTone.ATTENTION || it == StatusTone.ALERT) }

private const val TOP_BAR_MAX_FONT_SCALE = 1.3f

/** Material "fade through": the old tab fades out quickly, the new one fades and scales in. */
private fun fadeThrough(reduced: Boolean): ContentTransform {
    if (reduced) return fadeIn(snap()) togetherWith fadeOut(snap())
    val outMs = 90
    val inMs = EscMotion.STANDARD_MS
    return (
        fadeIn(tween(inMs, delayMillis = outMs, easing = EscMotion.standardEasing)) +
            scaleIn(tween(inMs, delayMillis = outMs, easing = EscMotion.standardEasing), initialScale = 0.96f)
        ) togetherWith fadeOut(tween(outMs, easing = EscMotion.standardEasing))
}

@Composable
private fun TopBar(pill: PillState, onPill: () -> Unit, onOpenSettings: () -> Unit) {
    val c = EscTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = EscSpacing.screen - EscSpacing.xs, end = EscSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(EscIcons.Mark, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(EscSpacing.s))
        Text(
            "esc",
            style = EscType.headline,
            color = c.ink,
            maxLines = 1,
            modifier = Modifier.semantics { heading() }
        )
        // The pill takes whatever room is left and sits at the end, so a long label at a large
        // font size shrinks it rather than pushing Settings off the bar.
        Box(
            Modifier
                .weight(1f)
                .padding(start = EscSpacing.s),
            contentAlignment = Alignment.CenterEnd
        ) {
            // The bar has one line to give: past 1.3x the pill's text stops growing, so the
            // whole word still fits (the Protection tab carries the same state in full).
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(TOP_BAR_MAX_FONT_SCALE))) {
                StatusPill(
                    tone = pill.tone,
                    text = pill.text,
                    onClick = onPill,
                    onClickLabel = "Open protection"
                )
            }
        }
        IconAction(EscIcons.Settings, "Settings", onClick = onOpenSettings)
    }
}

@Composable
private fun TabBar(selected: MainTab, onTab: (MainTab) -> Unit, protectionBadge: StatusTone?) {
    val c = EscTheme.colors
    Column(Modifier.fillMaxWidth().background(c.background)) {
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(horizontal = EscSpacing.s, vertical = EscSpacing.xs)
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            MainTab.entries.forEach { t ->
                TabItem(
                    tab = t,
                    selected = t == selected,
                    badge = protectionBadge.takeIf { t == MainTab.PROTECTION },
                    onClick = { onTab(t) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TabItem(tab: MainTab, selected: Boolean, badge: StatusTone?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    val indicator by animateColorAsState(if (selected) c.invertedBg else c.background, EscMotion.standardOrSnap(), label = "tabIndicator")
    val iconTint by animateColorAsState(if (selected) c.invertedText else c.inkMuted, EscMotion.standardOrSnap(), label = "tabIcon")
    Column(
        modifier = modifier
            .heightIn(min = 64.dp)
            .clip(EscShapes.medium)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box {
            Box(
                Modifier
                    .clip(EscShapes.pill)
                    .background(indicator)
                    .padding(horizontal = 20.dp, vertical = 5.dp)
            ) {
                Icon(tab.icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
            }
            if (badge != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 12.dp)
                        .size(9.dp)
                        .clip(EscShapes.pill)
                        .background(c.background)
                        .padding(1.5.dp)
                        .clip(EscShapes.pill)
                        .background(if (badge == StatusTone.ALERT) c.alert else c.attention)
                )
            }
        }
        Spacer(Modifier.size(4.dp))
        Text(
            tab.label,
            style = EscType.bodySmall.copy(fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal),
            color = if (selected) c.ink else c.inkMuted,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (badge != null) Modifier.semantics { contentDescription = "${tab.label}, needs attention" } else Modifier
        )
    }
}
