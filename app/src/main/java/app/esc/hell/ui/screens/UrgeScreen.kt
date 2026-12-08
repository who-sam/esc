package app.esc.hell.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TickDial
import kotlinx.coroutines.delay

private const val RIDE_MS = 90_000L

/** in 4s · hold 4s · out 6s */
private fun breathPhase(elapsedMs: Long): String = when ((elapsedMs / 1000) % 14) {
    in 0..3 -> "Breathe in"
    in 4..7 -> "Hold"
    else -> "Breathe out"
}

private val MOVES = listOf(
    "Stand up and leave the room you're in.",
    "Cold water on your face, or a cold shower.",
    "Twenty push-ups or a fast walk around the block.",
    "Message or call someone. Anyone.",
    "Put the phone in another room for ten minutes."
)

@Composable
fun UrgeScreen(whyNote: String, onPassed: () -> Unit, onClose: () -> Unit) {
    val c = EscTheme.colors
    BackHandler(onBack = onClose)
    val startedAt = rememberSaveable { System.currentTimeMillis() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var finished by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    val elapsed = (now - startedAt).coerceAtLeast(0L)
    val progress = (elapsed.toFloat() / RIDE_MS).coerceIn(0f, 1f)
    val done = elapsed >= RIDE_MS

    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (finished) "You rode it out." else "Ride the wave",
            style = EscType.display,
            color = c.ink,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (finished) "That's one more time your brain learned it doesn't need this."
            else "An urge peaks and fades, usually within minutes. You don't have to fight it. Just don't act on it.",
            style = EscType.body,
            color = c.inkMuted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))

        TickDial(progress = progress, size = 240.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedContent(
                    targetState = if (done) "Done" else breathPhase(elapsed),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "breath"
                ) { t -> Text(t, style = EscType.headline, color = c.ink) }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (done) "90 SECONDS" else "${((RIDE_MS - elapsed) / 1000) + 1}s",
                    style = EscType.label,
                    color = c.inkMuted
                )
            }
        }

        Spacer(Modifier.height(28.dp))
        if (whyNote.isNotBlank()) {
            EscCard(Modifier.fillMaxWidth()) {
                SectionLabel("You said")
                Spacer(Modifier.height(8.dp))
                Text(whyNote, style = EscType.body, color = c.ink)
            }
            Spacer(Modifier.height(16.dp))
        }

        EscCard(Modifier.fillMaxWidth()) {
            SectionLabel("Then do one of these")
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MOVES.forEach { Text("— $it", style = EscType.body, color = c.ink) }
            }
        }

        Spacer(Modifier.height(24.dp))
        if (finished) {
            PrimaryButton("Back", onClick = onClose, modifier = Modifier.fillMaxWidth())
        } else {
            PrimaryButton(
                "It passed",
                onClick = {
                    finished = true
                    onPassed()
                },
                enabled = elapsed >= 20_000L,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Close", onClick = onClose, modifier = Modifier.fillMaxWidth())
        }
    }
}
