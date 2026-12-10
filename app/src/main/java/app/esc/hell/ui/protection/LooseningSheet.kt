@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.animation.animateContentSize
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
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.data.ChangeResult
import app.esc.hell.data.EscRepository
import app.esc.hell.data.PinCheck
import app.esc.hell.model.EscUiState
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.LooseningRequest
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.DisabledReason
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.ListRow
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TertiaryButton
import app.esc.hell.util.formatLongDuration
import app.esc.hell.util.formatTimelineStamp
import kotlinx.coroutines.launch

/**
 * D5: approving a change that loosens protection. Three ways, all offered at once: the friend
 * code, a one-time code (both open a 15-minute window and then apply [change]), or a 24-hour
 * request that applies by itself. With [change] null the sheet only opens the window.
 */
@Composable
internal fun LooseningSheet(
    repo: EscRepository,
    state: EscUiState,
    change: LooseningChange?,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit
) {
    val c = EscTheme.colors
    val scope = rememberCoroutineScope()
    val lockedOut = rememberLockedOut(repo)
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var scheduledAt by rememberSaveable { mutableStateOf<Long?>(null) }
    val codesLeft = state.protection.oneTimeCodesLeft
    val complete = input.length == SecurityUtils.ONE_TIME_CODE_LENGTH || input.length == SecurityUtils.FRIEND_CODE_LENGTH

    fun approve() {
        if (!complete || busy || lockedOut) return
        busy = true
        error = null
        scope.launch {
            val check = repo.unlockLoosening(input)
            if (check == PinCheck.Ok) {
                input = ""
                if (change == null) {
                    busy = false
                    onDone("Loosening changes are open for 15 minutes.")
                } else {
                    val result = onIo { repo.applyChange(change) }
                    busy = false
                    if (result is ChangeResult.Unavailable) error = result.reason else onDone("Done. ${change.describe()}.")
                }
            } else {
                busy = false
                error = check.failureMessage()
            }
        }
    }

    EscBottomSheet(
        onDismiss = onDismiss,
        title = if (change == null) "Approve a change" else change.describe(),
        subtitle = if (change == null) {
            "Your friend's code or a one-time code opens 15 minutes for changes that loosen protection."
        } else {
            "This loosens protection, so it needs your friend. Use a code now, or wait 24 hours."
        }
    ) {
        val at = scheduledAt
        if (at != null) {
            Banner(
                text = "Scheduled. It applies by itself around ${inlineStamp(at, repo.nowMs())}, " +
                    "once 24 hours of phone-on time have passed too. You can cancel it on the Protection tab.",
                tone = BannerTone.INFO,
                icon = EscIcons.Timer
            )
            Spacer(Modifier.height(EscSpacing.l))
            PrimaryButton("Done", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            return@EscBottomSheet
        }

        SectionLabel("With a code")
        Spacer(Modifier.height(EscSpacing.s))
        CodeField(
            repo = repo,
            value = input,
            onValueChange = { input = it; error = null },
            label = "Friend code or one-time code",
            lengths = CodeEntryText.BOTH,
            error = error,
            onDone = ::approve,
            enabled = !busy
        )
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            if (codesLeft > 0) "$codesLeft one-time ${if (codesLeft == 1) "code" else "codes"} left. A one-time code is used up once accepted."
            else "No one-time codes left. Your friend can use the main code.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
        Spacer(Modifier.height(EscSpacing.l))
        PrimaryButton(
            text = if (busy) "Checking…" else "Approve",
            onClick = ::approve,
            enabled = complete && !busy && !lockedOut,
            modifier = Modifier.fillMaxWidth()
        )
        DisabledReason(
            when {
                busy || lockedOut -> null
                !complete -> CodeEntryText.incomplete(CodeEntryText.BOTH)
                else -> null
            }
        )

        if (change != null) {
            Spacer(Modifier.height(EscSpacing.xl))
            Hairline()
            Spacer(Modifier.height(EscSpacing.xl))
            SectionLabel("Or wait")
            Spacer(Modifier.height(EscSpacing.s))
            Text(
                "Ask now and it applies by itself after 24 hours. Time with the phone off doesn't count. " +
                    "Most urges are gone long before, and you can cancel any time.",
                style = EscType.body,
                color = c.inkMuted
            )
            Spacer(Modifier.height(EscSpacing.l))
            SecondaryButton(
                text = "Apply in 24 hours",
                icon = EscIcons.Timer,
                enabled = !busy,
                onClick = {
                    scope.launch {
                        when (val r = onIo { repo.requestLoosening(change) }) {
                            is ChangeResult.Scheduled -> scheduledAt = r.readyAtMs
                            ChangeResult.Applied -> onDone("Done. ${change.describe()}.")
                            is ChangeResult.Unavailable -> error = r.reason
                            ChangeResult.NeedsApproval -> Unit
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Banner while the loose window is open, with a way to close it early. */
@Composable
internal fun LooseWindowBanner(repo: EscRepository, state: EscUiState, now: Long, modifier: Modifier = Modifier) {
    val p = state.protection
    if (!p.active || !p.hasLooseWindow(now)) return
    val scope = rememberCoroutineScope()
    Banner(
        text = "Changes that loosen protection are open for ${formatLongDuration(p.looseWindowRemainingMs(now))}.",
        tone = BannerTone.ATTENTION,
        icon = EscIcons.Lock,
        actionLabel = "Close now",
        onAction = { scope.launch { onIo { repo.closeLooseWindow() } } },
        modifier = modifier
    )
}

/** Loosening requests waiting out their 24 hours. Cancelling is instant (it tightens). */
@Composable
internal fun PendingChangesCard(repo: EscRepository, requests: List<LooseningRequest>, now: Long) {
    if (requests.isEmpty()) return
    val scope = rememberCoroutineScope()
    EscCard(
        modifier = Modifier.animateContentSize(EscMotion.standardOrSnap()),
        contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)
    ) {
        requests.forEachIndexed { i, r ->
            if (i > 0) Hairline()
            ListRow(
                title = r.change.describe(),
                subtitle = if (r.readyAtMs > now) {
                    "In about ${formatLongDuration(r.readyAtMs - now)}, if the phone stays on"
                } else {
                    "Waiting for phone-on time to catch up"
                },
                leading = { Icon(EscIcons.Timer, contentDescription = null, tint = EscTheme.colors.inkMuted) },
                trailing = {
                    TertiaryButton(
                        text = "Cancel",
                        color = EscTheme.colors.ink,
                        onClick = { scope.launch { onIo { repo.cancelLooseningRequest(r.id) } } }
                    )
                }
            )
        }
    }
}
