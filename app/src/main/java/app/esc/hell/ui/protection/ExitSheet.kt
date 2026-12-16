@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.input.ImeAction
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.friend.FriendMessenger
import app.esc.hell.data.EscRepository
import app.esc.hell.data.PinCheck
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.DisabledReason
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscConfirmDialog
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TertiaryButton
import kotlinx.coroutines.launch

/** The sentence typed (not pasted) to start the 7-day wait. */
internal const val WAIT_SENTENCE = "I am choosing to start the wait to turn off protection"

private enum class ExitStep { CODE, VERIFIED, SENTENCE, STARTED }

/**
 * Turning protection off: the friend code, or (lost code) the 7-day wait, started only after
 * typing [WAIT_SENTENCE]. Offers to tell the friend once the wait starts.
 */
@Composable
internal fun ExitSheet(repo: EscRepository, p: ProtectionState, onDismiss: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(ExitStep.CODE) }
    EscBottomSheet(
        onDismiss = onDismiss,
        title = when (step) {
            ExitStep.CODE -> "Turn protection off"
            ExitStep.VERIFIED -> "Code accepted"
            ExitStep.SENTENCE -> "Start the 7-day wait"
            ExitStep.STARTED -> "The wait has started"
        }
    ) {
        when (step) {
            ExitStep.CODE -> CodeStep(repo, p, onVerified = { step = ExitStep.VERIFIED }, onLostCode = { step = ExitStep.SENTENCE })
            ExitStep.VERIFIED -> VerifiedStep(repo, onDismiss)
            ExitStep.SENTENCE -> SentenceStep(repo, onStarted = { step = ExitStep.STARTED }, onBack = { step = ExitStep.CODE })
            ExitStep.STARTED -> StartedStep(repo, p, onDismiss)
        }
    }
}

