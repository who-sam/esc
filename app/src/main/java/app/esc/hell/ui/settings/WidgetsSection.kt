package app.esc.hell.ui.settings

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.esc.hell.core.surface.ActionsWidget
import app.esc.hell.core.surface.DhikrWidget
import app.esc.hell.core.surface.EscWidgetProvider
import app.esc.hell.core.surface.ShieldWidget
import app.esc.hell.core.surface.VerseWidget
import app.esc.hell.core.surface.WeekWidget
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.ListRow

/** One of esc's home-screen widgets, as offered in Settings. */
internal data class WidgetOffer(val title: String, val subtitle: String, val provider: Class<out AppWidgetProvider>, val faith: Boolean = false)

internal val WIDGET_OFFERS = listOf(
    WidgetOffer("Streak", "Your streak and urge help. Tap the number for your best and next milestone.", EscWidgetProvider::class.java),
    WidgetOffer("This week", "The last seven days. Tap to switch what it shows.", WeekWidget::class.java),
    WidgetOffer("Quick actions", "Urge help, today's pledge (made right there), protection and esc.", ActionsWidget::class.java),
    WidgetOffer("Protection", "Whether every layer is on. Tap to check again.", ShieldWidget::class.java),
    WidgetOffer("Verse of the day", "Tap for another verse.", VerseWidget::class.java, faith = true),
    WidgetOffer("Dhikr counter", "Count on the home screen, no need to open esc.", DhikrWidget::class.java, faith = true)
)

/**
 * "Home-screen widgets": each row asks the launcher to place that widget (Android 8+), so nobody
 * has to hunt for esc in the widget picker. Launchers that can't pin get the picker steps instead.
 */
@Composable
internal fun WidgetsSection(islamicReminders: Boolean, messenger: SettingsMessenger) {
    val context = LocalContext.current
    val canPin = remember { context.canPinWidgets() }
    val offers = WIDGET_OFFERS.filter { islamicReminders || !it.faith }
    offers.forEachIndexed { i, offer ->
        if (i > 0) Hairline()
        ListRow(
            title = offer.title,
            subtitle = offer.subtitle,
            onClick = {
                if (!canPin || !context.pinWidget(offer.provider)) {
                    messenger.show("Long-press an empty spot on your home screen, tap Widgets, then find esc.")
                }
            },
            trailing = { Text(if (canPin) "Add" else "How", style = EscType.labelLarge, color = EscTheme.colors.ink) }
        )
    }
}

private fun Context.canPinWidgets(): Boolean =
    Build.VERSION.SDK_INT >= 26 && runCatching { AppWidgetManager.getInstance(this)?.isRequestPinAppWidgetSupported == true }.getOrDefault(false)

private fun Context.pinWidget(provider: Class<out AppWidgetProvider>): Boolean =
    Build.VERSION.SDK_INT >= 26 && runCatching {
        AppWidgetManager.getInstance(this).requestPinAppWidget(ComponentName(this, provider), null, null)
    }.getOrDefault(false)
