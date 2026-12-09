package app.esc.hell.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.esc.hell.model.PinLockout
import kotlinx.coroutines.delay

/** Ticking "remaining" while a friend-code lockout is active. */
@Composable
fun rememberLockoutRemaining(lockout: PinLockout): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lockout.lockedUntilEpochMs) {
        while (lockout.remainingMs(System.currentTimeMillis()) > 0) {
            now = System.currentTimeMillis()
            delay(250)
        }
        now = System.currentTimeMillis()
    }
    return lockout.remainingMs(now)
}

fun lockoutMessage(remainingMs: Long): String {
    val secs = (remainingMs + 999) / 1000
    return if (secs >= 60) "Too many tries. Wait ${secs / 60}m ${secs % 60}s." else "Too many tries. Wait ${secs}s."
}
