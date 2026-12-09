package app.esc.hell.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.esc.hell.core.platform.isIgnoringBatteryOptimizations
import app.esc.hell.core.platform.openAccessibilitySettings
import app.esc.hell.core.platform.openAppInfo
import app.esc.hell.core.platform.openBatteryOptimizationSettings
import app.esc.hell.data.EscRepository
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel

@Composable
fun Wordmark(modifier: Modifier = Modifier, size: Int = 44) {
    val c = EscTheme.colors
    Column(modifier) {
        Text("esc", style = EscType.display.copy(fontSize = size.sp, lineHeight = (size + 4).sp), color = c.ink)
        Text("escape from hell", style = EscType.label, color = c.inkMuted)
    }
}

// -------------------------------------------------------------------------------------------------
// Onboarding
// -------------------------------------------------------------------------------------------------

private enum class Step { WELCOME, GUARD, HARDEN }

@Composable
fun OnboardingScreen(
    repository: EscRepository,
    isAccessibilityEnabled: Boolean,
    resumeTick: Int,
    onFinished: () -> Unit
) {
    val c = EscTheme.colors
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    val steps = Step.entries

    BackHandler(enabled = step != Step.WELCOME) {
        step = steps[(step.ordinal - 1).coerceAtLeast(0)]
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Progress
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            steps.forEach { s ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(if (s.ordinal <= step.ordinal) c.ink else c.hairline)
                )
            }
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (slideInHorizontally { it / 4 * dir } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 4 * dir } + fadeOut())
            },
            modifier = Modifier.weight(1f),
            label = "onboarding"
        ) { s ->
            when (s) {
                Step.WELCOME -> WelcomeStep { step = Step.GUARD }

                Step.GUARD -> GuardStep(
                    enabled = isAccessibilityEnabled,
                    onOpenSettings = {
                        repository.beginSystemSettingsVisit()
                        it()
                    },
                    onNext = { step = Step.HARDEN }
                )

                Step.HARDEN -> HardenStep(
                    resumeTick = resumeTick,
                    onOpenSettings = {
                        repository.beginSystemSettingsVisit()
                        it()
                    },
                    onDone = onFinished
                )
            }
        }
    }
}

@Composable
private fun StepScaffold(
    label: String,
    title: String,
    body: String,
    bottom: @Composable () -> Unit,
    content: @Composable () -> Unit = {}
) {
    val c = EscTheme.colors
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
        ) {
            Spacer(Modifier.height(24.dp))
            SectionLabel(label)
            Spacer(Modifier.height(12.dp))
            Text(title, style = EscType.headline, color = c.ink)
            Spacer(Modifier.height(12.dp))
            Text(body, style = EscType.body, color = c.inkMuted)
            Spacer(Modifier.height(28.dp))
            content()
            Spacer(Modifier.height(24.dp))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) { bottom() }
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    val c = EscTheme.colors
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Wordmark(size = 72)
            Spacer(Modifier.height(36.dp))
            Text(
                "Quit for real. esc keeps it off this phone, everywhere, and only a friend's code can turn that off.",
                style = EscType.title,
                color = c.ink
            )
            Spacer(Modifier.height(20.dp))
            listOf(
                "Blocked sites and searches closed as you type, other browsers kept shut, and a family DNS filter for the rest.",
                "A streak that counts clean days, and help to ride out an urge when it hits.",
                "No easy off switch: a friend holds the code, or you wait seven days."
            ).forEach { line ->
                Row(Modifier.padding(vertical = 8.dp)) {
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(c.ink)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(line, style = EscType.body, color = c.ink)
                }
            }
        }
        PrimaryButton(
            text = "Get started",
            onClick = onNext,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        )
    }
}

@Composable
private fun GuardStep(
    enabled: Boolean,
    onOpenSettings: (() -> Unit) -> Unit,
    onNext: () -> Unit
) {
    val context = LocalContext.current
    val c = EscTheme.colors
    StepScaffold(
        label = "Step 1 · Guard",
        title = if (enabled) "Guard is on" else "Turn on the guard",
        body = "esc uses Android's accessibility service to read Chrome's address bar, close other browsers, and keep Settings from switching it off while protection is on. It reads nothing else and has no internet permission.",
        bottom = {
            if (enabled) {
                PrimaryButton("Continue", onClick = onNext, modifier = Modifier.fillMaxWidth(), icon = EscIcons.Check)
            } else {
                PrimaryButton(
                    "Open accessibility settings",
                    onClick = { onOpenSettings { context.openAccessibilitySettings() } },
                    modifier = Modifier.fillMaxWidth()
                )
                SecondaryButton("Skip for now", onClick = onNext, modifier = Modifier.fillMaxWidth())
            }
        }
    ) {
        if (!enabled) EscCard {
            SectionLabel("How to")
            Spacer(Modifier.height(10.dp))
            listOf(
                "Tap Open accessibility settings",
                "Choose esc (under Downloaded apps)",
                "Turn on Use esc and allow"
            ).forEachIndexed { i, line ->
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = EscType.label, color = c.inkMuted, modifier = Modifier.width(22.dp))
                    Text(line, style = EscType.body, color = c.ink)
                }
            }
        }
        if (!enabled) {
            Spacer(Modifier.height(14.dp))
            EscCard {
                Text("Switch greyed out?", style = EscType.titleSmall, color = c.ink)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Android blocks this for apps installed from a file. Open App info, tap ⋮ in the top corner, choose Allow restricted settings, then try again.",
                    style = EscType.bodySmall,
                    color = c.inkMuted
                )
                Spacer(Modifier.height(12.dp))
                SecondaryButton("Open App info", onClick = { onOpenSettings { context.openAppInfo() } }, compact = true)
            }
        }
    }
}

@Composable
private fun HardenStep(
    resumeTick: Int,
    onOpenSettings: (() -> Unit) -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val c = EscTheme.colors
    val batteryOk = remember(resumeTick) { context.isIgnoringBatteryOptimizations() }
    StepScaffold(
        label = "Step 2 · Reliability",
        title = "Keep esc running",
        body = "Optional, but recommended: let esc ignore battery optimization so the system never pauses the guard.",
        bottom = { PrimaryButton("Set up protection", onClick = onDone, modifier = Modifier.fillMaxWidth()) }
    ) {
        EscCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Battery optimization", style = EscType.titleSmall, color = c.ink)
                    Text(
                        if (batteryOk) "Unrestricted" else "Restricted",
                        style = EscType.bodySmall,
                        color = if (batteryOk) c.inkMuted else c.alert
                    )
                }
                if (batteryOk) {
                    Icon(EscIcons.Check, null, tint = c.ink)
                } else {
                    SecondaryButton(
                        "Allow",
                        onClick = { onOpenSettings { context.openBatteryOptimizationSettings() } },
                        compact = true
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Next, on Home, you'll turn protection on and hand your friend the code that turns it off.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
    }
}
