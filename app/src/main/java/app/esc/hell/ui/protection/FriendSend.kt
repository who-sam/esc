@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.PaddingValues
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.esc.hell.core.friend.FriendMessenger
import app.esc.hell.core.friend.FriendMessenger.Kind
import app.esc.hell.core.friend.FriendMessenger.Status
import app.esc.hell.data.EscRepository
import app.esc.hell.model.FriendChannel
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.ListRow
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SegmentedControl
import app.esc.hell.ui.theme.TertiaryButton
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------------------------
// What's possible, re-checked when the screen comes back (a permission may have changed)
// ---------------------------------------------------------------------------------------------

/** Bumps each time the screen resumes, so checks of permissions and installed apps run again. */
@Composable
internal fun rememberResumeTick(): Int {
    val owner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return tick
}

@Composable
private fun rememberCanSend(p: ProtectionState): Boolean {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    return remember(p.friendPhone, p.friendChannel, tick) { FriendMessenger.canSendDirectly(context, p) }
}

/** Ask for the SMS permission. */
@Composable
internal fun rememberSmsPermission(onResult: (Boolean) -> Unit = {}): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onResult(it) }
    return { launcher.launch(Manifest.permission.SEND_SMS) }
}

internal fun channelNote(channel: FriendChannel): String = when (channel) {
    FriendChannel.WHATSAPP ->
        "esc sends it on WhatsApp, then deletes it on your side, so it can't be deleted for everyone later. " +
            "If WhatsApp doesn't work, it goes as a text message."
    FriendChannel.SMS -> "esc sends a text message in the background. A text message can't be unsent."
}

// ---------------------------------------------------------------------------------------------
// Sending, with the outcome shown underneath
// ---------------------------------------------------------------------------------------------

/**
 * "Send to my friend": esc sends [text] itself when it can (and on WhatsApp removes it from the
 * chat), otherwise the share sheet opens. [beforeSend] runs first, and nothing is sent if it fails.
 */
@Composable
internal fun SendToFriendButton(
    repo: EscRepository,
    p: ProtectionState,
    kind: Kind,
    text: String,
    shareTitle: String,
    modifier: Modifier = Modifier,
    label: String = "Send to my friend",
    primary: Boolean = true,
    beforeSend: suspend () -> Boolean = { true }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val direct = rememberCanSend(p)
    val status by FriendMessenger.status.collectAsState()
    val mine = status.takeIf { it.kindOrNull() == kind }
    val sending = mine is Status.Sending
    val onClick: () -> Unit = {
        scope.launch {
            if (!beforeSend()) return@launch
            if (!direct || !FriendMessenger.send(context, p, kind, text)) context.shareText(repo, text, shareTitle)
        }
    }
    val shown = if (sending) "Sending…" else label
    if (primary) {
        PrimaryButton(shown, onClick = onClick, enabled = !sending, icon = EscIcons.Share, modifier = modifier.fillMaxWidth())
    } else {
        SecondaryButton(shown, onClick = onClick, enabled = !sending, icon = EscIcons.Share, modifier = modifier.fillMaxWidth())
    }
    SendOutcome(mine, onShare = { context.shareText(repo, text, shareTitle) })
    if (!direct && mine == null) {
        FriendMessenger.blocker(context, p)?.let { why ->
            Spacer(Modifier.height(EscSpacing.xs))
            Text("$why Until then, you choose where it goes and delete it yourself.", style = EscType.bodySmall, color = EscTheme.colors.inkMuted)
        }
    }
}

@Composable
private fun SendOutcome(status: Status?, onShare: () -> Unit) {
    when (status) {
        null, Status.Idle -> Unit
        is Status.Sending -> {
            Spacer(Modifier.height(EscSpacing.s))
            Text(
                if (status.channel == FriendChannel.WHATSAPP) "Sending on WhatsApp. Leave the phone for a moment…" else "Sending a text message…",
                style = EscType.bodySmall,
                color = EscTheme.colors.inkMuted
            )
        }
        is Status.Sent -> {
            Spacer(Modifier.height(EscSpacing.m))
            Banner(sentText(status), tone = BannerTone.GROWTH, icon = EscIcons.Check)
        }
        is Status.Failed -> {
            Spacer(Modifier.height(EscSpacing.m))
            Banner("Not sent. ${status.reason}", tone = BannerTone.ALERT, actionLabel = "Share another way", onAction = onShare)
        }
    }
}

private fun sentText(s: Status.Sent): String = when {
    s.channel == FriendChannel.SMS -> "Sent to your friend by text message."
    s.removed -> "Sent on WhatsApp and deleted from your chat."
    else -> "Sent on WhatsApp, but esc couldn't delete it from your chat. Delete it there yourself (Delete for me)."
}

private fun Status.kindOrNull(): Kind? = when (this) {
    Status.Idle -> null
    is Status.Sending -> kind
    is Status.Sent -> kind
    is Status.Failed -> kind
}

// ---------------------------------------------------------------------------------------------
// The 7-day wait message
// ---------------------------------------------------------------------------------------------

