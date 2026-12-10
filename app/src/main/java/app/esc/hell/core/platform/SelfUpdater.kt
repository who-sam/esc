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
import androidx.annotation.WorkerThread
import app.esc.hell.data.EscRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Installs a newer esc APK picked by the user. Needed because full lockdown turns off installing
 * apps from files. Only an APK that is esc, is newer, and is signed with the same key is accepted,
 * so this can't install anything else or downgrade. As device owner the install is silent;
 * otherwise Android shows one confirmation.
 *
 * D4: whoever holds the signing key could build an esc that drops protection, so while protection
 * is on an update needs the friend code (or a one-time code) first. That opens the repository's
 * short loose window ([EscRepository.isUpdateAllowed]); both [check] and [install] refuse outside it.
 */
object SelfUpdater {
    private const val TAG = "EscUpdate"
    private const val ACTION_STATUS = "app.esc.hell.UPDATE_STATUS"
    private const val APK_NAME = "update.apk"

    /** Larger files are refused before copying, so a wrong pick can't fill the phone's storage. */
    private const val MAX_APK_BYTES = 300L * 1024 * 1024

    /** Shown when an update is attempted while protection is on and no code was entered. */
    const val GATE_REASON = "Protection is on, so updating esc needs your friend's code or a one-time code first."

    sealed interface Check {
        data class Ok(val file: File, val versionName: String, val versionCode: Long) : Check
        data class Rejected(val reason: String) : Check
    }

    /** Where an install stands. [WORKING] and [NEEDS_YOU] are in progress; the others are final. */
    enum class Phase { WORKING, NEEDS_YOU, DONE, FAILED }

    data class Status(val text: String, val phase: Phase) {
        val inProgress: Boolean get() = phase == Phase.WORKING || phase == Phase.NEEDS_YOU
    }

    private val _progress = MutableStateFlow<Status?>(null)

    /** The latest install status, or null when nothing has happened since [clearStatus]. */
    val progress: StateFlow<Status?> = _progress.asStateFlow()

    private fun post(status: Status?) {
        _progress.value = status
    }

    fun clearStatus() = post(null)

    /** D4: protection is off, or the friend code / a one-time code opened the loose window. */
    fun isAllowed(context: Context): Boolean = EscRepository.getInstance(context).isUpdateAllowed()

    /** The installed esc's version name, for display. */
    fun installedVersionName(context: Context): String? = runCatching {
        installedInfo(context.packageManager, context.packageName, 0).versionName
    }.getOrNull()

    /** Copies the picked APK to private storage and checks it. */
    @WorkerThread
    fun check(context: Context, uri: Uri): Check {
        if (!isAllowed(context)) return Check.Rejected(GATE_REASON)
        val file = File(context.cacheDir, APK_NAME)
        file.delete()
        val size = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        if (size > MAX_APK_BYTES) return Check.Rejected("That file is too large to be esc.")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { out -> copyLimited(input, out) }
            }
        }.getOrNull()
        if (copied == null) return reject(file, "Couldn't read that file.")
        if (copied < 0) return reject(file, "That file is too large to be esc.")

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = runCatching { archiveInfo(pm, file.absolutePath, flags) }.getOrNull()
            ?: return reject(file, "That isn't an Android app file (APK).")
        if (archive.packageName != context.packageName) return reject(file, "That app file isn't esc.")

        val installed = runCatching { installedInfo(pm, context.packageName, flags) }.getOrNull()
            ?: return reject(file, "Couldn't read the installed esc.")
        val newCode = versionCode(archive)
        val oldCode = versionCode(installed)
        if (newCode <= oldCode) {
            return reject(file, "That isn't newer than this esc (${archive.versionName ?: newCode} vs ${installed.versionName ?: oldCode}).")
        }

        val newSigs = signatureDigests(archive)
        val oldSigs = signatureDigests(installed)
        if (newSigs.isEmpty() || newSigs != oldSigs) {
            return reject(file, "That file is signed with a different key, so it isn't a real esc update.")
        }
        return Check.Ok(file, archive.versionName ?: newCode.toString(), newCode)
    }

    /** Starts the install. The result arrives in [status]. */
    @WorkerThread
    fun install(context: Context, ok: Check.Ok) {
        val app = context.applicationContext
        if (!isAllowed(app)) {
            ok.file.delete()
            post(Status(GATE_REASON, Phase.FAILED))
            return
        }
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
                post(Status("Installing esc ${ok.versionName}…", Phase.WORKING))
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            Log.w(TAG, "install failed", e)
            ok.file.delete()
            post(Status("The update couldn't start. Try choosing the file again.", Phase.FAILED))
        }
    }

    /** Receives the installer's result for [install]. Registered in the manifest. */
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
                        // Coming back from Android's confirm screen shouldn't ask for the phone unlock again.
                        EscRepository.getInstance(context).beginSystemSettingsVisit()
                        val started = runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                        post(
                            if (started) {
                                Status("Confirm the update on Android's screen.", Phase.NEEDS_YOU)
                            } else {
                                Status("Android's confirm screen didn't open. Choose the file again.", Phase.FAILED)
                            }
                        )
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    File(context.cacheDir, APK_NAME).delete()
                    post(Status("Updated.", Phase.DONE))
                }
                else -> {
                    val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    Log.w(TAG, "status $code $msg")
                    File(context.cacheDir, APK_NAME).delete()
                    val text = when (code) {
                        PackageInstaller.STATUS_FAILURE_ABORTED ->
                            "The update didn't finish. If you just allowed esc to install apps, choose the file again."
                        PackageInstaller.STATUS_FAILURE_BLOCKED ->
                            "Android blocked the install. Allow esc under Settings, Apps, Special app access, Install unknown apps."
                        PackageInstaller.STATUS_FAILURE_STORAGE ->
                            "There isn't enough free space for the update."
                        PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                            "Android refused this update for this phone."
                        else -> "The update failed. Try choosing the file again."
                    }
                    post(Status(text, Phase.FAILED))
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------

    private fun reject(file: File, reason: String): Check {
        file.delete()
        return Check.Rejected(reason)
    }

    /** Copies at most [MAX_APK_BYTES]; returns the byte count, or -1 when the source is larger. */
    private fun copyLimited(input: java.io.InputStream, out: java.io.OutputStream): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return total
            total += n
            if (total > MAX_APK_BYTES) return -1L
            out.write(buffer, 0, n)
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
        return current.map { sig -> md.digest(sig.toByteArray()).joinToString("") { String.format(Locale.US, "%02x", it) } }.toSet()
    }
}
