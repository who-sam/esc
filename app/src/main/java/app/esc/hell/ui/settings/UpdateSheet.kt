package app.esc.hell.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.platform.SelfUpdater
import app.esc.hell.data.EscRepository
import app.esc.hell.data.PinCheck
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.protection.CodeEntryText
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.BulletList
import app.esc.hell.ui.theme.CodeGroupingTransformation
import app.esc.hell.ui.theme.DisabledReason
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.InputBox
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.lockoutMessage
import app.esc.hell.ui.theme.rememberLockoutRemaining
import app.esc.hell.util.formatDurationForSpeech
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val APK_TYPES = arrayOf("application/vnd.android.package-archive", "application/octet-stream")

/**
 * "Update esc" (D4). While protection is on, the friend code or a one-time code must be entered
 * first; that opens the short loose window, and the file picker unlocks until it closes.
 * [SelfUpdater] checks the same gate again before it reads or installs anything.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdateSheet(repo: EscRepository, state: EscUiState, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by SelfUpdater.progress.collectAsState()
    var checking by remember { mutableStateOf(false) }
    var rejection by remember { mutableStateOf<String?>(null) }
    val version = remember { SelfUpdater.installedVersionName(context) }

    // Re-evaluated every second so the loose window's countdown and expiry show live.
    var now by remember { mutableLongStateOf(repo.nowMs()) }
    val protection = state.protection
    LaunchedEffect(protection.looseWindowUntilMs) {
        while (true) {
            now = repo.nowMs()
            if (!protection.hasLooseWindow(now)) break
            delay(1_000)
        }
    }
    val allowed = protection.isUpdateAllowed(now)
    val windowLeft = protection.looseWindowRemainingMs(now)

    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        checking = true
        rejection = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { SelfUpdater.check(context, uri) }
            when (result) {
                is SelfUpdater.Check.Rejected -> rejection = result.reason
                is SelfUpdater.Check.Ok -> {
                    repo.beginSystemSettingsVisit()
                    withContext(Dispatchers.IO) { SelfUpdater.install(context, result) }
                }
            }
            checking = false
        }
    }

    EscBottomSheet(
        onDismiss = onDismiss,
        title = "Update esc",
        subtitle = "Install a newer esc from a file on this phone." + (version?.let { " This one is version $it." } ?: "")
    ) {
        BulletList(
            listOf(
                "Only a newer esc signed with the same key is accepted. Nothing else can be installed this way.",
                "Protection, your streak and your settings stay as they are.",
                "If Play Protect warns, tap More details, then Install anyway.",
                "Some banking apps, like InstaPay, stop opening after an update from here. " +
                    "To keep them working, update from a computer: Protection › Banking apps has the command."
            ),
            color = c.inkMuted
        )
        Spacer(Modifier.height(EscSpacing.l))

        Column(Modifier.animateContentSize()) {
            if (!allowed) {
                UpdateGate(repo)
            } else {
                if (protection.active && windowLeft > 0) {
                    Banner(
                        text = "Unlocked with a code. Updates stay open for ${formatDurationForSpeech(windowLeft)}.",
                        tone = BannerTone.GROWTH,
                        icon = EscIcons.Check
                    )
                    Spacer(Modifier.height(EscSpacing.l))
                }
                val busy = checking || status?.inProgress == true
                PrimaryButton(
                    text = if (checking) "Checking the file…" else "Choose the esc file",
                    onClick = {
                        rejection = null
                        SelfUpdater.clearStatus()
                        repo.beginSystemSettingsVisit()
                        runCatching { pickApk.launch(APK_TYPES) }
                            .onFailure { rejection = "This phone has no file picker to choose from." }
                    },
                    enabled = !busy,
                    icon = EscIcons.External,
                    modifier = Modifier.fillMaxWidth()
                )
                DisabledReason(if (busy && !checking) "An update is in progress." else null)
            }
            UpdateStatusLine(rejection, status, checking)
        }
    }
}

/** The friend-code gate shown while protection is on and no loose window is open. */
@Composable
private fun UpdateGate(repo: EscRepository) {
    val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var verifying by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val lockout by repo.codeLockout.collectAsState()
    val lockedFor = rememberLockoutRemaining(lockout)

    val length = code.length
    val complete = length == SecurityUtils.ONE_TIME_CODE_LENGTH || length == SecurityUtils.FRIEND_CODE_LENGTH
    val reason = when {
        lockedFor > 0 -> lockoutMessage(lockedFor)
        verifying -> null
        length == 0 -> "Enter a code to continue."
        !complete -> CodeEntryText.incomplete(CodeEntryText.BOTH)
        else -> null
    }
    val canSubmit = complete && !verifying && lockedFor <= 0

    fun submit() {
        if (!canSubmit) return
        verifying = true
        error = null
        scope.launch {
            when (val result = repo.unlockLoosening(code)) {
                PinCheck.Ok -> code = ""
                is PinCheck.Wrong -> error = if (result.attemptsBeforeLockout > 0) {
                    "That code didn't match. ${result.attemptsBeforeLockout} more ${if (result.attemptsBeforeLockout == 1) "try" else "tries"} before a pause."
                } else {
                    "That code didn't match."
                }
                is PinCheck.LockedOut -> error = lockoutMessage(result.remainingMs)
            }
            verifying = false
        }
    }

    Banner(text = SelfUpdater.GATE_REASON + " It unlocks updates for 15 minutes.", tone = BannerTone.INFO, icon = EscIcons.Lock)
    Spacer(Modifier.height(EscSpacing.l))
    InputBox(
        value = code,
        onValueChange = { input ->
            code = SecurityUtils.normalizeFriendCode(input).take(SecurityUtils.FRIEND_CODE_LENGTH)
            error = null
        },
        placeholder = CodeEntryText.placeholder(CodeEntryText.BOTH),
        label = "Friend code or one-time code",
        supportingText = CodeEntryText.counter(length, CodeEntryText.BOTH),
        errorText = error,
        mono = true,
        enabled = !verifying,
        imeAction = ImeAction.Done,
        onImeAction = { submit() },
        visualTransformation = CodeGroupingTransformation()
    )
    Spacer(Modifier.height(EscSpacing.l))
    PrimaryButton(
        text = if (verifying) "Checking…" else "Unlock updates",
        onClick = { submit() },
        enabled = canSubmit,
        icon = EscIcons.Lock,
        modifier = Modifier.fillMaxWidth()
    )
    DisabledReason(reason)
}

/** The latest check or install result, announced politely when it changes. */
@Composable
private fun UpdateStatusLine(rejection: String?, status: SelfUpdater.Status?, checking: Boolean) {
    val c = EscTheme.colors
    val (text, icon, tint) = when {
        rejection != null -> Triple(rejection, EscIcons.Warning, c.alert)
        checking -> Triple("Checking that the file is a newer esc…", null, c.ink)
        status == null -> return
        status.phase == SelfUpdater.Phase.DONE -> Triple(status.text, EscIcons.Check, c.growth)
        status.phase == SelfUpdater.Phase.FAILED -> Triple(status.text, EscIcons.Warning, c.alert)
        else -> Triple(status.text, null, c.ink)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = EscSpacing.l)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        } else {
            CircularProgressIndicator(color = c.ink, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(EscSpacing.m))
        Text(text, style = EscType.bodySmall, color = c.ink, modifier = Modifier.weight(1f))
    }
}
