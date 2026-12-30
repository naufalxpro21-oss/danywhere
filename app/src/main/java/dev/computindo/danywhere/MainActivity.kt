package dev.computindo.danywhere

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.computindo.danywhere.data.cookies.CookieExporter
import dev.computindo.danywhere.data.db.DownloadJobEntity
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.data.db.TranscriptEntity
import dev.computindo.danywhere.data.settings.AppSettings
import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.DownloadService
import dev.computindo.danywhere.download.FormatSelector
import dev.computindo.danywhere.download.LinkParser
import dev.computindo.danywhere.download.LoginRequiredException
import dev.computindo.danywhere.download.MediaMetadata
import dev.computindo.danywhere.download.MediaStoreSaver
import dev.computindo.danywhere.download.ParsedLink
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.YtDlpEngine
import dev.computindo.danywhere.download.platform.CarouselMediaItem
import dev.computindo.danywhere.download.platform.CarouselResult
import dev.computindo.danywhere.download.platform.InstagramApiClient
import dev.computindo.danywhere.sniffer.CurlParser
import dev.computindo.danywhere.sniffer.DetectedStream
import dev.computindo.danywhere.transcribe.TranscriptionService
import dev.computindo.danywhere.ui.browser.BrowserCacheHelper
import dev.computindo.danywhere.ui.browser.BrowserScreen
import dev.computindo.danywhere.ui.browser.DetectedStreamsSheet
import dev.computindo.danywhere.ui.browser.ManualInputSheet
import dev.computindo.danywhere.ui.components.GlassNavBar
import dev.computindo.danywhere.ui.components.NavTabItem
import dev.computindo.danywhere.ui.components.StaticAuroraBackground
import dev.computindo.danywhere.ui.download.CarouselOptionsSheet
import dev.computindo.danywhere.ui.download.DownloadOptionsSheet
import dev.computindo.danywhere.ui.history.HistoryScreen
import dev.computindo.danywhere.ui.history.HistoryUiState
import dev.computindo.danywhere.ui.history.HistoryViewModel
import dev.computindo.danywhere.ui.home.HomeScreen
import dev.computindo.danywhere.ui.login.LoginRequiredSheet
import dev.computindo.danywhere.ui.login.LoginWebViewScreen
import dev.computindo.danywhere.ui.onboarding.BackgroundPermissionHelper
import dev.computindo.danywhere.ui.onboarding.BackgroundSetupScreen
import dev.computindo.danywhere.ui.settings.ConnectedAccountState
import dev.computindo.danywhere.ui.settings.SettingsScreen
import dev.computindo.danywhere.ui.share.ShareSheet
import dev.computindo.danywhere.ui.theme.DanywhereTheme
import dev.computindo.danywhere.ui.transcribe.TranscribeProgressScreen
import dev.computindo.danywhere.ui.transcribe.TranscriptResultScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
    private val incomingSharedText = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        extractSharedText(intent)
        val app = application as DanywhereApp
        setContent {
            DanywhereTheme {
                DanywhereRoot(
                    app = app,
                    sharedText = incomingSharedText.value,
                    onConsumeSharedText = { incomingSharedText.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractSharedText(intent)
    }

    private fun extractSharedText(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!shared.isNullOrBlank()) {
                incomingSharedText.value = shared
            }
        }
    }
}

private val MainTabs = listOf(
    NavTabItem("home", "Home", Icons.Rounded.Home),
    NavTabItem("browser", "Browser", Icons.Rounded.Language),
    NavTabItem("riwayat", "Riwayat", Icons.Rounded.History),
    NavTabItem("setelan", "Setelan", Icons.Rounded.Settings),
)

private val LoginPlatforms = listOf(
    Platform.TIKTOK,
    Platform.INSTAGRAM,
    Platform.FACEBOOK,
    Platform.THREADS,
)

