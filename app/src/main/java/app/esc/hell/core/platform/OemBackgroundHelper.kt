package app.esc.hell.core.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Some phone makers stop background apps (including accessibility services) unless the user
 * whitelists them on a brand-specific page. This finds that page, if the phone has one.
 */
object OemBackgroundHelper {

    data class OemStep(
        val brand: String,
        /** Short instruction shown under the row title. */
        val instruction: String,
        val intents: List<Intent>
    )

    private fun component(pkg: String, cls: String) =
        Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun appDetails(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The brand step for this phone, or null on phones that don't need one (Pixel, Motorola, ...). */
    fun stepFor(context: Context): OemStep? {
        val maker = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        return when {
            "xiaomi" in maker || "redmi" in maker || "poco" in maker -> OemStep(
                "Xiaomi",
                "Turn on Autostart for esc. Then in recent apps, long-press esc and tap the lock icon",
                listOf(
                    component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                    component("com.miui.securitycenter", "com.miui.powercenter.PowerSettings"),
                    appDetails(context)
                )
            )
            "oppo" in maker || "realme" in maker || "oneplus" in maker -> OemStep(
                if ("oneplus" in maker) "OnePlus" else if ("realme" in maker) "Realme" else "Oppo",
                "Allow esc to auto-launch and to run in the background (Battery › Allow background activity)",
                listOf(
                    component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                    component("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                    component("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                    component("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
                    appDetails(context)
                )
            )
            "vivo" in maker || "iqoo" in maker -> OemStep(
                "Vivo",
                "Allow esc to auto-start and to run with high background power use",
                listOf(
                    component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                    component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                    appDetails(context)
                )
            )
            "huawei" in maker || "honor" in maker -> OemStep(
                if ("honor" in maker) "Honor" else "Huawei",
                "Find esc under App launch, switch it to Manage manually and turn on all three switches",
                listOf(
                    component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    component("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
                    component("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    appDetails(context)
                )
            )
            "samsung" in maker -> OemStep(
                "Samsung",
                "Battery › set esc to Unrestricted, and make sure it isn't in Sleeping or Deep sleeping apps",
                listOf(
                    component("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                    appDetails(context)
                )
            )
            else -> null
        }
    }

    /** Opens the first page of [step] that exists on this phone. */
    fun open(context: Context, step: OemStep): Boolean {
        val pm = context.packageManager
        for (intent in step.intents) {
            val resolves = runCatching {
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
            }.getOrDefault(false)
            if (!resolves) continue
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return false
    }
}
