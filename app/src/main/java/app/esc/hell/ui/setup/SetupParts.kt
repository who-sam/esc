package app.esc.hell.ui.setup

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch

/**
 * What every step needs: the repository, the live state and health, the draft, and [write], which
 * runs repository writes off the main thread, one at a time and in order.
 */
@Stable
internal class SetupEnv(
    val repo: EscRepository,
    val state: EscUiState,
    val health: DeviceHealthState,
    val draft: SetupDraft,
    private val scope: CoroutineScope
) {
    fun write(block: EscRepository.() -> Unit) {
        scope.launch(WRITES) { repo.block() }
    }

    companion object {
        /** One lane: writes land in the order they were made (a quick on-off-on stays "on"). */
        @OptIn(ExperimentalCoroutinesApi::class)
        private val WRITES = Dispatchers.IO.limitedParallelism(1)
    }
}

/** The esc wordmark: the broken-loop mark, "esc", and the tagline. Read as one phrase. */
@Composable
fun EscWordmark(modifier: Modifier = Modifier, size: Dp = 44.dp, centered: Boolean = false) {
    val c = EscTheme.colors
    Column(
        modifier.clearAndSetSemantics { contentDescription = "esc. escape from hell" },
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Icon(EscIcons.Mark, contentDescription = null, tint = c.ink, modifier = Modifier.size(size * 0.9f))
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            "esc",
            style = EscType.display.copy(fontSize = EscType.display.fontSize * (size.value / 44f), lineHeight = EscType.display.lineHeight * (size.value / 44f)),
            color = c.ink
        )
        Text("escape from hell", style = EscType.label, color = c.inkMuted)
    }
}

/** A numbered how-to list: big mono numbers, one step per line. */
@Composable
internal fun NumberedSteps(items: List<String>, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Column(modifier) {
        items.forEachIndexed { i, line ->
            Row(Modifier.padding(vertical = 6.dp)) {
                Text(
                    "${i + 1}",
                    style = EscType.labelLarge,
                    color = c.inkMuted,
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .widthIn(min = 24.dp)
                )
                Spacer(Modifier.width(EscSpacing.s))
                Text(line, style = EscType.body, color = c.ink, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** A tick row for summaries: a small check badge and one line. */
@Composable
internal fun TickLine(text: String, done: Boolean = true) {
    val c = EscTheme.colors
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 1.dp)
                .size(20.dp)
                .clip(EscShapes.pill)
                .then(if (done) Modifier.background(c.growthMuted) else Modifier.border(1.dp, c.hairline, EscShapes.pill)),
            contentAlignment = Alignment.Center
        ) {
            if (done) Icon(EscIcons.Check, contentDescription = null, tint = c.growth, modifier = Modifier.size(13.dp))
        }
        Spacer(Modifier.width(EscSpacing.m))
        Text(text, style = EscType.body, color = c.ink, modifier = Modifier.weight(1f))
    }
}

/** Mono text in a sunken box, for hostnames and commands. */
@Composable
internal fun CodeBox(text: String, modifier: Modifier = Modifier, large: Boolean = false) {
    val c = EscTheme.colors
    Text(
        text,
        style = if (large) EscType.number else EscType.labelLarge.copy(letterSpacing = EscType.labelLarge.letterSpacing * 0.3f),
        color = c.ink,
        textAlign = TextAlign.Start,
        modifier = modifier
            .fillMaxWidth()
            .clip(EscShapes.medium)
            .background(c.surfaceSunken)
            .padding(horizontal = EscSpacing.l, vertical = 14.dp)
    )
}

/**
 * Wraps a checklist row: when [ok] turns from false to true (the user came back from Settings with
 * it done), the row pops and flashes the growth tint. Nothing happens on the first value or with
 * reduced motion.
 */
@Composable
internal fun PopWhenDone(ok: Boolean?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = EscTheme.colors
    val reduced = EscMotion.reduced
    val scale = remember { Animatable(1f) }
    val flash = remember { Animatable(0f) }
    val last = remember { arrayOf(ok) }
    LaunchedEffect(ok) {
        val was = last[0]
        last[0] = ok
        if (ok == true && was == false && !reduced) {
            launch {
                scale.snapTo(0.96f)
                scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 420f))
            }
            flash.snapTo(1f)
            flash.animateTo(0f, tween(durationMillis = 1_100))
        }
    }
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .drawBehind {
                val a = flash.value
                if (a > 0f) {
                    val inset = 10.dp.toPx()
                    drawRoundRect(
                        color = c.growthMuted.copy(alpha = a * 0.9f),
                        topLeft = Offset(-inset, 0f),
                        size = Size(size.width + inset * 2, size.height),
                        cornerRadius = CornerRadius(16.dp.toPx())
                    )
                }
            }
    ) { content() }
}

/** A short confirming buzz (pledge, protection on). */
internal fun View.confirmHaptic() {
    performHapticFeedback(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
    )
}

/** Copies [text]. A [sensitive] copy (codes) is hidden from Android 13+'s clipboard preview. */
internal fun Context.copyText(label: String, text: String, sensitive: Boolean = false) {
    val cm = getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, text)
    if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    runCatching { cm.setPrimaryClip(clip) }
}

/** Opens the share sheet for [text]. Leaving for another app is on purpose: no unlock on return. */
internal fun Context.shareText(repo: EscRepository, chooserTitle: String, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    repo.beginSystemSettingsVisit(180_000L)
    runCatching { startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

internal const val FRIEND_CODE_MESSAGE =
    "This is my esc friend code. Please keep it safe and only give it to me if I really need protection off. " +
        "Not because of an urge, even if I ask nicely."

internal const val ONE_TIME_CODES_MESSAGE =
    "These are my esc one-time codes. Each works once and allows 15 minutes of changes to my protection. " +
        "Please keep them with the main code and only give me one when I have a good reason."
