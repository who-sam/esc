package app.esc.hell

import android.app.Application
import app.esc.hell.core.platform.PhraseBookProvider
import app.esc.hell.data.EscRepository

class EscApplication : Application() {
    lateinit var repository: EscRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = EscRepository.getInstance(this)
        PhraseBookProvider.init(this)
    }
}
