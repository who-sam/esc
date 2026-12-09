package app.esc.hell.ui.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.service.OverlayAlertKind
import app.esc.hell.service.OverlayPayload
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton

/** Full-screen notice shown after esc closed something while protection is on. */
@Composable
fun NoticeOverlayScreen(payload: OverlayPayload, onDismiss: () -> Unit, onRideItOut: () -> Unit = {}) {
    val c = EscTheme.colors
    val isContent = payload.alertKind == OverlayAlertKind.CONTENT_BLOCKED
    val title = payload.alertTitle.ifBlank { "esc stays on" }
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
                EscIcons.Shield,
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
