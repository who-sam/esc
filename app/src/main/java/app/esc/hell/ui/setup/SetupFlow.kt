package app.esc.hell.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.esc.hell.data.ActivationBlocker
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.StepScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How often the checklist, DNS and confirm steps re-check the phone while esc is in front. */
private const val LIVE_PROBE_MS = 3_000L

/** The primary and secondary actions of the step on screen. */
private class StepActions(
    val primary: String,
    val enabled: Boolean = true,
    val reason: String? = null,
    val secondary: String? = null,
    val onSecondary: (() -> Unit)? = null,
    val onPrimary: () -> Unit
)

/**
 * The unified setup wizard (S2-4), full screen on the SETUP route. One flow replaces onboarding and
 * the old protection setup: welcome, your why, a pledge, a live permissions checklist, the DNS
 * filter, extra locks, the friend code, optional full lockdown, confirm, a test drive, done.
 *
 * The step and everything typed survive process death. Protection can't start before the guard,
 * uninstall protection and a secure screen lock (D2) are on; the Continue button says why.
 * When protection is already on and wasn't turned on here, the wizard finishes at once: existing
 * users never see it again.
 *
 * @param health the shell's single [DeviceHealthState], for the live permissions checklist.
 * @param onFinished the wizard finished (protection started, or the user chose to finish later);
 *   onboarding is marked done before this is called. Go to MAIN.
 * @param onExit the user left the wizard from its first step (back) without finishing.
 */
@Composable
fun SetupFlow(
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    onFinished: () -> Unit,
    onExit: () -> Unit
) {
    val draft = rememberSaveable(saver = SetupDraft.Saver) { SetupDraft.initial(state) }
    SetupWizard(repo, state, health, draft, onFinished, onExit)
}

/** [SetupFlow] with the draft supplied, so previews and screenshot tests can open any step. */
@Composable
internal fun SetupWizard(
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    draft: SetupDraft,
    onFinished: () -> Unit,
    onExit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val context = LocalContext.current
    val pad = rememberSignatureState()
    var activating by remember { mutableStateOf(false) }
    var blocker by remember { mutableStateOf<ActivationBlocker?>(null) }
    val env = SetupEnv(repo, state, health, draft, scope)
    val step = draft.step

    if (state.protection.active && !draft.activated && !activating) {
        LaunchedEffect(Unit) { onFinished() }
        return
    }

    // The friend code is made (or read back) only once the wizard reaches it, off the main thread.
    var code by remember { mutableStateOf<String?>(null) }
    val needsCode = step.ordinal >= SetupStep.CODE.ordinal && !step.afterActivation
    LaunchedEffect(needsCode) {
        if (needsCode && code == null) code = withContext(Dispatchers.IO) { repo.pendingFriendCode() }
    }

    // Rows turn green on return from Settings (the shell probes on resume); this also catches
    // changes made without leaving esc, e.g. a permission dialog or DNS saved from quick settings.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val live = step == SetupStep.CHECKLIST || step == SetupStep.DNS || step == SetupStep.CONFIRM
    LaunchedEffect(live) {
        if (live) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    health.refresh()
                    delay(LIVE_PROBE_MS)
                }
            }
        }
    }

    fun go(to: SetupStep) {
        draft.stepIndex = to.ordinal
    }

    fun finish() {
        if (!state.onboardingDone) repo.setOnboardingDone()
        onFinished()
    }

    fun back() = when {
        step.afterActivation -> finish()
        step.ordinal == 0 -> onExit()
        else -> go(SetupStep.at(step.ordinal - 1))
    }

    fun activate() {
        val friendCode = code ?: return
        activating = true
        blocker = null
        scope.launch {
            val refused = repo.startProtection(friendCode)
            if (refused == null) {
                draft.testBaseline = closedSoFar(repo.state.value)
                draft.activated = true
                if (!repo.state.value.onboardingDone) repo.setOnboardingDone()
                view.confirmHaptic()
                go(SetupStep.TEST_DRIVE)
            } else {
                blocker = refused
                health.refresh()
            }
            activating = false
        }
    }

    BackHandler { back() }

    val device = health.device
    val finishLater = "Finish later"
    val actions = when (step) {
        SetupStep.WELCOME -> StepActions("Get started") { go(SetupStep.WHY) }

        SetupStep.WHY -> StepActions(if (draft.why.isBlank()) "Skip for now" else "Continue") {
            val why = draft.why.trim()
            val reasons = draft.reasons
            val phone = draft.phone
            val channel = draft.channel
            env.write {
                setWhyNote(why)
                setReasons(reasons)
                setFriendPhone(phone)
                if (phone.isNotBlank()) setFriendChannel(channel)
            }
            go(SetupStep.PLEDGE)
        }

        SetupStep.PLEDGE -> {
            val ready = pledgeReady(draft, pad)
            StepActions(
                primary = if (draft.pledged && !ready) "Continue" else "I promise",
                enabled = ready || draft.pledged,
                reason = if (draft.pledgeMode == PledgeMode.SIGN) "Sign above, or choose Type." else "Type \"$PLEDGE_WORDS\" above."
            ) {
                if (ready) {
                    view.confirmHaptic()
                    draft.pledged = true
                }
                go(SetupStep.CHECKLIST)
            }
        }

        SetupStep.CHECKLIST -> StepActions(
            primary = "Continue",
            enabled = missingRequirements(device)?.isEmpty() == true,
            reason = requirementsReason(device),
            secondary = finishLater,
            onSecondary = ::finish
        ) { go(SetupStep.DNS) }

        SetupStep.DNS -> StepActions(
            primary = "Continue",
            enabled = dnsReady(env),
            reason = if (device == null) "Checking Private DNS…" else "Set Private DNS to the hostname above to continue.",
            secondary = finishLater,
            onSecondary = ::finish
        ) { go(SetupStep.LOCKS) }

        SetupStep.LOCKS -> StepActions("Continue") { go(SetupStep.CODE) }

        SetupStep.CODE -> StepActions(
            primary = "Continue",
            enabled = readbackOk(code, draft.readback),
            reason = "Ask your friend to read back the last 4 characters."
        ) { go(SetupStep.LOCKDOWN) }

        SetupStep.LOCKDOWN -> StepActions(if (device?.deviceOwner == true) "Continue" else "Continue without it") {
            go(SetupStep.CONFIRM)
        }

        SetupStep.CONFIRM -> StepActions(
            primary = if (activating) "Turning on…" else "Turn on protection",
            enabled = !activating && code != null && missingRequirements(device)?.isEmpty() == true,
            reason = when {
                activating -> null
                missingRequirements(device) == listOf(SetupRequirement.SCREEN_LOCK) -> "Set a screen lock first, then come back here."
                else -> requirementsReason(device)
            }
        ) { activate() }

        SetupStep.TEST_DRIVE -> {
            val passed = draft.testBaseline >= 0 && closedSoFar(state) > draft.testBaseline
            if (passed) StepActions("Continue") { go(SetupStep.DONE) }
            else StepActions("Open Chrome", secondary = "Skip the test", onSecondary = { go(SetupStep.DONE) }) {
                context.openChromeForTest(repo)
            }
        }

        SetupStep.DONE -> StepActions("Go to Home") { finish() }
    }

    StepScaffold(
        step = step.ordinal,
        stepCount = SetupStep.COUNT,
        stepLabel = { SetupStep.at(it).label },
        title = { titleFor(SetupStep.at(it)) },
        subtitle = { subtitleFor(SetupStep.at(it)) },
        primaryLabel = actions.primary,
        onPrimary = actions.onPrimary,
        primaryEnabled = actions.enabled,
        disabledReason = actions.reason,
        secondaryLabel = actions.secondary,
        onSecondary = actions.onSecondary,
        onBack = if (!step.afterActivation && (step.ordinal > 0 || state.onboardingDone)) ({ back() }) else null
    ) { s ->
        when (SetupStep.at(s)) {
            SetupStep.WELCOME -> WelcomeStep()
            SetupStep.WHY -> WhyStep(draft)
            SetupStep.PLEDGE -> PledgeStep(draft, pad)
            SetupStep.CHECKLIST -> ChecklistStep(env)
            SetupStep.DNS -> DnsStep(env)
            SetupStep.LOCKS -> LocksStep(env)
            SetupStep.CODE -> CodeStep(env, code)
            SetupStep.LOCKDOWN -> LockdownStep(env)
            SetupStep.CONFIRM -> ConfirmStep(env, blocker)
            SetupStep.TEST_DRIVE -> TestDriveStep(env)
            SetupStep.DONE -> DoneStep()
        }
    }
}