@Composable
private fun DanywhereRoot(
    app: DanywhereApp,
    sharedText: String?,
    onConsumeSharedText: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedRoute by remember { mutableStateOf("home") }
    var browserEverOpened by remember { mutableStateOf(false) }
    var showBackgroundSetup by remember { mutableStateOf(false) }

    val hazeState = remember { HazeState() }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val historyViewModel = remember { HistoryViewModel(app.repository) }
    val historyState by historyViewModel.uiState.collectAsState(initial = HistoryUiState())
    val activeDownloads by app.repository.observeActiveDownloads().collectAsState(initial = emptyList())
    val transcripts by app.repository.observeTranscripts().collectAsState(initial = emptyList())
    val settings by app.settingsRepository.settings.collectAsState(initial = AppSettings())

    var fetchStatusText by remember { mutableStateOf<String?>(null) }
    var fetchErrorText by remember { mutableStateOf<String?>(null) }
    var pendingMetadata by remember { mutableStateOf<MediaMetadata?>(null) }
    var pendingCarousel by remember { mutableStateOf<CarouselResult?>(null) }

    // Slice 3 state: Share + Login
    var pendingShareLink by remember { mutableStateOf<ParsedLink?>(null) }
    var loginPrompt by remember { mutableStateOf<LoginRequiredException?>(null) }
    var activeLoginPlatform by remember { mutableStateOf<Platform?>(null) }
    var retryUrlAfterLogin by remember { mutableStateOf<String?>(null) }
    var accountsRefreshTick by remember { mutableIntStateOf(0) }

    // Slice 4 state: Browser + Sniffer + Manual Input
    var detectedStreams by remember { mutableStateOf<List<DetectedStream>>(emptyList()) }
    var showStreamsSheet by remember { mutableStateOf(false) }
    var showManualInputSheet by remember { mutableStateOf(false) }
    var isClearingCache by remember { mutableStateOf(false) }
    var cacheClearMessage by remember { mutableStateOf<String?>(null) }
    var browserBurnTrigger by remember { mutableIntStateOf(0) }

    // Slice 6 state: Transkrip viewer/progress + Server test
    var activeTranscriptId by remember { mutableStateOf<String?>(null) }
    var isTestingServer by remember { mutableStateOf(false) }
    var serverTestMessage by remember { mutableStateOf<String?>(null) }
    var serverTestOk by remember { mutableStateOf<Boolean?>(null) }

    // Setelan yt-dlp state
    var ytDlpVersion by remember { mutableStateOf("Belum dicek") }
    var ytDlpUpdateMessage by remember { mutableStateOf<String?>(null) }
    var isUpdatingYtDlp by remember { mutableStateOf(false) }

    var notificationGranted by remember {
        mutableStateOf(BackgroundPermissionHelper.isNotificationGranted(context))
    }
    var batteryUnrestricted by remember {
        mutableStateOf(BackgroundPermissionHelper.isIgnoringBatteryOptimizations(context))
    }

    val connectedAccounts = remember(accountsRefreshTick) {
        LoginPlatforms.map { p ->
            ConnectedAccountState(
                platform = p,
                isLoggedIn = CookieExporter.hasCookiesForPlatform(p),
            )
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationGranted = BackgroundPermissionHelper.isNotificationGranted(context)
                batteryUnrestricted = BackgroundPermissionHelper.isIgnoringBatteryOptimizations(context)
                accountsRefreshTick += 1
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationGranted = granted || BackgroundPermissionHelper.isNotificationGranted(context)
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            notificationGranted = true
        }
    }

    fun startTranscriptionFromUri(uri: Uri) {
        if (!notificationGranted) requestNotificationPermission()
        scope.launch {
            val id = UUID.randomUUID().toString()
            val label = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Audio lokal" } ?: "Audio lokal"
            val entity = TranscriptEntity(
                id = id,
                sourceLabel = "File lokal",
                title = label,
                status = JobStatus.QUEUED,
                progressPercent = 2,
            )
            app.repository.saveTranscript(entity)
            TranscriptionService.enqueueFromUri(context, id, label, uri)
            activeTranscriptId = id
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            startTranscriptionFromUri(uri)
        }
    }

    fun startTranscriptionFromUrl(raw: String) {
        val parsed = LinkParser.parse(raw)
        if (parsed == null) {
            fetchErrorText = "Link tidak valid. Tempel link http/https yang benar dulu."
            return
        }
        if (!notificationGranted) requestNotificationPermission()
        scope.launch {
            val id = UUID.randomUUID().toString()
            val title = "Transkrip ${parsed.platform.displayName}"
            val entity = TranscriptEntity(
                id = id,
                sourceLabel = parsed.url,
                title = title,
                status = JobStatus.QUEUED,
                progressPercent = 2,
            )
            app.repository.saveTranscript(entity)
            TranscriptionService.enqueueFromUrl(context, id, title, parsed.url)
            activeTranscriptId = id
        }
    }

    fun fetchLinkMetadata(raw: String) {
        val parsed = LinkParser.parse(raw)
        if (parsed == null) {
            fetchErrorText = "Link tidak valid. Tempel link http/https yang benar dulu."
            return
        }
        scope.launch {
            fetchErrorText = null
            fetchStatusText = "Lagi ambil info media dari ${parsed.platform.displayName}..."
            val cookieHeader = CookieExporter.exportCookieHeaderForPlatform(parsed.platform)
            try {
                if (parsed.platform == Platform.THREADS) {
                    val videoMeta = runCatching {
                        app.threadsExtractor.extract(parsed.url, cookieHeader = cookieHeader)
                    }.getOrNull()
                    if (videoMeta != null) {
                        pendingMetadata = videoMeta
                    } else {
                        pendingCarousel = app.carouselExtractor.extractPhotos(
                            url = parsed.url,
                            platform = Platform.THREADS,
                            cookieHeader = cookieHeader,
                        )
                    }
                    return@launch
                }

                val meta = CookieExporter.withTempCookieFile(context, parsed.platform) { cookieFile ->
                    app.ytDlpEngine.fetchMetadata(parsed, cookieFile = cookieFile)
                }
                pendingMetadata = meta
            } catch (e: LoginRequiredException) {
                val hasActiveSession = CookieExporter.hasSessionCookie(e.platform)
                if (e.platform == Platform.INSTAGRAM && InstagramApiClient.extractShortcode(parsed.url) != null) {
                    val apiAttempt = runCatching {
                        val json = InstagramApiClient.fetchMediaInfoJson(parsed.url, cookieHeader)
                        val videoPair = InstagramApiClient.parseVideoMetadataFromApiJson(parsed.url, json)
                        val carousel = InstagramApiClient.parseCarouselFromApiJson(parsed.url, json)
                        videoPair to carousel
                    }
                    val pair = apiAttempt.getOrNull()
                    if (pair?.first != null) {
                        val (directUrl, meta) = pair.first!!
                        val headers = buildMap {
                            if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
                            put("Referer", "https://www.instagram.com/")
                        }
                        if (!notificationGranted) requestNotificationPermission()
                        val isHls = directUrl.contains(".m3u8", ignoreCase = true)
                        val safeName = "${MediaStoreSaver.sanitizeFileName(meta.title)}.mp4"
                        val job = DownloadJobEntity(
                            id = UUID.randomUUID().toString(),
                            sourceUrl = directUrl,
                            title = safeName,
                            platform = "Instagram",
                            qualityLabel = if (isHls) "HLS" else "MP4",
                            mimeType = "video/mp4",
                            thumbnailUrl = meta.thumbnailUrl,
                            status = JobStatus.QUEUED,
                        )
                        app.repository.saveDownloadJob(job)
                        DownloadService.enqueueStream(context, job, directUrl, headers, isHls, safeName)
                        snackbarHostState.showSnackbar("Download dimulai: $safeName")
                        return@launch
                    }
                    if (pair?.second != null) {
                        pendingCarousel = pair.second
                        return@launch
                    }
                    if (e.usedCookies && hasActiveSession) {
                        val apiErr = apiAttempt.exceptionOrNull()?.message.orEmpty()
                        fetchErrorText = if (apiErr.isNotBlank()) {
                            "Sesi login Instagram sudah aktif, tapi media tetap ditolak: $apiErr"
                        } else {
                            "Sesi login Instagram sudah aktif, tapi konten ini tidak bisa diakses (pastikan akun sudah follow atau tidak dibatasi)."
                        }
                        return@launch
                    }
                }
                if (e.usedCookies && hasActiveSession) {
                    fetchErrorText = "Sesi login ${e.platform.displayName} sudah aktif, tapi ${e.platform.displayName} tetap menolak akses ke konten ini. Pastikan akun punya akses atau coba ulang beberapa saat lagi."
                } else {
                    loginPrompt = e
                }
            } catch (t: Throwable) {
                val rawMsg = t.message.orEmpty()
                if (YtDlpEngine.isPhotoOnlyMessage(rawMsg) || parsed.platform in listOf(Platform.X, Platform.INSTAGRAM, Platform.PINTEREST)) {
                    val carouselAttempt = runCatching {
                        app.carouselExtractor.extractPhotos(
                            url = parsed.url,
                            platform = parsed.platform,
                            cookieHeader = cookieHeader,
                        )
                    }
                    val carousel = carouselAttempt.getOrNull()
                    if (carousel != null) {
                        pendingCarousel = carousel
                        return@launch
                    }
                    if (YtDlpEngine.isPhotoOnlyMessage(rawMsg)) {
                        val fallbackErr = carouselAttempt.exceptionOrNull()?.message.orEmpty()
                        fetchErrorText = if (fallbackErr.isNotBlank()) {
                            fallbackErr
                        } else {
                            "Post ini berupa foto/carousel yang belum bisa diambil otomatis. Pastikan sudah login di Setelan → Akun terhubung."
                        }
                        return@launch
                    }
                }
                if (parsed.platform == Platform.INSTAGRAM &&
                    !CookieExporter.hasSessionCookie(Platform.INSTAGRAM) &&
                    (rawMsg.contains("private", ignoreCase = true) ||
                        rawMsg.contains("login", ignoreCase = true) ||
                        rawMsg.contains("empty media", ignoreCase = true) ||
                        rawMsg.contains("not granting access", ignoreCase = true))
                ) {
                    loginPrompt = LoginRequiredException(
                        sourceUrl = parsed.url,
                        platform = Platform.INSTAGRAM,
                        usedCookies = !cookieHeader.isNullOrBlank(),
                        message = "Sesi login Instagram belum aktif. Login dulu di Setelan → Akun terhubung.",
                    )
                    return@launch
                }
                fetchErrorText = YtDlpEngine.extractReadableError(rawMsg)
            } finally {
                fetchStatusText = null
            }
        }
    }

    fun downloadCarouselItems(result: CarouselResult, items: List<CarouselMediaItem>) {
        if (items.isEmpty()) return
        pendingCarousel = null
        scope.launch {
            fetchStatusText = "Menyimpan ${items.size} foto..."
            val cookieHeader = CookieExporter.exportCookieHeaderForPlatform(result.platform)
            val client = OkHttpClient()
            var savedCount = 0
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "carousel_tmp").apply { mkdirs() }
                items.forEachIndexed { idx, item ->
                    runCatching {
                        val req = Request.Builder().url(item.downloadUrl)
                            .header(
                                "User-Agent",
                                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
                            )
                            .apply {
                                if (!cookieHeader.isNullOrBlank()) header("Cookie", cookieHeader)
                            }
                            .build()
                        client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("HTTP ${resp.code}")
                            val body = resp.body ?: error("Kosong")
                            val temp = File(dir, "img_${UUID.randomUUID()}.${item.ext}")
                            try {
                                temp.outputStream().use { out -> body.byteStream().copyTo(out) }
                                val name = "${MediaStoreSaver.sanitizeFileName(result.title)}_${idx + 1}.${item.ext}"
                                MediaStoreSaver.saveToDownloads(
                                    context = context,
                                    sourceFile = temp,
                                    displayName = name,
                                    mimeType = item.mimeType,
                                    relativeSubfolder = settings.downloadFolder,
                                )
                                savedCount += 1
                            } finally {
                                temp.delete()
                            }
                        }
                    }
                }
            }
            fetchStatusText = null
            if (savedCount > 0) {
                snackbarHostState.showSnackbar("$savedCount foto tersimpan di ${settings.downloadFolder}")
            } else {
                fetchErrorText = "Gagal download foto. Coba login dulu di Setelan → Akun terhubung."
            }
        }
    }

    LaunchedEffect(sharedText) {
        if (!sharedText.isNullOrBlank()) {
            val parsed = LinkParser.parse(sharedText)
            if (parsed != null) {
                pendingShareLink = parsed
            } else {
                snackbarHostState.showSnackbar("Link yang dibagikan tidak valid.")
            }
            onConsumeSharedText()
        }
    }

    LaunchedEffect(selectedRoute) {
        if (selectedRoute == "setelan" && ytDlpVersion == "Belum dicek") {
            ytDlpVersion = runCatching { app.ytDlpEngine.currentVersion() }
                .getOrElse { "Gagal init: ${(it.message ?: "error").take(60)}" }
        }
    }

    fun startDownload(metadata: MediaMetadata, option: DownloadFormatOption) {
        if (!notificationGranted) requestNotificationPermission()
        scope.launch {
            val job = DownloadJobEntity(
                id = UUID.randomUUID().toString(),
                sourceUrl = metadata.sourceUrl,
                title = metadata.title,
                platform = metadata.platform.displayName,
                qualityLabel = option.label,
                mimeType = option.mimeType,
                thumbnailUrl = metadata.thumbnailUrl,
                totalBytes = option.estimatedBytes,
                status = JobStatus.QUEUED,
            )
            app.repository.saveDownloadJob(job)
            DownloadService.enqueue(context, job, option)
            pendingMetadata = null
            fetchErrorText = null
            snackbarHostState.showSnackbar("Download dimulai: ${option.label}")
        }
    }

    fun startStreamDownload(streamUrl: String, headers: Map<String, String>, isHls: Boolean, fileName: String) {
        if (!notificationGranted) requestNotificationPermission()
        scope.launch {
            val safeName = CurlParser.ensureExtension(fileName, CurlParser.suggestName(streamUrl))
            val job = DownloadJobEntity(
                id = UUID.randomUUID().toString(),
                sourceUrl = streamUrl,
                title = safeName,
                platform = if (isHls) "HLS" else "MP4",
                qualityLabel = if (isHls) "M3U8" else "MP4",
                mimeType = "video/mp4",
                status = JobStatus.QUEUED,
            )
            app.repository.saveDownloadJob(job)
            DownloadService.enqueueStream(context, job, streamUrl, headers, isHls, safeName)
            showStreamsSheet = false
            showManualInputSheet = false
            snackbarHostState.showSnackbar("Download stream dimulai: $safeName")
        }
    }

    fun retryJob(job: DownloadJobEntity) {
        if (!notificationGranted) requestNotificationPermission()
        scope.launch {
            val reset = historyViewModel.resetForRetry(job.id) ?: return@launch
            val isAudio = reset.mimeType.startsWith("audio/")
            val tier = reset.qualityLabel.removeSuffix("p").toIntOrNull()
            val expr = when {
                isAudio -> "bestaudio/best"
                tier != null -> "bestvideo[height<=${tier}][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=${tier}]+bestaudio/best[height<=${tier}]"
                else -> "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best"
            }
            DownloadService.enqueue(
                context,
                reset,
                DownloadFormatOption(
                    id = reset.qualityLabel.lowercase(),
                    label = reset.qualityLabel,
                    isAudioOnly = isAudio,
                    ytDlpFormatExpr = expr,
                    outputExt = if (isAudio) "mp3" else "mp4",
                    mimeType = reset.mimeType,
                    estimatedBytes = reset.totalBytes,
                ),
            )
            snackbarHostState.showSnackbar("Mengulang download...")
        }
    }

    fun exportTranscriptFile(title: String, content: String, ext: String, mimeType: String) {
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val safeName = "${MediaStoreSaver.sanitizeFileName(title)}.$ext"
                    val temp = File(dir, safeName)
                    temp.writeText(content, Charsets.UTF_8)
                    try {
                        MediaStoreSaver.saveToDownloads(
                            context = context,
                            sourceFile = temp,
                            displayName = safeName,
                            mimeType = mimeType,
                            relativeSubfolder = settings.downloadFolder,
                        )
                    } finally {
                        temp.delete()
                    }
                }
            }
            if (result.isSuccess) {
                snackbarHostState.showSnackbar("Disimpan sebagai .$ext di ${settings.downloadFolder}")
            } else {
                snackbarHostState.showSnackbar("Gagal export: ${result.exceptionOrNull()?.message ?: "error"}")
            }
        }
    }

    val activeTranscript = remember(activeTranscriptId, transcripts) {
        activeTranscriptId?.let { id -> transcripts.firstOrNull { it.id == id } }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState),
        ) {
            StaticAuroraBackground()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
                when {
                    activeLoginPlatform != null -> {
                        val platform = activeLoginPlatform!!
                        LoginWebViewScreen(
                            platform = platform,
                            onDone = {
                                val retryUrl = retryUrlAfterLogin
                                activeLoginPlatform = null
                                retryUrlAfterLogin = null
                                accountsRefreshTick += 1
                                scope.launch {
                                    snackbarHostState.showSnackbar("Login ${platform.displayName} tersimpan.")
                                }
                                if (!retryUrl.isNullOrBlank()) {
                                    fetchLinkMetadata(retryUrl)
                                }
                            },
                            onCancel = {
                                activeLoginPlatform = null
                                retryUrlAfterLogin = null
                            },
                        )
                    }

                    showBackgroundSetup -> {
                        BackgroundSetupScreen(
                            notificationGranted = notificationGranted,
                            batteryUnrestricted = batteryUnrestricted,
                            autostartConfirmed = settings.autostartConfirmed,
                            recentsLockedConfirmed = settings.recentsLockedConfirmed,
                            onRequestNotification = ::requestNotificationPermission,
                            onOpenBatterySettings = { BackgroundPermissionHelper.openBatterySettings(context) },
                            onOpenAutostart = { BackgroundPermissionHelper.openAutostartOrAppInfo(context) },
                            onToggleAutostartConfirmed = {
                                scope.launch {
                                    app.settingsRepository.setAutostartConfirmed(!settings.autostartConfirmed)
                                }
                            },
                            onToggleRecentsLocked = {
                                scope.launch {
                                    app.settingsRepository.setRecentsLockedConfirmed(!settings.recentsLockedConfirmed)
                                }
                            },
                            onDone = {
                                scope.launch { app.settingsRepository.setOnboardingCompleted(true) }
                                showBackgroundSetup = false
                            },
                        )
                    }

                    activeTranscript != null -> {
                        if (activeTranscript.status == JobStatus.DONE) {
                            TranscriptResultScreen(
                                transcript = activeTranscript,
                                onBack = { activeTranscriptId = null },
                                onCopyText = { text ->
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Transkrip", text))
                                    scope.launch { snackbarHostState.showSnackbar("Teks disalin ke clipboard.") }
                                },
                                onExportTxt = { title, content ->
                                    exportTranscriptFile(title, content, "txt", "text/plain")
                                },
                                onExportSrt = { title, content ->
                                    exportTranscriptFile(title, content, "srt", "application/x-subrip")
                                },
                            )
                        } else {
                            TranscribeProgressScreen(
                                transcript = activeTranscript,
                                onBack = { activeTranscriptId = null },
                                onCancel = {
                                    TranscriptionService.cancel(context, activeTranscript.id)
                                },
                            )
                        }
                    }

                    else -> {
                        if (selectedRoute == "browser" && !browserEverOpened) {
                            browserEverOpened = true
                        }
                        if (browserEverOpened) {
                            BrowserScreen(
                                detector = app.streamDetector,
                                detectedStreams = detectedStreams,
                                incognitoMode = settings.browserIncognito,
                                burnTrigger = browserBurnTrigger,
                                onStreamsChanged = { detectedStreams = app.streamDetector.listStreams() },
                                onOpenStreamsSheet = { showStreamsSheet = true },
                                onOpenManualInput = { showManualInputSheet = true },
                                onBurnData = {
                                    scope.launch {
                                        BrowserCacheHelper.clearBrowserCache(context, includeCookies = false)
                                        app.streamDetector.clear()
                                        detectedStreams = emptyList()
                                        snackbarHostState.showSnackbar("Tab, cache & stream browser dibersihkan. Login akun tetap aman.")
                                    }
                                },
                                hazeState = hazeState,
                                modifier = if (selectedRoute == "browser") {
                                    Modifier.fillMaxSize()
                                } else {
                                    Modifier.layout { measurable, constraints ->
                                        measurable.measure(constraints)
                                        layout(0, 0) {}
                                    }
                                },
                            )
                        }
                        when (selectedRoute) {
                            "home" -> HomeScreen(
                                hazeState = hazeState,
                                activeDownloads = activeDownloads,
                                fetchStatusText = fetchStatusText,
                                fetchErrorText = fetchErrorText,
                                needsBackgroundSetup = !notificationGranted || !batteryUnrestricted,
                                onOpenBackgroundSetup = { showBackgroundSetup = true },
                                onOpenSettings = { selectedRoute = "setelan" },
                                onDismissError = { fetchErrorText = null },
                                onDownloadClick = ::fetchLinkMetadata,
                                onCancelDownload = { job ->
                                    DownloadService.cancel(context, job.id)
                                    scope.launch { historyViewModel.markCancelled(job.id) }
                                },
                                onTranscribeLinkClick = ::startTranscriptionFromUrl,
                                onTranscribeFileClick = { audioPickerLauncher.launch("audio/*") },
                            )

                            "browser" -> Unit

                            "riwayat" -> HistoryScreen(
                                uiState = historyState,
                                transcripts = transcripts,
                                onQueryChange = historyViewModel::onQueryChange,
                                onCancelJob = { job ->
                                    DownloadService.cancel(context, job.id)
                                    scope.launch { historyViewModel.markCancelled(job.id) }
                                },
                                onRetryJob = ::retryJob,
                                onOpenTranscript = { tr -> activeTranscriptId = tr.id },
                                onCancelTranscript = { tr -> TranscriptionService.cancel(context, tr.id) },
                                onClearHistory = {
                                    scope.launch {
                                        historyViewModel.clearAll()
                                        snackbarHostState.showSnackbar("Riwayat dalam aplikasi dibersihkan. File tetap aman.")
                                    }
                                },
                            )

                            "setelan" -> SettingsScreen(
                                appVersionLabel = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                downloadFolder = settings.downloadFolder,
                                ytDlpVersion = ytDlpVersion,
                                ytDlpUpdateMessage = ytDlpUpdateMessage,
                                isUpdatingYtDlp = isUpdatingYtDlp,
                                serverUrl = settings.serverUrl,
                                hasSavedApiKey = settings.apiKeyCiphertext.isNotBlank(),
                                isTestingServer = isTestingServer,
                                serverTestMessage = serverTestMessage,
                                serverTestOk = serverTestOk,
                                connectedAccounts = connectedAccounts,
                                browserIncognito = settings.browserIncognito,
                                cacheClearMessage = cacheClearMessage,
                                isClearingCache = isClearingCache,
                                onToggleBrowserIncognito = { enabled ->
                                    scope.launch {
                                        app.settingsRepository.setBrowserIncognito(enabled)
                                        snackbarHostState.showSnackbar(
                                            if (enabled) "Mode Incognito aktif (no cache)." else "Mode Incognito dimatikan.",
                                        )
                                    }
                                },
                                onClearBrowserCache = {
                                    scope.launch {
                                        isClearingCache = true
                                        cacheClearMessage = null
                                        val freed = BrowserCacheHelper.clearBrowserCache(context, includeCookies = false)
                                        app.streamDetector.clear()
                                        detectedStreams = emptyList()
                                        browserBurnTrigger += 1
                                        val sizeText = FormatSelector.formatBytesHuman(freed) ?: "0 KB"
                                        cacheClearMessage = "Cache browser dibersihkan ($sizeText). Login akun tetap aman."
                                        isClearingCache = false
                                    }
                                },
                                onSaveServerConfig = { url, newApiKey ->
                                    scope.launch {
                                        app.settingsRepository.setServerUrl(url)
                                        if (!newApiKey.isNullOrBlank()) {
                                            val enc = runCatching { app.secureKeyStore.encrypt(newApiKey) }.getOrNull()
                                            if (enc != null) {
                                                app.settingsRepository.setEncryptedApiKey(enc.ciphertextB64, enc.ivB64)
                                                snackbarHostState.showSnackbar("Setelan server & API key tersimpan.")
                                            } else {
                                                snackbarHostState.showSnackbar("Gagal enkripsi API key di Keystore.")
                                            }
                                        } else {
                                            snackbarHostState.showSnackbar("URL server tersimpan.")
                                        }
                                    }
                                },
                                onTestServerConnection = { url ->
                                    scope.launch {
                                        isTestingServer = true
                                        serverTestMessage = null
                                        serverTestOk = null
                                        val res = app.transcriptionClient.checkHealth(url)
                                        isTestingServer = false
                                        serverTestOk = res.ok
                                        serverTestMessage = if (res.ok) {
                                            "Terhubung (${res.latencyMs} ms)${res.model?.let { " • $it" } ?: ""}"
                                        } else {
                                            "Gagal: ${res.error ?: "tidak bisa dijangkau"}"
                                        }
                                    }
                                },
                                onLoginAccount = { platform ->
                                    activeLoginPlatform = platform
                                },
                                onLogoutAccount = { platform ->
                                    CookieExporter.clearCookiesForPlatform(platform)
                                    accountsRefreshTick += 1
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Logout ${platform.displayName} selesai.")
                                    }
                                },
                                onCheckYtDlpVersion = {
                                    scope.launch {
                                        ytDlpVersion = "Mengecek..."
                                        ytDlpVersion = app.ytDlpEngine.currentVersion()
                                    }
                                },
                                onCheckYtDlpUpdate = {
                                    scope.launch {
                                        isUpdatingYtDlp = true
                                        ytDlpUpdateMessage = null
                                        val result = app.ytDlpEngine.updateYtDlp()
                                        ytDlpVersion = result.version
                                        ytDlpUpdateMessage = result.message
                                        isUpdatingYtDlp = false
                                    }
                                },
                                onOpenBackgroundSetup = { showBackgroundSetup = true },
                            )
                        }
                    }
                }
        }

        val hideChrome = showBackgroundSetup || activeLoginPlatform != null || activeTranscript != null
        if (!hideChrome) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp),
            )

            GlassNavBar(
                items = MainTabs,
                selectedRoute = selectedRoute,
                hazeState = hazeState,
                onSelect = { selectedRoute = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }

        // Bottom sheets overlay
        pendingMetadata?.let { meta ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { pendingMetadata = null },
                contentAlignment = Alignment.BottomCenter,
            ) {
                DownloadOptionsSheet(
                    metadata = meta,
                    hazeState = hazeState,
                    onDismiss = { pendingMetadata = null },
                    onConfirm = { option -> startDownload(meta, option) },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                )
            }
        }

        pendingCarousel?.let { carousel ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { pendingCarousel = null },
                contentAlignment = Alignment.BottomCenter,
            ) {
                CarouselOptionsSheet(
                    result = carousel,
                    hazeState = hazeState,
                    onDismiss = { pendingCarousel = null },
                    onConfirm = { selected -> downloadCarouselItems(carousel, selected) },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                )
            }
        }

        pendingShareLink?.let { link ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { pendingShareLink = null },
                contentAlignment = Alignment.BottomCenter,
            ) {
                ShareSheet(
                    parsedLink = link,
                    hazeState = hazeState,
                    onDownload = {
                        pendingShareLink = null
                        selectedRoute = "home"
                        fetchLinkMetadata(link.url)
                    },
                    onTranscribe = {
                        pendingShareLink = null
                        startTranscriptionFromUrl(link.url)
                    },
                    onDismiss = { pendingShareLink = null },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                )
            }
        }

        loginPrompt?.let { err ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { loginPrompt = null },
                contentAlignment = Alignment.BottomCenter,
            ) {
                LoginRequiredSheet(
                    sourceUrl = err.sourceUrl,
                    hazeState = hazeState,
                    onLoginClick = {
                        retryUrlAfterLogin = err.sourceUrl
                        activeLoginPlatform = err.platform
                        loginPrompt = null
                    },
                    onDismiss = { loginPrompt = null },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                )
            }
        }

        if (showStreamsSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { showStreamsSheet = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                DetectedStreamsSheet(
                    streams = detectedStreams,
                    hazeState = hazeState,
                    onDownloadStream = { stream ->
                        startStreamDownload(
                            streamUrl = stream.url,
                            headers = stream.headers,
                            isHls = stream.isHls,
                            fileName = CurlParser.suggestName(stream.url),
                        )
                    },
                    onDismiss = { showStreamsSheet = false },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                )
            }
        }

        if (showManualInputSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { showManualInputSheet = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                ManualInputSheet(
                    hazeState = hazeState,
                    onProcess = { raw ->
                        val parsed = CurlParser.parseCurl(raw)
                        val targetUrl = parsed.url ?: raw.trim().takeIf {
                            it.startsWith("http://", ignoreCase = true) ||
                                it.startsWith("https://", ignoreCase = true)
                        }
                        if (targetUrl.isNullOrBlank()) {
                            scope.launch { snackbarHostState.showSnackbar("URL atau perintah cURL nggak valid.") }
                        } else {
                            startStreamDownload(
                                streamUrl = targetUrl,
                                headers = parsed.headers,
                                isHls = CurlParser.isHlsUrl(targetUrl),
                                fileName = CurlParser.suggestName(targetUrl),
                            )
                        }
                    },
                    onDismiss = { showManualInputSheet = false },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                )
            }
        }
    }
}
