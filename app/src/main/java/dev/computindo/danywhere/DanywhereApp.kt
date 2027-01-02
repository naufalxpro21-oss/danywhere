package dev.computindo.danywhere

import android.app.Application
import dev.computindo.danywhere.data.cookies.CookieExporter
import dev.computindo.danywhere.data.db.DanywhereDatabase
import dev.computindo.danywhere.data.repository.DanywhereRepository
import dev.computindo.danywhere.data.settings.SettingsRepository
import dev.computindo.danywhere.download.YtDlpEngine
import dev.computindo.danywhere.download.platform.CarouselExtractor
import dev.computindo.danywhere.download.platform.ThreadsExtractor
import dev.computindo.danywhere.sniffer.AdBlockerEngine
import dev.computindo.danywhere.sniffer.FilterListRepository
import dev.computindo.danywhere.sniffer.StreamDetector
import dev.computindo.danywhere.transcribe.AndroidKeystoreCodec
import dev.computindo.danywhere.transcribe.CipherCodec
import dev.computindo.danywhere.transcribe.TranscriptionClient
import dev.computindo.danywhere.update.UpdateCheckScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class DanywhereApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: DanywhereDatabase
        private set
    lateinit var repository: DanywhereRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var ytDlpEngine: YtDlpEngine
        private set
    lateinit var threadsExtractor: ThreadsExtractor
        private set
    lateinit var carouselExtractor: CarouselExtractor
        private set
    lateinit var streamDetector: StreamDetector
        private set
    lateinit var adBlockerEngine: AdBlockerEngine
        private set
    lateinit var filterListRepository: FilterListRepository
        private set
    lateinit var secureKeyStore: CipherCodec
        private set
    lateinit var transcriptionClient: TranscriptionClient
        private set

    override fun onCreate() {
        super.onCreate()
        CookieExporter.sweepTempCookies(this)
        database = DanywhereDatabase.getInstance(this)
        repository = DanywhereRepository(
            downloadJobDao = database.downloadJobDao(),
            transcriptDao = database.transcriptDao(),
        )
        settingsRepository = SettingsRepository.create(this)
        ytDlpEngine = YtDlpEngine(this)
        threadsExtractor = ThreadsExtractor()
        carouselExtractor = CarouselExtractor()
        streamDetector = StreamDetector()
        adBlockerEngine = AdBlockerEngine()
        filterListRepository = FilterListRepository(this)
        secureKeyStore = AndroidKeystoreCodec()
        transcriptionClient = TranscriptionClient()
        appScope.launch {
            runCatching { ytDlpEngine.ensureInitialized() }
            runCatching {
                val enabled = settingsRepository.settings.first().autoCheckUpdatesEnabled
                if (enabled) {
                    UpdateCheckScheduler.schedule(this@DanywhereApp)
                } else {
                    UpdateCheckScheduler.cancel(this@DanywhereApp)
                }
            }
        }
    }

    fun launchBackground(block: suspend CoroutineScope.() -> Unit) {
        appScope.launch(block = block)
    }
}
