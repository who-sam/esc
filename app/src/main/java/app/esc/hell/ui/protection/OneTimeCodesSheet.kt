@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.friend.FriendMessenger
import app.esc.hell.data.EscRepository
import app.esc.hell.data.PinCheck
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.DisabledReason
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.util.formatCodeForSpeech
import kotlinx.coroutines.launch

/**
 * One-time codes for the friend: each approves 15 minutes of loosening changes and is then used
 * up. Making new ones needs the friend code (a one-time code can never mint more) and replaces the
 * unused ones. The codes are shown once; only hashes are kept.
 */
@Composable
internal fun OneTimeCodesSheet(repo: EscRepository, p: ProtectionState, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val lockedOut = rememberLockedOut(repo)
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var codes by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var copied by remember { mutableStateOf(false) }
    val complete = input.length == SecurityUtils.FRIEND_CODE_LENGTH

    fun generate() {
        if (busy || lockedOut || (p.active && !complete)) return
        busy = true
        error = null
        scope.launch {
            val authorized = !p.active || repo.checkFriendCodeAsync(input).let { r ->
                if (r != PinCheck.Ok) error = r.failureMessage()
                r == PinCheck.Ok
            }
            if (authorized) {
                val made = repo.generateOneTimeCodes(count = 10, authorized = true)
                if (made.isEmpty()) error = "Couldn't make codes right now. Try again." else codes = made
                input = ""
            }
            busy = false
        }
    }

    val shown = codes
    EscBottomSheet(
        onDismiss = onDismiss,
        title = "One-time codes",
        subtitle = if (shown == null) {
            "Your friend keeps a list of short codes. Each one opens 15 minutes of changes, like removing a word, " +
                "without handing over the main code. Then it's used up."
        } else {
            "Send these to your friend now. esc shows them only once."
        }
    ) {
        if (shown == null) {
            Text(
                when (val n = p.oneTimeCodesLeft) {
                    0 -> "No codes left right now."
                    1 -> "1 code left. New codes replace it."
                    else -> "$n codes left. New codes replace them."
                },
                style = EscType.body,
                color = c.ink
            )
            Spacer(Modifier.height(EscSpacing.l))
            if (p.active) {
                CodeField(
                    repo = repo,
                    value = input,
                    onValueChange = { input = it; error = null },
                    label = "Friend code (a one-time code can't make more)",
                    lengths = listOf(SecurityUtils.FRIEND_CODE_LENGTH),
                    error = error,
                    onDone = ::generate,
                    enabled = !busy
                )
                Spacer(Modifier.height(EscSpacing.xl))
            } else if (error != null) {
                Banner(error!!, tone = BannerTone.ALERT)
                Spacer(Modifier.height(EscSpacing.l))
            }
            PrimaryButton(
                text = if (busy) "Making codes…" else "Make 10 new codes",
                onClick = ::generate,
                enabled = !busy && !lockedOut && (!p.active || complete),
                modifier = Modifier.fillMaxWidth()
            )
            DisabledReason(if (p.active && !complete && !busy && !lockedOut) "Enter all 20 characters of the friend code." else null)
            return@EscBottomSheet
        }

        CodeGrid(shown)
        Spacer(Modifier.height(EscSpacing.xl))
        val text = "esc one-time codes. Each one works once and approves 15 minutes of changes. " +
            "Please only give me one if the change makes sense, not because of an urge.\n\n" + shown.joinToString("\n")
        SendToFriendButton(repo, p, FriendMessenger.Kind.ONE_TIME_CODES, text, shareTitle = "Send the codes")
        // When esc sends them itself, no copy is left on the phone: no copying either.
        if (!FriendMessenger.canSendDirectly(context, p)) {
            Spacer(Modifier.height(EscSpacing.m))
            SecondaryButton(
                text = if (copied) "Copied" else "Copy all",
                icon = if (copied) EscIcons.Check else EscIcons.Copy,
                onClick = {
                    clipboard.setText(AnnotatedString(text))
                    copied = true
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(EscSpacing.m))
        SecondaryButton(text = "Done", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun CodeGrid(codes: List<String>) {
    val c = EscTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(EscShapes.medium)
            .background(c.surfaceSunken)
            .padding(EscSpacing.l)
            .clearAndSetSemantics {
                contentDescription = codes.mapIndexed { i, code -> "Code ${i + 1}: ${formatCodeForSpeech(code)}" }.joinToString(". ")
            },
        verticalArrangement = Arrangement.spacedBy(EscSpacing.s)
    ) {
        codes.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EscSpacing.m)) {
                pair.forEach { code ->
                    Text(
                        code,
                        style = EscType.number.copy(fontSize = EscType.titleSmall.fontSize),
                        color = c.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
