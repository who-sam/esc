package app.esc.hell.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.model.InstalledAppItem
import app.esc.hell.model.StrictnessMode
import app.esc.hell.ui.theme.AppIcon
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.EscChip
import app.esc.hell.ui.theme.EscSwitch
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.ScreenHeader
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import kotlinx.coroutines.delay

private enum class AppFilter(val label: String) { ALL("All"), LOCKED("Locked"), OPEN("Not locked") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsTabScreen(
    repository: EscRepository,
    state: EscUiState,
    installedApps: List<InstalledAppItem>,
    isLoading: Boolean
) {
    val c = EscTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppFilter.ALL) }
    var warning by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<InstalledAppItem?>(null) }

    LaunchedEffect(warning) {
        if (warning != null) {
            delay(3500)
            warning = null
        }
    }

    // Sort once per list load so rows don't jump around while toggling.
    val ordered = remember(installedApps) {
        val locked = state.appLockRules.keys
        installedApps.sortedWith(compareByDescending<InstalledAppItem> { it.packageName in locked }.thenBy { it.label.lowercase() })
    }
    val shown = remember(ordered, query, filter, state.appLockRules) {
        ordered.filterByQuery(query).filter {
            val locked = it.packageName in state.appLockRules
            when (filter) {
                AppFilter.ALL -> true
                AppFilter.LOCKED -> locked
                AppFilter.OPEN -> !locked
            }
        }
    }

    fun toggle(app: InstalledAppItem) {
        val ok = repository.toggleAppLock(app.packageName, defaultMode = StrictnessMode.FRICTION)
        if (!ok) warning = "${app.label} is in a Strict lock right now. It can be unlocked when that ends."
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(8.dp))
            ScreenHeader(
                title = "Apps",
                subtitle = "${state.appLockRules.size} locked · tap a locked app to change how it opens"
            )
            Spacer(Modifier.height(16.dp))
            SearchField(query, { query = it }, "Search apps")
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppFilter.entries.forEach { f -> EscChip(f.label, selected = filter == f, onClick = { filter = f }) }
                Spacer(Modifier.weight(1f))
            }
            warning?.let {
                Spacer(Modifier.height(12.dp))
                Banner(it)
            }
            Spacer(Modifier.height(8.dp))
        }

        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Loading apps…", style = EscType.body, color = c.inkMuted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)
            ) {
                if (shown.isEmpty()) {
                    item {
                        Text(
                            if (filter == AppFilter.LOCKED) "No locked apps yet. Flip the switch next to an app to lock it." else "No apps match.",
                            style = EscType.body,
                            color = c.inkMuted,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                items(shown, key = { it.packageName }) { app ->
                    val rule = state.appLockRules[app.packageName]
                    val locked = rule != null
                    val strictNow = locked && repository.isPackageStrictLockedNow(app.packageName)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { if (locked) editing = app else toggle(app) }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(app.icon, app.label, size = 44.dp, grayscale = !locked)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = EscType.titleSmall, color = c.ink, maxLines = 1)
                            Text(
                                text = when {
                                    strictNow -> "Strict lock active"
                                    rule != null -> "Locked · ${rule.strictness.title}"
                                    else -> "Not locked"
                                },
                                style = EscType.bodySmall,
                                color = if (strictNow) c.alert else c.inkMuted
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        EscSwitch(checked = locked, enabled = !strictNow, onCheckedChange = { toggle(app) })
                    }
                }
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Show system apps", style = EscType.titleSmall, color = c.ink)
                            Text("Include apps without a launcher icon", style = EscType.bodySmall, color = c.inkMuted)
                        }
                        EscSwitch(checked = state.showSystemApps, onCheckedChange = { repository.setShowSystemApps(it) })
                    }
                }
            }
        }
    }

    editing?.let { app ->
        val rule = state.appLockRules[app.packageName]
        LaunchedEffect(rule == null) { if (rule == null) editing = null }
        if (rule != null) {
            val strictNow = repository.isPackageStrictLockedNow(app.packageName)
            ModalBottomSheet(
                onDismissRequest = { editing = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = c.background
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app.icon, app.label, size = 48.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(app.label, style = EscType.title, color = c.ink)
                            Text("Always locked", style = EscType.bodySmall, color = c.inkMuted)
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    SectionLabel("Opens with")
                    Spacer(Modifier.height(10.dp))
                    SegmentedControl(
                        options = StrictnessMode.perAppModes,
                        selected = rule.strictness,
                        onSelect = { repository.setAppLockStrictness(app.packageName, it) },
                        label = { it.title }
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(rule.strictness.description, style = EscType.bodySmall, color = c.inkMuted)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Strict is only for sessions and schedules, so an app can never be locked forever.",
                        style = EscType.bodySmall,
                        color = c.inkFaint
                    )
                    Spacer(Modifier.height(24.dp))
                    SecondaryButton(
                        text = if (strictNow) "In a Strict lock right now" else "Unlock ${app.label}",
                        enabled = !strictNow,
                        onClick = {
                            toggle(app)
                            editing = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Done", onClick = { editing = null }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}
