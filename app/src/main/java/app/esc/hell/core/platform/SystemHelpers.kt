package app.esc.hell.core.platform

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import app.esc.hell.EscApplication
import app.esc.hell.core.receiver.EscDeviceAdminReceiver
import app.esc.hell.data.EscRepository
import app.esc.hell.service.EscAccessibilityService

fun Context.deviceProtectedContext(): Context {
    return if (isDeviceProtectedStorage) this else createDeviceProtectedStorageContext()
}

fun Context.escRepository(): EscRepository {
    val app = applicationContext as? EscApplication
    return app?.repository ?: EscRepository.getInstance(this)
}

fun Context.isDeviceLocked(): Boolean {
    val km = getSystemService(KeyguardManager::class.java)
    return km?.isKeyguardLocked == true
}

fun Context.isScreenInteractive(): Boolean {
    val pm = getSystemService(PowerManager::class.java)
    return pm?.isInteractive ?: true
}

fun Context.isAccessibilityServiceEnabled(): Boolean {
    if (EscAccessibilityService.isRunning) return true
    val expected = ComponentName(this, EscAccessibilityService::class.java)
    val flat = expected.flattenToString()
    val shortFlat = expected.flattenToShortString()
    val enabledServices = Settings.Secure.getString(
        contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    return enabledServices.split(':').any { entry ->
        entry.equals(flat, ignoreCase = true) || entry.equals(shortFlat, ignoreCase = true)
    }
}

fun Context.openAccessibilitySettings() {
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        startActivity(intent)
    } catch (_: Exception) {
    }
}

fun Context.isDeviceAdminActive(): Boolean {
    val dpm = getSystemService(DevicePolicyManager::class.java) ?: return false
    val component = ComponentName(this, EscDeviceAdminReceiver::class.java)
    return dpm.isAdminActive(component)
}

fun Context.requestDeviceAdminIntent(): Intent {
    val component = ComponentName(this, EscDeviceAdminReceiver::class.java)
    return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
        putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
        putExtra(
            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
            "Prevents impulsive uninstallation of esc while anti-tamper protection is active."
        )
    }
}

fun Context.removeDeviceAdmin() {
    try {
        val dpm = getSystemService(DevicePolicyManager::class.java) ?: return
        val component = ComponentName(this, EscDeviceAdminReceiver::class.java)
        if (dpm.isAdminActive(component)) {
            dpm.removeActiveAdmin(component)
        }
    } catch (_: Exception) {
    }
}

fun Context.isIgnoringBatteryOptimizations(): Boolean {
    val pm = getSystemService(PowerManager::class.java) ?: return false
    return pm.isIgnoringBatteryOptimizations(packageName)
}

@SuppressLint("BatteryLife")
fun Context.openBatteryOptimizationSettings() {
    try {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    } catch (_: Exception) {
        try {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(fallback)
        } catch (_: Exception) {
        }
    }
}

fun Context.openAppInfo(pkg: String = packageName) {
    try {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$pkg")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    } catch (_: Exception) {
    }
}

/** Packages that can act as a home screen. Never lockable (locking the launcher bricks the phone). */
fun Context.getLauncherPackages(): Set<String> {
    return try {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        packageManager.queryIntentActivities(intent, 0)
            .mapNotNullTo(mutableSetOf()) { it.activityInfo?.packageName }
    } catch (_: Exception) {
        emptySet()
    }
}

fun Context.launchHomeScreen() {
    val homeIntent = Intent(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_HOME)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }
    try {
        startActivity(homeIntent)
    } catch (_: Exception) {
    }
}

fun Context.getInstalledImePackages(): Set<String> {
    return try {
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.enabledInputMethodList?.mapTo(mutableSetOf()) { it.packageName } ?: emptySet()
    } catch (_: Exception) {
        emptySet()
    }
}

fun Context.vibrateShort(durationMs: Long = 35L) {
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(VibratorManager::class.java)
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        } ?: return
        vibrator.vibrate(
            VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        )
    } catch (_: Exception) {
    }
}
