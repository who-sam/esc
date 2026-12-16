package app.esc.hell.core.friend

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.util.Log
import app.esc.hell.data.EscRepository
import app.esc.hell.model.FriendChannel
import app.esc.hell.model.ProtectionState
import app.esc.hell.service.EscAccessibilityService
import app.esc.hell.util.formatDate
import app.esc.hell.util.formatTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Sends messages to the friend without leaving a copy to change: a text message sent in the
 * background (it can't be unsent), or WhatsApp, where esc's guard sends it and then deletes it on
 * this side ("Delete for me"), so it can't be deleted for everyone later. One message at a time.
 */
object FriendMessenger {
    private const val TAG = "esc.friend"
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"
    private const val SMS_TIMEOUT_MS = 90_000L
    /** Automatic tries of the 7-day wait message, at most this often. */
    private const val WAIT_NOTICE_RETRY_MS = 10 * 60_000L

    enum class Kind { WAIT_NOTICE, FRIEND_CODE, ONE_TIME_CODES, TEST }

    sealed interface Status {
        data object Idle : Status
        data class Sending(val kind: Kind, val channel: FriendChannel) : Status
        /** [removed]: deleted on this side afterwards (WhatsApp only). */
        data class Sent(val kind: Kind, val channel: FriendChannel, val removed: Boolean) : Status
        data class Failed(val kind: Kind, val reason: String) : Status
    }

    private val main = Handler(Looper.getMainLooper())
    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()
    @Volatile private var lastWaitNoticeTryUptime = 0L

    val isBusy: Boolean get() = _status.value is Status.Sending

    // --- What's possible -------------------------------------------------------------------------

    fun whatsAppPackage(context: Context): String? =
        listOf(WHATSAPP, WHATSAPP_BUSINESS).firstOrNull { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }

    fun smsAllowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING)

    private fun whatsAppReady(context: Context): Boolean =
        whatsAppPackage(context) != null && EscAccessibilityService.isRunning

    /** esc can send to the friend itself right now; otherwise the share sheet is the way. */
    fun canSendDirectly(context: Context, p: ProtectionState): Boolean {
        if (p.friendPhone.isBlank()) return false
        return when (p.friendChannelOrDefault) {
            FriendChannel.WHATSAPP -> whatsAppReady(context) || smsAllowed(context)
            FriendChannel.SMS -> smsAllowed(context)
        }
    }

    /** Why [canSendDirectly] is false, for the screen. Null when it isn't. */
    fun blocker(context: Context, p: ProtectionState): String? = when {
        canSendDirectly(context, p) -> null
        p.friendPhone.isBlank() -> "Add your friend's number so esc can send it for you."
        p.friendChannelOrDefault == FriendChannel.WHATSAPP && whatsAppPackage(context) == null -> "WhatsApp isn't installed."
        p.friendChannelOrDefault == FriendChannel.WHATSAPP -> "esc's guard is off, so it can't send on WhatsApp."
        else -> "esc doesn't have permission to send text messages."
    }

    // --- Sending ---------------------------------------------------------------------------------

    /**
     * Sends [text] to the friend. Returns false when nothing started: already sending, no number,
     * or no way to send. The outcome goes to [status] and to [onDone] (true when it went out).
     */
    fun send(
        context: Context,
        p: ProtectionState,
        kind: Kind,
        text: String,
        fromApp: Boolean = true,
        onDone: ((Boolean) -> Unit)? = null
    ): Boolean {
        val app = context.applicationContext
        if (isBusy || !canSendDirectly(app, p)) return false
        val channel = p.friendChannelOrDefault
        val phone = p.friendPhone
        if (channel == FriendChannel.WHATSAPP && whatsAppReady(app)) {
            if (!isOnline(app)) {
                // Offline, WhatsApp would leave it waiting: a text message goes out on the phone network.
                return if (smsAllowed(app)) startSms(app, phone, kind, text, onDone) else fail(kind, "No internet connection.", onDone)
            }
            val pkg = whatsAppPackage(app) ?: return false
            val service = EscAccessibilityService.instance ?: return false
            _status.value = Status.Sending(kind, FriendChannel.WHATSAPP)
            service.sendWhatsApp(pkg, whatsAppNumber(app, phone), text, returnToEsc = fromApp) { result ->
                main.post {
                    when (result) {
                        WhatsAppResult.SENT_AND_REMOVED -> finish(Status.Sent(kind, FriendChannel.WHATSAPP, removed = true), onDone)
                        WhatsAppResult.SENT_NOT_REMOVED -> finish(Status.Sent(kind, FriendChannel.WHATSAPP, removed = false), onDone)
                        WhatsAppResult.NOT_SENT ->
                            if (smsAllowed(app)) {
                                _status.value = Status.Idle
                                startSms(app, phone, kind, text, onDone)
                            } else {
                                fail(kind, "WhatsApp didn't send it.", onDone)
                            }
                    }
                }
            }
            return true
        }
        return startSms(app, phone, kind, text, onDone)
    }

    /** Sends the 7-day wait message when it's due, and records it once it went out. */
    fun sendWaitNoticeIfDue(context: Context, repo: EscRepository, fromApp: Boolean, force: Boolean = false): Boolean {
        val p = repo.state.value.protection
        if (!p.waitNoticePending || isBusy) return false
        val uptime = SystemClock.uptimeMillis()
        if (!force && lastWaitNoticeTryUptime != 0L && uptime - lastWaitNoticeTryUptime < WAIT_NOTICE_RETRY_MS) return false
        if (!force && p.friendChannelOrDefault == FriendChannel.WHATSAPP && inCall(context)) return false
        lastWaitNoticeTryUptime = uptime
        val startedAt = p.exitRequestedAtMs
        return send(context, p, Kind.WAIT_NOTICE, waitMessage(p, repo.nowMs()), fromApp) { ok ->
            if (ok) repo.markWaitNoticeSent(startedAt)
        }
    }

    fun clearStatus() {
        if (!isBusy) _status.value = Status.Idle
    }

    private fun finish(status: Status, onDone: ((Boolean) -> Unit)?) {
        Log.i(TAG, "Friend message: $status")
        _status.value = status
        onDone?.invoke(status is Status.Sent)
    }

    private fun fail(kind: Kind, reason: String, onDone: ((Boolean) -> Unit)?): Boolean {
        finish(Status.Failed(kind, reason), onDone)
        return true
    }

    private fun startSms(app: Context, phone: String, kind: Kind, text: String, onDone: ((Boolean) -> Unit)?): Boolean {
        if (!smsAllowed(app)) return false
        _status.value = Status.Sending(kind, FriendChannel.SMS)
        sendSms(app, phone, text) { ok, reason ->
            if (ok) finish(Status.Sent(kind, FriendChannel.SMS, removed = false), onDone) else fail(kind, reason, onDone)
        }
        return true
    }

    /** One SMS (split into parts when long). [done] runs on the main thread once every part is through. */
    private fun sendSms(app: Context, phone: String, text: String, done: (Boolean, String) -> Unit) {
        val manager: SmsManager? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                app.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
        }.getOrNull()
        if (manager == null) {
            main.post { done(false, "This phone can't send text messages.") }
            return
        }
        val parts = manager.divideMessage(text)
        val action = "app.esc.hell.FRIEND_SMS_SENT." + SystemClock.elapsedRealtimeNanos()
        var left = parts.size
        var failure: String? = null
        var finished = false
        lateinit var receiver: BroadcastReceiver
        fun end(ok: Boolean, reason: String) {
            if (finished) return
            finished = true
            runCatching { app.unregisterReceiver(receiver) }
            done(ok, reason)
        }
        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (resultCode != Activity.RESULT_OK) failure = smsFailure(resultCode)
                left--
                if (left <= 0) failure?.let { end(false, it) } ?: end(true, "")
            }
        }
        val filter = IntentFilter(action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            app.registerReceiver(receiver, filter)
        }
        val sent = ArrayList(parts.indices.map { i ->
            PendingIntent.getBroadcast(
                app, i, Intent(action).setPackage(app.packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
            )
        })
        try {
            manager.sendMultipartTextMessage(phone, null, parts, sent, null)
        } catch (e: Exception) {
            Log.w(TAG, "SMS failed to start", e)
            main.post { end(false, "The text message couldn't be sent.") }
            return
        }
        main.postDelayed({ end(false, "The text message didn't go out. Check the phone signal.") }, SMS_TIMEOUT_MS)
    }

    private fun smsFailure(code: Int): String = when (code) {
        SmsManager.RESULT_ERROR_NO_SERVICE, SmsManager.RESULT_ERROR_RADIO_OFF -> "No phone signal, so the text message didn't go out."
        else -> "The text message didn't go out."
    }

    // --- Helpers ---------------------------------------------------------------------------------

    private fun isOnline(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true)

    private fun inCall(context: Context): Boolean = runCatching {
        val mode = context.getSystemService(AudioManager::class.java)?.mode
        mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }.getOrDefault(false)

    /** The number as WhatsApp wants it: country code and digits, no `+`. */
    fun whatsAppNumber(context: Context, phone: String): String {
        val iso = runCatching {
            val tm = context.getSystemService(TelephonyManager::class.java)
            tm?.simCountryIso?.takeIf { it.isNotBlank() } ?: tm?.networkCountryIso?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: Locale.getDefault().country
        return internationalDigits(phone) { number ->
            runCatching { PhoneNumberUtils.formatNumberToE164(number, iso.uppercase(Locale.ROOT)) }.getOrNull()
        }
    }

    /** `+20 10…` and `0020 10…` keep their country code; a local number goes through [toE164]. */
    internal fun internationalDigits(phone: String, toE164: (String) -> String?): String {
        val trimmed = phone.trim()
        val digits = trimmed.filter { it.isDigit() }
        return when {
            trimmed.startsWith("+") -> digits
            digits.startsWith("00") -> digits.drop(2)
            else -> toE164(digits)?.filter { it.isDigit() } ?: digits
        }
    }

    /** The message about the 7-day wait. */
    fun waitMessage(p: ProtectionState, now: Long): String =
        "Heads up: I started the 7-day wait to turn off esc's protection. It ends around " +
            "${stamp(p.exitReadyAtMs(), now)}. If you can, check in with me before then."

    private fun stamp(ms: Long, now: Long): String {
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val date = when (day) {
            today -> "today"
            today.plusDays(1) -> "tomorrow"
            else -> formatDate(ms)
        }
        return "$date at ${formatTime(ms)}"
    }

    enum class WhatsAppResult { SENT_AND_REMOVED, SENT_NOT_REMOVED, NOT_SENT }
}
