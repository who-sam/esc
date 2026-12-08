package app.esc.hell.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.esc.hell.core.platform.openAccessibilitySettings
import app.esc.hell.data.EscRepository
import app.esc.hell.data.InstalledAppsProvider
import app.esc.hell.model.EscUiState
import app.esc.hell.model.InstalledAppItem
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.IconAction

enum class EscTab(val label: String, val icon: ImageVector) {
    PROTECT("Protect", EscIcons.Shield),
    FOCUS("Focus", EscIcons.Focus),
    APPS("Apps", EscIcons.Apps),
    SCHEDULES("Schedules", EscIcons.Schedule),
    STATS("Insights", EscIcons.Insights)
}

@Composable
fun EscShellScreen(
    repository: EscRepository,
    state: EscUiState,
    isAccessibilityEnabled: Boolean,
    resumeTick: Int,
    onOpenUrge: () -> Unit
) {
    val c = EscTheme.colors
    val context = LocalContext.current

    var tab by rememberSaveable { mutableStateOf(EscTab.PROTECT) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var isLoadingApps by remember { mutableStateOf(true) }

    LaunchedEffect(state.showSystemApps) {
        isLoadingApps = installedApps.isEmpty()
        installedApps = InstalledAppsProvider.loadInstalledApps(context, includeSystemApps = state.showSystemApps)
        isLoadingApps = false
    }

    BackHandler(enabled = showSettings) { showSettings = false }
    BackHandler(enabled = !showSettings && tab != EscTab.PROTECT) { tab = EscTab.PROTECT }

    val openGuard = {
        repository.beginSystemSettingsVisit()
        context.openAccessibilitySettings()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
    ) {
        if (showSettings) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction(EscIcons.Back, "Back", onClick = { showSettings = false })
                Spacer(Modifier.width(4.dp))
                Text("Settings", style = EscType.title, color = c.ink)
            }
            Box(Modifier.weight(1f)) {
                SettingsTabScreen(
                    repository = repository,
                    state = state,
                    isAccessibilityEnabled = isAccessibilityEnabled,
                    resumeTick = resumeTick
                )
            }
        } else {
            MainTabs(
                repository = repository,
                state = state,
                tab = tab,
                onTab = { tab = it },
                installedApps = installedApps,
                isLoadingApps = isLoadingApps,
                isAccessibilityEnabled = isAccessibilityEnabled,
                resumeTick = resumeTick,
                openGuard = openGuard,
                openSettings = { showSettings = true },
                onOpenUrge = onOpenUrge
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.MainTabs(
    repository: EscRepository,
    state: EscUiState,
    tab: EscTab,
    onTab: (EscTab) -> Unit,
    installedApps: List<InstalledAppItem>,
    isLoadingApps: Boolean,
    isAccessibilityEnabled: Boolean,
    resumeTick: Int,
    openGuard: () -> Unit,
    openSettings: () -> Unit,
    onOpenUrge: () -> Unit
) {
    val c = EscTheme.colors
    run {
        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("esc", style = EscType.headline, color = c.ink)
            Spacer(Modifier.weight(1f))
            GuardPill(enabled = isAccessibilityEnabled, onClick = { if (!isAccessibilityEnabled) openGuard() else openSettings() })
            IconAction(EscIcons.Settings, "Settings", onClick = openSettings)
        }

        Box(Modifier.weight(1f)) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "tabs"
            ) { t ->
                when (t) {
                    EscTab.PROTECT -> ProtectTabScreen(
                        repository = repository,
                        state = state,
                        isAccessibilityEnabled = isAccessibilityEnabled,
                        resumeTick = resumeTick,
                        onOpenGuard = openGuard,
                        onOpenUrge = onOpenUrge
                    )

                    EscTab.FOCUS -> FocusTabScreen(
                        repository = repository,
                        state = state,
                        installedApps = installedApps,
                        isAccessibilityEnabled = isAccessibilityEnabled,
                        onEnableGuard = openGuard,
                        onJumpToApps = { onTab(EscTab.APPS) }
                    )

                    EscTab.APPS -> AppsTabScreen(
                        repository = repository,
                        state = state,
                        installedApps = installedApps,
                        isLoading = isLoadingApps
                    )

                    EscTab.SCHEDULES -> SchedulesTabScreen(
                        repository = repository,
                        state = state,
                        installedApps = installedApps
                    )

                    EscTab.STATS -> StatsTabScreen(state = state)
                }
            }
        }

        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.background)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            EscTab.entries.forEach { t ->
                NavItem(tab = t, selected = t == tab, onClick = { onTab(t) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun NavItem(tab: EscTab, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Column(
        modifier = modifier
            .clip(CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (selected) c.invertedBg else c.background)
                .padding(horizontal = 16.dp, vertical = 5.dp)
        ) {
            Icon(
                tab.icon,
                contentDescription = tab.label,
                tint = if (selected) c.invertedText else c.inkMuted,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(tab.label, style = EscType.bodySmall.copy(fontSize = EscType.label.fontSize), color = if (selected) c.ink else c.inkMuted)
    }
}

@Composable
private fun GuardPill(enabled: Boolean, onClick: () -> Unit) {
    val c = EscTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (enabled) c.surfaceSunken else c.alertContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (enabled) c.ink else c.alert)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (enabled) "GUARD ON" else "GUARD OFF",
            style = EscType.label,
            color = if (enabled) c.ink else c.alert
        )
    }
}
