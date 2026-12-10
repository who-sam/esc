package app.esc.hell

import android.app.Application
import app.esc.hell.core.platform.PhraseBookProvider
import app.esc.hell.core.watchdog.EscBackground
import app.esc.hell.data.EscRepository

class EscApplication : Application() {
    /**
     * Built on first use. The activity reads it before its first frame (for the theme); receivers
     * with a tight deadline (device admin) never touch it, so their cold start stays small.
     */
    val repository: EscRepository by lazy { EscRepository.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        // Scans the system's own wording on a background thread.
        PhraseBookProvider.init(this)
        // Notification channels, the watchdog job, reminder alarms, the status notification and the
        // widget all follow the stored state. Idempotent, and it does its work off the main thread
        // (the repository is first loaded there too).
        EscBackground.start(this)
    }
}
