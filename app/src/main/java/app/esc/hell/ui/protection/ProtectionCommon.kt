package app.esc.hell.ui.protection

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.data.ChangeResult
import app.esc.hell.data.EscRepository
import app.esc.hell.data.PinCheck
import app.esc.hell.domain.HealthStatus
import app.esc.hell.domain.HealthVerdict
import app.esc.hell.domain.SocialMedia
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ExtraLock
import app.esc.hell.model.LooseningChange
import app.esc.hell.ui.theme.CodeGroupingTransformation
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.StatusTone
import app.esc.hell.ui.theme.lockoutMessage
import app.esc.hell.ui.theme.rememberLockoutRemaining
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------
// Time and threads
// ---------------------------------------------------------------------------------------------

/** The repository's wall clock, re-read every [periodMs] while composed. */
@Composable
internal fun rememberNow(repo: EscRepository, periodMs: Long = 15_000L): Long {
    var now by remember { mutableLongStateOf(repo.nowMs()) }
    LaunchedEffect(repo, periodMs) {
        while (true) {
            now = repo.nowMs()
            delay(periodMs)
        }
    }
    return now
}

/** Repository writes persist with `commit()`: keep them off the main thread. */
internal suspend fun <T> onIo(block: () -> T): T = withContext(Dispatchers.IO) { block() }

// ---------------------------------------------------------------------------------------------
// Status mapping
// ---------------------------------------------------------------------------------------------

internal fun HealthStatus.tone(): StatusTone = when (this) {
    HealthStatus.OK -> StatusTone.OK
    HealthStatus.ATTENTION -> StatusTone.ATTENTION
    HealthStatus.FAIL -> StatusTone.ALERT
    HealthStatus.OPTIONAL -> StatusTone.OPTIONAL
}

/** Null (still checking) reads as neutral, never green or red. */
internal fun HealthVerdict?.tone(): StatusTone = when (this) {
    null -> StatusTone.NEUTRAL
    HealthVerdict.FullyProtected -> StatusTone.OK
    is HealthVerdict.Attention -> if (critical) StatusTone.ALERT else StatusTone.ATTENTION
    HealthVerdict.Off -> StatusTone.ALERT
}

// ---------------------------------------------------------------------------------------------
// Loosening changes (D5)
// ---------------------------------------------------------------------------------------------

/** A short, neutral line naming a loosening change ("Remove “word”"). */
internal fun LooseningChange.describe(): String = when (this) {
    is LooseningChange.RemoveWords ->
        if (words.size == 1) "Remove “${words.first()}”" else "Remove ${words.size} words"
    is LooseningChange.ChangeDns -> "Switch the DNS filter to ${filter.title}"
    is LooseningChange.KeepSocialOpen -> "Keep ${SocialMedia.names(platforms)} open"
    is LooseningChange.ExtraLockOff -> "Stop " + lock.rowTitle.replaceFirstChar { it.lowercase() }.replace("close", "closing")
}

/** Applies [change] now. Call after the loose window opened, or when it is already allowed. */
internal fun EscRepository.applyChange(change: LooseningChange): ChangeResult = when (change) {
    is LooseningChange.ChangeDns -> changeDnsFilter(change.filter)
    is LooseningChange.ExtraLockOff -> changeExtraLock(change.lock, on = false)
    is LooseningChange.KeepSocialOpen -> changeSocialKeptOpen(state.value.protection.socialKeptOpen + change.platforms)
    is LooseningChange.RemoveWords -> changeCustomWords(state.value.protection.customWords - change.words)
}

/** The title used for each extra lock across the tab. */
internal val ExtraLock.rowTitle: String
    get() = when (this) {
        ExtraLock.ALL_BROWSERS -> "Close every browser"
        ExtraLock.APP_STORES -> "Close app stores"
        ExtraLock.SOCIAL_MEDIA -> "Close social media"
    }

// ---------------------------------------------------------------------------------------------
// Sheets
// ---------------------------------------------------------------------------------------------

/** The one sheet the Protection tab shows at a time. Survives rotation and process death. */
internal sealed interface ProtectionSheet {
    data object Words : ProtectionSheet
    data object SocialApps : ProtectionSheet
    data object DnsSteps : ProtectionSheet
    data object DeviceOwner : ProtectionSheet
    data object BankingApps : ProtectionSheet
    data object Exit : ProtectionSheet
    data object ReplaceCode : ProtectionSheet
    data object OneTimeCodes : ProtectionSheet
    data object Panic : ProtectionSheet
    data object HowItWorks : ProtectionSheet

    /** Approve [change], or with null just open the 15-minute window. */
    data class Loosen(val change: LooseningChange?) : ProtectionSheet

