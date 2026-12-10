package app.esc.hell.domain

/**
 * Pure rules behind the network side of protection, kept free of Android types so they can be
 * unit-tested. The platform reads (Private DNS, VPN, proxy) live in `SystemHelpers`.
 */
object NetworkRules {
    /** Private DNS (the phone-wide family filter) exists from Android 9 (API 28). */
    const val MIN_PRIVATE_DNS_SDK = 28

    /** The family DNS layer exists on this Android version. Below it, the guard and Chrome's own filters are the cover. */
    fun privateDnsSupported(sdk: Int): Boolean = sdk >= MIN_PRIVATE_DNS_SDK

    /**
     * The family DNS counts as off (and Chrome closes after the grace period) only while protection
     * is on, the phone has Private DNS at all, and the filter isn't in use.
     */
    fun dnsOffCounts(active: Boolean, dnsOn: Boolean, sdk: Int): Boolean =
        active && !dnsOn && privateDnsSupported(sdk)

    /**
     * A proxy is configured: a manual host, or a PAC (auto-config) URL. A proxy resolves names
     * itself, so the phone's Private DNS filter never sees them.
     */
    fun isProxySet(host: String?, pacUrl: String?): Boolean =
        !host.isNullOrBlank() || !pacUrl.isNullOrBlank()

    /**
     * The global `http_proxy` setting ("host:port") is set. Android writes ":0" or an empty value
     * to clear it.
     */
    fun isGlobalProxySetting(raw: String?): Boolean {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return false
        val host = v.substringBeforeLast(':', v).trim()
        return host.isNotEmpty()
    }

    /**
     * Which network hazard closes Chrome right now, given when each bad state started (uptime ms,
     * -1 for "not now"), or null. DNS first, then VPN, then proxy.
     */
    fun hazardAt(
        now: Long,
        dnsOffSince: Long,
        vpnOnSince: Long,
        proxyOnSince: Long,
        dnsGraceMs: Long,
        vpnGraceMs: Long,
        proxyGraceMs: Long
    ): NetworkHazardKind? = when {
        dnsOffSince >= 0 && now - dnsOffSince >= dnsGraceMs -> NetworkHazardKind.DNS_OFF
        vpnOnSince >= 0 && now - vpnOnSince >= vpnGraceMs -> NetworkHazardKind.VPN_ON
        proxyOnSince >= 0 && now - proxyOnSince >= proxyGraceMs -> NetworkHazardKind.PROXY_ON
        else -> null
    }

    enum class NetworkHazardKind { DNS_OFF, VPN_ON, PROXY_ON }
}
