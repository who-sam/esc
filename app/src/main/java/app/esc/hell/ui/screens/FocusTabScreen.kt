package app.esc.hell.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.model.FocusSession
import app.esc.hell.model.InstalledAppItem
import app.esc.hell.model.StrictnessMode
import app.esc.hell.ui.onboarding.VerifyPinPad
import app.esc.hell.ui.theme.AppIcon
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.DurationDial
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscChip
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import app.esc.hell.ui.theme.Tag
import app.esc.hell.ui.theme.TickDial
import app.esc.hell.ui.theme.formatDurationTimer
import app.esc.hell.ui.theme.formatMinuteOfDay
import app.esc.hell.ui.theme.formatMinutesLong
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val PRESETS = listOf(15, 25, 45, 60, 90, 120, 180)

@Composable
fun FocusTabScreen(
    repository: EscRepository,
    state: EscUiState,
    installedApps: List<InstalledAppItem>,
    isAccessibilityEnabled: Boolean,
    onEnableGuard: () -> Unit,
    onJumpToApps: () -> Unit
) {
    val session = state.activeSession
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(session?.id) {
        while (session != null) {
            now = System.currentTimeMillis()
            repository.checkAndCompleteExpiredSession(now)
            delay(250L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
    ) {
        if (!isAccessibilityEnabled) {
            Spacer(Modifier.height(8.dp))
            Banner(
                text = "Guard is off, so nothing gets blocked.",
                actionLabel = "Turn on",
                onAction = onEnableGuard
            )
        }
        if (session != null && session.isActive(now)) {
            ActiveSession(repository, state, session, installedApps, now)
        } else {
            NewSession(repository, state, installedApps, onJumpToApps)
        }
    }
}

@Composable
private fun TodayLine(state: EscUiState) {
    val c = EscTheme.colors
    val today = state.dailyStats[LocalDate.now().toString()]
    val blocked = today?.blockedCount ?: 0
    val mins = today?.focusMinutesCompleted ?: 0
    Text(
        text = "Today · $blocked blocked · ${formatMinutesLong(mins)} focused",
        style = EscType.label,
        color = c.inkMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun NewSession(
    repository: EscRepository,
    state: EscUiState,
    installedApps: List<InstalledAppItem>,
    onJumpToApps: () -> Unit
) {
    val c = EscTheme.colors
    var minutes by rememberSaveable { mutableIntStateOf(45) }
    var mode by rememberSaveable { mutableStateOf(StrictnessMode.FRICTION) }
    var useAllLocked by rememberSaveable { mutableStateOf(true) }
    var custom by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }
    var showPicker by remember { mutableStateOf(false) }
    var confirmStrict by remember { mutableStateOf(false) }

    val targets = if (useAllLocked) state.appLockRules.keys else custom
    val canStart = targets.isNotEmpty()

    fun start() {
        repository.startFocusSession(
            durationMinutes = minutes,
            strictness = mode,
            targetPackages = targets.toSet(),
            applyToAllLockedApps = useAllLocked
        )
    }

    Spacer(Modifier.height(12.dp))
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val dialSize = (maxWidth - 40.dp).coerceAtMost(290.dp)
        DurationDial(
            minutes = minutes,
            onMinutesChange = { minutes = it },
            size = dialSize,
            caption = "DRAG TO SET"
        )
    }
    Spacer(Modifier.height(16.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PRESETS.forEach { m -> EscChip(formatMinutesLong(m), selected = minutes == m, onClick = { minutes = m }) }
    }

    Spacer(Modifier.height(28.dp))
    SectionLabel("Mode")
    Spacer(Modifier.height(10.dp))
    SegmentedControl(
        options = StrictnessMode.entries.reversed(),
        selected = mode,
        onSelect = { mode = it },
        label = { it.title }
    )
    Spacer(Modifier.height(10.dp))
    Text(mode.description, style = EscType.bodySmall, color = c.inkMuted)

    Spacer(Modifier.height(28.dp))
    SectionLabel("Blocks")
    Spacer(Modifier.height(10.dp))
    SegmentedControl(
        options = listOf(true, false),
        selected = useAllLocked,
        onSelect = {
            useAllLocked = it
            if (!it) showPicker = true
        },
        label = { if (it) "Locked apps (${state.appLockRules.size})" else "Pick apps (${custom.size})" }
    )
    Spacer(Modifier.height(12.dp))
    if (targets.isEmpty()) {
        EscCard {
            Text(
                if (useAllLocked) "You haven't locked any apps yet." else "No apps picked yet.",
                style = EscType.body,
                color = c.ink
            )
            Spacer(Modifier.height(12.dp))
            SecondaryButton(
                text = if (useAllLocked) "Choose apps to lock" else "Pick apps",
                onClick = { if (useAllLocked) onJumpToApps() else showPicker = true },
                compact = true
            )
        }
    } else {
        AppStack(
            packages = targets,
            installedApps = installedApps,
            onClick = if (!useAllLocked) ({ showPicker = true }) else null
        )
    }

    Spacer(Modifier.height(28.dp))
    PrimaryButton(
        text = "Start ${formatMinutesLong(minutes)} · ${mode.title}",
        enabled = canStart,
        onClick = { if (mode == StrictnessMode.STRICT) confirmStrict = true else start() },
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(18.dp))
    TodayLine(state)

    if (showPicker) {
        AppPickerSheet(
            title = "Block during this session",
            installedApps = installedApps,
            initialSelection = custom,
            onDismiss = {
                showPicker = false
                if (custom.isEmpty()) useAllLocked = true
            },
            onConfirm = {
                custom = it
                showPicker = false
                if (it.isEmpty()) useAllLocked = true
            }
        )
    }

    if (confirmStrict) {
        AlertDialog(
            onDismissRequest = { confirmStrict = false },
            containerColor = c.surface,
            title = { Text("Start Strict session?", style = EscType.title, color = c.ink) },
            text = {
                Text(
                    "For ${formatMinutesLong(minutes)} you won't be able to open ${targets.size} app${if (targets.size == 1) "" else "s"}, end the session, or turn esc off. Not even with your PIN.",
                    style = EscType.body,
                    color = c.inkMuted
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmStrict = false; start() }) {
                    Text("Start", style = EscType.button, color = c.ink)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmStrict = false }) {
                    Text("Cancel", style = EscType.button, color = c.inkMuted)
                }
            }
        )
    }
}

@Composable
fun AppStack(
    packages: Collection<String>,
    installedApps: List<InstalledAppItem>,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val c = EscTheme.colors
    val byPkg = remember(installedApps) { installedApps.associateBy { it.packageName } }
    val known = packages.mapNotNull { byPkg[it] }
    EscCard(modifier = modifier, onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width((28 * known.take(5).size.coerceAtLeast(1) + 12).dp)) {
                known.take(5).forEachIndexed { i, app ->
                    Box(
                        Modifier
                            .offset(x = (i * 28).dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(2.dp, c.surface, RoundedCornerShape(12.dp))
                    ) { AppIcon(app.icon, app.label, size = 38.dp) }
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = when {
                    known.isEmpty() -> "${packages.size} apps"
                    known.size == 1 -> known.first().label
                    else -> "${known.first().label} + ${packages.size - 1} more"
                },
                style = EscType.body,
                color = c.ink,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            if (onClick != null) Text("Edit", style = EscType.button, color = c.inkMuted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveSession(
    repository: EscRepository,
    state: EscUiState,
    session: FocusSession,
    installedApps: List<InstalledAppItem>,
    now: Long
) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val lockout by repository.pinLockout.collectAsState()
    var showEndSheet by remember { mutableStateOf(false) }

    val remaining = (session.endEpochMs - now).coerceAtLeast(0L)
    val fraction = remaining / session.totalDurationMs.toFloat()
    val is24h = DateFormat.is24HourFormat(context)
    val endLocal = Instant.ofEpochMilli(session.endEpochMs).atZone(ZoneId.systemDefault()).toLocalTime()
    val endsAt = formatMinuteOfDay(endLocal.hour * 60 + endLocal.minute, is24h)
    val targets = if (session.applyToAllLockedApps) state.appLockRules.keys + session.targetPackages else session.targetPackages

    Spacer(Modifier.height(16.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Tag(session.strictness.title, inverted = true)
        Spacer(Modifier.width(10.dp))
        Text("Ends at $endsAt", style = EscType.bodySmall, color = c.inkMuted)
    }
    Spacer(Modifier.height(16.dp))
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val dialSize = (maxWidth - 40.dp).coerceAtMost(300.dp)
        TickDial(progress = fraction, size = dialSize) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatDurationTimer(remaining), style = EscType.numberLarge, color = c.ink)
                Spacer(Modifier.height(4.dp))
                Text("REMAINING", style = EscType.label, color = c.inkMuted)
            }
        }
    }
    Spacer(Modifier.height(24.dp))
    SectionLabel("Blocking")
    Spacer(Modifier.height(10.dp))
    AppStack(targets, installedApps)
    Spacer(Modifier.height(20.dp))

    if (session.strictness == StrictnessMode.STRICT) {
        EscCard(containerColor = c.surfaceSunken, borderColor = c.surfaceSunken) {
            Text("Strict session", style = EscType.titleSmall, color = c.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "No early exit and no PIN override. Put the phone down — it ends on its own.",
                style = EscType.bodySmall,
                color = c.inkMuted
            )
        }
    } else {
        SecondaryButton("End session early", onClick = { showEndSheet = true }, modifier = Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(18.dp))
    TodayLine(state)

    if (showEndSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEndSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = c.background
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("End session early?", style = EscType.title, color = c.ink)
                Spacer(Modifier.height(4.dp))
                Text("Enter your PIN to confirm.", style = EscType.bodySmall, color = c.inkMuted)
                Spacer(Modifier.height(20.dp))
                VerifyPinPad(
                    lockout = lockout,
                    verify = { repository.checkMasterPin(it) },
                    onSuccess = {
                        repository.cancelActiveSessionEarly()
                        showEndSheet = false
                    }
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