    companion object {
        private val simple = listOf(Words, SocialApps, DnsSteps, DeviceOwner, Exit, ReplaceCode, OneTimeCodes, Panic, HowItWorks)

        private fun encode(sheet: ProtectionSheet?): String = when (sheet) {
            null -> ""
            is Loosen -> when (val c = sheet.change) {
                null -> "loosen"
                is LooseningChange.ChangeDns -> "loosen:dns:${c.filter.name}"
                is LooseningChange.ExtraLockOff -> "loosen:lock:${c.lock.name}"
                is LooseningChange.KeepSocialOpen -> "loosen:social:" + c.platforms.joinToString("\n")
                is LooseningChange.RemoveWords -> "loosen:words:" + c.words.joinToString("\n")
            }
            else -> sheet.toString()
        }

        private fun decode(s: String): ProtectionSheet? {
            simple.firstOrNull { it.toString() == s }?.let { return it }
            if (!s.startsWith("loosen")) return null
            val parts = s.split(':', limit = 3)
            val change: LooseningChange? = when (parts.getOrNull(1)) {
                "dns" -> LooseningChange.ChangeDns(DnsFilter.fromName(parts.getOrNull(2)))
                "lock" -> ExtraLock.fromName(parts.getOrNull(2))?.let { LooseningChange.ExtraLockOff(it) }
                "social" -> LooseningChange.KeepSocialOpen(parts.getOrNull(2).orEmpty().split('\n').filter { it.isNotBlank() }.toSet())
                "words" -> LooseningChange.RemoveWords(parts.getOrNull(2).orEmpty().split('\n').filter { it.isNotBlank() }.toSet())
                else -> null
            }
            return Loosen(change)
        }

        val Saver: Saver<ProtectionSheet?, String> = Saver(save = { encode(it) }, restore = { decode(it) })
    }
}

// ---------------------------------------------------------------------------------------------
// Codes
// ---------------------------------------------------------------------------------------------

/** A short message for a code check that didn't pass; null when a live lockout message covers it. */
internal fun PinCheck.failureMessage(): String? = when (this) {
    PinCheck.Ok -> null
    is PinCheck.Wrong -> when (attemptsBeforeLockout) {
        1 -> "That's not it. 1 more try before a timeout."
        else -> "That's not it. $attemptsBeforeLockout more tries before a timeout."
    }
    is PinCheck.LockedOut -> null
}

/**
 * A code field: keeps only code characters, shows them in groups of 5 ("ABCDE-FGHJK"), counts
 * them, and shows the shared lockout as a live error. [lengths] are the accepted lengths (10 for a
 * one-time code, 20 for the friend code); see [CodeEntryText] for the counter.
 */
@Composable
internal fun CodeField(
    repo: EscRepository,
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    lengths: List<Int>,
    error: String?,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val lockout by repo.codeLockout.collectAsState()
    val remaining = rememberLockoutRemaining(lockout)
    val max = lengths.max()
    InputBox(
        value = value,
        onValueChange = { onValueChange(SecurityUtils.normalizeFriendCode(it).take(max)) },
        placeholder = CodeEntryText.placeholder(lengths),
        modifier = modifier,
        mono = true,
        keyboardType = KeyboardType.Password,
        label = label,
        supportingText = CodeEntryText.counter(value.length, lengths),
        errorText = if (remaining > 0) lockoutMessage(remaining) else error,
        enabled = enabled,
        imeAction = ImeAction.Done,
        onImeAction = onDone,
        visualTransformation = CodeGroupingTransformation()
    )
}

/** True while the shared code lockout runs. */
@Composable
internal fun rememberLockedOut(repo: EscRepository): Boolean {
    val lockout by repo.codeLockout.collectAsState()
    return rememberLockoutRemaining(lockout) > 0
}

// ---------------------------------------------------------------------------------------------
// Sharing
// ---------------------------------------------------------------------------------------------

/** Opens the share sheet with [text]. esc won't ask for the phone unlock on the way back. */
internal fun Context.shareText(repo: EscRepository, text: String, chooserTitle: String) {
    repo.beginSystemSettingsVisit(180_000L)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** A prefilled text message to [phone], or the share sheet when there is no number or no SMS app. */
internal fun Context.messageFriend(repo: EscRepository, phone: String, text: String) {
    if (phone.isBlank()) return shareText(repo, text, "Tell my friend")
    repo.beginSystemSettingsVisit(180_000L)
    val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phone)))
        .putExtra("sms_body", text)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(sms) }.onFailure { shareText(repo, text, "Tell my friend") }
}

/** A timeline stamp for use mid-sentence: "today 2:28 PM", "Dec 14 6:28 AM". */
internal fun inlineStamp(ms: Long, now: Long): String =
    app.esc.hell.util.formatTimelineStamp(ms, now).let {
        when {
            it.startsWith("Today ") -> "today at " + it.removePrefix("Today ")
            it.startsWith("Yesterday ") -> "yesterday at " + it.removePrefix("Yesterday ")
            else -> it
        }
    }