private fun titleFor(step: SetupStep): String = when (step) {
    SetupStep.WELCOME -> "Quit for real"
    SetupStep.WHY -> "Why are you quitting?"
    SetupStep.PLEDGE -> "Make it a promise"
    SetupStep.CHECKLIST -> "Let esc do its job"
    SetupStep.DNS -> "Family DNS filter"
    SetupStep.LOCKS -> "Extra locks"
    SetupStep.CODE -> "Your friend's code"
    SetupStep.LOCKDOWN -> "Full lockdown"
    SetupStep.CONFIRM -> "Ready to turn it on"
    SetupStep.TEST_DRIVE -> "Take it for a test drive"
    SetupStep.DONE -> "You're protected"
}

private fun subtitleFor(step: SetupStep): String? = when (step) {
    SetupStep.WELCOME -> "esc keeps the habit off this phone, everywhere, and only a friend's code, or a 7-day wait, can turn that off."
    SetupStep.WHY -> "When an urge hits, esc shows you this. Write it for that moment."
    SetupStep.PLEDGE -> "Sign it or type it. Nobody else sees this."
    SetupStep.CHECKLIST -> "Three switches are required. The rest keep esc running. Each row gets a check mark when you come back."
    SetupStep.DNS -> "It blocks the sites in every app, including links inside other apps, not only in Chrome."
    SetupStep.LOCKS -> "Optional, and all off unless you choose them."
    SetupStep.CODE -> "Send this to someone you trust. They keep it. You don't."
    SetupStep.LOCKDOWN -> "Optional. It closes the last gaps the guard can't reach. Set once from a computer."
    SetupStep.CONFIRM -> null
    SetupStep.TEST_DRIVE -> "See esc work once, so you know it's there."
    SetupStep.DONE -> "Protection is on. Your friend holds the only quick way off."
}
