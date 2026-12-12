package app.esc.hell.ui.setup

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.esc.hell.core.platform.launchFix
import app.esc.hell.data.ActivationBlocker
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.HealthFix
import app.esc.hell.model.EscUiState
import app.esc.hell.domain.SocialMedia
import app.esc.hell.model.ExtraLock
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.BulletList
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.GrowthArt
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel

private const val CHROME = "com.android.chrome"

/** Pages closed plus attempts stopped so far: the test drive passes when this goes up. */
internal fun closedSoFar(state: EscUiState): Int = state.lifetime.pagesClosed + state.lifetime.tamperStopped

// -------------------------------------------------------------------------------------------------
// 9. Confirm
// -------------------------------------------------------------------------------------------------

/**
 * The summary before protection turns on. [blocker] is set when the last attempt was refused (D2:
 * no secure screen lock); it is shown with a button that opens the lock-screen settings.
 */
@Composable
internal fun ConfirmStep(env: SetupEnv, blocker: ActivationBlocker?) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val p = env.state.protection
    val d = env.health.device

    // D2: refuse up front rather than after a tap, with the reason and the way to fix it.
    val noLock = blocker == ActivationBlocker.NO_SCREEN_LOCK || d?.secureLockScreen == false
    if (noLock) {
        Banner(ActivationBlocker.NO_SCREEN_LOCK.reason, tone = BannerTone.ALERT)
        Spacer(Modifier.height(EscSpacing.s))
        SecondaryButton(
            "Set a screen lock",
            onClick = { context.launchFix(HealthFix.SCREEN_LOCK) },
            icon = EscIcons.Lock,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(EscSpacing.xl))
    } else if (blocker != null) {
        Banner(blocker.reason, tone = BannerTone.ALERT)
        Spacer(Modifier.height(EscSpacing.l))
    }

    EscCard {
        SectionLabel("What turns on")
        Spacer(Modifier.height(EscSpacing.s))
        TickLine("The guard closes blocked sites and searches as you type, and keeps other browsers shut.", done = d?.guardOn == true)
        TickLine(
            if (d?.deviceOwner == true) "Full lockdown: no uninstalling, safe mode or factory reset."
            else "Uninstall protection: esc lock can't be removed, and it locks the screen if esc is.",
            done = d?.let { it.adminOn || it.deviceOwner } == true
        )
        if (d?.privateDnsSupported != false) {
            TickLine("Family DNS filter: ${p.dnsFilter.title}, in every app.", done = d?.let { it.familyDnsOn || it.deviceOwner } == true)
        }
        val locks = ExtraLock.entries.filter { p.isLockOn(it) }
        if (locks.isNotEmpty()) {
            val names = locks.joinToString(", ") { lock ->
                val open = p.socialKeptOpen
                if (lock == ExtraLock.SOCIAL_MEDIA && open.isNotEmpty()) "social media (keeping ${SocialMedia.names(open)} open)"
                else lock.title.lowercase()
            }
            TickLine("Extra locks: $names.")
        }
        TickLine(
            if (p.oneTimeCodesLeft > 0) "Your friend holds the code, plus ${p.oneTimeCodesLeft} one-time codes."
            else "Your friend holds the code."
        )
    }
    Spacer(Modifier.height(EscSpacing.xl))
    Text(
        "From now on, protection only turns off with your friend's code, or after the 7-day wait, which also needs 7 days of the phone being on. Restarting the phone or letting it die doesn't stop it.",
        style = EscType.body,
        color = c.ink
    )
    if (d?.deviceOwner == false) {
        Spacer(Modifier.height(EscSpacing.l))
        Text(
            "Without full lockdown, safe mode stays open. You can close it later from the Protection tab.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
    }
}

// -------------------------------------------------------------------------------------------------
// 10. Test drive
// -------------------------------------------------------------------------------------------------

/** Opens Chrome (or any browser) for the test drive. esc won't ask for the unlock on the way back. */
internal fun Context.openChromeForTest(repo: EscRepository) {
    repo.beginSystemSettingsVisit(180_000L)
    val intent = packageManager.getLaunchIntentForPackage(CHROME)
        ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
internal fun TestDriveStep(env: SetupEnv) {
    val draft = env.draft
    val allBrowsers = env.state.protection.blockAllBrowsers
    val passed = draft.testBaseline >= 0 && closedSoFar(env.state) > draft.testBaseline

    BulletList(
        if (allBrowsers) {
            listOf(
                "Every browser is locked, so Chrome should close as soon as it opens.",
                "Come back here afterwards."
            )
        } else {
            listOf(
                "Open Chrome and start typing the address of a site you want to stay away from.",
                "esc closes the page before it loads, and tells you why.",
                "Come back here afterwards."
            )
        }
    )
    Spacer(Modifier.height(EscSpacing.l))
    AnimatedContent(
        targetState = passed,
        transitionSpec = { fadeIn(EscMotion.standard()) togetherWith fadeOut(EscMotion.standard()) },
        label = "testDrive"
    ) { ok ->
        if (ok) {
            Banner("It worked. esc closed it.", tone = BannerTone.GROWTH, icon = EscIcons.Check)
        } else {
            Banner("Waiting for the test. Open Chrome below, or skip it.", tone = BannerTone.INFO, icon = EscIcons.Timer)
        }
    }
}

// -------------------------------------------------------------------------------------------------
// 11. Done
// -------------------------------------------------------------------------------------------------

@Composable
internal fun DoneStep() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        GrowthArt(days = 0, contentDescription = "")
    }
    Spacer(Modifier.height(EscSpacing.xl))
    BulletList(
        listOf(
            "Feeling an urge? Help is one tap away on Home.",
            "Every clean day grows your streak. Slips are logged, not punished.",
            "The Protection tab shows anything that needs a look."
        )
    )
}
