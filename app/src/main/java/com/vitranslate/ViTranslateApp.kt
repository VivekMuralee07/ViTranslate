package com.vitranslate

import android.app.Application
import com.vitranslate.core.AppSettings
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
    val recognizerFactory = RecognizerFactory(modelStore)
    val translator = TextTranslator()
    val speaker by lazy { Speaker(app) }
    private val database = AppDatabase.create(app)
    val transcripts = TranscriptRepository(database.transcriptDao())
    val updates = UpdateManager(app, settings)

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
