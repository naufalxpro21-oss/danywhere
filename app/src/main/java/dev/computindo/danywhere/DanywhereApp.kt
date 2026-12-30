package dev.computindo.danywhere

import android.app.Application
import dev.computindo.danywhere.data.db.DanywhereDatabase
import dev.computindo.danywhere.data.repository.DanywhereRepository
import dev.computindo.danywhere.data.settings.SettingsRepository
import dev.computindo.danywhere.download.YtDlpEngine
import dev.computindo.danywhere.sniffer.StreamDetector
import dev.computindo.danywhere.transcribe.AndroidKeystoreCodec
import dev.computindo.danywhere.transcribe.CipherCodec
import dev.computindo.danywhere.transcribe.TranscriptionClient

class DanywhereApp : Application() {
    lateinit var database: DanywhereDatabase
        private set
    lateinit var repository: DanywhereRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var ytDlpEngine: YtDlpEngine
        private set
    lateinit var streamDetector: StreamDetector
        private set
    lateinit var secureKeyStore: CipherCodec
        private set
    lateinit var transcriptionClient: TranscriptionClient
        private set

    override fun onCreate() {
        super.onCreate()
        database = DanywhereDatabase.getInstance(this)
        repository = DanywhereRepository(
            downloadJobDao = database.downloadJobDao(),
            transcriptDao = database.transcriptDao(),
        )
        settingsRepository = SettingsRepository.create(this)
        ytDlpEngine = YtDlpEngine(this)
        streamDetector = StreamDetector()
        secureKeyStore = AndroidKeystoreCodec()
        transcriptionClient = TranscriptionClient()
    }
}
