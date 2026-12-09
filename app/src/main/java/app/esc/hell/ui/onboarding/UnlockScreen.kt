package app.esc.hell.ui.onboarding

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton

private const val PROMPT_TITLE = "Unlock esc"
private const val PROMPT_SUBTITLE = "Use your fingerprint, face or screen lock"

/**
 * Asks for the phone's own unlock (biometric or screen lock) before esc opens. The prompt starts
 * by itself on resume; after a cancel it waits for the Unlock button until esc leaves the screen.
 */
@Composable
fun UnlockScreen(onUnlocked: () -> Unit) {
    val c = EscTheme.colors
    val context = LocalContext.current
    // The system prompt can stop this activity (the screen-lock page is its own activity), so
    // ON_STOP while a prompt is open is ours, not the user leaving.
    val inFlight = remember { mutableStateOf(false) }
    var userCancelled by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val cancel = remember { mutableStateOf<CancellationSignal?>(null) }

    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        inFlight.value = false
        if (result.resultCode == Activity.RESULT_OK) onUnlocked() else userCancelled = true
    }

    fun prompt() {
        if (inFlight.value) return
        message = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val signal = CancellationSignal()
            cancel.value = signal
            inFlight.value = true
            val started = showBiometricPrompt(
                context = context,
                signal = signal,
                onSuccess = {
                    inFlight.value = false
                    onUnlocked()
                },
                onError = { msg ->
                    inFlight.value = false
                    userCancelled = true
                    message = msg
                }
            )
            if (!started) {
                inFlight.value = false
                onUnlocked() // No usable lock screen any more: nothing to ask for.
            }
        } else {
            val km = context.getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val intent = km?.createConfirmDeviceCredentialIntent(PROMPT_TITLE, PROMPT_SUBTITLE)
            if (intent == null) {
                onUnlocked()
                return
            }
            inFlight.value = true
            try {
                legacyLauncher.launch(intent)
            } catch (_: Exception) {
                inFlight.value = false
                onUnlocked()
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!userCancelled) prompt()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (!inFlight.value) userCancelled = false
    }
    DisposableEffect(Unit) {
        onDispose { cancel.value?.cancel() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(0.6f))
        Wordmark(size = 56)
        Spacer(Modifier.height(16.dp))
        Text(
            message ?: "esc is locked",
            style = EscType.body,
            color = c.inkMuted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.weight(1f))
        PrimaryButton(
            "Unlock",
            onClick = { prompt() },
            modifier = Modifier.fillMaxWidth(),
            icon = EscIcons.Lock
        )
    }
}

/** Framework BiometricPrompt with screen-lock fallback. Returns false when it couldn't start. */
@RequiresApi(Build.VERSION_CODES.R)
private fun showBiometricPrompt(
    context: Context,
    signal: CancellationSignal,
    onSuccess: () -> Unit,
    onError: (String?) -> Unit
): Boolean = try {
    val prompt = BiometricPrompt.Builder(context)
        .setTitle(PROMPT_TITLE)
        .setSubtitle(PROMPT_SUBTITLE)
        .setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        .build()
    prompt.authenticate(signal, context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onSuccess()

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
            val quiet = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
            onError(if (quiet) null else errString?.toString())
        }
    })
    true
} catch (_: Exception) {
    false
}
