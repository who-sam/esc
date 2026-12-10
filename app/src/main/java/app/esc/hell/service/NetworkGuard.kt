package app.esc.hell.service

import android.content.Context
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import app.esc.hell.core.notify.EscNotifications
import app.esc.hell.core.notify.EscNotifications.AlertKind
import app.esc.hell.core.platform.isAdbEnabled
import app.esc.hell.core.platform.isAdbWifiEnabled
import app.esc.hell.core.platform.isProxyActive
import app.esc.hell.core.platform.isVpnActive
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.GuardRepair
import app.esc.hell.domain.NetworkRules
import app.esc.hell.model.TamperKind

/** Why Chrome is closed even though browsers are allowed. */
internal enum class NetworkHazard(val noticeTitle: String, val noticeText: String) {
    DNS_OFF(
        "Chrome is paused",
        "The family DNS filter is off, so Chrome stays closed until it's back on. Open esc and go to Protection to turn it on."
    ),
    VPN_ON(
        "Chrome is paused",
        "A VPN is on, and it can send traffic around the family DNS filter. Chrome stays closed until the VPN is off."
    ),
    PROXY_ON(
        "Chrome is paused",
        "A proxy is set for this network, and it can send traffic around the family DNS filter. Chrome stays closed until the proxy is off."
    );

    companion object {
        fun of(kind: NetworkRules.NetworkHazardKind): NetworkHazard = when (kind) {
            NetworkRules.NetworkHazardKind.DNS_OFF -> DNS_OFF
            NetworkRules.NetworkHazardKind.VPN_ON -> VPN_ON
            NetworkRules.NetworkHazardKind.PROXY_ON -> PROXY_ON
        }
    }
}

/**
 * Watches the network side of protection (D3): the family DNS filter, a VPN, a proxy and debugging.
 *
 * - The family DNS being off for more than [DNS_GRACE_MS] (a captive-portal login gets that long),
 *   or a VPN (any VPN, also one that leaves esc out) or a proxy being up for more than
 *   [VPN_GRACE_MS], closes Chrome: [hazard]. Below Android 9 there is no Private DNS, so the DNS
 *   rule doesn't apply there.
 * - With full lockdown, the family DNS going off re-applies the device-owner policies, which set
 *   it again (a computer with debugging could have switched it off).
 * - Each change into a bad state is logged once on the protection timeline and raises the guard
 *   alert; the alert is cleared when the state recovers. Debugging is log and alert only.
 *
 * Settings changes are seen at once through content observers and network callbacks, with a slow
 * poll as backup. Everything runs on [handler] (the guard's worker thread).
 */
