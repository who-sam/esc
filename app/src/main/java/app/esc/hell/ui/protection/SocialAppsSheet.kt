@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.esc.hell.data.ChangeResult
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.SocialMedia
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscSwitchRow
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.util.formatTime
import kotlinx.coroutines.launch

/**
 * Which social platforms the social media lock closes (app and sites together). Closing one is
 * instant. Keeping one open while protection and the lock are on is a loosening change (D5) and
 * goes through [onNeedsApproval]. During the hard stop every platform is closed.
 */
@Composable
internal fun SocialAppsSheet(
    repo: EscRepository,
    p: ProtectionState,
    now: Long,
    onNeedsApproval: (LooseningChange) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = remember { installedPlatforms(context) }
    val (here, others) = SocialMedia.PLATFORMS.partition { it.id in installed }
    val panic = p.isPanicActive(now)
    val guarded = p.active && p.blockSocialMedia && !p.isLooseningAllowed(now)
    val pendingOpen = p.pendingLoosening.flatMap { (it.change as? LooseningChange.KeepSocialOpen)?.platforms.orEmpty() }.toSet()
    val closedCount = SocialMedia.PLATFORMS.count { it.id !in p.socialKeptOpen }

    fun set(id: String, close: Boolean) {
        scope.launch {
            val next = if (close) p.socialKeptOpen - id else p.socialKeptOpen + id
            if (onIo { repo.changeSocialKeptOpen(next) } == ChangeResult.NeedsApproval) {
                onNeedsApproval(LooseningChange.KeepSocialOpen(setOf(id)))
            }
        }
    }

    EscBottomSheet(
        onDismiss = onDismiss,
        title = "Choose social apps",
        subtitle = "Switched on means closed: the app and its sites in Chrome. $closedCount of ${SocialMedia.PLATFORMS.size} closed. " +
            if (p.active) "Closing one more is instant. Keeping one open needs your friend's code, a one-time code or a 24-hour wait."
            else "Closing one more is always instant."
    ) {
        if (!p.blockSocialMedia && !panic) {
            Text(
                "Close social media is off, so nothing here closes yet. Switch it on under Extra locks.",
                style = EscType.bodySmall,
                color = EscTheme.colors.inkMuted
            )
            Spacer(Modifier.height(EscSpacing.m))
        }
        listOf("On this phone" to here, "Not installed" to others).forEach { (label, list) ->
            if (list.isEmpty()) return@forEach
            SectionLabel(label)
            Spacer(Modifier.height(EscSpacing.s))
            EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
                list.forEachIndexed { i, platform ->
                    if (i > 0) Hairline()
                    val closed = platform.id !in p.socialKeptOpen
                    EscSwitchRow(
                        title = platform.title,
                        subtitle = if (closed || panic) "Closed" else "Kept open",
                        checked = closed || panic,
                        lockedReason = when {
                            panic && !closed -> "Closed for the hard stop until ${formatTime(p.panicUntilMs)}"
                            closed && platform.id in pendingOpen -> "Opens after the 24-hour wait"
                            closed && guarded -> "Locked while protection is on"
                            else -> null
                        },
                        onCheckedChange = { on -> if (!(panic && !closed)) set(platform.id, close = on) }
                    )
                }
            }
            Spacer(Modifier.height(EscSpacing.l))
        }
        Text(
            "WhatsApp, Messenger and Discord are never closed, so chats keep working.",
            style = EscType.bodySmall,
            color = EscTheme.colors.inkMuted
        )
    }
}

/** Platforms with at least one app installed. */
private fun installedPlatforms(context: Context): Set<String> {
    val pm = context.packageManager
    return SocialMedia.PLATFORMS.filter { platform ->
        platform.packages.any { pkg -> runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess }
    }.map { it.id }.toSet()
}
