package app.esc.hell.ui.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/** Spacing scale. Use these instead of typing dp values by hand. */
object EscSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Horizontal padding of a full screen. */
    val screen = 24.dp

    /** Inner padding of an [EscCard]. */
    val card = 20.dp

    /** Minimum size of anything that can be tapped. */
    val touchTarget = 48.dp
}

/** Corner shapes. small: chips, fields. medium: banners, tiles. large: cards and sheets. */
object EscShapes {
    val extraSmall = RoundedCornerShape(8.dp)
    val small = RoundedCornerShape(12.dp)
    val medium = RoundedCornerShape(18.dp)
    val large = RoundedCornerShape(24.dp)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val pill = CircleShape

    /** The same scale wired into Material, so stock dialogs, menus and sheets match. */
    val material = Shapes(
        extraSmall = extraSmall,
        small = small,
        medium = medium,
        large = large,
        extraLarge = RoundedCornerShape(28.dp)
    )
}

/**
 * Motion. Durations already follow the system animator duration scale, because Compose's frame
 * clock applies it. [LocalReducedMotion] is true when the user turned animations off; components
 * then skip looping and decorative motion and show a static state instead.
 */
object EscMotion {
    const val STANDARD_MS = 220
    const val EMPHASIZED_MS = 350
    const val SLOW_MS = 900

    val standardEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val emphasizedEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    fun <T> standard(): TweenSpec<T> = tween(STANDARD_MS, easing = standardEasing)
    fun <T> emphasized(): TweenSpec<T> = tween(EMPHASIZED_MS, easing = emphasizedEasing)

    /** [standard], or an instant change when motion is reduced. */
    @Composable
    @ReadOnlyComposable
    fun <T> standardOrSnap(): FiniteAnimationSpec<T> = if (LocalReducedMotion.current) snap() else standard()

    /** [emphasized], or an instant change when motion is reduced. */
    @Composable
    @ReadOnlyComposable
    fun <T> emphasizedOrSnap(): FiniteAnimationSpec<T> = if (LocalReducedMotion.current) snap() else emphasized()

    /** True when the user asked for less motion. */
    val reduced: Boolean
        @Composable @ReadOnlyComposable get() = LocalReducedMotion.current
}

/** True when animations are switched off on this phone ("Remove animations" or scale 0). */
val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * Reads the system animator duration scale and follows changes while on screen. A scale of 0
 * means the user removed animations.
 */
@Composable
fun rememberSystemReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun read(): Boolean =
        runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)

    var reduced by remember(resolver) { mutableStateOf(read()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = read()
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        }.isSuccess
        onDispose { if (registered) resolver.unregisterContentObserver(observer) }
    }
    return reduced
}

/**
 * Returns [this] style with its rendered size held at no more than [maxScale] times its base size.
 * Use only for very large display numbers that would overflow at big font sizes; body text
 * must always scale freely.
 *
 * The cap is in rendered pixels, not sp: Android scales large text non-linearly (API 34+), so a
 * big number may already grow by less than [maxScale]. Then it is left alone, and it never comes
 * out smaller than at the default font size.
 */
@Composable
@ReadOnlyComposable
fun TextStyle.withFontScaleCap(maxScale: Float = 1.3f): TextStyle {
    val density = LocalDensity.current
    if (density.fontScale <= maxScale) return this
    val size = density.capSp(fontSize, maxScale)
    if (size == fontSize) return this
    val factor = size.value / fontSize.value
    return copy(
        fontSize = size,
        lineHeight = density.capSp(lineHeight, maxScale),
        letterSpacing = if (letterSpacing.isSp) letterSpacing * factor else letterSpacing
    )
}

/** [size] (sp) such that it renders at no more than [maxScale] × its 1x size in dp; non-sp sizes pass through. */
internal fun Density.capSp(size: TextUnit, maxScale: Float): TextUnit {
    if (!size.isSp) return size
    val renderedDp = size.toDp().value
    val maxDp = size.value * maxScale
    return if (renderedDp <= maxDp) size else maxDp.dp.toSp()
}
