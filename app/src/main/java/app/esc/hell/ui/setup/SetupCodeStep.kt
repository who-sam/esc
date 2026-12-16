package app.esc.hell.ui.setup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.friend.FriendMessenger
import app.esc.hell.model.FriendChannel
import app.esc.hell.ui.protection.SendToFriendButton
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.FriendCodeDisplay
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.util.formatCodeForSpeech
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val READBACK_LENGTH = 4

/** The last characters the friend reads back, from the code as shown (no hyphens). */
private fun tailOf(code: String) = SecurityUtils.normalizeFriendCode(code).takeLast(READBACK_LENGTH)

/** The friend read back the right characters. */
internal fun readbackOk(code: String?, input: String): Boolean =
    code != null && SecurityUtils.normalizeFriendCode(input) == tailOf(code)

/**
 * 7. The friend code: shown once with Copy and Share, confirmed by the friend reading back its
 * last 4 characters, and optionally a sheet of one-time codes.
 */
@Composable
internal fun CodeStep(env: SetupEnv, code: String?) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val draft = env.draft

    if (code == null) {
        Text("Making your code…", style = EscType.body, color = c.inkMuted)
        return
    }
    FriendCodeDisplay(code, caption = "Your friend's code")
    Spacer(Modifier.height(EscSpacing.m))
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }
    val p = env.state.protection
    val direct = FriendMessenger.canSendDirectly(context, p)
    if (direct) {
        // esc sends it itself (and on WhatsApp deletes it on this side): no copy stays on the phone.
        SendToFriendButton(
            repo = env.repo,
            p = p,
            kind = FriendMessenger.Kind.FRIEND_CODE,
            text = "$FRIEND_CODE_MESSAGE\n\n$code",
            shareTitle = "Send the code",
            primary = false
        )
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(EscSpacing.s)) {
            SecondaryButton(
                if (copied) "Copied" else "Copy",
                onClick = {
                    context.copyText("Friend code", code, sensitive = true)
                    copied = true
                },
                icon = if (copied) EscIcons.Check else EscIcons.Copy,
                modifier = Modifier.weight(1f)
            )
            SecondaryButton(
                "Send",
                onClick = { context.shareText(env.repo, "Send the code", "$FRIEND_CODE_MESSAGE\n\n$code") },
                icon = EscIcons.Share,
                modifier = Modifier.weight(1f)
            )
        }
    }
    Spacer(Modifier.height(EscSpacing.l))
    Banner(
        "esc can't show this code again or recover it. It keeps only a scrambled copy. If the code is lost, the only way off is the 7-day wait. " +
            when {
                direct && p.friendChannelOrDefault == FriendChannel.WHATSAPP -> "esc deletes the message on your side once it's sent."
                direct -> "The text message stays in your messages app: delete it there once your friend has it."
                else -> "Once your friend has it, delete the message on your side."
            },
        tone = BannerTone.ATTENTION
    )

    Spacer(Modifier.height(EscSpacing.xl))
    SectionLabel("Confirm with your friend")
    Spacer(Modifier.height(EscSpacing.s))
    Text(
        "Ask them to read back the last $READBACK_LENGTH characters of what they saved.",
        style = EscType.body,
        color = c.inkMuted
    )
    Spacer(Modifier.height(EscSpacing.m))
    val typed = SecurityUtils.normalizeFriendCode(draft.readback)
    val ok = readbackOk(code, draft.readback)
    InputBox(
        value = draft.readback,
        onValueChange = { draft.readback = SecurityUtils.normalizeFriendCode(it).take(READBACK_LENGTH) },
        placeholder = "••••",
        label = "Last $READBACK_LENGTH characters",
        mono = true,
        imeAction = ImeAction.Done,
        errorText = if (typed.length == READBACK_LENGTH && !ok) "That doesn't match. Check they saved the whole code." else null
    )
    AnimatedVisibility(visible = ok) {
        Banner(
            "Confirmed. Your friend has the code.",
            tone = BannerTone.GROWTH,
            icon = EscIcons.Check,
            modifier = Modifier.padding(top = EscSpacing.m)
        )
    }

    Spacer(Modifier.height(EscSpacing.xl))
    OneTimeCodes(env)
}

@Composable
private fun OneTimeCodes(env: SetupEnv) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val draft = env.draft
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    SectionLabel("One-time codes (optional)")
    Spacer(Modifier.height(EscSpacing.s))
    Text(
        "Ten single-use codes for your friend. Each allows 15 minutes of changes, like switching the DNS provider, without handing over the main code.",
        style = EscType.body,
        color = c.inkMuted
    )
    Spacer(Modifier.height(EscSpacing.m))
    val codes = draft.oneTimeCodes
    if (codes.isNotEmpty()) {
        EscCard {
            codes.chunked(2).forEachIndexed { row, pair ->
                Row(Modifier.fillMaxWidth()) {
                    pair.forEachIndexed { col, otc ->
                        val n = row * 2 + col + 1
                        Row(
                            Modifier
                                .weight(1f)
                                .padding(vertical = 6.dp)
                                .clearAndSetSemantics { contentDescription = "Code $n: ${formatCodeForSpeech(otc)}" }
                        ) {
                            Text("$n".padStart(2), style = EscType.label, color = c.inkMuted, modifier = Modifier.padding(top = 4.dp))
                            Spacer(Modifier.width(EscSpacing.s))
                            Text(otc, style = EscType.labelLarge.copy(fontSize = EscType.body.fontSize), color = c.ink)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(EscSpacing.m))
            val p = env.state.protection
            val list = codes.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")
            if (FriendMessenger.canSendDirectly(context, p)) {
                SendToFriendButton(
                    repo = env.repo,
                    p = p,
                    kind = FriendMessenger.Kind.ONE_TIME_CODES,
                    text = "$ONE_TIME_CODES_MESSAGE\n\n$list",
                    shareTitle = "Send the one-time codes",
                    primary = false
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(EscSpacing.s)) {
                    SecondaryButton(
                        "Copy all",
                        onClick = { context.copyText("One-time codes", codes.joinToString("\n"), sensitive = true) },
                        icon = EscIcons.Copy,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        "Send",
                        onClick = { context.shareText(env.repo, "Send the one-time codes", "$ONE_TIME_CODES_MESSAGE\n\n$list") },
                        icon = EscIcons.Share,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            "Making new ones replaces these.",
            style = EscType.bodySmall,
            color = c.inkMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(EscSpacing.s))
    }
    SecondaryButton(
        when {
            busy -> "Making codes…"
            codes.isEmpty() -> "Make one-time codes"
            else -> "Make new ones"
        },
        onClick = {
            busy = true
            scope.launch {
                val made = env.repo.generateOneTimeCodes(10)
                if (made.isNotEmpty()) draft.oneTimeCodes = made
                busy = false
            }
        },
        enabled = !busy,
        icon = if (codes.isEmpty()) EscIcons.Plus else null,
        modifier = Modifier.fillMaxWidth()
    )
}
