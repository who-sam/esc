package app.esc.hell.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.LockPolicyEngine
import app.esc.hell.model.BlockSchedule
import app.esc.hell.model.EscUiState
import app.esc.hell.model.InstalledAppItem
import app.esc.hell.model.StrictnessMode
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscChip
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSwitch
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.ScreenHeader
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import app.esc.hell.ui.theme.Tag
import app.esc.hell.ui.theme.formatMinuteOfDay
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.util.UUID

private val DAY_LETTERS = listOf(1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S", 7 to "S")
private val WEEKDAYS = setOf(1, 2, 3, 4, 5)
private val WEEKEND = setOf(6, 7)
private val EVERY_DAY = (1..7).toSet()

private fun daysSummary(days: Set<Int>): String = when (days) {
    EVERY_DAY -> "Every day"
    WEEKDAYS -> "Weekdays"
    WEEKEND -> "Weekends"
    else -> DAY_LETTERS.filter { it.first in days }.joinToString(" ") {
        listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[it.first - 1]
    }
}

@Composable
fun SchedulesTabScreen(
    repository: EscRepository,
    state: EscUiState,
    installedApps: List<InstalledAppItem>
) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val is24h = DateFormat.is24HourFormat(context)
    var editing by remember { mutableStateOf<BlockSchedule?>(null) }
    var creating by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(15_000)
        }
    }
    LaunchedEffect(banner) {
        if (banner != null) {
            delay(3500)
            banner = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(0.dp))
        ScreenHeader("Schedules", "Recurring blocks that switch on by themselves.")
        banner?.let { Banner(it) }

        if (state.schedules.isEmpty()) {
            EscCard {
                Text("No schedules yet.", style = EscType.body, color = c.inkMuted)
            }
        }

        state.schedules.forEach { schedule ->
            val remaining = if (schedule.enabled) LockPolicyEngine.activeScheduleRemainingMs(schedule, now) else null
            val active = remaining != null
            val strictLocked = active && schedule.strictness == StrictnessMode.STRICT
            EscCard(
                onClick = {
                    if (strictLocked) banner = "${schedule.name} is a Strict block running now. Edit it after it ends."
                    else editing = schedule
                },
                borderColor = if (active) c.strongLine else null
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(schedule.name, style = EscType.title, color = if (schedule.enabled) c.ink else c.inkMuted)
                        Text(daysSummary(schedule.daysOfWeek), style = EscType.bodySmall, color = c.inkMuted)
                    }
                    EscSwitch(
                        checked = schedule.enabled,
                        enabled = !strictLocked,
                        onCheckedChange = { on ->
                            if (!repository.toggleScheduleEnabled(schedule.id, on)) {
                                banner = "Strict schedules can't be switched off while running."
                            }
                        }
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "${formatMinuteOfDay(schedule.startMinuteOfDay, is24h)} – ${formatMinuteOfDay(schedule.endMinuteOfDay, is24h)}",
                    style = EscType.number.copy(fontSize = EscType.headline.fontSize),
                    color = if (schedule.enabled) c.ink else c.inkMuted
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Tag(schedule.strictness.title, inverted = active)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            active -> {
                                val end = schedule.endMinuteOfDay
                                "Active · until ${formatMinuteOfDay(end, is24h)}"
                            }
                            schedule.applyToAllLockedApps -> "All locked apps"
                            else -> "${schedule.targetPackages.size} picked apps"
                        },
                        style = EscType.bodySmall,
                        color = if (active) c.ink else c.inkMuted
                    )
                }
            }
        }

        SecondaryButton(
            "New schedule",
            onClick = { creating = true },
            icon = EscIcons.Plus,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (creating || editing != null) {
        ScheduleEditorSheet(
            initial = editing,
            state = state,
            installedApps = installedApps,
            is24h = is24h,
            onDismiss = { creating = false; editing = null },
            onSave = { s ->
                if (!repository.upsertSchedule(s)) banner = "Strict schedules can't be changed while running."
                creating = false
                editing = null
            },
            onDelete = { id ->
                if (!repository.deleteSchedule(id)) banner = "Strict schedules can't be deleted while running."
                creating = false
                editing = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleEditorSheet(
    initial: BlockSchedule?,
    state: EscUiState,
    installedApps: List<InstalledAppItem>,
    is24h: Boolean,
    onDismiss: () -> Unit,
    onSave: (BlockSchedule) -> Unit,
    onDelete: (String) -> Unit
) {
    val c = EscTheme.colors
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var start by remember { mutableIntStateOf(initial?.startMinuteOfDay ?: (9 * 60)) }
    var end by remember { mutableIntStateOf(initial?.endMinuteOfDay ?: (17 * 60)) }
    var days by remember { mutableStateOf(initial?.daysOfWeek ?: WEEKDAYS) }
    var mode by remember { mutableStateOf(initial?.strictness ?: StrictnessMode.FRICTION) }
    var applyAll by remember { mutableStateOf(initial?.applyToAllLockedApps ?: true) }
    var picked by remember { mutableStateOf(initial?.targetPackages ?: emptySet()) }
    var pickingTime by remember { mutableStateOf<Boolean?>(null) } // true = start, false = end
    var showPicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val valid = days.isNotEmpty() && (applyAll || picked.isNotEmpty())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.background
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 16.dp)
        ) {
            Text(if (initial == null) "New schedule" else "Edit schedule", style = EscType.title, color = c.ink)
            Spacer(Modifier.height(20.dp))

            SectionLabel("Name")
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.surfaceSunken)
                    .padding(horizontal = 16.dp, vertical = 15.dp)
            ) {
                if (name.isEmpty()) Text("e.g. Work hours", style = EscType.body, color = c.inkFaint)
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(32) },
                    singleLine = true,
                    textStyle = EscType.body.copy(color = c.ink),
                    cursorBrush = SolidColor(c.ink),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TimeTile("From", formatMinuteOfDay(start, is24h), Modifier.weight(1f)) { pickingTime = true }
                TimeTile("Until", formatMinuteOfDay(end, is24h), Modifier.weight(1f)) { pickingTime = false }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    start == end -> "Runs all day."
                    end < start -> "Ends the next morning."
                    else -> " "
                },
                style = EscType.bodySmall,
                color = c.inkMuted
            )

            Spacer(Modifier.height(16.dp))
            SectionLabel("Days")
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                DAY_LETTERS.forEach { (dow, letter) ->
                    val on = dow in days
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (on) c.invertedBg else Color.Transparent)
                            .border(1.dp, if (on) c.invertedBg else c.hairline, CircleShape)
                            .clickable { days = if (on) days - dow else days + dow },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(letter, style = EscType.button, color = if (on) c.invertedText else c.ink)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EscChip("Weekdays", days == WEEKDAYS, { days = WEEKDAYS })
                EscChip("Weekends", days == WEEKEND, { days = WEEKEND })
                EscChip("Every day", days == EVERY_DAY, { days = EVERY_DAY })
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Mode")
            Spacer(Modifier.height(10.dp))
            SegmentedControl(StrictnessMode.entries.reversed(), mode, { mode = it }, { it.title })
            Spacer(Modifier.height(8.dp))
            Text(
                if (mode == StrictnessMode.STRICT) "While running: no PIN override, can't be switched off or edited." else mode.description,
                style = EscType.bodySmall,
                color = c.inkMuted
            )

            Spacer(Modifier.height(24.dp))
            SectionLabel("Blocks")
            Spacer(Modifier.height(10.dp))
            SegmentedControl(
                options = listOf(true, false),
                selected = applyAll,
                onSelect = {
                    applyAll = it
                    if (!it && picked.isEmpty()) showPicker = true
                },
                label = { if (it) "Locked apps (${state.appLockRules.size})" else "Pick apps (${picked.size})" }
            )
            if (!applyAll && picked.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                AppStack(picked, installedApps, onClick = { showPicker = true })
            }
            if (applyAll && state.appLockRules.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("No apps are locked yet — this schedule blocks nothing until you lock some.", style = EscType.bodySmall, color = c.alert)
            }

            Spacer(Modifier.height(28.dp))
            PrimaryButton(
                text = "Save",
                enabled = valid,
                onClick = {
                    onSave(
                        BlockSchedule(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            name = name.trim().ifBlank { "Schedule" },
                            startMinuteOfDay = start,
                            endMinuteOfDay = end,
                            daysOfWeek = days,
                            strictness = mode,
                            targetPackages = if (applyAll) emptySet() else picked,
                            applyToAllLockedApps = applyAll,
                            enabled = initial?.enabled ?: true
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (initial != null) {
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Delete", onClick = { confirmDelete = true }, icon = EscIcons.Trash, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    pickingTime?.let { isStart ->
        TimePickerDialog(
            initialMinute = if (isStart) start else end,
            is24h = is24h,
            title = if (isStart) "Starts at" else "Ends at",
            onDismiss = { pickingTime = null },
            onConfirm = {
                if (isStart) start = it else end = it
                pickingTime = null
            }
        )
    }

    if (showPicker) {
        AppPickerSheet(
            title = "Block during this schedule",
            installedApps = installedApps,
            initialSelection = picked,
            onDismiss = {
                showPicker = false
                if (picked.isEmpty()) applyAll = true
            },
            onConfirm = {
                picked = it
                showPicker = false
                if (it.isEmpty()) applyAll = true
            }
        )
    }

    if (confirmDelete && initial != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = c.surface,
            title = { Text("Delete ${initial.name}?", style = EscType.title, color = c.ink) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(initial.id) }) {
                    Text("Delete", style = EscType.button, color = c.alert)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", style = EscType.button, color = c.inkMuted)
                }
            }
        )
    }
}

