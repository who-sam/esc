package app.esc.hell.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.esc.hell.model.ThemePreference
import java.time.LocalDate
import java.time.YearMonth

/*
 * Design-system previews. Each one shows a component in its common states. They are plain
 * composables so the Roborazzi tests can render them; add `@Preview` (ui-tooling-preview) on top
 * once that artifact is on the classpath.
 */

@Composable
private fun PreviewFrame(dark: Boolean, content: @Composable () -> Unit) {
    EscTheme(if (dark) ThemePreference.BRUTALIST_DARK else ThemePreference.PAPER_LIGHT) {
        Column(
            Modifier
                .background(EscTheme.colors.background)
                .padding(EscSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(EscSpacing.l)
        ) { content() }
    }
}

@Composable
internal fun PreviewButtonsAndBanners(dark: Boolean = false) = PreviewFrame(dark) {
    PrimaryButton("I'm having an urge", onClick = {}, icon = EscIcons.Breath, modifier = Modifier.fillMaxWidth())
    SecondaryButton("Open accessibility settings", onClick = {}, modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(EscSpacing.s), verticalAlignment = Alignment.CenterVertically) {
        SecondaryButton("Copy", onClick = {}, compact = true, icon = EscIcons.Copy)
        TertiaryButton("I slipped", onClick = {})
    }
    PrimaryButton("Continue", onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth())
    DisabledReason("Turn on the 2 switches above first.")
    Banner("Protection was off for 2 h yesterday.", tone = BannerTone.ATTENTION, actionLabel = "Why", onAction = {})
    Banner("The guard is off. Turn it back on.", tone = BannerTone.ALERT, actionLabel = "Fix", onAction = {})
    Banner("Everything stays on your phone.", tone = BannerTone.INFO)
    Banner("30 days. A new leaf.", tone = BannerTone.GROWTH)
}

@Composable
internal fun PreviewControls(dark: Boolean = false) = PreviewFrame(dark) {
    var a by remember { mutableStateOf(true) }
    var b by remember { mutableStateOf(false) }
    var seg by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("") }
    EscCard {
        EscSwitchRow("Close every browser", a, { a = it }, subtitle = "Only Chrome stays open.", lockedReason = "Locked while protection is on")
        Hairline()
        EscSwitchRow("Close app stores", b, { b = it }, subtitle = "Your apps keep updating.")
    }
    EscCheckboxRow("My friend has the code", a, { a = it })
    SegmentedControl(listOf(0, 1, 2), seg, { seg = it }, { listOf("System", "Light", "Dark")[it] })
    InputBox(text, { text = it }, placeholder = "A word or phrase", label = "Add a blocked word", supportingText = "Matched in the address bar and search boxes in apps.")
    InputBox("ABCDEFGHJK", {}, placeholder = "Friend code", mono = true, errorText = "That code didn't match.", visualTransformation = CodeGroupingTransformation())
    ListRow("Battery", subtitle = "Unrestricted", trailing = { Text("Open", color = EscTheme.colors.ink) }, onClick = {})
    BulletList(listOf("Everything stays on your phone.", "No account, no internet."))
    FriendCodeDisplay("7K2QM-PX9RT-4WHNC-8DJEV", caption = "Shown once. esc keeps only a scrambled copy.")
}

@Composable
internal fun PreviewHealth(dark: Boolean = false) = PreviewFrame(dark) {
    Row(horizontalArrangement = Arrangement.spacedBy(EscSpacing.s)) {
        StatusPill(StatusTone.OK, "Protected")
        StatusPill(StatusTone.ATTENTION, "Needs attention")
    }
    StatusPill(StatusTone.ALERT, "Off")
    HealthHero(StatusTone.OK, "Fully protected", subtitle = "All 6 safeguards are on.")
    EscCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.s)) {
        HealthRow("Guard", StatusTone.OK, detail = "Watching for blocked sites")
        Hairline()
        HealthRow("Family DNS filter", StatusTone.ATTENTION, detail = "Private DNS is a phone-wide setting.", actionLabel = "Fix", onAction = {})
        Hairline()
        HealthRow("Uninstall protection", StatusTone.ALERT, detail = "esc lock could be removed right now.", actionLabel = "Turn on", onAction = {})
        Hairline()
        HealthRow("Full lockdown", StatusTone.OPTIONAL, stateLabel = "Optional upgrade", detail = "Closes safe mode and factory reset.")
    }
}

