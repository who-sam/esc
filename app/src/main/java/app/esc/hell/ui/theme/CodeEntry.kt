package app.esc.hell.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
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

/**
 * Shows a code typed as plain characters in hyphenated groups ("ABCDE-FGHIJ"), without putting the
 * hyphens into the value. Pair with a filter that keeps only code characters, for example
 * `SecurityUtils.normalizeFriendCode`, so pasted hyphens and spaces disappear.
 */
class CodeGroupingTransformation(private val groupSize: Int = 5) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val out = buildString {
            raw.forEachIndexed { i, ch ->
                if (i > 0 && i % groupSize == 0) append('-')
                append(ch)
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + if (offset <= 0) 0 else (offset - 1) / groupSize
            override fun transformedToOriginal(offset: Int): Int =
                (offset - offset / (groupSize + 1)).coerceIn(0, raw.length)
        }
        return TransformedText(AnnotatedString(out), mapping)
    }
}
