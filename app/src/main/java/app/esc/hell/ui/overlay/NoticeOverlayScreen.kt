package app.esc.hell.ui.overlay

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.service.OverlayAlertKind
import app.esc.hell.service.OverlayPayload
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton

/** Taps in this window after a notice appears are dropped: they were meant for the page below. */
const val NOTICE_TAP_GUARD_MS = 700L

/** Encouraging context for the notice: the current streak and urges ridden out. */
@Immutable
data class NoticeStats(val cleanDays: Int, val urgesRidden: Int)

/**
 * Full-screen notice shown after esc closed something while protection is on.
 *
 * It is never dismissed by a stray tap: only the buttons (or Back) close it, and every touch in the
 * first [NOTICE_TAP_GUARD_MS] after a new notice is ignored, so a tap aimed at the page that was
 * just closed can't skip it. [stats] adds a line such as "Still clean for 12 days".
 */
@Composable
fun NoticeOverlayScreen(
    payload: OverlayPayload,
    onDismiss: () -> Unit,
    onRideItOut: () -> Unit = {},
    stats: NoticeStats? = null
) {
    val c = EscTheme.colors
    val isContent = payload.alertKind == OverlayAlertKind.CONTENT_BLOCKED
    val title = payload.alertTitle.ifBlank { "esc stays on" }

    // Uptime when this notice appeared; a new notice (new nonce) restarts the guard.
    val shownAt = remember(payload.nonce) { SystemClock.uptimeMillis() }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .pointerInput(shownAt) {
                awaitPointerEventScope {
                    // A touch that went down during the guard is swallowed until it lifts, before
                    // any button sees it. Touches that start later pass through untouched.
                    val blocked = mutableSetOf<PointerId>()
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { change ->
                            if (change.changedToDownIgnoreConsumed() && change.uptimeMillis - shownAt < NOTICE_TAP_GUARD_MS) {
                                blocked += change.id
                            }
                            if (change.id in blocked) {
                                change.consume()
                                if (!change.pressed) blocked -= change.id
                            }
                        }
                    }
                }
            }
            .semantics { paneTitle = title }
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = EscSpacing.xxl, vertical = EscSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .clip(EscShapes.pill)
                    .background(c.surfaceSunken),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isContent) EscIcons.ShieldCheck else EscIcons.Shield,
                    contentDescription = null,
                    tint = c.ink,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(Modifier.height(EscSpacing.xl))
            Text(
                title,
                style = EscType.headline,
                color = c.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            if (payload.alertReason.isNotBlank()) {
                Spacer(Modifier.height(EscSpacing.m))
                Text(payload.alertReason, style = EscType.body, color = c.inkMuted, textAlign = TextAlign.Center)
            }
            if (payload.islamic && isContent) {
                // "Whoever fears Allah, He will make for him a way out." esc is that way out today.
                Spacer(Modifier.height(EscSpacing.xl))
                app.esc.hell.ui.theme.StarDivider()
                Spacer(Modifier.height(EscSpacing.m))
                app.esc.hell.ui.theme.VerseBlock(app.esc.hell.domain.Faith.WAY_OUT, arabicStyle = app.esc.hell.ui.theme.FaithType.verseSmall)
            }
            if (stats != null) {
                Spacer(Modifier.height(EscSpacing.xl))
                StreakLine(stats)
            }
            Spacer(Modifier.height(EscSpacing.xxl))
            if (isContent) {
                PrimaryButton("Ride it out", onClick = onRideItOut, icon = EscIcons.Breath, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(EscSpacing.s))
                SecondaryButton("Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            } else {
                PrimaryButton("OK", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** "Still clean for 12 days" in the growth accent, with a sprout so it doesn't rely on colour. */
@Composable
private fun StreakLine(stats: NoticeStats) {
    val c = EscTheme.colors
    val days = stats.cleanDays
    val text = when {
        days <= 0 -> "Day one. Every hour counts."
        days == 1 -> "Still clean for 1 day"
        else -> "Still clean for $days days"
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier
                .clip(EscShapes.pill)
                .background(c.growthMuted)
                .padding(horizontal = EscSpacing.l, vertical = EscSpacing.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(EscIcons.Sprout, contentDescription = null, tint = c.growth, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(EscSpacing.s))
            Text(text, style = EscType.titleSmall, color = c.ink)
        }
        if (stats.urgesRidden > 0) {
            Spacer(Modifier.height(EscSpacing.s))
            Text(
                if (stats.urgesRidden == 1) "1 urge ridden out so far" else "${stats.urgesRidden} urges ridden out so far",
                style = EscType.bodySmall,
                color = c.inkMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}
