package app.esc.hell.ui.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.data.PinCheck
import app.esc.hell.model.BlockSource
import app.esc.hell.model.PinLockout
import app.esc.hell.model.StrictnessMode
import app.esc.hell.service.OverlayAlertKind
import app.esc.hell.service.OverlayPayload
import app.esc.hell.ui.onboarding.VerifyPinPad
import app.esc.hell.ui.theme.AppIcon
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TickDial
import app.esc.hell.ui.theme.formatDurationTimer
import kotlinx.coroutines.delay

const val COMMITMENT_PHRASE = "i choose this on purpose"
private const val COOLDOWN_SECONDS = 30

@Composable
fun BlockOverlayScreen(
    payload: OverlayPayload,
    lockout: PinLockout,
    onVerifyPin: (String) -> PinCheck,
    onFrictionCompleted: () -> Unit,
    onGoHome: () -> Unit
) {
    val c = EscTheme.colors

    // Local ticking copy of the remaining time; re-synced on every refresh from the service.
    var remaining by remember(payload.nonce) { mutableLongStateOf(payload.remainingMs ?: 0L) }
    LaunchedEffect(payload.remainingMs) { payload.remainingMs?.let { remaining = it } }
    LaunchedEffect(payload.nonce) {
        while (true) {
            delay(1000L)
            remaining = (remaining - 1000L).coerceAtLeast(0L)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .clickable(enabled = false) {}
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            AppIcon(payload.appIcon, payload.appLabel, size = 64.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                text = payload.appLabel,
                style = EscType.headline,
                color = c.ink,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = sourceLine(payload),
                style = EscType.bodySmall,
                color = c.inkMuted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))

            when (payload.strictness) {
                StrictnessMode.STRICT -> StrictBody(payload, remaining, onGoHome)
                StrictnessMode.FRICTION -> FrictionBody(payload, onFrictionCompleted, onGoHome)
                StrictnessMode.PIN -> PinBody(lockout, onVerifyPin, onGoHome)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun sourceLine(p: OverlayPayload): String = when (p.source) {
    BlockSource.FOCUS_SESSION -> "Blocked by your ${p.strictness.title.lowercase()} focus session"
    BlockSource.SCHEDULE -> "Blocked by schedule · ${p.sourceLabel}"
    BlockSource.APP_LOCK -> "Locked by esc"
}

@Composable
private fun StrictBody(payload: OverlayPayload, remaining: Long, onGoHome: () -> Unit) {
    val c = EscTheme.colors
    val total = payload.totalMs?.coerceAtLeast(1L)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val size = (maxWidth - 48.dp).coerceAtMost(260.dp)
        TickDial(progress = if (total != null) remaining / total.toFloat() else 1f, size = size) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (payload.remainingMs != null) formatDurationTimer(remaining) else "Locked",
                    style = EscType.numberLarge,
                    color = c.ink
                )
                Spacer(Modifier.height(4.dp))
                Text("UNTIL OPEN", style = EscType.label, color = c.inkMuted)
            }
        }
    }
    Spacer(Modifier.height(24.dp))
    Text(
        "Strict mode. No PIN, no early exit. It opens again when the timer runs out.",
        style = EscType.body,
        color = c.inkMuted,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(28.dp))
    PrimaryButton("Go home", onClick = onGoHome, icon = EscIcons.Home, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun PinBody(
    lockout: PinLockout,
    onVerifyPin: (String) -> PinCheck,
    onGoHome: () -> Unit
) {
    VerifyPinPad(
        lockout = lockout,
        verify = onVerifyPin,
        onSuccess = {},
        idleMessage = "Enter your PIN to open"
    )
    Spacer(Modifier.height(20.dp))
    SecondaryButton("Go home", onClick = onGoHome, icon = EscIcons.Home, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun FrictionBody(
    payload: OverlayPayload,
    onFrictionCompleted: () -> Unit,
    onGoHome: () -> Unit
) {
    val c = EscTheme.colors
    var stage by remember(payload.nonce) { mutableIntStateOf(0) }
    var cooldown by remember(payload.nonce) { mutableIntStateOf(COOLDOWN_SECONDS) }

    LaunchedEffect(payload.nonce) {
        while (cooldown > 0) {
            delay(1000L)
            cooldown--
        }
    }

    AnimatedContent(
        targetState = stage,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "friction"
    ) { s ->
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            when (s) {
                0 -> {
                    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val size = (maxWidth - 72.dp).coerceAtMost(220.dp)
                        TickDial(
                            progress = 1f - cooldown / COOLDOWN_SECONDS.toFloat(),
                            size = size,
                            tickCount = COOLDOWN_SECONDS
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (cooldown > 0) "$cooldown" else "0", style = EscType.numberLarge, color = c.ink)
                                Text("SECONDS", style = EscType.label, color = c.inkMuted)
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        if (cooldown > 0) "Take a breath. Do you really need ${payload.appLabel} right now?" else "Still want in?",
                        style = EscType.title,
                        color = c.ink,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(28.dp))
                    PrimaryButton("Go home", onClick = onGoHome, icon = EscIcons.Home, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        text = if (cooldown > 0) "Continue in ${cooldown}s" else "Continue",
                        enabled = cooldown == 0,
                        onClick = { stage = 1 },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                1 -> {
                    Text("What for?", style = EscType.title, color = c.ink)
                    Spacer(Modifier.height(16.dp))
                    ReasonOption("Something I planned before picking up the phone") { stage = 2 }
                    Spacer(Modifier.height(10.dp))
                    ReasonOption("A quick message or task, under 5 minutes") { stage = 2 }
                    Spacer(Modifier.height(10.dp))
                    ReasonOption("Honestly, just habit", emphasize = true) { onGoHome() }
                    Spacer(Modifier.height(24.dp))
                    PrimaryButton("Go home", onClick = onGoHome, icon = EscIcons.Home, modifier = Modifier.fillMaxWidth())
                }

                else -> PromiseStage(onFrictionCompleted, onGoHome)
            }
        }
    }
}

@Composable
private fun ReasonOption(text: String, emphasize: Boolean = false, onClick: () -> Unit) {
    val c = EscTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (emphasize) c.surfaceSunken else c.surface)
            .border(1.dp, c.hairline, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = EscType.body, color = c.ink, modifier = Modifier.weight(1f))
        Icon(EscIcons.ChevronRight, null, tint = c.inkMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun PromiseStage(onFrictionCompleted: () -> Unit, onGoHome: () -> Unit) {
    val c = EscTheme.colors
    var typed by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val matches = typed.trim().equals(COMMITMENT_PHRASE, ignoreCase = true)

    LaunchedEffect(Unit) {
        delay(250)
        try {
            focus.requestFocus()
        } catch (_: Exception) {
        }
    }

    SectionLabel("Type this to open for 5 minutes")
    Spacer(Modifier.height(10.dp))
    Text("“$COMMITMENT_PHRASE”", style = EscType.title, color = c.ink, textAlign = TextAlign.Center)
    Spacer(Modifier.height(16.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.surfaceSunken)
            .border(1.dp, if (matches) c.strongLine else c.hairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        if (typed.isEmpty()) Text("Type it out…", style = EscType.body, color = c.inkFaint)
        BasicTextField(
            value = typed,
            onValueChange = { incoming ->
                // Typing adds one character at a time; reject pastes (big jumps).
                if (incoming.length - typed.length <= 2) {
                    typed = incoming.take(COMMITMENT_PHRASE.length + 4)
                    error = null
                } else {
                    error = "Pasting doesn't count. Type it."
                }
            },
            singleLine = true,
            textStyle = EscType.body.copy(color = c.ink),
            cursorBrush = SolidColor(c.ink),
            // Password keyboard = no suggestions / autocorrect / glide words, so normal typing
            // never trips the paste filter. Text stays visible (no visual transformation).
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(
        error ?: "${typed.trim().length} / ${COMMITMENT_PHRASE.length}",
        style = EscType.bodySmall,
        color = if (error != null) c.alert else c.inkMuted
    )
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Go home", onClick = onGoHome, icon = EscIcons.Home, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(10.dp))
    SecondaryButton(
        "Open for 5 minutes",
        enabled = matches,
        onClick = onFrictionCompleted,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun NoticeOverlayScreen(payload: OverlayPayload, onDismiss: () -> Unit, onRideItOut: () -> Unit = {}) {
    val c = EscTheme.colors
    val isContent = payload.alertKind == OverlayAlertKind.CONTENT_BLOCKED
    val title = payload.alertTitle.ifBlank {
        if (payload.alertKind == OverlayAlertKind.TAMPER_INTERCEPTED) "esc stays on" else "${payload.appLabel} is blocked"
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .clickable(onClick = onDismiss)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(
                when (payload.alertKind) {
                    OverlayAlertKind.TAMPER_INTERCEPTED, OverlayAlertKind.CONTENT_BLOCKED -> EscIcons.Shield
                    else -> EscIcons.Warning
                },
                contentDescription = null,
                tint = c.ink,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(20.dp))
            Text(title, style = EscType.headline, color = c.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(payload.alertReason, style = EscType.body, color = c.inkMuted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            if (isContent) {
                PrimaryButton("Ride it out", onClick = onRideItOut, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            } else {
                Row {
                    SecondaryButton("OK", onClick = onDismiss, compact = true, modifier = Modifier.width(120.dp))
                }
            }
        }
    }
}