internal class NetworkGuard(
    private val context: Context,
    private val repository: EscRepository,
    private val handler: Handler,
    private val onChanged: () -> Unit
) {
    private var dnsOffSinceUptime = -1L
    private var vpnOnSinceUptime = -1L
    private var proxyOnSinceUptime = -1L
    private var proxyLogged = false
    private var lastReapplyUptime = -REAPPLY_MIN_GAP_MS
    private var adbOn = false
    private var dnsLogged = false
    private var vpnLogged = false
    private var lastPollUptime = 0L
    private var registered = false

    private val graceCheck = Runnable { refreshNow() }

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = refreshNow()
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = post()
        override fun onLost(network: Network) = post()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = post()
        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) = post()
        private fun post() {
            handler.post { refreshNow() }
        }
    }

    /** Every VPN network, including ones that don't carry esc's own traffic (split tunnels). */
    private val vpnCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = post()
        override fun onLost(network: Network) = post()
        private fun post() {
            handler.post { refreshNow() }
        }
    }

    fun start() {
        if (registered) return
        registered = true
        val resolver = context.contentResolver
        listOf(
            "private_dns_mode", "private_dns_specifier", Settings.Global.ADB_ENABLED, "adb_wifi_enabled",
            "http_proxy", "global_http_proxy_host", "global_proxy_pac_url"
        ).forEach { key ->
            runCatching { resolver.registerContentObserver(Settings.Global.getUriFor(key), false, observer) }
        }
        val cm = context.getSystemService(ConnectivityManager::class.java)
        runCatching { cm?.registerDefaultNetworkCallback(networkCallback, handler) }
            .onFailure { Log.w(TAG, "network callback", it) }
        runCatching {
            val vpnRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm?.registerNetworkCallback(vpnRequest, vpnCallback, handler)
        }.onFailure { Log.w(TAG, "vpn callback", it) }
        // Alerts left over from an earlier run are re-raised below if they still apply.
        AlertKind.entries.filter { it != AlertKind.GUARD_OFF && it != AlertKind.ADMIN_OFF }.forEach(::clear)
        refreshNow()
    }

    fun stop() {
        if (!registered) return
        registered = false
        handler.removeCallbacks(graceCheck)
        runCatching { context.contentResolver.unregisterContentObserver(observer) }
        runCatching { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(networkCallback) }
        runCatching { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(vpnCallback) }
    }

    /** Re-reads the state when the last read is older than [POLL_MS]. Cheap otherwise. */
    fun poll() {
        if (SystemClock.uptimeMillis() - lastPollUptime >= POLL_MS) refreshNow()
    }

    private fun refreshNow() {
        lastPollUptime = SystemClock.uptimeMillis()
        val active = repository.isProtectionActive()
        val dnsOn = runCatching { LockdownController.isFamilyDnsActive(context) }.getOrDefault(true)
        val vpn = context.isVpnActive()
        val proxy = context.isProxyActive()
        val adb = context.isAdbEnabled() || context.isAdbWifiEnabled()
        val now = SystemClock.uptimeMillis()
        val before = hazard()

        val dnsOff = NetworkRules.dnsOffCounts(active, dnsOn, Build.VERSION.SDK_INT)
        dnsOffSinceUptime = if (!dnsOff) -1L else dnsOffSinceUptime.takeIf { it >= 0 } ?: now
        vpnOnSinceUptime = if (!active || !vpn) -1L else vpnOnSinceUptime.takeIf { it >= 0 } ?: now
        proxyOnSinceUptime = if (!active || !proxy) -1L else proxyOnSinceUptime.takeIf { it >= 0 } ?: now

        if (dnsOffSinceUptime < 0 && dnsLogged) clear(AlertKind.DNS_OFF).also { dnsLogged = false }
        if (vpnOnSinceUptime < 0 && vpnLogged) clear(AlertKind.VPN_ON).also { vpnLogged = false }
        if (proxyOnSinceUptime < 0 && proxyLogged) clear(AlertKind.PROXY_ON).also { proxyLogged = false }
        if (dnsOff) reapplyLockdown(now)
        val adbNow = active && adb
        if (adbNow && !adbOn) raise(TamperKind.ADB_ON, AlertKind.DEBUGGING_ON, "USB or wireless debugging turned on")
        if (!adbNow && adbOn) clear(AlertKind.DEBUGGING_ON)
        adbOn = adbNow

        logDueHazards(now)
        scheduleGraceCheck(now)
        if (hazard() != before) onChanged()
    }

    /**
     * With full lockdown esc sets the family DNS itself: put it back when something (a computer
     * with debugging, for one) switched it off. A no-op without device owner. At most once a minute.
     */
    private fun reapplyLockdown(now: Long) {
        if (now - lastReapplyUptime < REAPPLY_MIN_GAP_MS) return
        lastReapplyUptime = now
        runCatching { repository.syncLockdown() }.onFailure { Log.w(TAG, "re-apply lockdown", it) }
    }

    /** A grace period may still be running: look again the moment it ends. */
    private fun scheduleGraceCheck(now: Long) {
        handler.removeCallbacks(graceCheck)
        val due = listOfNotNull(
            dnsOffSinceUptime.takeIf { it >= 0 && !dnsLogged }?.let { it + DNS_GRACE_MS },
            vpnOnSinceUptime.takeIf { it >= 0 && !vpnLogged }?.let { it + VPN_GRACE_MS },
            proxyOnSinceUptime.takeIf { it >= 0 && !proxyLogged }?.let { it + VPN_GRACE_MS },
            // While the DNS is off, keep looking (and re-applying full lockdown) once a minute.
            dnsOffSinceUptime.takeIf { it >= 0 && dnsLogged }?.let { now + REAPPLY_MIN_GAP_MS }
        ).minOrNull() ?: return
        handler.postDelayed(graceCheck, (due - now).coerceAtLeast(0L) + 50L)
    }

    private fun logDueHazards(now: Long) {
        if (dnsOffSinceUptime >= 0 && now - dnsOffSinceUptime >= DNS_GRACE_MS && !dnsLogged) {
            dnsLogged = true
            raise(TamperKind.DNS_OFF, AlertKind.DNS_OFF, "Chrome closed until it's back on")
        }
        if (vpnOnSinceUptime >= 0 && now - vpnOnSinceUptime >= VPN_GRACE_MS && !vpnLogged) {
            vpnLogged = true
            raise(TamperKind.VPN, AlertKind.VPN_ON, "Chrome closed until it's off")
        }
        if (proxyOnSinceUptime >= 0 && now - proxyOnSinceUptime >= VPN_GRACE_MS && !proxyLogged) {
            proxyLogged = true
            raise(TamperKind.PROXY, AlertKind.PROXY_ON, "Chrome closed until it's off")
        }
    }

    private fun raise(kind: TamperKind, alert: AlertKind, detail: String) {
        val now = repository.nowMs()
        // The background watchdog may have logged the same change already.
        val recent = repository.state.value.tamperEvents.lastOrNull { it.kind == kind }
        if (recent == null || now - recent.atMs > DEDUPE_MS || now < recent.atMs) repository.recordTamperEvent(kind, detail, now)
        runCatching { EscNotifications.postGuardAlert(context, alert) }
    }

    private fun clear(alert: AlertKind) {
        runCatching { EscNotifications.cancelGuardAlert(context, alert) }
    }

    /** Why Chrome must be closed right now, or null. */
    fun hazard(): NetworkHazard? = NetworkRules.hazardAt(
        now = SystemClock.uptimeMillis(),
        dnsOffSince = dnsOffSinceUptime,
        vpnOnSince = vpnOnSinceUptime,
        proxyOnSince = proxyOnSinceUptime,
        dnsGraceMs = DNS_GRACE_MS,
        vpnGraceMs = VPN_GRACE_MS,
        proxyGraceMs = VPN_GRACE_MS
    )?.let(NetworkHazard::of)

    /**
     * Repair pages that may open now: each one only while the thing it repairs is already broken,
     * so opening it can't weaken anything.
     */
    fun repairs(): Set<GuardRepair> = buildSet {
        if (dnsOffSinceUptime >= 0) add(GuardRepair.PRIVATE_DNS)
        if (vpnOnSinceUptime >= 0) add(GuardRepair.VPN)
        if (proxyOnSinceUptime >= 0) add(GuardRepair.PROXY)
        if (adbOn) add(GuardRepair.DEBUGGING)
    }

    companion object {
        private const val TAG = "EscNetGuard"
        const val DNS_GRACE_MS = 60_000L
        const val VPN_GRACE_MS = 3_000L
        private const val POLL_MS = 30_000L
        private const val DEDUPE_MS = 30 * 60_000L
        private const val REAPPLY_MIN_GAP_MS = 60_000L
    }
}
