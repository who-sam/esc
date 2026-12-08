package app.esc.hell.core.platform

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.security.MessageDigest

/**
 * Installs a newer esc APK picked by the user. Needed because device-owner lockdown turns off
 * installing apps from files. Only an APK that is esc, is newer, and is signed with the same key
 * is accepted, so this can't be used to install anything else or to downgrade.
 * As device owner the install is silent; otherwise Android shows one confirmation.
 */
object SelfUpdater {
    private const val TAG = "EscUpdate"
    private const val ACTION_STATUS = "app.esc.hell.UPDATE_STATUS"

    sealed interface Check {
        data class Ok(val file: File, val versionName: String, val versionCode: Long) : Check
        data class Rejected(val reason: String) : Check
    }

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status

    fun clearStatus() { _status.value = null }

    /** Copies the picked APK to private storage and checks it. Call off the main thread. */
    fun check(context: Context, uri: Uri): Check {
        val file = File(context.cacheDir, "update.apk")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { input.copyTo(it) }
            } ?: return Check.Rejected("Couldn't read that file.")
        } catch (e: Exception) {
            return Check.Rejected("Couldn't read that file.")
        }

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = archiveInfo(pm, file.absolutePath, flags)
            ?: return reject(file, "That isn't an Android app file (APK).")
        if (archive.packageName != context.packageName) return reject(file, "That APK isn't esc.")

        val installed = runCatching { installedInfo(pm, context.packageName, flags) }.getOrNull()
            ?: return reject(file, "Couldn't read the installed esc.")
        val newCode = versionCode(archive)
        val oldCode = versionCode(installed)
        if (newCode <= oldCode) return reject(file, "That's not newer than this esc (${archive.versionName} vs ${installed.versionName}).")

        val newSigs = signatureDigests(archive)
        val oldSigs = signatureDigests(installed)
        if (newSigs.isEmpty() || newSigs != oldSigs) return reject(file, "That APK is signed with a different key, so it isn't a real esc update.")

        return Check.Ok(file, archive.versionName ?: newCode.toString(), newCode)
    }

    private fun reject(file: File, reason: String): Check {
        file.delete()
        return Check.Rejected(reason)
    }

    /** Starts the install. The result arrives in [status]. */
    fun install(context: Context, ok: Check.Ok) {
        val app = context.applicationContext
        try {
            val installer = app.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(app.packageName)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                ok.file.inputStream().use { input ->
                    session.openWrite("esc.apk", 0, ok.file.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val intent = Intent(ACTION_STATUS).setPackage(app.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(app, sessionId, intent, flags)
                _status.value = "Installing esc ${ok.versionName}…"
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            Log.w(TAG, "install failed", e)
            _status.value = "Install failed: ${e.message ?: "unknown error"}"
        }
    }

    class StatusReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    } else {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    }
                    if (confirm != null) {
                        runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        _status.value = "Confirm the update on the next screen."
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> _status.value = "Updated."
                else -> {
                    val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    Log.w(TAG, "status $code $msg")
                    _status.value = when (code) {
                        PackageInstaller.STATUS_FAILURE_ABORTED ->
                            "Update didn't finish. If you just allowed esc to install apps, choose the APK again."
                        PackageInstaller.STATUS_FAILURE_BLOCKED ->
                            "Android blocked the install. Allow esc under Settings › Apps › Special app access › Install unknown apps."
                        else -> "Update failed${msg?.let { ": $it" } ?: "."}"
                    }
                }
            }
        }
    }

    private fun archiveInfo(pm: PackageManager, path: String, flags: Int): PackageInfo? =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(path, flags)
        }

    private fun installedInfo(pm: PackageManager, pkg: String, flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageInfo(pkg, flags)
        }

    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()

    private fun signatureDigests(info: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val s = info.signingInfo ?: return emptySet()
            if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()
        // Compare the current signer only (last in history), so key rotation still matches.
        val current = if (Build.VERSION.SDK_INT >= 28 && info.signingInfo?.hasMultipleSigners() == false) listOfNotNull(sigs.lastOrNull()) else sigs.toList()
        val md = MessageDigest.getInstance("SHA-256")
        return current.map { sig -> md.digest(sig.toByteArray()).joinToString("") { String.format(java.util.Locale.US, "%02x", it) } }.toSet()
    }
}
