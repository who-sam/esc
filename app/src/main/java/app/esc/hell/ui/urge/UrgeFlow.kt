package app.esc.hell.ui.urge

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.domain.Faith
import app.esc.hell.model.UrgeTool
import app.esc.hell.ui.moments.BackgroundWrites
import app.esc.hell.ui.moments.MomentBody
import app.esc.hell.ui.moments.MomentScaffold
import app.esc.hell.ui.protection.PanicSheet
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.StarDivider
import app.esc.hell.ui.theme.TertiaryButton
import app.esc.hell.ui.theme.VerseBlock
import app.esc.hell.util.formatLongDuration
import kotlinx.coroutines.delay

private enum class UrgeStep { HUB, BREATHE, RIDE_OUT, SWAP, DHIKR, DONE }

/** The current time from [clock], refreshed every [periodMs] while on screen. */
@Composable
internal fun rememberNow(periodMs: Long, clock: () -> Long): Long {
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(periodMs) {
        while (true) {
            now = clock()
            delay(periodMs)
        }
    }
    return now
}

/**
 * The urge flow (S2-6) on the URGE route, shown without the unlock gate. A hub of tools (breathing,
 * a 15-minute ride-it-out timer, calling the friend, the user's reasons, swap moves) and a hard stop.
 * "It passed" leads to a short win screen that asks what helped; the urge is logged once through
 * `recordUrge(helped)` when the user leaves it. Leaving while the timer runs schedules the
 * "Did it pass?" reminder for when it ends. Contract fixed by the shell (S2-1).
 */