@Composable
private fun CodeStep(repo: EscRepository, p: ProtectionState, onVerified: () -> Unit, onLostCode: () -> Unit) {
    val c = EscTheme.colors
    val scope = rememberCoroutineScope()
    val lockedOut = rememberLockedOut(repo)
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val complete = input.length == SecurityUtils.FRIEND_CODE_LENGTH

    fun check() {
        if (!complete || busy || lockedOut) return
        busy = true
        error = null
        scope.launch {
            val r = repo.checkFriendCodeAsync(input)
            busy = false
            if (r == PinCheck.Ok) {
                input = ""
                onVerified()
            } else {
                error = r.failureMessage()
            }
        }
    }

    Text("Ask your friend for the code.", style = EscType.body, color = c.inkMuted)
    Spacer(Modifier.height(EscSpacing.l))
    CodeField(
        repo = repo,
        value = input,
        onValueChange = { input = it; error = null },
        label = "Friend code",
        lengths = listOf(SecurityUtils.FRIEND_CODE_LENGTH),
        error = error,
        onDone = ::check,
        enabled = !busy
    )
    Spacer(Modifier.height(EscSpacing.xl))
    PrimaryButton(
        text = if (busy) "Checking…" else "Check code",
        onClick = ::check,
        enabled = complete && !busy && !lockedOut,
        modifier = Modifier.fillMaxWidth()
    )
    DisabledReason(if (!complete && !busy && !lockedOut) "Enter all 20 characters." else null)
    if (!p.exitPending) {
        Spacer(Modifier.height(EscSpacing.xl))
        Hairline()
        Spacer(Modifier.height(EscSpacing.xl))
        SectionLabel("Lost the code?")
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            "Start a 7-day wait instead. Protection stays fully on until it ends, and you can cancel any time.",
            style = EscType.body,
            color = c.inkMuted
        )
        Spacer(Modifier.height(EscSpacing.l))
        SecondaryButton("Start the 7-day wait…", onClick = onLostCode, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun VerifiedStep(repo: EscRepository, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    Text(
        "If this is an urge talking, keep protection on. It will pass. If not, go ahead.",
        style = EscType.body,
        color = c.inkMuted
    )
    Spacer(Modifier.height(EscSpacing.xl))
    PrimaryButton("Keep protection on", onClick = onDismiss, icon = EscIcons.ShieldCheck, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(EscSpacing.m))
    SecondaryButton("Turn protection off", onClick = { confirm = true }, modifier = Modifier.fillMaxWidth())
    if (confirm) {
        EscConfirmDialog(
            title = "Turn protection off?",
            text = "Every layer switches off now. Turning protection back on later needs a new friend code.",
            confirmLabel = "Turn off",
            dismissLabel = "Keep it on",
            destructive = true,
            onConfirm = {
                confirm = false
                scope.launch {
                    onIo { repo.deactivateProtection(codeVerified = true) }
                    onDismiss()
                }
            },
            onDismiss = { confirm = false }
        )
    }
}

@Composable
private fun SentenceStep(repo: EscRepository, onStarted: () -> Unit, onBack: () -> Unit) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var typed by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val matches = normalizeSentence(typed) == normalizeSentence(WAIT_SENTENCE)

    fun start() {
        if (!matches || busy) return
        busy = true
        scope.launch {
            onIo { repo.requestFallbackExit() }
            busy = false
            // The friend hears about it right away; it can't be skipped.
            FriendMessenger.sendWaitNoticeIfDue(context, repo, fromApp = true, force = true)
            onStarted()
        }
    }

    Text(
        "After 7 days, counted only while the phone is on, you can turn protection off without the code for 48 hours. " +
            "If you don't, the wait starts over. Nothing changes until then. " +
            "To start it, type this sentence:",
        style = EscType.body,
        color = c.inkMuted
    )
    Spacer(Modifier.height(EscSpacing.l))
    Text(
        WAIT_SENTENCE + ".",
        style = EscType.title,
        color = c.ink,
        modifier = Modifier
            .fillMaxWidth()
            .clip(EscShapes.medium)
            .background(c.surfaceSunken)
            .padding(EscSpacing.l)
    )
    Spacer(Modifier.height(EscSpacing.l))
    // Typed one character at a time: no paste menu, and pasted chunks are ignored.
    CompositionLocalProvider(LocalTextToolbar provides NoPasteToolbar) {
        InputBox(
            value = typed,
            onValueChange = { v -> if (v.length <= typed.length + 2) typed = v.take(120) },
            placeholder = "Type the sentence",
            label = "The sentence above",
            singleLine = false,
            maxLines = 4,
            autoCorrect = false,
            imeAction = ImeAction.Done,
            onImeAction = ::start
        )
    }
    Spacer(Modifier.height(EscSpacing.xl))
    PrimaryButton(
        text = "Start the 7-day wait",
        onClick = ::start,
        enabled = matches && !busy,
        modifier = Modifier.fillMaxWidth()
    )
    DisabledReason(if (!matches) "Type the sentence exactly. Pasting is off." else null)
    Spacer(Modifier.height(EscSpacing.xs))
    TertiaryButton("Back", onClick = onBack, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun StartedStep(repo: EscRepository, p: ProtectionState, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    Banner(
        "Protection stays fully on until the wait ends. You can cancel it any time on the Protection tab.",
        tone = BannerTone.INFO,
        icon = EscIcons.Timer
    )
    Spacer(Modifier.height(EscSpacing.l))
    Text(
        if (p.friendPhone.isBlank()) {
            "It can help to tell your friend. A message now makes the next 7 days easier to get through."
        } else {
            "esc lets your friend know, so the next 7 days are easier to get through."
        },
        style = EscType.body,
        color = c.inkMuted
    )
    Spacer(Modifier.height(EscSpacing.l))
    WaitNoticeStatus(repo, p)
    Spacer(Modifier.height(EscSpacing.xl))
    PrimaryButton("Done", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
}

private fun normalizeSentence(s: String): String =
    s.lowercase().replace('’', '\'').trim().trimEnd('.', '!').split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

/** A text toolbar that never shows, so the sentence field has no Paste action. */
private object NoPasteToolbar : TextToolbar {
    override val status: TextToolbarStatus get() = TextToolbarStatus.Hidden
    override fun hide() = Unit
    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) = Unit
}
