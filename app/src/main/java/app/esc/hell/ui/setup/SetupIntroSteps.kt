package app.esc.hell.ui.setup

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.esc.hell.core.friend.FriendMessenger
import app.esc.hell.model.FriendChannel
import app.esc.hell.ui.protection.channelNote
import app.esc.hell.ui.protection.rememberResumeTick
import app.esc.hell.ui.protection.rememberSmsPermission
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.BulletList
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.IconAction
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import app.esc.hell.ui.theme.TertiaryButton

internal const val WHY_MAX = 600
internal const val REASON_MAX = 300
internal const val REASONS_MAX = 10

/** The words typed as the pledge (any case, surrounding spaces and a final period ignored). */
internal const val PLEDGE_WORDS = "I promise"

internal const val PLEDGE_TEXT =
    "I'm done with the habit. When an urge comes, I'll ride it out instead of looking for a way around esc. " +
        "And I'll be honest with the friend who holds my code."

internal fun typedPledgeOk(input: String) = input.trim().trimEnd('.', '!').equals(PLEDGE_WORDS, ignoreCase = true)

// -------------------------------------------------------------------------------------------------
// 1. Welcome
// -------------------------------------------------------------------------------------------------

@Composable
internal fun WelcomeStep() {
    val c = EscTheme.colors
    // Begin in the name of Allah. (Setup runs before the setting can be changed; it is on by default.)
    Text(
        app.esc.hell.domain.Faith.BISMILLAH,
        style = app.esc.hell.ui.theme.FaithType.verse,
        color = c.ink,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "In the name of Allah, the Most Gracious, the Most Merciful." }
    )
    Spacer(Modifier.height(EscSpacing.l))
    EscWordmark(size = 56.dp)
    Spacer(Modifier.height(EscSpacing.xl))
    BulletList(
        listOf(
            "Blocked sites and searches close as you type, other browsers stay shut, and a family DNS filter covers every other app.",
            "A streak that counts clean days, and help to ride out an urge when it hits.",
            "No easy off switch. A friend holds the code, or you start the 7-day wait."
        )
    )
    Spacer(Modifier.height(EscSpacing.xl))
    EscCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(EscIcons.ShieldCheck, contentDescription = null, tint = c.growth, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(EscSpacing.m))
            Text("Everything stays on your phone", style = EscType.titleSmall, color = c.ink, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            "No account and no internet permission. Your why and your streak never leave this phone. Only the messages for your friend go out, to the number you give.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
    }
}

// -------------------------------------------------------------------------------------------------
// 2. Your why
// -------------------------------------------------------------------------------------------------