@Composable
fun UrgeFlow(
    repo: EscRepository,
    state: EscUiState,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val p = state.protection

    var step by rememberSaveable { mutableStateOf(UrgeStep.HUB) }
    var secondsIn by rememberSaveable { mutableIntStateOf(0) }
    var lastTool by rememberSaveable { mutableStateOf<String?>(null) }
    var helped by rememberSaveable { mutableStateOf<String?>(null) }
    var rideStartedAt by rememberSaveable { mutableLongStateOf(0L) }
    var breathRun by rememberSaveable { mutableIntStateOf(0) }
    var breathDone by rememberSaveable { mutableStateOf(false) }
    var swapDone by rememberSaveable { mutableStateOf("") }
    var recorded by rememberSaveable { mutableStateOf(false) }
    var showPanic by rememberSaveable { mutableStateOf(false) }
    var dialFailed by rememberSaveable { mutableStateOf(false) }
    var dhikrIndex by rememberSaveable { mutableIntStateOf(0) }
    var dhikrCount by rememberSaveable { mutableIntStateOf(0) }
    var dhikrTotal by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (secondsIn < PASS_GATE_S) {
            delay(1_000)
            secondsIn++
        }
    }

    val reasons = remember(p.whyNote, p.reasons) {
        (listOf(p.whyNote) + p.reasons).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }
    val phone = p.friendPhone.trim()
    val swaps = swapDone.split(',').mapNotNull { it.toIntOrNull() }.toSet()

    fun use(tool: UrgeTool) {
        lastTool = tool.name
    }

    fun open(next: UrgeStep, tool: UrgeTool) {
        use(tool)
        if (next == UrgeStep.RIDE_OUT && rideStartedAt == 0L) rideStartedAt = repo.nowMs()
        step = next
    }

    fun passed(tool: UrgeTool?) {
        helped = tool?.name ?: lastTool
        step = UrgeStep.DONE
        RideOutReminder.cancel(context)
    }

    fun finish() {
        if (!recorded) {
            recorded = true
            val tool = UrgeTool.fromName(helped)
            BackgroundWrites.run { repo.recordUrge(tool) }
        }
        onClose()
    }

    fun callFriend() {
        use(UrgeTool.CALL_FRIEND)
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone)))
        dialFailed = runCatching { context.startActivity(intent) }.isFailure
    }

    // Leaving with the timer still running: ask "Did it pass?" when it would have ended.
    // Coming back cancels that. The urge itself is logged only through finish(), exactly once.
    val lifecycleOwner = LocalLifecycleOwner.current
    val rideRunning by rememberUpdatedState(rideStartedAt > 0L && step != UrgeStep.DONE)
    val rideEndsAt by rememberUpdatedState(rideStartedAt + RIDE_OUT_MS)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> RideOutReminder.cancel(context)
                Lifecycle.Event.ON_STOP -> if (rideRunning) RideOutReminder.schedule(context, rideEndsAt)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (rideRunning) RideOutReminder.schedule(context, rideEndsAt)
        }
    }

    BackHandler {
        when (step) {
            UrgeStep.HUB -> onClose()
            UrgeStep.DONE -> finish()
            else -> step = UrgeStep.HUB
        }
    }

    AnimatedContent(
        targetState = step,
        transitionSpec = { fadeIn(EscMotion.emphasized()) togetherWith fadeOut(EscMotion.standard()) },
        label = "urgeStep"
    ) { s ->
        when (s) {
            UrgeStep.HUB -> Hub(
                repo = repo,
                state = state,
                reasons = reasons,
                phone = phone,
                secondsIn = secondsIn,
                rideStartedAt = rideStartedAt,
                breathDone = breathDone,
                swapsDone = swaps.size,
                dhikrTotal = dhikrTotal,
                dialFailed = dialFailed,
                onOpen = ::open,
                onCall = ::callFriend,
                onReasonUsed = { use(UrgeTool.REASONS) },
                onPassed = { passed(null) },
                onHardStop = { showPanic = true },
                onClose = onClose
            )

            UrgeStep.BREATHE -> ToolStep(
                title = "Breathe",
                secondsIn = secondsIn,
                onPassed = { passed(UrgeTool.BREATHING) },
                onBack = { step = UrgeStep.HUB },
                extra = if (breathDone) {
                    {
                        SecondaryButton("Another minute", onClick = {
                            breathDone = false
                            breathRun++
                        }, modifier = Modifier.fillMaxWidth())
                    }
                } else null
            ) {
                BreathingGuide(runKey = breathRun, onFinished = { breathDone = true })
            }

            UrgeStep.RIDE_OUT -> {
                val now = rememberNow(1_000L, repo::nowMs)
                val ended = rideStartedAt > 0L && now - rideStartedAt >= RIDE_OUT_MS
                ToolStep(
                    title = "Ride it out",
                    secondsIn = secondsIn,
                    onPassed = { passed(UrgeTool.RIDE_IT_OUT) },
                    onBack = { step = UrgeStep.HUB },
                    showPassed = !ended
                ) {
                    RideOutTimer(
                        startedAtMs = rideStartedAt,
                        nowMs = now,
                        onPassed = { passed(UrgeTool.RIDE_IT_OUT) },
                        onNotYet = { rideStartedAt = repo.nowMs() }
                    )
                }
            }

            UrgeStep.SWAP -> ToolStep(
                title = "Do something else",
                secondsIn = secondsIn,
                onPassed = { passed(UrgeTool.SWAP) },
                onBack = { step = UrgeStep.HUB },
                centered = false
            ) {
                MomentBody("Change what your body is doing and the urge loses its grip. Tick what you're doing.")
                Spacer(Modifier.height(EscSpacing.l))
                SwapList(done = swaps, onToggle = { i, on ->
                    swapDone = (if (on) swaps + i else swaps - i).sorted().joinToString(",")
                })
            }

            UrgeStep.DHIKR -> ToolStep(
                title = "Remember Allah",
                secondsIn = secondsIn,
                onPassed = { passed(UrgeTool.DHIKR) },
                onBack = { step = UrgeStep.HUB }
            ) {
                DhikrCounter(
                    index = dhikrIndex,
                    count = dhikrCount,
                    onTap = {
                        dhikrTotal++
                        val target = Faith.DHIKR[dhikrIndex.mod(Faith.DHIKR.size)].target
                        if (dhikrCount + 1 >= target) {
                            dhikrCount = 0
                            dhikrIndex = (dhikrIndex + 1) % Faith.DHIKR.size
                        } else {
                            dhikrCount++
                        }
                    },
                    onPick = { dhikrIndex = it; dhikrCount = 0 }
                )
            }

            UrgeStep.DONE -> MomentScaffold(
                onClose = ::finish,
                closeLabel = "Done",
                actions = { PrimaryButton("Done", onClick = ::finish, modifier = Modifier.fillMaxWidth()) }
            ) {
                DoneContent(
                    total = state.lifetime.urgesResisted + if (recorded) 0 else 1,
                    tools = buildList {
                        add(UrgeTool.BREATHING)
                        add(UrgeTool.RIDE_IT_OUT)
                        if (phone.isNotEmpty()) add(UrgeTool.CALL_FRIEND)
                        if (reasons.isNotEmpty()) add(UrgeTool.REASONS)
                        add(UrgeTool.SWAP)
                        if (state.islamicReminders) add(UrgeTool.DHIKR)
                    },
                    helped = UrgeTool.fromName(helped),
                    onHelped = { helped = it?.name }
                )
            }
        }
    }

    if (showPanic) {
        PanicSheet(repo = repo, state = state, onDismiss = { showPanic = false })
    }
}