/** Whether the friend has been told about the running 7-day wait, with a way to try again. */
@Composable
internal fun WaitNoticeStatus(repo: EscRepository, p: ProtectionState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val status by FriendMessenger.status.collectAsState()
    val mine = status.takeIf { it.kindOrNull() == Kind.WAIT_NOTICE }
    val c = EscTheme.colors
    if (p.friendPhone.isBlank()) {
        // No number: the old way, a message the user sends and deletes themselves.
        TertiaryButton(
            "Tell my friend",
            icon = EscIcons.Share,
            onClick = { context.shareText(repo, FriendMessenger.waitMessage(p, repo.nowMs()), "Tell my friend") },
            modifier = modifier.fillMaxWidth()
        )
        return
    }
    when {
        mine is Status.Sending -> Text("Telling your friend…", style = EscType.bodySmall, color = c.inkMuted, modifier = modifier)
        !p.waitNoticePending -> Banner(
            if (mine is Status.Sent) sentText(mine) else "Your friend was told about the wait.",
            tone = BannerTone.GROWTH,
            icon = EscIcons.Check,
            modifier = modifier
        )
        else -> Banner(
            "Your friend hasn't been told yet." + ((mine as? Status.Failed)?.let { " ${it.reason}" } ?: "") + " esc keeps trying.",
            tone = BannerTone.ATTENTION,
            actionLabel = "Try now",
            onAction = { FriendMessenger.sendWaitNoticeIfDue(context, repo, fromApp = true, force = true) },
            modifier = modifier
        )
    }
}

// ---------------------------------------------------------------------------------------------
// The friend's number and how messages go
// ---------------------------------------------------------------------------------------------

@Composable
internal fun FriendContactCard(p: ProtectionState, onOpen: () -> Unit) {
    val c = EscTheme.colors
    EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
        ListRow(
            title = if (p.friendPhone.isBlank()) "Add your friend's number" else "Your friend",
            subtitle = if (p.friendPhone.isBlank()) {
                "So esc can send them the codes and a heads-up when you start the 7-day wait."
            } else {
                "${p.friendChannelOrDefault.label} to ${maskPhone(p.friendPhone)}"
            },
            onClick = onOpen,
            trailing = { Icon(EscIcons.ChevronRight, contentDescription = null, tint = c.inkMuted) }
        )
    }
}

/** Shows only the last digits: the number is on screen whenever the tab is open. */
internal fun maskPhone(phone: String): String {
    val digits = phone.filter { it.isDigit() }
    return if (digits.length <= 4) phone else "•••• " + digits.takeLast(4)
}

@Composable
internal fun FriendContactSheet(repo: EscRepository, p: ProtectionState, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val phoneOpen = EscRepository.canChangeFriendPhone(p)
    val channelOpen = EscRepository.canChangeFriendChannel(p)
    var phone by rememberSaveable { mutableStateOf(p.friendPhone) }
    var channel by rememberSaveable { mutableStateOf(p.friendChannel ?: FriendChannel.WHATSAPP) }
    var smsGranted by remember { mutableStateOf(FriendMessenger.smsAllowed(context)) }
    LaunchedEffect(tick) { smsGranted = FriendMessenger.smsAllowed(context) }
    val scope = rememberCoroutineScope()
    val askSms = rememberSmsPermission { smsGranted = FriendMessenger.smsAllowed(context) }
    val whatsApp = remember(tick) { FriendMessenger.whatsAppPackage(context) != null }

    EscBottomSheet(
        onDismiss = onDismiss,
        title = "Your friend",
        subtitle = "esc sends them the friend code, one-time codes, and a heads-up when you start the 7-day wait."
    ) {
        if (phoneOpen) {
            InputBox(
                value = phone,
                onValueChange = { v -> phone = v.filter { it.isDigit() || it in "+-() " }.take(32) },
                placeholder = "+1 555 0100",
                label = "Friend's phone number",
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done,
                supportingText = "With the country code, like +20. " +
                    if (p.active) "Can't be changed once saved while protection is on." else "It stays on this phone."
            )
        } else {
            ListRow(title = "Friend's number", subtitle = "${p.friendPhone}. Locked while protection is on.")
        }
        Spacer(Modifier.height(EscSpacing.l))
        Text("Send messages by", style = EscType.label, color = c.inkMuted)
        Spacer(Modifier.height(EscSpacing.s))
        SegmentedControl(
            options = FriendChannel.entries.toList(),
            selected = if (channelOpen) channel else p.friendChannelOrDefault,
            onSelect = { channel = it },
            label = { it.label },
            enabled = channelOpen
        )
        Spacer(Modifier.height(EscSpacing.s))
        val shown = if (channelOpen) channel else p.friendChannelOrDefault
        Text(channelNote(shown), style = EscType.bodySmall, color = c.inkMuted)
        if (!channelOpen) {
            Spacer(Modifier.height(EscSpacing.xs))
            Text("Locked while protection is on.", style = EscType.bodySmall, color = c.inkMuted)
        } else if (p.active) {
            Spacer(Modifier.height(EscSpacing.xs))
            Text("While protection is on, this can only be chosen once.", style = EscType.bodySmall, color = c.inkMuted)
        }
        if (shown == FriendChannel.WHATSAPP && !whatsApp) {
            Spacer(Modifier.height(EscSpacing.m))
            Banner("WhatsApp isn't installed on this phone, so messages go as text messages.", tone = BannerTone.ATTENTION)
        }
        if (!smsGranted) {
            Spacer(Modifier.height(EscSpacing.m))
            Banner(
                if (shown == FriendChannel.SMS) "esc needs permission to send text messages." else "Allow text messages too, for when WhatsApp doesn't work.",
                tone = if (shown == FriendChannel.SMS) BannerTone.ALERT else BannerTone.INFO,
                actionLabel = "Allow",
                onAction = askSms
            )
        }
        Spacer(Modifier.height(EscSpacing.xl))
        val changed = (phoneOpen && phone.trim() != p.friendPhone) || (channelOpen && channel != p.friendChannel)
        PrimaryButton(
            text = "Save",
            enabled = changed && (phone.isNotBlank() || !p.active),
            onClick = {
                scope.launch {
                    onIo {
                        if (phoneOpen) repo.setFriendPhone(phone)
                        if (channelOpen) repo.setFriendChannel(channel)
                    }
                    onDismiss()
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(EscSpacing.m))
        SecondaryButton("Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}
