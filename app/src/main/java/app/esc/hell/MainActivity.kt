package app.esc.hell

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.platform.isAccessibilityServiceEnabled
import app.esc.hell.ui.onboarding.OnboardingScreen
import app.esc.hell.ui.onboarding.PinGateScreen
import app.esc.hell.ui.screens.EscShellScreen
import app.esc.hell.ui.screens.UrgeScreen
import kotlinx.coroutines.flow.MutableStateFlow
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.isEscDark

class MainActivity : ComponentActivity() {
    /** Set when esc's block notice asked for the urge helper (shown without the PIN gate). */
    private val urgeRequested = MutableStateFlow(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_URGE, false)) urgeRequested.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = escRepository()
        if (savedInstanceState == null && intent?.getBooleanExtra(EXTRA_OPEN_URGE, false) == true) urgeRequested.value = true

        setContent {
            val state by repository.state.collectAsState()
            val lockout by repository.pinLockout.collectAsState()
            var isUnlocked by rememberSaveable { mutableStateOf(false) }
            var accessibilityEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled()) }
            var resumeTick by remember { mutableStateOf(0) }
            val urgeOpen by urgeRequested.collectAsState()

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                repository.checkAndCompleteExpiredSession()
                accessibilityEnabled = isAccessibilityServiceEnabled()
                resumeTick++
            }

            LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
                if (repository.state.value.isPinConfigured &&
                    System.currentTimeMillis() > repository.skipNextPinGateUntilMs
                ) {
                    isUnlocked = false
                }
            }

            val dark = isEscDark(state.themePreference)
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            EscTheme(themePreference = state.themePreference) {
                val bg = EscTheme.colors.background
                LaunchedEffect(bg) { window.decorView.setBackgroundColor(bg.toArgb()) }

                val screen = when {
                    urgeOpen -> Screen.URGE
                    !state.onboardingDone -> Screen.ONBOARDING
                    state.isPinConfigured && !isUnlocked -> Screen.GATE
                    else -> Screen.MAIN
                }

                Box(
                    Modifier
                        .fillMaxSize()
                        .background(bg)
                ) {
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "root"
                    ) { target ->
                        when (target) {
                            Screen.ONBOARDING -> OnboardingScreen(
                                repository = repository,
                                isPinConfigured = state.isPinConfigured,
                                isAccessibilityEnabled = accessibilityEnabled,
                                resumeTick = resumeTick,
                                onFinished = {
                                    isUnlocked = true
                                    repository.setOnboardingDone()
                                }
                            )

                            Screen.GATE -> PinGateScreen(
                                repository = repository,
                                lockout = lockout,
                                onUnlocked = { isUnlocked = true }
                            )

                            Screen.MAIN -> EscShellScreen(
                                repository = repository,
                                state = state,
                                isAccessibilityEnabled = accessibilityEnabled,
                                resumeTick = resumeTick,
                                onOpenUrge = { urgeRequested.value = true }
                            )

                            Screen.URGE -> UrgeScreen(
                                whyNote = state.protection.whyNote,
                                onPassed = { repository.recordUrgeResisted() },
                                onClose = { urgeRequested.value = false }
                            )
                        }
                    }
                }
            }
        }
    }

    private enum class Screen { URGE, ONBOARDING, GATE, MAIN }

    companion object {
        const val EXTRA_OPEN_URGE = "open_urge"
    }
}
