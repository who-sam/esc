package app.esc.hell.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import app.esc.hell.core.platform.isIgnoringBatteryOptimizations
import app.esc.hell.core.platform.openAccessibilitySettings
import app.esc.hell.core.platform.openBatteryOptimizationSettings
import app.esc.hell.core.platform.removeDeviceAdmin
import app.esc.hell.core.platform.requestDeviceAdminIntent
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ThemePreference
import app.esc.hell.ui.onboarding.VerifyPinPad
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscSwitch
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.ListRow
import app.esc.hell.ui.theme.PinPad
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
    val strict = repository.isStrictLockCurrentlyEnforced() || state.protection.active
    var note by remember { mutableStateOf<String?>(null) }
    var changingPin by remember { mutableStateOf(false) }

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
        if (state.protection.active) {
            Banner("Protection is on, so these switches are locked. Your friend's code turns it off (Protect tab).", isAlert = false)
        } else if (strict) {
            Banner("A Strict lock is running. Protection settings are locked until it ends.")
        }
        note?.let { Banner(it, isAlert = false) }

        SectionLabel("Guard", Modifier.padding(top = 8.dp))
        EscCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
            ListRow(
                title = "Accessibility service",
                subtitle = if (isAccessibilityEnabled) "On — blocking works" else "Off — nothing gets blocked",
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
        }

        SectionLabel("Anti-tamper", Modifier.padding(top = 8.dp))
        EscCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
            ListRow(
                title = "Block switching esc off",
                subtitle = "Backs out of esc's accessibility page, App info (force stop, uninstall, clear storage) and the uninstall dialog. Always on during Strict.",
                trailing = {
                    EscSwitch(
                        checked = state.antiTamperEnabled || strict,
                        enabled = !strict,
                        onCheckedChange = { on ->
                            if (!repository.setAntiTamperEnabled(on)) note = "Locked while Strict or protection is on."
                        }
                    )
                }
            )
            Hairline()
            val adminOn = adminOverride ?: adminActive
            ListRow(
                title = "Uninstall protection",
                subtitle = "Device admin: Android refuses to uninstall esc until you switch this off here.",
                trailing = {
                    EscSwitch(
                        checked = adminOn,
                        enabled = !strict,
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

        SectionLabel("Security", Modifier.padding(top = 8.dp))
        EscCard {
            Text("After a PIN unlock, lock again", style = EscType.titleSmall, color = c.ink)
            Spacer(Modifier.height(4.dp))
            Text("Applies to PIN-locked apps when you leave and come back.", style = EscType.bodySmall, color = c.inkMuted)
            Spacer(Modifier.height(12.dp))
            SegmentedControl(
                options = listOf(0, 1, 5),
                selected = state.pinGraceMinutes.takeIf { it in listOf(0, 1, 5) } ?: 0,
                onSelect = { repository.setPinGraceMinutes(it) },
                label = { if (it == 0) "Immediately" else "After $it min" }
            )
            Spacer(Modifier.height(18.dp))
            SecondaryButton("Change master PIN", onClick = { changingPin = true }, modifier = Modifier.fillMaxWidth())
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

    if (changingPin) {
        ChangePinSheet(
            repository = repository,
            onDismiss = { changingPin = false },
            onChanged = {
                changingPin = false
                note = "Master PIN changed."
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChangePinSheet(
    repository: EscRepository,
    onDismiss: () -> Unit,
    onChanged: () -> Unit
) {
    val c = EscTheme.colors
    val lockout by repository.pinLockout.collectAsState()
    var step by remember { mutableStateOf(0) } // 0 verify, 1 new, 2 confirm
    var first by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            Text(
                when (step) {
                    0 -> "Enter current PIN"
                    1 -> "New PIN"
                    else -> "Confirm new PIN"
                },
                style = EscType.title,
                color = c.ink
            )
            Spacer(Modifier.height(20.dp))
            if (step == 0) {
                VerifyPinPad(lockout = lockout, verify = { repository.checkMasterPin(it) }, onSuccess = { step = 1 })
            } else {
                PinPad(
                    pin = pin,
                    onPinChange = { pin = it; error = null },
                    onSubmit = { entered ->
                        if (step == 1) {
                            first = entered
                            pin = ""
                            step = 2
                        } else if (entered == first) {
                            repository.setMasterPin(entered)
                            onChanged()
                        } else {
                            error = "PINs don't match. Start again."
                            pin = ""
                            first = ""
                            step = 1
                        }
                    },
                    message = error ?: if (step == 1) "4 to 8 digits" else null,
                    isError = error != null
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
