package app.esc.hell.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.protection.HowEscProtectsSheet
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.IconAction
import app.esc.hell.ui.theme.SectionLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Settings (S2-7), reached from the top-bar icon: Privacy, Reminders, Appearance, This app
 * (updates and uninstall protection) and About. Guard and health rows live on the Protection tab.
 *
 * Draws its own top bar with a Back action and handles the system back gesture through [onBack].
 * Contract fixed by the shell (S2-1).
 */
@Composable
fun SettingsScreen(
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    onBack: () -> Unit
) {
    val c = EscTheme.colors
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val messenger = remember(snackbarHost, scope) { SettingsMessenger(snackbarHost, scope) }
    var sheet by rememberSaveable { mutableStateOf(SettingsSheet.NONE) }

    BackHandler(onBack = onBack)

    Box(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    ) {
        Column(Modifier.fillMaxSize()) {
            SettingsTopBar(onBack)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = EscSpacing.screen)
                    .padding(top = EscSpacing.s, bottom = EscSpacing.xxl)
            ) {
                SettingsGroup("Privacy") {
                    PrivacySection(repo, state, health, messenger)
                }
                SettingsGroup("Reminders") {
                    RemindersSection(repo, state.reminders, health, messenger)
                }
                SettingsGroup("Faith") {
                    FaithSection(repo, state.islamicReminders)
                }
                SettingsGroup("Home-screen widgets") {
                    WidgetsSection(state.islamicReminders, messenger)
                }
                SettingsGroup("Appearance", contentPadding = PaddingValues(EscSpacing.l)) {
                    AppearanceSection(repo, state.themePreference)
                }
                SettingsGroup("This app") {
                    AppSection(
                        repo = repo,
                        state = state,
                        health = health,
                        messenger = messenger,
                        onOpenUpdate = { sheet = SettingsSheet.UPDATE }
                    )
                }
                SettingsGroup("About") {
                    AboutSection(onOpenHowItWorks = { sheet = SettingsSheet.ABOUT })
                }
                VersionFooter()
            }
        }

        SnackbarHost(
            hostState = snackbarHost,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(EscSpacing.l)
                .widthIn(max = 560.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = EscShapes.medium,
                containerColor = c.invertedBg,
                contentColor = c.invertedText,
                actionColor = c.invertedText,
                dismissActionContentColor = c.invertedText
            )
        }
    }

    when (sheet) {
        SettingsSheet.UPDATE -> UpdateSheet(repo, state, onDismiss = { sheet = SettingsSheet.NONE })
        SettingsSheet.ABOUT -> HowEscProtectsSheet(state.protection, health.health, repo.nowMs(), onDismiss = { sheet = SettingsSheet.NONE })
        SettingsSheet.NONE -> Unit
    }
}

/** Which sheet Settings shows. Saved, so it survives rotation and process death. */
internal enum class SettingsSheet { NONE, UPDATE, ABOUT }

/**
 * Short confirmations and explanations, shown in a snackbar at the bottom so they are seen wherever
 * the page is scrolled. A new message replaces the one showing.
 */
@Stable
internal class SettingsMessenger(
    private val host: SnackbarHostState,
    private val scope: CoroutineScope
) {
    fun show(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            val result = host.showSnackbar(
                message = text,
                actionLabel = actionLabel,
                withDismissAction = false,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }
}

@Composable
private fun SettingsTopBar(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = EscSpacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconAction(EscIcons.Back, "Back", onClick = onBack)
        Spacer(Modifier.width(EscSpacing.xs))
        Text(
            "Settings",
            style = EscType.title,
            color = EscTheme.colors.ink,
            modifier = Modifier.semantics { heading() }
        )
    }
}

/** A section: a small-caps heading over one card. */
@Composable
private fun SettingsGroup(
    title: String,
    contentPadding: PaddingValues = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs),
    content: @Composable () -> Unit
) {
    Column(Modifier.padding(top = EscSpacing.l), verticalArrangement = Arrangement.spacedBy(EscSpacing.s)) {
        SectionLabel(title, Modifier.padding(start = EscSpacing.xs))
        EscCard(contentPadding = contentPadding) { content() }
    }
    Spacer(Modifier.height(EscSpacing.xs))
}
