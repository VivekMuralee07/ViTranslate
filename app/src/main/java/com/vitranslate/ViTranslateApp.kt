package com.vitranslate

import android.app.Application
import android.net.Uri
import com.vitranslate.camera.RatesRepository
import com.vitranslate.online.VisionClient
import kotlinx.coroutines.flow.MutableStateFlow
import com.vitranslate.core.AppSettings
import com.vitranslate.core.DeviceProfile
import com.vitranslate.online.RelayClient
import com.vitranslate.tts.VoiceRouter
import com.vitranslate.data.AppDatabase
import com.vitranslate.data.TranscriptRepository
import com.vitranslate.models.ModelStore
import com.vitranslate.speech.RecognizerFactory
import com.vitranslate.translate.TextTranslator
import com.vitranslate.tts.Speaker
import com.vitranslate.update.UpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Hand-wired dependencies; small enough not to need a DI framework yet. */
class AppContainer(val app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = AppSettings(app)
    val modelStore = ModelStore(app)
    /** Phone capability, for model defaults and threads. */
    val device = DeviceProfile.detect(app)
    val recognizerFactory = RecognizerFactory(modelStore, device.tier)
    val translator = TextTranslator()
    /** The phone's own voices. */
    val speaker by lazy { Speaker(app) }
    /** What conversations speak with: Kokoro for English when chosen, else the phone's voices. */
    val voices by lazy { VoiceRouter(speaker, settings, modelStore, device.tier) }
    val relay = RelayClient()
    private val database = AppDatabase.create(app)
    val transcripts = TranscriptRepository(database.transcriptDao())
    val phrases = database.phraseDao()
    val updates = UpdateManager(app, settings)
    /** Camera translation: pictures kept in history, exchange rates, and the relay's photo service. */
    val scans = database.scanDao()
    val rates = RatesRepository(app)
    val vision = VisionClient()
    /** A picture shared into the app from another one, waiting for the camera page to open it. */
    val sharedImage = MutableStateFlow<Uri?>(null)

    init {
        appScope.launch { database.transcriptDao().deleteEmptyConversations() }
        updates.schedule()
        appScope.launch { updates.check() }
    }
}

class ViTranslateApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