@Composable
private fun TimeTile(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = EscTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .border(1.dp, c.hairline, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        SectionLabel(label)
        Spacer(Modifier.height(6.dp))
        Text(value, style = EscType.number, color = c.ink)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(
    initialMinute: Int,
    is24h: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val c = EscTheme.colors
    val pickerState = rememberTimePickerState(
        initialHour = initialMinute / 60,
        initialMinute = initialMinute % 60,
        is24Hour = is24h
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text(title, style = EscType.title, color = c.ink) },
        text = {
            TimePicker(
                state = pickerState,
                colors = TimePickerDefaults.colors(
                    clockDialColor = c.surfaceSunken,
                    clockDialSelectedContentColor = c.invertedText,
                    clockDialUnselectedContentColor = c.ink,
                    selectorColor = c.invertedBg,
                    containerColor = c.surface,
                    periodSelectorBorderColor = c.hairline,
                    periodSelectorSelectedContainerColor = c.invertedBg,
                    periodSelectorUnselectedContainerColor = Color.Transparent,
                    periodSelectorSelectedContentColor = c.invertedText,
                    periodSelectorUnselectedContentColor = c.ink,
                    timeSelectorSelectedContainerColor = c.invertedBg,
                    timeSelectorUnselectedContainerColor = c.surfaceSunken,
                    timeSelectorSelectedContentColor = c.invertedText,
                    timeSelectorUnselectedContentColor = c.ink
                )
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pickerState.hour * 60 + pickerState.minute) }) {
                Text("OK", style = EscType.button, color = c.ink)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", style = EscType.button, color = c.inkMuted) }
        }
    )
}
