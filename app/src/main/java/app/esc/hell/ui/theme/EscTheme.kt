package app.esc.hell.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import app.esc.hell.model.ThemePreference

/**
 * esc's colour roles. The look is monochrome paper and ink; colour is spent sparingly:
 * - [growth] / [growthMuted]: rewards only (growth art, milestones, progress ring, calendar, charts).
 * - [attention] / [attentionContainer]: something needs a look but nothing is broken.
 * - [alert] / [alertContainer]: protection is off or a step failed.
 *
 * Text contrast: [ink] and [inkMuted] are at least 4.5:1 on [background], [surface] and
 * [surfaceSunken] in both palettes. [inkFaint] is below that: use it only for decoration and
 * disabled states, never for text someone needs to read. [growth], [attention] and [alert] are
 * also 4.5:1 or better on the surfaces and on their own containers.
 *
 * State is never shown by colour alone: pair these with an icon and a word (see [StatusTone]).
 */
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
    val isDark: Boolean,
    val growth: Color,
    val growthMuted: Color,
    val onGrowth: Color,
    val attention: Color,
    val attentionContainer: Color,
    val onAttention: Color,
    val scrim: Color
) {
    /** A healthy state stays in ink: calm, not celebratory. */
    val ok: Color get() = ink
}

val PaperColors = EscColors(
    background = Color(0xFFEDEEE8),
    surface = Color(0xFFF7F7F3),
    surfaceSunken = Color(0xFFE3E4DD),
    ink = Color(0xFF151614),
    inkMuted = Color(0xFF5E6159),
    inkFaint = Color(0xFF9B9E95),
    hairline = Color(0xFFD3D5CD),
    strongLine = Color(0xFF151614),
    invertedBg = Color(0xFF151614),
    invertedText = Color(0xFFF4F4EF),
    alert = Color(0xFFB3261E),
    alertContainer = Color(0xFFF6DEDA),
    onAlert = Color(0xFFFFFFFF),
    isDark = false,
    growth = Color(0xFF4A6B22),
    growthMuted = Color(0xFFDFE5C8),
    onGrowth = Color(0xFFFFFFFF),
    attention = Color(0xFF8A5300),
    attentionContainer = Color(0xFFF3E3C3),
    onAttention = Color(0xFFFFFFFF),
    scrim = Color(0x66151614)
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
    isDark = true,
    growth = Color(0xFFB5CC78),
    growthMuted = Color(0xFF262D18),
    onGrowth = Color(0xFF151A0B),
    attention = Color(0xFFE6B35C),
    attentionContainer = Color(0xFF33270F),
    onAttention = Color(0xFF1F1606),
    scrim = Color(0x99000000)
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

    /** The big day count on Home. Pair with [withFontScaleCap] so it never overflows. */
    val hero = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Light, fontSize = 88.sp, lineHeight = 92.sp, letterSpacing = (-4).sp)

    /** Slightly larger mono label for pills and step counters. */
    val labelLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 1.2.sp)

    /** Text the user typed (why-notes, reasons, words): follows the direction of its own script. */
    val userText = body.copy(textDirection = TextDirection.Content)

    /** The full Material scale built from the styles above, so stock components match. */
    val material = Typography(
        displayLarge = hero.copy(fontFamily = FontFamily.SansSerif, letterSpacing = (-2).sp),
        displayMedium = display.copy(fontSize = 52.sp, lineHeight = 58.sp),
        displaySmall = display,
        headlineLarge = headline.copy(fontSize = 32.sp, lineHeight = 38.sp),
        headlineMedium = headline,
        headlineSmall = headline.copy(fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge = title.copy(fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = titleSmall,
        titleSmall = titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = body,
        bodyMedium = bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = bodySmall,
        labelLarge = button,
        labelMedium = labelLarge,
        labelSmall = label
    )
}

object EscTheme {
    val colors: EscColors
        @Composable @ReadOnlyComposable get() = LocalEscColors.current
}

@Composable
fun isEscDark(pref: ThemePreference): Boolean = when (pref) {
    ThemePreference.PAPER_LIGHT -> false
    ThemePreference.BRUTALIST_DARK -> true
    ThemePreference.SYSTEM -> isSystemInDarkTheme()
}

/** The palette for a preference, for code outside composition (window background, overlays). */
fun escColorsFor(dark: Boolean): EscColors = if (dark) InkColors else PaperColors

@Composable
fun EscTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val c = escColorsFor(isEscDark(themePreference))

    val scheme = (if (c.isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.ink,
        onPrimary = c.invertedText,
        primaryContainer = c.surfaceSunken,
        onPrimaryContainer = c.ink,
        inversePrimary = c.invertedText,
        secondary = c.ink,
        onSecondary = c.invertedText,
        secondaryContainer = c.surfaceSunken,
        onSecondaryContainer = c.ink,
        tertiary = c.growth,
        onTertiary = c.onGrowth,
        tertiaryContainer = c.growthMuted,
        onTertiaryContainer = c.ink,
        background = c.background,
        onBackground = c.ink,
        surface = c.surface,
        onSurface = c.ink,
        surfaceVariant = c.surfaceSunken,
        onSurfaceVariant = c.inkMuted,
        surfaceTint = c.surface,
        inverseSurface = c.invertedBg,
        inverseOnSurface = c.invertedText,
        surfaceBright = c.surface,
        surfaceDim = c.background,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface,
        surfaceContainerHighest = c.surfaceSunken,
        surfaceContainerLow = c.surface,
        surfaceContainerLowest = c.background,
        outline = c.inkMuted,
        outlineVariant = c.hairline,
        error = c.alert,
        onError = c.onAlert,
        errorContainer = c.alertContainer,
        onErrorContainer = c.ink,
        scrim = c.scrim
    )

    val reducedMotion = rememberSystemReducedMotion()

    // esc's UI is English-only for now; keep it left-to-right on RTL phones so keypads and dials
    // don't mirror. Components still use start/end so the switch to full RTL is a one-line change.
    // Text the user types (why-note, custom words) follows its own direction via EscType.userText.
    CompositionLocalProvider(
        LocalEscColors provides c,
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalReducedMotion provides reducedMotion
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = EscType.material,
            shapes = EscShapes.material,
            content = content
        )
    }
}
