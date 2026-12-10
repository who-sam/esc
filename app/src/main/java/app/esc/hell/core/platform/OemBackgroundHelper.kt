package app.esc.hell.core.platform

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Some phone makers stop background apps (the guard included) unless the user allows them on a
 * brand-specific page. This finds that page, if the phone has one.
 *
 * Pages are opened by trying each intent in turn rather than resolving them first: since Android 11
 * package visibility hides other apps' activities from `resolveActivity`, but starting an explicit,
 * exported activity still works.
 */
object OemBackgroundHelper {

    data class OemStep(
        /** The maker's name as people know it ("Xiaomi", "Samsung"). */
        val brand: String,
        /** One short sentence shown under the row title. Ends with a period. */
        val instruction: String,
        /** Pages to try, most specific first; the last is always esc's App info page. */
        val intents: List<Intent>,
        /** The same advice as a short checklist, for screens with room for it. */
        val steps: List<String> = listOf(instruction)
    )

    private fun component(pkg: String, cls: String) =
        Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun appDetails(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The phone maker, lowercased, as Android reports it. */
    private fun maker(): String = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()

    /** True when this phone's maker is known to stop background apps. */
    fun needsStep(): Boolean = brandOf(maker()) != null

    /** The brand step for this phone, or null on phones that don't need one (Pixel, Motorola, ...). */
    fun stepFor(context: Context): OemStep? {
        val maker = maker()
        val brand = brandOf(maker) ?: return null
        val details = appDetails(context)
        return when (brand) {
            Brand.XIAOMI -> OemStep(
                "Xiaomi",
                "Turn on Autostart for esc, set Battery saver to No restrictions, then lock esc in recent apps.",
                listOf(
                    component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                    component("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
                        .putExtra("package_name", context.packageName)
                        .putExtra("package_label", "esc"),
                    component("com.miui.securitycenter", "com.miui.powercenter.PowerSettings"),
                    details
                ),
                listOf(
                    "Turn on Autostart for esc.",
                    "Under Battery saver, choose No restrictions.",
                    "Open recent apps, long-press esc and tap the lock icon."
                )
            )
            Brand.OPPO -> OemStep(
                when {
                    "oneplus" in maker -> "OnePlus"
                    "realme" in maker -> "Realme"
                    else -> "Oppo"
                },
                "Allow esc to auto-launch and to run in the background.",
                listOf(
                    component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                    component("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                    component("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                    component("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
                    details
                ),
                listOf(
                    "Turn on Auto-launch (or Auto startup) for esc.",
                    "Under Battery, turn on Allow background activity.",
                    "Open recent apps and lock esc."
                )
            )
            Brand.VIVO -> OemStep(
                "Vivo",
                "Allow esc to auto-start and to use high background power.",
                listOf(
                    component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                    component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                    component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                    details
                ),
                listOf(
                    "Turn on Auto-start for esc.",
                    "Under Battery, allow High background power consumption."
                )
            )
            Brand.HUAWEI -> OemStep(
                if ("honor" in maker) "Honor" else "Huawei",
                "Under App launch, set esc to Manage manually and turn on all three switches.",
                listOf(
                    component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    component("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
                    component("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    details
                ),
                listOf(
                    "Find esc under App launch.",
                    "Switch it to Manage manually.",
                    "Turn on Auto-launch, Secondary launch and Run in background."
                )
            )
            Brand.SAMSUNG -> OemStep(
                "Samsung",
                "Set esc's battery use to Unrestricted, and keep it out of Sleeping and Deep sleeping apps.",
                listOf(
                    component("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                    component("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
                    details
                ),
                listOf(
                    "In esc's Battery settings, choose Unrestricted.",
                    "Under Background usage limits, make sure esc isn't in Sleeping or Deep sleeping apps."
                )
            )
            Brand.ASUS -> OemStep(
                "Asus",
                "Allow esc to auto-start, and turn off battery optimization for it.",
                listOf(
                    component("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
                    component("com.asus.mobilemanager", "com.asus.mobilemanager.entry.FunctionActivity"),
                    details
                )
            )
            Brand.TRANSSION -> OemStep(
                when {
                    "infinix" in maker -> "Infinix"
                    "itel" in maker -> "itel"
                    else -> "Tecno"
                },
                "Allow esc to auto-start, and turn off power saving for it in Phone Master.",
                listOf(
                    component("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
                    details
                )
            )
            Brand.MEIZU -> OemStep(
                "Meizu",
                "Allow esc to run in the background in the Security app.",
                listOf(
                    component("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"),
                    details
                )
            )
            Brand.NOKIA -> OemStep(
                "Nokia",
                "Make sure esc isn't stopped by the phone's battery protection.",
                listOf(
                    component("com.evenwell.powersaving.g3", "com.evenwell.powersaving.g3.exception.PowerSaverExceptionActivity"),
                    details
                )
            )
        }
    }

    /**
     * Opens the first page of [step] that this phone has. Returns false only when even esc's App info
     * page can't open.
     */
    fun open(context: Context, step: OemStep): Boolean {
        for (intent in step.intents) {
            val started = try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false // Not exported on this firmware version.
            } catch (_: RuntimeException) {
                false
            }
            if (started) return true
        }
        return false
    }

    private enum class Brand { XIAOMI, OPPO, VIVO, HUAWEI, SAMSUNG, ASUS, TRANSSION, MEIZU, NOKIA }

    private fun brandOf(maker: String): Brand? = when {
        "xiaomi" in maker || "redmi" in maker || "poco" in maker -> Brand.XIAOMI
        "oppo" in maker || "realme" in maker || "oneplus" in maker -> Brand.OPPO
        "vivo" in maker || "iqoo" in maker -> Brand.VIVO
        "huawei" in maker || "honor" in maker -> Brand.HUAWEI
        "samsung" in maker -> Brand.SAMSUNG
        "asus" in maker -> Brand.ASUS
        "tecno" in maker || "infinix" in maker || "itel" in maker -> Brand.TRANSSION
        "meizu" in maker -> Brand.MEIZU
        "hmd global" in maker || "nokia" in maker -> Brand.NOKIA
        else -> null
    }
}