@Composable
private fun Hub(
    repo: EscRepository,
    state: EscUiState,
    reasons: List<String>,
    phone: String,
    secondsIn: Int,
    rideStartedAt: Long,
    breathDone: Boolean,
    swapsDone: Int,
    dhikrTotal: Int,
    dialFailed: Boolean,
    onOpen: (UrgeStep, UrgeTool) -> Unit,
    onCall: () -> Unit,
    onReasonUsed: () -> Unit,
    onPassed: () -> Unit,
    onHardStop: () -> Unit,
    onClose: () -> Unit
) {
    val c = EscTheme.colors
    val now = rememberNow(if (rideStartedAt > 0L) 1_000L else 30_000L, repo::nowMs)
    val p = state.protection
    MomentScaffold(
        onClose = onClose,
        actions = {
            PassedButton(secondsIn = secondsIn, onClick = onPassed)
            when {
                p.isPanicActive(now) -> Text(
                    "Hard stop is on. ${formatLongDuration(p.panicRemainingMs(now))} left.",
                    style = EscType.bodySmall,
                    color = c.inkMuted,
                    textAlign = TextAlign.Center
                )
                p.active -> TertiaryButton("I need a hard stop", onClick = onHardStop, icon = EscIcons.Stop)
            }
        }
    ) {
        Text("Ride the wave", style = EscType.display, color = c.ink, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(EscSpacing.s))
        MomentBody("An urge peaks and fades, usually within minutes. You don't have to fight it. Just don't act on it.")
        Spacer(Modifier.height(EscSpacing.xl))

        if (state.islamicReminders) {
            val verse = remember { Faith.rotating(Faith.URGE, repo.nowMs()) }
            StarDivider()
            Spacer(Modifier.height(EscSpacing.m))
            VerseBlock(verse)
            Spacer(Modifier.height(EscSpacing.xl))
        }

        if (reasons.isNotEmpty()) {
            ReasonsCard(reasons = reasons, onUsed = onReasonUsed)
            Spacer(Modifier.height(EscSpacing.xl))
        }

        SectionLabel("Pick one")
        Spacer(Modifier.height(EscSpacing.m))
        Column(verticalArrangement = Arrangement.spacedBy(EscSpacing.m)) {
            if (state.islamicReminders) {
                ToolCard(
                    icon = EscIcons.Star,
                    title = "Remember Allah",
                    detail = "Seek refuge in Allah, then dhikr with a bead counter. Hearts find rest in His remembrance.",
                    status = if (dhikrTotal > 0) "$dhikrTotal said" else null,
                    onClick = { onOpen(UrgeStep.DHIKR, UrgeTool.DHIKR) }
                )
            }
            ToolCard(
                icon = EscIcons.Breath,
                title = "Breathe for a minute",
                detail = "A guided 4-4-6 breath. The quickest way to calm your body.",
                status = if (breathDone) "Done" else null,
                onClick = { onOpen(UrgeStep.BREATHE, UrgeTool.BREATHING) }
            )
            val rideLeft = if (rideStartedAt > 0L) RIDE_OUT_MS - (now - rideStartedAt) else null
            ToolCard(
                icon = EscIcons.Timer,
                title = "Ride it out",
                detail = "A 15-minute timer. Watch the urge rise and fade without acting on it.",
                status = when {
                    rideLeft == null -> null
                    rideLeft > 0L -> "Running · ${formatClock(rideLeft)} left"
                    else -> "Time is up"
                },
                onClick = { onOpen(UrgeStep.RIDE_OUT, UrgeTool.RIDE_IT_OUT) }
            )
            if (phone.isNotEmpty()) {
                ToolCard(
                    icon = EscIcons.Phone,
                    title = "Call my friend",
                    detail = "Hearing a voice breaks the loop. Opens your phone app with $phone.",
                    onClick = onCall
                )
                if (dialFailed) {
                    Banner(text = "This phone has no app for calls. Your friend's number is $phone.", tone = BannerTone.ATTENTION)
                }
            }
            ToolCard(
                icon = EscIcons.Heart,
                title = "Do something else",
                detail = "Change what your body is doing. ${SWAP_MOVES.size} quick ideas.",
                status = if (swapsDone > 0) "$swapsDone ticked" else null,
                onClick = { onOpen(UrgeStep.SWAP, UrgeTool.SWAP) }
            )
        }
    }
}

/** A single tool on its own screen: back arrow, a title, the tool, then "It passed". */
@Composable
private fun ToolStep(
    title: String,
    secondsIn: Int,
    onPassed: () -> Unit,
    onBack: () -> Unit,
    showPassed: Boolean = true,
    centered: Boolean = true,
    extra: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    MomentScaffold(
        onClose = onBack,
        closeLabel = "Back to all tools",
        closeIcon = EscIcons.Back,
        contentAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        actions = {
            if (showPassed) PassedButton(secondsIn = secondsIn, onClick = onPassed)
            extra?.invoke()
            TertiaryButton("Try something else", onClick = onBack)
        }
    ) {
        Text(
            title,
            style = EscType.headline,
            color = EscTheme.colors.ink,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() }
        )
        Spacer(Modifier.height(EscSpacing.xl))
        content()
    }
}
