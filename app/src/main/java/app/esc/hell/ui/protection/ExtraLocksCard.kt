package app.esc.hell.ui.protection

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.esc.hell.data.ChangeResult
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.SocialMedia
import app.esc.hell.model.ExtraLock
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscConfirmDialog
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscSwitchRow
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.ListRow
import androidx.compose.material3.Icon
import app.esc.hell.util.formatTime
import kotlinx.coroutines.launch

/**
 * The three optional extra locks. Switching one on is instant after a confirm; switching one off
 * while protection is on is a loosening change (D5) and goes through [onNeedsApproval]. While the
 * hard stop runs, every lock shows on.
 */
@Composable
internal fun ExtraLocksCard(
    repo: EscRepository,
    p: ProtectionState,
    now: Long,
    onNeedsApproval: (LooseningChange) -> Unit,
    onChooseSocial: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var confirming by rememberSaveable { mutableStateOf<ExtraLock?>(null) }
    val panic = p.isPanicActive(now)

    fun turnOff(lock: ExtraLock) {
        scope.launch {
            if (onIo { repo.changeExtraLock(lock, on = false) } == ChangeResult.NeedsApproval) {
                onNeedsApproval(LooseningChange.ExtraLockOff(lock))
            }
        }
    }

    EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
        ExtraLock.entries.forEachIndexed { i, lock ->
            if (i > 0) Hairline()
            val stored = p.isLockOn(lock)
            val pending = p.pendingLoosening.firstOrNull { (it.change as? LooseningChange.ExtraLockOff)?.lock == lock }
            val lockedReason = when {
                panic && !stored -> "On for the hard stop until ${formatTime(p.panicUntilMs)}"
                stored && pending != null -> "Turns off after the 24-hour wait"
                stored && p.active && !p.isLooseningAllowed(now) -> "Locked while protection is on"
                else -> null
            }
            EscSwitchRow(
                title = lock.rowTitle,
                subtitle = lock.subtitle(stored || panic),
                checked = stored || panic,
                lockedReason = lockedReason,
                onCheckedChange = { on ->
                    when {
                        panic && !stored -> Unit // nothing to change until the hard stop ends
                        on -> confirming = lock
                        else -> turnOff(lock)
                    }
                }
            )
            if (lock == ExtraLock.SOCIAL_MEDIA) {
                Hairline()
                SocialChoiceRow(p, onChooseSocial)
            }
        }
    }

    confirming?.let { lock ->
        EscConfirmDialog(
            title = lock.confirmTitle(),
            text = lock.confirmText() + if (p.active) {
                " While protection is on, switching it off needs your friend's code, a one-time code or a 24-hour wait."
            } else {
                ""
            },
            confirmLabel = if (lock == ExtraLock.ALL_BROWSERS) "Close them all" else "Close them",
            icon = EscIcons.Lock,
            onConfirm = {
                confirming = null
                scope.launch { onIo { repo.changeExtraLock(lock, on = true) } }
            },
            onDismiss = { confirming = null }
        )
    }
}

/** "Choose apps" under the social media switch, with what is kept open. Shared with setup. */
@Composable
internal fun SocialChoiceRow(p: ProtectionState, onClick: () -> Unit) {
    ListRow(
        title = "Choose apps",
        subtitle = if (p.socialKeptOpen.isEmpty()) "All ${SocialMedia.PLATFORMS.size} closed"
        else "Keeping ${SocialMedia.names(p.socialKeptOpen)} open",
        onClick = onClick,
        trailing = { Icon(EscIcons.ChevronRight, contentDescription = null, tint = EscTheme.colors.inkMuted) }
    )
}

private fun ExtraLock.subtitle(on: Boolean): String = when (this) {
    ExtraLock.ALL_BROWSERS -> if (on) "On. Chrome and Google search close too. Gemini stays open." else "Close Chrome and Google search too, so no browser opens at all. Gemini stays open."
    ExtraLock.APP_STORES -> if (on) "On. Google Play, other stores and app installs." else "Google Play and other stores, and installing downloaded apps."
    ExtraLock.SOCIAL_MEDIA -> if (on) "On. The apps and their sites." else "X, Instagram, TikTok, Snapchat, Facebook, Reddit, Telegram and more, apps and sites."
}

private fun ExtraLock.confirmTitle(): String = when (this) {
    ExtraLock.ALL_BROWSERS -> "Close every browser?"
    ExtraLock.APP_STORES -> "Close app stores?"
    ExtraLock.SOCIAL_MEDIA -> "Close social media?"
}

private fun ExtraLock.confirmText(): String = when (this) {
    ExtraLock.ALL_BROWSERS ->
        "Chrome and Google search close on sight too, and so do links other apps open in Chrome (some sign-in pages, for example). Gemini and other apps keep working."
    ExtraLock.APP_STORES ->
        "Google Play and other stores close on sight, and so does installing a downloaded app. Your apps keep working and updating in the background, " +
            "but purchases inside apps may not open. esc itself can still be updated from Settings."
    ExtraLock.SOCIAL_MEDIA ->
        "X, Instagram, Threads, TikTok, Snapchat, Facebook, Reddit, Tumblr, Pinterest, Twitch, Telegram and similar apps close on sight, " +
            "and their sites are blocked in Chrome. Telegram goes too, chats included. WhatsApp, Messenger and Discord stay open. " +
            "Under \"Choose apps\" you can keep some open."
}
