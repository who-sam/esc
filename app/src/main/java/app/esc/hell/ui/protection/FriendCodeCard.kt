@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.data.EscRepository
import app.esc.hell.data.PinCheck
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.DisabledReason
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.FriendCodeDisplay
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.ListRow
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import kotlinx.coroutines.launch

/** The friend's side: replace the code, one-time codes, and opening a short window for changes. */
@Composable
internal fun FriendCodeCard(
    p: ProtectionState,
    onReplace: () -> Unit,
    onOneTimeCodes: () -> Unit,
    onUseCode: () -> Unit
) {
    val c = EscTheme.colors
    val chevron: @Composable () -> Unit = { Icon(EscIcons.ChevronRight, contentDescription = null, tint = c.inkMuted) }
    EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
        ListRow(
            title = "Replace the friend code",
            subtitle = "Needs the current code. The old one stops working.",
            onClick = onReplace,
            trailing = { chevron() }
        )
        Hairline()
        ListRow(
            title = "One-time codes",
            subtitle = when (val n = p.oneTimeCodesLeft) {
                0 -> "None left. Each one opens 15 minutes of changes, once."
                1 -> "1 left. Each approves 15 minutes of changes, once."
                else -> "$n left. Each approves 15 minutes of changes, once."
            },
            onClick = onOneTimeCodes,
            trailing = { chevron() }
        )
        Hairline()
        ListRow(
            title = "Approve a change",
            subtitle = "Enter a code to open 15 minutes for loosening changes.",
            onClick = onUseCode,
            trailing = { chevron() }
        )
    }
}

/** Replacing the friend code: verify the current one, then show and save a new one. */
@Composable
internal fun ReplaceCodeSheet(repo: EscRepository, p: ProtectionState, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lockedOut = rememberLockedOut(repo)
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var newCode by rememberSaveable { mutableStateOf<String?>(null) }
    var saved by rememberSaveable { mutableStateOf(false) }
    val complete = input.length == SecurityUtils.FRIEND_CODE_LENGTH

    fun verify() {
        if (!complete || busy || lockedOut) return
        busy = true
        error = null
        scope.launch {
            val r = repo.checkFriendCodeAsync(input)
            busy = false
            if (r == PinCheck.Ok) {
                input = ""
                newCode = SecurityUtils.generateFriendCode()
            } else {
                error = r.failureMessage()
            }
        }
    }

    suspend fun save(code: String): Boolean = saved || repo.replaceFriendCodeAsync(code).also { saved = it }

    val code = newCode
    EscBottomSheet(
        onDismiss = onDismiss,
        title = if (code == null) "Replace the friend code" else "Your new friend code",
        subtitle = if (code == null) {
            "Enter the current code first. Your friend can read it to you."
        } else {
            "Send it to your friend, then delete it on your side. esc never shows it again."
        }
    ) {
        if (code == null) {
            CodeField(
                repo = repo,
                value = input,
                onValueChange = { input = it; error = null },
                label = "Current friend code",
                lengths = listOf(SecurityUtils.FRIEND_CODE_LENGTH),
                error = error,
                onDone = ::verify,
                enabled = !busy
            )
            if (p.exitPending) {
                Spacer(Modifier.height(EscSpacing.l))
                Banner("A new code also ends the running 7-day wait.", tone = BannerTone.INFO)
            }
            Spacer(Modifier.height(EscSpacing.xl))
            PrimaryButton(
                text = if (busy) "Checking…" else "Continue",
                onClick = ::verify,
                enabled = complete && !busy && !lockedOut,
                modifier = Modifier.fillMaxWidth()
            )
            DisabledReason(if (!complete && !busy && !lockedOut) "Enter all 20 characters." else null)
            return@EscBottomSheet
        }

        FriendCodeDisplay(code, caption = if (saved) "Saved. The old code no longer works." else "Not saved until you send or save it.")
        Spacer(Modifier.height(EscSpacing.xl))
        PrimaryButton(
            text = "Send to my friend",
            icon = EscIcons.Share,
            onClick = {
                scope.launch {
                    // Saved before it goes out, so the friend never holds a code esc doesn't know.
                    if (save(code)) {
                        context.shareText(
                            repo,
                            "My new esc friend code. Same deal as before: please keep it safe and only give it to me " +
                                "if I really need protection off, not because of an urge.\n\n$code",
                            "Send the code"
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(EscSpacing.m))
        SecondaryButton(
            text = if (saved) "Done" else "Save without sending",
            onClick = { scope.launch { if (save(code)) onDismiss() } },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(EscSpacing.m))
        Text(
            "esc can't recover a lost code. If neither of you has it, the 7-day wait still works.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
    }
}
