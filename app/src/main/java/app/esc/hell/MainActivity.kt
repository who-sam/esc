package app.esc.hell

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.esc.hell.core.platform.escRepository
import app.esc.hell.model.ThemePreference
import app.esc.hell.ui.shell.EscShell
import app.esc.hell.ui.shell.LaunchRequest
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.escColorsFor
import app.esc.hell.ui.theme.isEscDark
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * esc's only activity. Opens on the urge helper, today's check-in or the Protection tab when the
 * launching intent asks for it (see [LaunchRequest]; system surfaces build those intents with
 * `core.surface.EscLaunch`).
 */
class MainActivity : ComponentActivity() {
    /** A request from the launching intent, waiting for the shell to apply it. */
    private val launchRequest = MutableStateFlow<LaunchRequest?>(null)

    /** The palette the window and system bars were last set up for; null before the first time. */
    private var windowDark: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = escRepository()

        // Set the window background and bar icons for the saved theme before the first frame, so a
        // light/dark choice that differs from the system's doesn't flash the wrong colour.
        applyWindowTheme(isDarkFor(repository.state.value.themePreference))

        // A restored activity already applied its request; don't apply it a second time.
        if (savedInstanceState == null) launchRequest.value = LaunchRequest.from(intent)

        setContent {
            val state by repository.state.collectAsStateWithLifecycle()
            val request by launchRequest.collectAsStateWithLifecycle()
            val dark = isEscDark(state.themePreference)
            SideEffect { applyWindowTheme(dark) }

            EscTheme(themePreference = state.themePreference) {
                EscShell(
                    repo = repository,
                    state = state,
                    launchRequest = request,
                    onLaunchRequestHandled = { launchRequest.value = null },
                    isChangingConfigurations = { isChangingConfigurations },
                    onExitApp = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        LaunchRequest.from(intent)?.let { launchRequest.value = it }
    }

    /** Same rule as [isEscDark], readable before composition. */
    private fun isDarkFor(pref: ThemePreference): Boolean = when (pref) {
        ThemePreference.PAPER_LIGHT -> false
        ThemePreference.BRUTALIST_DARK -> true
        ThemePreference.SYSTEM ->
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /** Edge-to-edge with bar icons and window background for [dark]. Does nothing if unchanged. */
    private fun applyWindowTheme(dark: Boolean) {
        if (windowDark == dark) return
        windowDark = dark
        val style = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        window.setBackgroundDrawable(ColorDrawable(escColorsFor(dark).background.toArgb()))
    }
}