@Composable
internal fun WhyStep(draft: SetupDraft) {
    InputBox(
        value = draft.why,
        onValueChange = { draft.why = it.take(WHY_MAX) },
        placeholder = "I want my evenings back, and to be someone my family can count on.",
        label = "Your why",
        singleLine = false,
        minLines = 3,
        maxLines = 8,
        supportingText = if (draft.why.length > WHY_MAX - 100) "${draft.why.length} of $WHY_MAX characters" else null
    )

    Spacer(Modifier.height(EscSpacing.xl))
    SectionLabel("More reasons (optional)")
    Spacer(Modifier.height(EscSpacing.s))
    draft.reasons.forEachIndexed { i, reason ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            InputBox(
                value = reason,
                onValueChange = { v -> draft.reasons = draft.reasons.toMutableList().also { it[i] = v.take(REASON_MAX) } },
                placeholder = "Another reason",
                label = "Reason ${i + 2}",
                modifier = Modifier.weight(1f),
                imeAction = ImeAction.Next
            )
            IconAction(
                EscIcons.Close,
                contentDescription = "Remove reason ${i + 2}",
                onClick = { draft.reasons = draft.reasons.toMutableList().also { it.removeAt(i) } },
                tint = EscTheme.colors.inkMuted,
                modifier = Modifier.align(Alignment.Bottom)
            )
        }
        Spacer(Modifier.height(EscSpacing.m))
    }
    if (draft.reasons.size < REASONS_MAX) {
        TertiaryButton(
            "Add a reason",
            onClick = { draft.reasons = draft.reasons + "" },
            icon = EscIcons.Plus,
            color = EscTheme.colors.ink
        )
    }

    Spacer(Modifier.height(EscSpacing.xl))
    SectionLabel("Your friend (optional)")
    Spacer(Modifier.height(EscSpacing.s))
    InputBox(
        value = draft.phone,
        onValueChange = { v -> draft.phone = v.filter { it.isDigit() || it in "+-() " }.take(32) },
        placeholder = "+1 555 0100",
        label = "Friend's phone number",
        keyboardType = KeyboardType.Phone,
        imeAction = ImeAction.Done,
        supportingText = "With the country code, like +20. esc sends your friend the codes, and a heads-up if you " +
            "start the 7-day wait. Also for a quick call from the urge screen."
    )
    if (draft.phone.isNotBlank()) {
        val context = LocalContext.current
        val tick = rememberResumeTick()
        var smsGranted by remember { mutableStateOf(FriendMessenger.smsAllowed(context)) }
        LaunchedEffect(tick) { smsGranted = FriendMessenger.smsAllowed(context) }
        val askSms = rememberSmsPermission { smsGranted = FriendMessenger.smsAllowed(context) }
        Spacer(Modifier.height(EscSpacing.l))
        Text("Send messages by", style = EscType.label, color = EscTheme.colors.inkMuted)
        Spacer(Modifier.height(EscSpacing.s))
        SegmentedControl(
            options = FriendChannel.entries.toList(),
            selected = draft.channel,
            onSelect = { draft.channel = it },
            label = { it.label }
        )
        Spacer(Modifier.height(EscSpacing.s))
        Text(channelNote(draft.channel), style = EscType.bodySmall, color = EscTheme.colors.inkMuted)
        if (!smsGranted) {
            Spacer(Modifier.height(EscSpacing.m))
            Banner(
                if (draft.channel == FriendChannel.SMS) "esc needs permission to send text messages." else "Allow text messages too, for when WhatsApp doesn't work.",
                tone = if (draft.channel == FriendChannel.SMS) BannerTone.ATTENTION else BannerTone.INFO,
                actionLabel = "Allow",
                onAction = askSms
            )
        }
    }
}

// -------------------------------------------------------------------------------------------------
// 3. Pledge
// -------------------------------------------------------------------------------------------------

@Composable
internal fun PledgeStep(draft: SetupDraft, pad: SignatureState) {
    val c = EscTheme.colors
    EscCard(containerColor = c.surface) {
        Text(PLEDGE_TEXT, style = EscType.title, color = c.ink)
    }
    Spacer(Modifier.height(EscSpacing.xl))
    SegmentedControl(
        options = PledgeMode.entries.toList(),
        selected = draft.pledgeMode,
        onSelect = { draft.pledgeMode = it },
        label = { if (it == PledgeMode.SIGN) "Sign" else "Type" }
    )
    Spacer(Modifier.height(EscSpacing.l))
    AnimatedContent(
        targetState = draft.pledgeMode,
        transitionSpec = { fadeIn(EscMotion.standard()) togetherWith fadeOut(EscMotion.standard()) },
        label = "pledgeMode"
    ) { mode ->
        when (mode) {
            PledgeMode.SIGN -> Column {
                SignaturePad(pad, Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (pad.isSigned) "Signed" else "Draw with one finger",
                        style = EscType.bodySmall,
                        color = c.inkMuted,
                        modifier = Modifier.weight(1f)
                    )
                    TertiaryButton("Clear", onClick = { pad.clear() }, enabled = !pad.isEmpty)
                }
            }

            PledgeMode.TYPE -> InputBox(
                value = draft.typedPledge,
                onValueChange = { draft.typedPledge = it.take(40) },
                placeholder = PLEDGE_WORDS,
                label = "Type \"$PLEDGE_WORDS\" to sign",
                imeAction = ImeAction.Done,
                autoCorrect = false
            )
        }
    }
    if (draft.pledged) {
        Spacer(Modifier.height(EscSpacing.l))
        Banner("You made this promise. You can sign again or move on.", tone = BannerTone.GROWTH, icon = EscIcons.Check)
    }
}

/** True when the pledge can be made with what is on screen now. */
internal fun pledgeReady(draft: SetupDraft, pad: SignatureState): Boolean = when (draft.pledgeMode) {
    PledgeMode.SIGN -> pad.isSigned
    PledgeMode.TYPE -> typedPledgeOk(draft.typedPledge)
}
