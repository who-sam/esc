package app.esc.hell.core.link

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import androidx.annotation.WorkerThread
import app.esc.hell.data.EscRepository
import app.esc.link.LockProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.Executors

/**
 * Installs esc lock from the copy esc carries in its assets (`esc-lock.apk`, built with esc and
 * signed with the same key), through Android's own install confirmation.
 */
object LockInstaller {
    private const val TAG = "EscLockInstall"
    private const val ASSET = "esc-lock.apk"
    private const val ACTION_STATUS = "app.esc.hell.LOCK_INSTALL_STATUS"

    enum class Phase { WORKING, NEEDS_YOU, DONE, FAILED }
    data class Status(val text: String, val phase: Phase)

    private val _status = MutableStateFlow<Status?>(null)

    /** The latest install step, for the screen that started it; null when idle. */
    val status: StateFlow<Status?> = _status.asStateFlow()

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "esc-lock-install").apply { isDaemon = true } }

    fun installAsync(context: Context) {
        val app = context.applicationContext
        _status.value = Status("Getting esc lock ready…", Phase.WORKING)
        io.execute { install(app) }
    }

    @WorkerThread
    private fun install(app: Context) {
        val file = File(app.cacheDir, ASSET)
        try {
            app.assets.open(ASSET).use { input -> file.outputStream().use { input.copyTo(it) } }
            val installer = app.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(LockProtocol.LOCK_PACKAGE)
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                file.inputStream().use { input ->
                    session.openWrite(ASSET, 0, file.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val intent = Intent(ACTION_STATUS).setPackage(app.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getBroadcast(app, id, intent, flags).intentSender)
            }
        } catch (e: Exception) {
            Log.w(TAG, "install", e)
            _status.value = Status("esc lock couldn't be installed. Try again.", Phase.FAILED)
        } finally {
            file.delete()
        }
    }

    /** The installer's answer. Registered in the manifest (not exported: only esc's own PendingIntent reaches it). */
    class StatusReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    if (confirm != null) {
                        EscRepository.getInstance(context).beginSystemSettingsVisit()
                        val started = runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                        _status.value = if (started) Status("Confirm on Android's screen.", Phase.NEEDS_YOU)
                        else Status("Android's install screen didn't open. Try again.", Phase.FAILED)
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> _status.value = Status("esc lock is installed.", Phase.DONE)
                else -> {
                    Log.w(TAG, "status $code ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                    _status.value = Status(
                        when (code) {
                            PackageInstaller.STATUS_FAILURE_ABORTED -> "The install didn't finish. If you just allowed esc to install apps, tap Install again."
                            PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android blocked the install. Allow esc under Settings, Apps, Special app access, Install unknown apps."
                            else -> "esc lock couldn't be installed. Try again."
                        },
                        Phase.FAILED
                    )
                }
            }
        }
    }
}
