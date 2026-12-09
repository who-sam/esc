package app.esc.hell.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import app.esc.hell.core.platform.SelfUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.esc.hell.core.platform.isDeviceAdminActive
import app.esc.hell.core.platform.isDeviceSecure
import app.esc.hell.core.platform.isIgnoringBatteryOptimizations
import app.esc.hell.core.platform.openAccessibilitySettings
import app.esc.hell.core.platform.openBatteryOptimizationSettings
import app.esc.hell.core.platform.removeDeviceAdmin
import app.esc.hell.core.platform.requestDeviceAdminIntent
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ThemePreference
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscSwitch
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.ListRow
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import kotlinx.coroutines.delay

@Composable
fun SettingsTabScreen(
    repository: EscRepository,
    state: EscUiState,
    isAccessibilityEnabled: Boolean,
    resumeTick: Int
) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val adminActive = remember(resumeTick) { context.isDeviceAdminActive() }
    val batteryOk = remember(resumeTick) { context.isIgnoringBatteryOptimizations() }
    var adminOverride by remember(resumeTick) { mutableStateOf<Boolean?>(null) }
    val protectionOn = state.protection.active
    val deviceSecure = remember(resumeTick) { context.isDeviceSecure() }
    var note by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(note) {
        if (note != null) {
            delay(3500)
            note = null
        }
    }

    fun visitSystem(action: () -> Unit) {
        repository.beginSystemSettingsVisit()
        action()
    }

    val updateStatus by SelfUpdater.status.collectAsState()
    var updateMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        updateMessage = "Checking…"
        scope.launch {
            val result = withContext(Dispatchers.IO) { SelfUpdater.check(context, uri) }
            when (result) {
                is SelfUpdater.Check.Rejected -> updateMessage = result.reason
                is SelfUpdater.Check.Ok -> {
                    updateMessage = null
                    repository.beginSystemSettingsVisit()
                    withContext(Dispatchers.IO) { SelfUpdater.install(context, result) }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (protectionOn) {
            Banner("Protection is on, so uninstall protection is locked. Your friend's code turns it off (Home).", isAlert = false)
        }
        note?.let { Banner(it, isAlert = false) }

        SectionLabel("Guard", Modifier.padding(top = 8.dp))
        EscCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
            ListRow(
                title = "Accessibility service",
                subtitle = if (isAccessibilityEnabled) "On — protection works" else "Off — nothing gets blocked",
                subtitleColor = if (isAccessibilityEnabled) null else c.alert,
                trailing = {
                    SecondaryButton(
                        if (isAccessibilityEnabled) "Open" else "Turn on",
                        onClick = { visitSystem { context.openAccessibilitySettings() } },
                        compact = true
                    )
                }
            )
            Hairline()
            ListRow(
                title = "Battery optimization",
                subtitle = if (batteryOk) "Unrestricted" else "Restricted — Android may pause the guard",
                subtitleColor = if (batteryOk) null else c.alert,
                trailing = {
                    if (!batteryOk) {
                        SecondaryButton("Allow", onClick = { visitSystem { context.openBatteryOptimizationSettings() } }, compact = true)
                    }
                }
            )
            val oem = androidx.compose.runtime.remember { app.esc.hell.core.platform.OemBackgroundHelper.stepFor(context) }
            if (oem != null) {
                Hairline()
                ListRow(
                    title = "${oem.brand} background settings",
                    subtitle = oem.instruction,
                    trailing = {
                        SecondaryButton("Open", onClick = { visitSystem { app.esc.hell.core.platform.OemBackgroundHelper.open(context, oem) } }, compact = true)
                    }
                )
            }
            Hairline()
            val adminOn = adminOverride ?: adminActive
            ListRow(
                title = "Uninstall protection",
                subtitle = "Device admin: Android refuses to uninstall esc until you switch this off here.",
                trailing = {
                    EscSwitch(
                        checked = adminOn,
                        enabled = !protectionOn,
                        onCheckedChange = { on ->
                            if (on) {
                                visitSystem {
                                    try {
                                        context.startActivity(context.requestDeviceAdminIntent())
                                    } catch (_: Exception) {
                                        note = "This phone doesn't allow device admin apps."
                                    }
                                }
                            } else {
                                context.removeDeviceAdmin()
                                adminOverride = false
                                note = "Uninstall protection is off."
                            }
                        }
                    )
                }
            )
        }

        SectionLabel("Privacy", Modifier.padding(top = 8.dp))
        EscCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
            ListRow(
                title = "Ask for phone unlock to open esc",
                subtitle = if (deviceSecure) {
                    "Fingerprint, face or your screen lock, so nobody else can read your streak or why-note."
                } else {
                    "Set a screen lock in Android Settings first. This phone has none."
                },
                trailing = {
                    EscSwitch(
                        checked = state.requireDeviceUnlock && deviceSecure,
                        enabled = deviceSecure,
                        onCheckedChange = { repository.setRequireDeviceUnlock(it) }
                    )
                }
            )
        }

        SectionLabel("Updates", Modifier.padding(top = 8.dp))
        EscCard {
            Text("Update esc from a file", style = EscType.titleSmall, color = c.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "Pick a newer esc APK. It must be signed with the same key, so nothing else can be installed this way. Protection stays on. If Google Play Protect warns, tap More details › Install anyway.",
                style = EscType.bodySmall,
                color = c.inkMuted
            )
            val shown = updateMessage ?: updateStatus
            if (shown != null) {
                Spacer(Modifier.height(10.dp))
                Text(shown, style = EscType.bodySmall, color = c.ink)
            }
            Spacer(Modifier.height(14.dp))
            SecondaryButton(
                "Choose APK",
                onClick = {
                    updateMessage = null
                    SelfUpdater.clearStatus()
                    visitSystem { runCatching { pickApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) } }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        SectionLabel("Appearance", Modifier.padding(top = 8.dp))
        EscCard {
            SegmentedControl(
                options = ThemePreference.entries,
                selected = state.themePreference,
                onSelect = { repository.setThemePreference(it) },
                label = { it.title }
            )
        }

        val version = remember {
            try {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            } catch (_: Exception) {
                null
            }
        }
        Text(
            "esc ${version ?: ""} · escape from hell",
            style = EscType.label,
            color = c.inkFaint,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}
