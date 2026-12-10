package app.esc.hell.core.policy

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** What happened the last time esc, as device owner, set the forced Private DNS host. */
enum class DnsApplyStatus {
    /** The host is set and Android accepted it. */
    APPLIED,

    /** Android refused it because the host couldn't be reached (offline, airplane mode, captive portal). Retried when the network comes back. */
    WAITING_FOR_NETWORK,

    /** Android refused it for another reason. Retried with a backoff. */
    FAILED
}

data class DnsApplyResult(val host: String, val status: DnsApplyStatus, val atMs: Long) {
    val applied: Boolean get() = status == DnsApplyStatus.APPLIED
}

/**
 * Sets the device-owner Private DNS host and keeps it set.
 *
 * `setGlobalPrivateDnsModeSpecifiedHost` first checks that the host answers and sets nothing when
 * it doesn't (offline at boot, airplane mode, a captive portal). So a failed attempt is retried
 * when the default network becomes available or validated, and also on a backoff timer in case
 * the network was already up and the host was briefly down.
 *
 * Every member except [lastResult] must run on [io], the single lockdown thread, which also keeps
 * the blocking host check off the main thread.
 */
@RequiresApi(29)
internal class PrivateDnsEnforcer(private val io: ScheduledExecutorService) {

    private val _lastResult = MutableStateFlow<DnsApplyResult?>(null)

    /** Last result in this process; null before the first attempt and after [release]. */
    val lastResult: StateFlow<DnsApplyResult?> = _lastResult.asStateFlow()

    private var pendingHost: String? = null
    private var retryFuture: ScheduledFuture<*>? = null
    private var failures = 0
    private var callback: ConnectivityManager.NetworkCallback? = null

    /** Sets [host] now (skipped when it is already the active host), retrying later on failure. */
    fun enforce(app: Context, dpm: DevicePolicyManager, admin: ComponentName, host: String) {
        pendingHost = host
        if (isAlreadySet(app, host)) {
            succeed(app, host)
            return
        }
        attempt(app, dpm, admin, host)
    }

    /** Stops retrying and returns Private DNS to automatic. */
    fun release(app: Context, dpm: DevicePolicyManager, admin: ComponentName) {
        pendingHost = null
        failures = 0
        cancelRetry()
        unregister(app)
        _lastResult.value = null
        runCatching { dpm.setGlobalPrivateDnsModeOpportunistic(admin) }
            .onFailure { Log.w(TAG, "Private DNS release", it) }
    }

    private fun attempt(app: Context, dpm: DevicePolicyManager, admin: ComponentName, host: String) {
        val code = runCatching { dpm.setGlobalPrivateDnsModeSpecifiedHost(admin, host) }
            .onFailure { Log.w(TAG, "Private DNS set threw", it) }
            .getOrDefault(DevicePolicyManager.PRIVATE_DNS_SET_ERROR_FAILURE_SETTING)
        if (code == DevicePolicyManager.PRIVATE_DNS_SET_NO_ERROR) {
            succeed(app, host)
            return
        }
        val status = if (code == DevicePolicyManager.PRIVATE_DNS_SET_ERROR_HOST_NOT_SERVING) {
            DnsApplyStatus.WAITING_FOR_NETWORK
        } else {
            DnsApplyStatus.FAILED
        }
        Log.i(TAG, "Private DNS not set ($status, code $code); will retry")
        _lastResult.value = DnsApplyResult(host, status, System.currentTimeMillis())
        failures++
        register(app)
        scheduleRetry(app, backoffMs(failures))
    }

    private fun succeed(app: Context, host: String) {
        failures = 0
        cancelRetry()
        unregister(app)
        _lastResult.value = DnsApplyResult(host, DnsApplyStatus.APPLIED, System.currentTimeMillis())
    }

    private fun retry(app: Context) {
        val host = pendingHost ?: return
        if (lastResult.value?.applied == true && isAlreadySet(app, host)) return
        if (!LockdownController.isDeviceOwner(app)) return
        val dpm = app.getSystemService(DevicePolicyManager::class.java) ?: return
        attempt(app, dpm, LockdownController.admin(app), host)
    }

    private fun scheduleRetry(app: Context, delayMs: Long) {
        cancelRetry()
        retryFuture = runCatching {
            io.schedule({
                retryFuture = null
                retry(app)
            }, delayMs, TimeUnit.MILLISECONDS)
        }.getOrNull()
    }

    private fun cancelRetry() {
        retryFuture?.cancel(false)
        retryFuture = null
    }

    /** Listens to the default network while a host is pending; events are debounced onto [io]. */
    private fun register(app: Context) {
        if (callback != null) return
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onNetworkEvent(app)

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) onNetworkEvent(app)
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }
            .onSuccess { callback = cb }
            .onFailure { Log.w(TAG, "network callback", it) }
    }

    private fun onNetworkEvent(app: Context) {
        runCatching {
            io.execute { if (pendingHost != null) scheduleRetry(app, NETWORK_SETTLE_MS) }
        }
    }

    private fun unregister(app: Context) {
        val cb = callback ?: return
        callback = null
        runCatching { app.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
    }

    private fun isAlreadySet(app: Context, host: String): Boolean = runCatching {
        val resolver = app.contentResolver
        Settings.Global.getString(resolver, "private_dns_mode") == "hostname" &&
            Settings.Global.getString(resolver, "private_dns_specifier").equals(host, ignoreCase = true)
    }.getOrDefault(false)

    private companion object {
        const val TAG = "EscLockdown"

        /** Lets a fresh network finish validating before the host check runs. */
        const val NETWORK_SETTLE_MS = 3_000L
        const val FIRST_BACKOFF_MS = 30_000L
        const val MAX_BACKOFF_MS = 15 * 60_000L

        fun backoffMs(failures: Int): Long =
            (FIRST_BACKOFF_MS shl (failures - 1).coerceIn(0, 5)).coerceAtMost(MAX_BACKOFF_MS)
    }
}

/** True on Android versions that support a device-owner Private DNS host. */
internal val supportsForcedPrivateDns: Boolean get() = Build.VERSION.SDK_INT >= 29
