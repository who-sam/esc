package app.esc.hell.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.esc.hell.core.platform.isNotificationPermissionGranted
import app.esc.hell.core.watchdog.EscBackground
import app.esc.hell.core.platform.openNotificationSettings
import app.esc.hell.data.EscRepository
import app.esc.hell.model.ReminderPrefs
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscSwitchRow
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.ListRow
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Which reminder's time is being picked. */
private enum class ReminderSlot(val sheetTitle: String, val hours: IntRange) {
    MORNING("Morning pledge time", 5..12),
    EVENING("Evening check-in time", 17..23)
}

/** "8:00 AM" / "08:00", following the phone's locale. */
internal fun formatHour(hour: Int, locale: Locale = Locale.getDefault()): String =
    LocalTime.of(hour.coerceIn(0, 23), 0).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))

/**
 * Morning pledge, evening check-in and the ongoing status notification (D7: all off until the user
 * turns them on). Saves through [EscRepository.setReminderPrefs]; the notification layer schedules.
 * Turning one on asks for the notification permission when Android needs it.
 */
@Composable
internal fun RemindersSection(
    repo: EscRepository,
    prefs: ReminderPrefs,
    health: DeviceHealthState,
    messenger: SettingsMessenger
) {
    val context = LocalContext.current
    var picking by rememberSaveable { mutableStateOf<ReminderSlot?>(null) }

    fun openNotificationSettings() {
        repo.beginOwnNotificationSettingsVisit()
        if (!context.openNotificationSettings()) messenger.show("Couldn't open notification settings.")
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        health.refresh()
        if (granted) EscBackground.onNotificationsAllowed(context)
        if (!granted) {
            messenger.show("Notifications are off for esc, so reminders can't show.", "Settings") { openNotificationSettings() }
        }
    }

    /** Saves [next]; when it turns something on, makes sure notifications can actually show. */
    fun save(next: ReminderPrefs, confirmation: String) {
        repo.setReminderPrefs(next)
        val turnedOn = (next.morningPledge && !prefs.morningPledge) ||
            (next.eveningCheckIn && !prefs.eveningCheckIn) ||
            (next.ongoingStatus && !prefs.ongoingStatus)
        if (!turnedOn || context.isNotificationPermissionGranted()) {
            messenger.show(confirmation)
            return
        }
        val canAsk = Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (canAsk) {
            askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            messenger.show("Notifications are off for esc, so reminders can't show.", "Settings") { openNotificationSettings() }
        }
    }

    val blocked = prefs.anyOn && health.device?.notificationsAllowed == false
    if (blocked) {
        Banner(
            text = "Notifications are off for esc, so these can't show.",
            tone = BannerTone.ATTENTION,
            actionLabel = "Turn on",
            onAction = { openNotificationSettings() },
            modifier = Modifier.padding(top = EscSpacing.m, bottom = EscSpacing.xs)
        )
    }

    EscSwitchRow(
        title = "Morning pledge",
        checked = prefs.morningPledge,
        onCheckedChange = { on ->
            save(prefs.copy(morningPledge = on), if (on) "Morning pledge reminder on, at ${formatHour(prefs.morningHour)}." else "Morning pledge reminder off.")
        },
        subtitle = "A gentle nudge to make today's pledge.",
        leading = { ReminderIcon(EscIcons.Sprout) }
    )
    if (prefs.morningPledge) {
        TimeRow(prefs.morningHour, label = "Morning pledge time") { picking = ReminderSlot.MORNING }
    }
    Hairline()
    EscSwitchRow(
        title = "Evening check-in",
        checked = prefs.eveningCheckIn,
        onCheckedChange = { on ->
            save(prefs.copy(eveningCheckIn = on), if (on) "Evening check-in reminder on, at ${formatHour(prefs.eveningHour)}." else "Evening check-in reminder off.")
        },
        subtitle = "A short look back at the day: mood, urges, one line.",
        leading = { ReminderIcon(EscIcons.Pen) }
    )
    if (prefs.eveningCheckIn) {
        TimeRow(prefs.eveningHour, label = "Evening check-in time") { picking = ReminderSlot.EVENING }
    }
    Hairline()
    EscSwitchRow(
        title = "Status notification",
        checked = prefs.ongoingStatus,
        onCheckedChange = { on ->
            save(prefs.copy(ongoingStatus = on), if (on) "Status notification on." else "Status notification off.")
        },
        subtitle = "A quiet notification with your days and an urge button, one tap away.",
        leading = { ReminderIcon(EscIcons.Bell) }
    )
    Text(
        "esc always tells you if protection pauses. That alert can't be turned off here.",
        style = EscType.bodySmall,
        color = EscTheme.colors.inkMuted,
        modifier = Modifier.padding(top = EscSpacing.xs, bottom = EscSpacing.m)
    )

    picking?.let { slot ->
        val current = if (slot == ReminderSlot.MORNING) prefs.morningHour else prefs.eveningHour
        HourSheet(
            title = slot.sheetTitle,
            hours = slot.hours,
            selected = current,
            onPick = { hour ->
                val next = if (slot == ReminderSlot.MORNING) prefs.copy(morningHour = hour) else prefs.copy(eveningHour = hour)
                repo.setReminderPrefs(next)
                picking = null
                messenger.show("Reminder set for ${formatHour(hour)}.")
            },
            onDismiss = { picking = null }
        )
    }
}

@Composable
private fun ReminderIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(icon, contentDescription = null, tint = EscTheme.colors.inkMuted, modifier = Modifier.size(22.dp))
}

/** An indented "Time · 8:00 AM" row under a reminder switch; opens the hour picker. */
@Composable
private fun TimeRow(hour: Int, label: String, onClick: () -> Unit) {
    val c = EscTheme.colors
    ListRow(
        title = "Time",
        modifier = Modifier.padding(start = 36.dp),
        onClick = onClick,
        leading = { Icon(EscIcons.Timer, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(18.dp)) },
        trailing = {
            Text(formatHour(hour), style = EscType.titleSmall, color = c.ink)
            Spacer(Modifier.width(EscSpacing.xs))
            Icon(EscIcons.ChevronRight, contentDescription = "Change $label", tint = c.inkMuted, modifier = Modifier.size(18.dp))
        }
    )
}

/** A sheet listing whole hours as radio rows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HourSheet(
    title: String,
    hours: IntRange,
    selected: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val c = EscTheme.colors
    EscBottomSheet(onDismiss = onDismiss, title = title, subtitle = "esc reminds you once a day at this time.") {
        Column(Modifier.selectableGroup()) {
            hours.forEach { hour ->
                val isSelected = hour == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(EscShapes.small)
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onPick(hour) })
                        .padding(horizontal = EscSpacing.m),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        formatHour(hour),
                        style = if (isSelected) EscType.titleSmall else EscType.body,
                        color = c.ink,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSelected) {
                        Icon(EscIcons.Check, contentDescription = null, tint = c.ink, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
