package app.esc.hell.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.esc.hell.model.ThemePreference

@Immutable
data class EscColors(
    val background: Color,
    val surface: Color,
    val surfaceSunken: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val hairline: Color,
    val strongLine: Color,
    val invertedBg: Color,
    val invertedText: Color,
    val alert: Color,
    val alertContainer: Color,
    val onAlert: Color,
    val isDark: Boolean
)

val PaperColors = EscColors(
    background = Color(0xFFEDEEE8),
    surface = Color(0xFFF7F7F3),
    surfaceSunken = Color(0xFFE3E4DD),
    ink = Color(0xFF151614),
    inkMuted = Color(0xFF62655D),
    inkFaint = Color(0xFF9B9E95),
    hairline = Color(0xFFD3D5CD),
    strongLine = Color(0xFF151614),
    invertedBg = Color(0xFF151614),
    invertedText = Color(0xFFF4F4EF),
    alert = Color(0xFFB3261E),
    alertContainer = Color(0xFFF6DEDA),
    onAlert = Color(0xFFFFFFFF),
    isDark = false
)

val InkColors = EscColors(
    background = Color(0xFF0D0E0D),
    surface = Color(0xFF171816),
    surfaceSunken = Color(0xFF20221F),
    ink = Color(0xFFEDEEE8),
    inkMuted = Color(0xFF9EA198),
    inkFaint = Color(0xFF62655D),
    hairline = Color(0xFF2B2D29),
    strongLine = Color(0xFFEDEEE8),
    invertedBg = Color(0xFFEDEEE8),
    invertedText = Color(0xFF0D0E0D),
    alert = Color(0xFFF2766C),
    alertContainer = Color(0xFF3A1A17),
    onAlert = Color(0xFF1A0A08),
    isDark = true
)

val LocalEscColors = staticCompositionLocalOf { PaperColors }

/** Type scale: sans for reading, monospace for numbers and small caps labels. */
object EscType {
    val display = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Light, fontSize = 44.sp, lineHeight = 50.sp, letterSpacing = (-1).sp)
    val headline = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp)
    val title = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 24.sp)
    val titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp)
    val body = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp)
    val bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val label = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.4.sp)
    val button = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp)
    val numberLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-1.5).sp)
    val number = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.5).sp)
}

object EscTheme {
    val colors: EscColors
        @Composable get() = LocalEscColors.current
}

@Composable
fun isEscDark(pref: ThemePreference): Boolean = when (pref) {
    ThemePreference.PAPER_LIGHT -> false
    ThemePreference.BRUTALIST_DARK -> true
    ThemePreference.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun EscTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = isEscDark(themePreference)
    val c = if (dark) InkColors else PaperColors

    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.ink,
        onPrimary = c.invertedText,
        primaryContainer = c.surfaceSunken,
        onPrimaryContainer = c.ink,
        secondary = c.ink,
        onSecondary = c.invertedText,
        tertiary = c.ink,
        background = c.background,
        onBackground = c.ink,
        surface = c.surface,
        onSurface = c.ink,
        surfaceVariant = c.surfaceSunken,
        onSurfaceVariant = c.inkMuted,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface,
        surfaceContainerHighest = c.surfaceSunken,
        surfaceContainerLow = c.surface,
        surfaceContainerLowest = c.background,
        outline = c.hairline,
        outlineVariant = c.hairline,
        error = c.alert,
        onError = c.onAlert
    )

    // esc's UI is English-only; keep it left-to-right on RTL phones so keypads and dials don't mirror.
    // Arabic text the user types (why-note, custom words) still renders right-to-left inside its own field.
    CompositionLocalProvider(LocalEscColors provides c, LocalLayoutDirection provides LayoutDirection.Ltr) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(
                bodyLarge = EscType.body,
                bodyMedium = EscType.bodySmall,
                titleMedium = EscType.titleSmall,
                labelLarge = EscType.button
            ),
            content = content
        )
    }
}