@Composable
internal fun PreviewHeroes(dark: Boolean = false) = PreviewFrame(dark) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        HealthHero(StatusTone.ATTENTION, "2 things", Modifier.weight(1f), shieldSize = 72.dp)
        HealthHero(StatusTone.ALERT, "Off", Modifier.weight(1f), shieldSize = 72.dp)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        ProgressRing(23f / 30f, size = 150.dp, contentDescription = "7 days to the 30-day mark") {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("23", style = EscType.numberLarge, color = EscTheme.colors.ink)
                Text("DAYS", style = EscType.label, color = EscTheme.colors.inkMuted)
            }
        }
        TickDial(0.4f, size = 150.dp, stateDescription = "54 seconds left") {
            Text("54s", style = EscType.number, color = EscTheme.colors.ink)
        }
    }
    WeekBars(listOf("F", "S", "S", "M", "T", "W", "T"), listOf(4, 2, 6, 1, 0, 3, 2))
    WeekBars(listOf("F", "S", "S", "M", "T", "W", "T"), List(7) { 0 }, emptyText = "Nothing closed this week")
}

@Composable
internal fun PreviewGrowth(dark: Boolean = false) = PreviewFrame(dark) {
    listOf(listOf(0, 1, 3, 7, 14), listOf(30, 60, 90, 180, 365)).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            row.forEach { d ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    GrowthArt(d, size = 64.dp)
                    Text("$d", style = EscType.label, color = EscTheme.colors.inkMuted)
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        GrowthArt(23, size = 150.dp)
        GrowthArt(400, size = 150.dp)
    }
    EscCard {
        val today = LocalDate.of(2026, 12, 23)
        CalendarHeatmap(
            month = YearMonth.of(2026, 12),
            today = today,
            markFor = { d ->
                when {
                    d.dayOfMonth == 4 || d.dayOfMonth == 11 -> DayMark.SLIP
                    d.dayOfMonth < 2 -> DayMark.NONE
                    else -> DayMark.CLEAN
                }
            }
        )
    }
}

@Composable
internal fun PreviewStepScaffold(dark: Boolean = false) {
    EscTheme(if (dark) ThemePreference.BRUTALIST_DARK else ThemePreference.PAPER_LIGHT) {
        StepScaffold(
            step = 3,
            stepCount = 9,
            stepLabel = { "Permissions" },
            title = { "Let esc keep watch" },
            subtitle = { "Each switch closes a way around protection. Rows tick themselves off when they are done." },
            primaryLabel = "Continue",
            onPrimary = {},
            primaryEnabled = false,
            disabledReason = "Turn on the guard to continue.",
            secondaryLabel = "Why does esc need this?",
            onSecondary = {},
            onBack = {}
        ) {
            HealthRow("Guard", StatusTone.ALERT, detail = "Greyed out? Allow restricted settings first.", actionLabel = "Turn on", onAction = {})
            HealthRow("Uninstall protection", StatusTone.OK)
            HealthRow("Battery", StatusTone.ATTENTION, detail = "Let esc run in the background.", actionLabel = "Open", onAction = {})
            Spacer(Modifier.height(EscSpacing.l))
        }
    }
}

@Composable
internal fun PreviewConfirmDialog(dark: Boolean = false) {
    EscTheme(if (dark) ThemePreference.BRUTALIST_DARK else ThemePreference.PAPER_LIGHT) {
        EscConfirmDialog(
            title = "Start a 12-hour hard stop?",
            text = "Every extra lock turns on until the timer ends. It can't be ended early, not even with the friend code.",
            confirmLabel = "Start",
            onConfirm = {},
            onDismiss = {},
            icon = EscIcons.Stop
        )
    }
}
