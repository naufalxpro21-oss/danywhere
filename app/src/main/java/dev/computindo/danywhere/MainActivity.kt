package dev.computindo.danywhere

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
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
import dev.computindo.danywhere.data.settings.AppLocaleApplier
import dev.computindo.danywhere.data.settings.AppSettings
import dev.computindo.danywhere.download.DownloadFormatOption
import dev.computindo.danywhere.download.DownloadService
import dev.computindo.danywhere.download.FormatSelector
import dev.computindo.danywhere.download.LinkParser
import dev.computindo.danywhere.download.LoginRequiredException
import dev.computindo.danywhere.download.MediaMetadata
import dev.computindo.danywhere.download.MediaStoreSaver
import dev.computindo.danywhere.download.NotificationThumbnailHelper
import dev.computindo.danywhere.download.ParsedLink
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.download.SaveDestination
import dev.computindo.danywhere.download.SaveTarget
import dev.computindo.danywhere.download.YtDlpEngine
import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import dev.computindo.danywhere.download.platform.CarouselMediaItem
import dev.computindo.danywhere.download.platform.CarouselResult
import dev.computindo.danywhere.download.platform.InstagramApiClient
import dev.computindo.danywhere.download.platform.InstagramWebViewExtractor
import dev.computindo.danywhere.download.platform.ThreadsExtractor
import dev.computindo.danywhere.download.platform.TikTokWebViewExtractor
import dev.computindo.danywhere.download.platform.XExtractor
import dev.computindo.danywhere.sniffer.AdBlockConfig
import dev.computindo.danywhere.sniffer.AdBlockMode
import dev.computindo.danywhere.sniffer.FilterListRepository
import dev.computindo.danywhere.sniffer.FilterListStatus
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
import dev.computindo.danywhere.ui.download.SaveDestinationSheet
import dev.computindo.danywhere.update.AppReleaseInfo
import dev.computindo.danywhere.update.AppUpdater
import dev.computindo.danywhere.update.UpdateCheckResult
import dev.computindo.danywhere.ui.history.HistoryScreen
import dev.computindo.danywhere.ui.history.HistoryUiState
import dev.computindo.danywhere.ui.history.HistoryViewModel
import dev.computindo.danywhere.ui.home.HomeScreen
import dev.computindo.danywhere.ui.login.LoginRequiredSheet
import dev.computindo.danywhere.ui.login.LoginWebViewScreen
import dev.computindo.danywhere.ui.onboarding.BackgroundPermissionHelper
import dev.computindo.danywhere.ui.onboarding.BackgroundSetupScreen
import dev.computindo.danywhere.ui.settings.AdBlockerSettingsScreen
import dev.computindo.danywhere.ui.settings.ConnectedAccountState
import dev.computindo.danywhere.ui.settings.SettingsScreen
import dev.computindo.danywhere.ui.settings.SettingsSubRoute
import dev.computindo.danywhere.ui.share.ShareSheet
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.DanywhereTheme
import dev.computindo.danywhere.ui.transcribe.TranscribeProgressScreen
import dev.computindo.danywhere.ui.transcribe.TranscriptResultScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private val incomingSharedText = mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleApplier.wrap(newBase))
    }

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
    Platform.X,
)

private sealed interface PendingSaveRequest {
    val titleLabel: String
    val initialBaseName: String
    val extensionBadge: String
    val isPrefixMode: Boolean

    data class YtDlp(
        val metadata: MediaMetadata,
        val option: DownloadFormatOption,
    ) : PendingSaveRequest {
        override val titleLabel = "Simpan media"
        override val initialBaseName = metadata.title
        override val extensionBadge = option.outputExt
        override val isPrefixMode = false
    }

    data class Stream(
        val streamUrl: String,
        val headers: Map<String, String>,
        val isHls: Boolean,
        val suggestedName: String,
        val platformLabel: String,
        val thumbnailUrl: String? = null,
    ) : PendingSaveRequest {
        override val titleLabel = "Simpan video"
        override val initialBaseName = SaveDestination.stripKnownExtension(suggestedName, "mp4")
        override val extensionBadge = "mp4"
        override val isPrefixMode = false
    }

    data class Carousel(
        val result: CarouselResult,
        val items: List<CarouselMediaItem>,
    ) : PendingSaveRequest {
        override val titleLabel = "Simpan ${items.size} foto"
        override val initialBaseName = result.title
        override val extensionBadge = items.firstOrNull()?.ext ?: "jpg"
        override val isPrefixMode = true
    }
}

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
    var settingsSubRoute by remember { mutableStateOf(SettingsSubRoute.None) }
    val showAdBlockSettings = settingsSubRoute == SettingsSubRoute.AdBlock
    var filterListStatus by remember { mutableStateOf(app.adBlockerEngine.currentFilterStatus()) }
    var isRefreshingFilterLists by remember { mutableStateOf(false) }
    var adBlockCounterTick by remember { mutableIntStateOf(0) }
    var filterScriptVersion by remember { mutableIntStateOf(0) }

    BackHandler(enabled = selectedRoute != "home" && settingsSubRoute == SettingsSubRoute.None) {
        selectedRoute = "home"
    }

    val hazeState = remember { HazeState() }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val historyViewModel = remember { HistoryViewModel(app.repository) }
    val xExtractor = remember { XExtractor() }
    val safeCarouselClient = remember {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(SafeRedirectInterceptor())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
    val settings by app.settingsRepository.settings.collectAsState(initial = AppSettings())

    var fetchStatusText by remember { mutableStateOf<String?>(null) }
    var fetchErrorText by remember { mutableStateOf<String?>(null) }
    var homeLinkText by remember { mutableStateOf("") }
    var pendingMetadata by remember { mutableStateOf<MediaMetadata?>(null) }
    var pendingCarousel by remember { mutableStateOf<CarouselResult?>(null) }
    var pendingSaveRequest by remember { mutableStateOf<PendingSaveRequest?>(null) }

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
    var browserCacheBytes by remember { mutableStateOf<Long?>(null) }
    var browserBurnTrigger by remember { mutableIntStateOf(0) }
    var pendingBrowserUrl by remember { mutableStateOf<String?>(null) }

    // App updater state (GitHub Releases, parallel HTTP Range download)
    var availableRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var isCheckingAppUpdate by remember { mutableStateOf(false) }
    var isDownloadingAppUpdate by remember { mutableStateOf(false) }
    var appUpdateMessage by remember { mutableStateOf<String?>(null) }
    var appUpdateProgressPercent by remember { mutableStateOf<Int?>(null) }
    var folderPickCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }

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
    var autostartDetected by remember {
        mutableStateOf(BackgroundPermissionHelper.checkAutostartStatus(context))
    }

    LaunchedEffect(Unit) {
        browserCacheBytes = BrowserCacheHelper.estimateCacheBytes(context)
    }

    val adBlockConfig = remember(
        settings.adBlockEnabled,
        settings.adBlockDefaultMode,
        settings.adBlockCosmeticFiltering,
        settings.adBlockBlockPopups,
        settings.adBlockStrictRedirectGuard,
        settings.adBlockBlockThirdPartyCookies,
        settings.adBlockFilterListIds,
        settings.adBlockCustomFilterUrls,
        settings.adBlockConfigJson,
        settings.adBlockCustomBlocked,
        settings.adBlockCustomAllowed,
    ) {
        val base = if (settings.adBlockConfigJson.isNotBlank()) {
            runCatching { AdBlockConfig.parseUbolSettingsJson(settings.adBlockConfigJson) }
                .getOrDefault(AdBlockConfig())
        } else {
            AdBlockConfig()
        }
        val parseDomains: (String) -> Set<String> = { raw ->
            raw.lineSequence()
                .mapNotNull { AdBlockConfig.normalizeHost(it) }
                .toSet()
        }
        val enabledIds = if (settings.adBlockFilterListIds.isBlank()) {
            FilterListRepository.DEFAULT_ENABLED_LIST_IDS
        } else {
            settings.adBlockFilterListIds
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        }
        val customUrls = settings.adBlockCustomFilterUrls
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .toSet()
        base.copy(
            enabled = settings.adBlockEnabled,
            defaultMode = AdBlockMode.fromKey(settings.adBlockDefaultMode),
            cosmeticFiltering = settings.adBlockCosmeticFiltering,
            blockPopups = settings.adBlockBlockPopups,
            strictRedirectGuard = settings.adBlockStrictRedirectGuard,
            blockThirdPartyCookies = settings.adBlockBlockThirdPartyCookies,
            enabledFilterListIds = enabledIds,
            customFilterListUrls = customUrls,
            customBlockedDomains = parseDomains(settings.adBlockCustomBlocked),
            customAllowedDomains = parseDomains(settings.adBlockCustomAllowed),
        )
    }

    LaunchedEffect(adBlockConfig) {
        app.adBlockerEngine.updateConfig(adBlockConfig)
        filterScriptVersion += 1
    }

    LaunchedEffect(adBlockConfig.enabledFilterListIds, adBlockConfig.customFilterListUrls) {
        val (cached, status) = app.filterListRepository.loadCached(
            enabledIds = adBlockConfig.enabledFilterListIds,
            customUrls = adBlockConfig.customFilterListUrls,
        )
        app.adBlockerEngine.updateFilterSet(cached, status)
        filterListStatus = status
        filterScriptVersion += 1
        if (adBlockConfig.enabled) {
            val refreshed = app.filterListRepository.refreshIfStale(
                enabledIds = adBlockConfig.enabledFilterListIds,
                customUrls = adBlockConfig.customFilterListUrls,
            )
            if (refreshed != null) {
                app.adBlockerEngine.updateFilterSet(refreshed.first, refreshed.second)
                filterListStatus = refreshed.second
                filterScriptVersion += 1
            }
        }
    }

    fun performBrowserCacheClear(fromBurn: Boolean) {
        scope.launch {
            isClearingCache = true
            cacheClearMessage = null
            if (!fromBurn) {
                // Close/reset the live WebView FIRST so file handles are released before deleting dirs (1-click full clear).
                browserBurnTrigger += 1
                delay(180L)
            }
            val freed = BrowserCacheHelper.clearBrowserCache(context, includeCookies = false)
            app.streamDetector.clear()
            detectedStreams = emptyList()
            browserCacheBytes = BrowserCacheHelper.estimateCacheBytes(context)
            val sizeText = FormatSelector.formatBytesHuman(freed) ?: "0 KB"
            cacheClearMessage = if (fromBurn) {
                "Dibakar dari Browser ($sizeText dibersihkan). Login akun tetap aman."
            } else {
                "Cache browser dibersihkan ($sizeText). Login akun tetap aman."
            }
            if (fromBurn) {
                snackbarHostState.showSnackbar("Tab, cache & stream browser dibersihkan ($sizeText). Login akun tetap aman.")
            }
            isClearingCache = false
        }
    }

    val connectedAccounts = remember(accountsRefreshTick) {
        LoginPlatforms.map { p ->
            ConnectedAccountState(
                platform = p,
                isLoggedIn = CookieExporter.hasSessionCookie(p),
            )
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        val cb = folderPickCallback
        folderPickCallback = null
        if (uri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            cb?.invoke(uri.toString())
        }
    }

    fun openUrlInBrowser(url: String) {
        loginPrompt = null
        pendingShareLink = null
        pendingMetadata = null
        pendingCarousel = null
        browserEverOpened = true
        pendingBrowserUrl = url
        selectedRoute = "browser"
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationGranted = BackgroundPermissionHelper.isNotificationGranted(context)
                batteryUnrestricted = BackgroundPermissionHelper.isIgnoringBatteryOptimizations(context)
                autostartDetected = BackgroundPermissionHelper.checkAutostartStatus(context)
                scope.launch {
                    browserCacheBytes = BrowserCacheHelper.estimateCacheBytes(context)
                }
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
            val platformUserAgent = if (
                parsed.platform == Platform.INSTAGRAM ||
                parsed.platform == Platform.TIKTOK ||
                parsed.platform == Platform.THREADS ||
                parsed.platform == Platform.X
            ) {
                CookieExporter.sanitizedUserAgent(context)
            } else {
                null
            }
            try {
                if (parsed.platform == Platform.THREADS) {
                    val unifiedAttempt = runCatching {
                        app.threadsExtractor.extractUnified(
                            url = parsed.url,
                            cookieHeader = cookieHeader,
                            userAgent = platformUserAgent,
                            context = context,
                        )
                    }
                    val unified = unifiedAttempt.getOrNull()
                    if (unified?.videoMetadata != null) {
                        val directUrl = unified.directVideoUrl
                        if (!directUrl.isNullOrBlank() && unified.videoMetadata.options.size == 1) {
                            val headers = buildMap<String, String> {
                                putAll(unified.videoHeaders)
                                if (unified.videoHeaders.keys.none { it.equals("referer", ignoreCase = true) }) {
                                    put("Referer", ThreadsExtractor.REFERER)
                                }
                            }
                            pendingSaveRequest = PendingSaveRequest.Stream(
                                streamUrl = directUrl,
                                headers = headers,
                                isHls = directUrl.contains(".m3u8", ignoreCase = true),
                                suggestedName = unified.videoMetadata.title,
                                platformLabel = "Threads",
                                thumbnailUrl = unified.videoMetadata.thumbnailUrl,
                            )
                        } else {
                            pendingMetadata = unified.videoMetadata
                        }
                        return@launch
                    }
                    if (unified?.carousel != null) {
                        pendingCarousel = unified.carousel
                        return@launch
                    }
                    val threadsErr = unifiedAttempt.exceptionOrNull()?.message
                    val carouselAttempt = runCatching {
                        app.carouselExtractor.extractPhotos(
                            url = parsed.url,
                            platform = Platform.THREADS,
                            cookieHeader = cookieHeader,
                            userAgent = platformUserAgent,
                        )
                    }
                    val carousel = carouselAttempt.getOrNull()
                    if (carousel != null) {
                        pendingCarousel = carousel
                        return@launch
                    }
                    throw IllegalStateException(
                        threadsErr?.takeIf { it.isNotBlank() }
                            ?: carouselAttempt.exceptionOrNull()?.message
                            ?: "Media Threads tidak ditemukan atau akses ditolak.",
                    )
                }

                if (parsed.platform == Platform.X) {
                    val xResult = runCatching {
                        xExtractor.extractUnified(
                            url = parsed.url,
                            userAgent = platformUserAgent,
                        )
                    }.getOrNull()
                    if (xResult != null && !xResult.fallbackToYtDlp) {
                        xResult.metadata?.let { meta ->
                            pendingMetadata = meta
                            return@launch
                        }
                        xResult.carousel?.let { carousel ->
                            pendingCarousel = carousel
                            return@launch
                        }
                    }
                }

                if (parsed.platform == Platform.INSTAGRAM) {
                    val apiAttempt = runCatching {
                        val json = if (InstagramApiClient.extractShortcode(parsed.url) != null) {
                            InstagramApiClient.fetchMediaInfoJson(parsed.url, cookieHeader, platformUserAgent)
                        } else {
                            InstagramApiClient.fetchStoryOrHighlightJson(parsed.url, cookieHeader, platformUserAgent)
                        }
                        if (json == null) null
                        else InstagramApiClient.parseVideoMetadataFromApiJson(parsed.url, json) to
                            InstagramApiClient.parseCarouselFromApiJson(parsed.url, json)
                    }
                    val pair = apiAttempt.getOrNull()
                    if (pair?.first != null) {
                        val (directUrl, meta) = pair.first!!
                        val headers = buildMap<String, String> {
                            if (!platformUserAgent.isNullOrBlank()) put("User-Agent", platformUserAgent)
                            put("Referer", "https://www.instagram.com/")
                        }
                        pendingSaveRequest = PendingSaveRequest.Stream(
                            streamUrl = directUrl,
                            headers = headers,
                            isHls = directUrl.contains(".m3u8", ignoreCase = true),
                            suggestedName = meta.title,
                            platformLabel = "Instagram",
                            thumbnailUrl = meta.thumbnailUrl,
                        )
                        return@launch
                    }
                    if (pair?.second != null) {
                        pendingCarousel = pair.second
                        return@launch
                    }
                }

                if (parsed.platform == Platform.TIKTOK) {
                    val fastMedia = runCatching {
                        TikTokWebViewExtractor.fetchFastViaHttp(
                            url = parsed.url,
                            cookieHeader = cookieHeader,
                            userAgent = platformUserAgent,
                        )
                    }.getOrNull()
                    fastMedia?.toCarouselResult(parsed.url)?.let { carousel ->
                        pendingCarousel = carousel
                        return@launch
                    }
                    fastMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                        val headers = buildMap<String, String> {
                            putAll(fastMedia.headers)
                            if (fastMedia.headers.keys.none { it.equals("cookie", ignoreCase = true) } && !cookieHeader.isNullOrBlank()) {
                                put("Cookie", cookieHeader)
                            }
                            if (fastMedia.headers.keys.none { it.equals("user-agent", ignoreCase = true) } && !platformUserAgent.isNullOrBlank()) {
                                put("User-Agent", platformUserAgent)
                            }
                            if (fastMedia.headers.keys.none { it.equals("referer", ignoreCase = true) }) {
                                put("Referer", TikTokWebViewExtractor.REFERER)
                            }
                        }
                        pendingSaveRequest = PendingSaveRequest.Stream(
                            streamUrl = directUrl,
                            headers = headers,
                            isHls = directUrl.contains(".m3u8", ignoreCase = true),
                            suggestedName = meta.title,
                            platformLabel = "TikTok",
                            thumbnailUrl = meta.thumbnailUrl,
                        )
                        return@launch
                    }
                    if (parsed.url.contains("/photo/", ignoreCase = true)) {
                        val wvMedia = runCatching {
                            TikTokWebViewExtractor.extract(context, parsed.url)
                        }.getOrNull()
                        wvMedia?.toCarouselResult(parsed.url)?.let { carousel ->
                            pendingCarousel = carousel
                            return@launch
                        }
                        fetchErrorText = "Foto slideshow TikTok belum bisa diambil. Coba buka lewat tab Browser."
                        return@launch
                    }
                }

                val meta = CookieExporter.withTempCookieFile(context, parsed.platform) { cookieFile ->
                    app.ytDlpEngine.fetchMetadata(
                        parsed = parsed,
                        cookieFile = cookieFile,
                        userAgent = platformUserAgent,
                        cookieHeader = cookieHeader,
                    )
                }
                pendingMetadata = meta
            } catch (e: LoginRequiredException) {
                val hasActiveSession = CookieExporter.hasSessionCookie(e.platform)
                if (e.platform == Platform.TIKTOK) {
                    val wvMedia = runCatching {
                        TikTokWebViewExtractor.extract(context, parsed.url)
                    }.getOrNull()
                    wvMedia?.toCarouselResult(parsed.url)?.let { carousel ->
                        pendingCarousel = carousel
                        return@launch
                    }
                    wvMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                        val headers = buildMap<String, String> {
                            putAll(wvMedia.headers)
                            if (wvMedia.headers.keys.none { it.equals("cookie", ignoreCase = true) } && !cookieHeader.isNullOrBlank()) {
                                put("Cookie", cookieHeader)
                            }
                            if (wvMedia.headers.keys.none { it.equals("user-agent", ignoreCase = true) } && !platformUserAgent.isNullOrBlank()) {
                                put("User-Agent", platformUserAgent)
                            }
                            if (wvMedia.headers.keys.none { it.equals("referer", ignoreCase = true) }) {
                                put("Referer", TikTokWebViewExtractor.REFERER)
                            }
                        }
                        pendingSaveRequest = PendingSaveRequest.Stream(
                            streamUrl = directUrl,
                            headers = headers,
                            isHls = directUrl.contains(".m3u8", ignoreCase = true),
                            suggestedName = meta.title,
                            platformLabel = "TikTok",
                            thumbnailUrl = meta.thumbnailUrl,
                        )
                        return@launch
                    }
                }
                if (e.platform == Platform.INSTAGRAM) {
                    val apiAttempt = runCatching {
                        val json = if (InstagramApiClient.extractShortcode(parsed.url) != null) {
                            InstagramApiClient.fetchMediaInfoJson(parsed.url, cookieHeader, platformUserAgent)
                        } else {
                            InstagramApiClient.fetchStoryOrHighlightJson(parsed.url, cookieHeader, platformUserAgent)
                        }
                        if (json == null) null
                        else InstagramApiClient.parseVideoMetadataFromApiJson(parsed.url, json) to
                            InstagramApiClient.parseCarouselFromApiJson(parsed.url, json)
                    }
                    val pair = apiAttempt.getOrNull()
                    if (pair?.first != null) {
                        val (directUrl, meta) = pair.first!!
                        val headers = buildMap {
                            if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
                            if (!platformUserAgent.isNullOrBlank()) put("User-Agent", platformUserAgent)
                            put("Referer", "https://www.instagram.com/")
                        }
                        pendingSaveRequest = PendingSaveRequest.Stream(
                            streamUrl = directUrl,
                            headers = headers,
                            isHls = directUrl.contains(".m3u8", ignoreCase = true),
                            suggestedName = meta.title,
                            platformLabel = "Instagram",
                            thumbnailUrl = meta.thumbnailUrl,
                        )
                        return@launch
                    }
                    if (pair?.second != null) {
                        pendingCarousel = pair.second
                        return@launch
                    }

                    // Fallback on-device WebView extractor (uses real Chrome TLS + CookieManager)
                    val wvMedia = runCatching {
                        InstagramWebViewExtractor.extract(context, parsed.url)
                    }.getOrNull()
                    wvMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                        val headers = buildMap {
                            if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
                            if (!platformUserAgent.isNullOrBlank()) put("User-Agent", platformUserAgent)
                            put("Referer", "https://www.instagram.com/")
                        }
                        pendingSaveRequest = PendingSaveRequest.Stream(
                            streamUrl = directUrl,
                            headers = headers,
                            isHls = directUrl.contains(".m3u8", ignoreCase = true),
                            suggestedName = meta.title,
                            platformLabel = "Instagram",
                            thumbnailUrl = meta.thumbnailUrl,
                        )
                        return@launch
                    }
                    wvMedia?.toCarouselResult(parsed.url)?.let { carousel ->
                        pendingCarousel = carousel
                        return@launch
                    }

                    if (e.usedCookies && hasActiveSession) {
                        val apiErr = apiAttempt.exceptionOrNull()?.message.orEmpty()
                        fetchErrorText = if (apiErr.isNotBlank()) {
                            "Sesi login Instagram aktif, tapi media tetap ditolak ($apiErr). Coba buka lewat tab Browser."
                        } else {
                            "Sesi login Instagram aktif, tapi konten ini tetap dibatasi. Coba buka lewat tab Browser atau cek apakah akun sudah follow."
                        }
                        return@launch
                    }
                }
                if (e.usedCookies && hasActiveSession) {
                    fetchErrorText = "Sesi login ${e.platform.displayName} sudah aktif, tapi ${e.platform.displayName} tetap menolak akses ke konten ini. Coba buka lewat tab Browser."
                } else {
                    loginPrompt = e
                }
            } catch (t: Throwable) {
                val rawMsg = t.message.orEmpty()
                if (parsed.platform == Platform.TIKTOK) {
                    val wvMedia = runCatching {
                        TikTokWebViewExtractor.extract(context, parsed.url)
                    }.getOrNull()
                    wvMedia?.toCarouselResult(parsed.url)?.let { fallbackCarousel ->
                        pendingCarousel = fallbackCarousel
                        return@launch
                    }
                    wvMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                        val headers = buildMap<String, String> {
                            putAll(wvMedia.headers)
                            if (wvMedia.headers.keys.none { it.equals("cookie", ignoreCase = true) } && !cookieHeader.isNullOrBlank()) {
                                put("Cookie", cookieHeader)
                            }
                            if (wvMedia.headers.keys.none { it.equals("user-agent", ignoreCase = true) } && !platformUserAgent.isNullOrBlank()) {
                                put("User-Agent", platformUserAgent)
                            }
                            if (wvMedia.headers.keys.none { it.equals("referer", ignoreCase = true) }) {
                                put("Referer", TikTokWebViewExtractor.REFERER)
                            }
                        }
                        pendingSaveRequest = PendingSaveRequest.Stream(
                            streamUrl = directUrl,
                            headers = headers,
                            isHls = directUrl.contains(".m3u8", ignoreCase = true),
                            suggestedName = meta.title,
                            platformLabel = "TikTok",
                            thumbnailUrl = meta.thumbnailUrl,
                        )
                        return@launch
                    }
                }
                if (YtDlpEngine.isPhotoOnlyMessage(rawMsg) || parsed.platform in listOf(Platform.X, Platform.INSTAGRAM, Platform.PINTEREST)) {
                    val carouselAttempt = runCatching {
                        app.carouselExtractor.extractPhotos(
                            url = parsed.url,
                            platform = parsed.platform,
                            cookieHeader = cookieHeader,
                            userAgent = platformUserAgent,
                        )
                    }
                    val carousel = carouselAttempt.getOrNull()
                    if (carousel != null) {
                        pendingCarousel = carousel
                        return@launch
                    }
                    if (parsed.platform == Platform.INSTAGRAM) {
                        val wvMedia = runCatching {
                            InstagramWebViewExtractor.extract(context, parsed.url)
                        }.getOrNull()
                        wvMedia?.toCarouselResult(parsed.url)?.let { fallbackCarousel ->
                            pendingCarousel = fallbackCarousel
                            return@launch
                        }
                        wvMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                            val headers = buildMap {
                                if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
                                if (!platformUserAgent.isNullOrBlank()) put("User-Agent", platformUserAgent)
                                put("Referer", "https://www.instagram.com/")
                            }
                            pendingSaveRequest = PendingSaveRequest.Stream(
                                streamUrl = directUrl,
                                headers = headers,
                                isHls = directUrl.contains(".m3u8", ignoreCase = true),
                                suggestedName = meta.title,
                                platformLabel = "Instagram",
                                thumbnailUrl = meta.thumbnailUrl,
                            )
                            return@launch
                        }
                    }
                    if (YtDlpEngine.isPhotoOnlyMessage(rawMsg)) {
                        val fallbackErr = carouselAttempt.exceptionOrNull()?.message.orEmpty()
                        fetchErrorText = if (fallbackErr.isNotBlank()) {
                            fallbackErr
                        } else {
                            "Post ini berupa foto/carousel yang belum bisa diambil otomatis. Coba buka lewat tab Browser."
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

    fun downloadCarouselItems(result: CarouselResult, items: List<CarouselMediaItem>, target: SaveTarget) {
        if (items.isEmpty()) return
        pendingCarousel = null
        scope.launch {
            if (target.makeDefault) {
                app.settingsRepository.setDownloadFolder(target.relativeSubfolder)
                app.settingsRepository.setDownloadTreeUri(target.treeUri)
            }
            fetchStatusText = "Menyimpan ${items.size} foto..."
            val cookieHeader = CookieExporter.exportCookieHeaderForPlatform(result.platform)
            val ua = CookieExporter.defaultUserAgent(context)
            var savedCount = 0
            var firstSavedUri: Uri? = null
            var firstSavedMime: String = "image/jpeg"
            var firstPreviewBitmap: Bitmap? = null
            val folderLabel = SaveDestination.folderDisplayLabel(target.relativeSubfolder, target.treeUri)
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "carousel_tmp").apply { mkdirs() }
                items.forEachIndexed { idx, item ->
                    runCatching {
                        val req = Request.Builder().url(item.downloadUrl)
                            .header("User-Agent", ua)
                            .apply {
                                if (!cookieHeader.isNullOrBlank()) header("Cookie", cookieHeader)
                            }
                            .build()
                        safeCarouselClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("HTTP ${resp.code}")
                            val body = resp.body ?: error("Kosong")
                            val temp = File(dir, "img_${UUID.randomUUID()}.${item.ext}")
                            try {
                                temp.outputStream().use { out -> body.byteStream().copyTo(out) }
                                val name = SaveDestination.resolveCarouselFileName(
                                    customPrefix = target.fileName,
                                    fallbackTitle = result.title,
                                    indexOneBased = idx + 1,
                                    ext = item.ext,
                                )
                                val savedUri = MediaStoreSaver.saveToTarget(
                                    context = context,
                                    sourceFile = temp,
                                    displayName = name,
                                    mimeType = item.mimeType,
                                    relativeSubfolder = target.relativeSubfolder,
                                    treeUri = target.treeUri,
                                )
                                if (firstSavedUri == null) {
                                    firstSavedUri = savedUri
                                    firstSavedMime = item.mimeType
                                    firstPreviewBitmap = NotificationThumbnailHelper.loadFromFile(temp, item.mimeType)
                                }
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
                val uriForNotif = firstSavedUri
                if (uriForNotif != null && NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                    val notifId = (result.sourceUrl.hashCode() and 0x7fffffff) % 100_000 + 3000
                    val openIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uriForNotif, firstSavedMime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val openPi = PendingIntent.getActivity(
                        context,
                        notifId,
                        openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = firstSavedMime
                        putExtra(Intent.EXTRA_STREAM, uriForNotif)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val sharePi = PendingIntent.getActivity(
                        context,
                        notifId + 1,
                        Intent.createChooser(shareIntent, context.getString(R.string.notif_share_chooser)),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    val builder = NotificationCompat.Builder(context, DownloadService.CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.stat_sys_download_done)
                        .setContentTitle(context.getString(R.string.notif_carousel_done_title, savedCount))
                        .setContentText(context.getString(R.string.notif_carousel_done_text, folderLabel))
                        .setAutoCancel(true)
                        .setContentIntent(openPi)
                        .addAction(0, context.getString(R.string.notif_action_open), openPi)
                        .addAction(0, context.getString(R.string.notif_action_share), sharePi)
                    firstPreviewBitmap?.let { bmp ->
                        builder.setLargeIcon(bmp)
                        builder.setStyle(
                            NotificationCompat.BigPictureStyle()
                                .bigPicture(bmp)
                                .bigLargeIcon(null as Bitmap?),
                        )
                    }
                    runCatching {
                        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                        nm.createNotificationChannel(
                            android.app.NotificationChannel(
                                DownloadService.CHANNEL_ID,
                                "Downloads",
                                android.app.NotificationManager.IMPORTANCE_LOW,
                            ),
                        )
                        NotificationManagerCompat.from(context).notify(notifId, builder.build())
                    }
                }
                snackbarHostState.showSnackbar("$savedCount foto tersimpan di $folderLabel")
            } else {
                fetchErrorText = "Gagal download foto. Coba login ulang atau buka lewat tab Browser."
            }
        }
    }

    LaunchedEffect(sharedText) {
        if (!sharedText.isNullOrBlank()) {
            val parsed = LinkParser.parse(sharedText)
            if (parsed != null) {
                if (LinkParser.shouldOpenInBrowser(parsed.platform)) {
                    openUrlInBrowser(parsed.url)
                    snackbarHostState.showSnackbar("Membuka link di Browser...")
                } else {
                    pendingShareLink = null
                    selectedRoute = "home"
                    homeLinkText = parsed.url
                    fetchErrorText = null
                    snackbarHostState.showSnackbar("Link ${parsed.platform.displayName} siap — ketuk Download atau Transkrip.")
                }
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

    fun startDownload(metadata: MediaMetadata, option: DownloadFormatOption, target: SaveTarget) {
        if (!notificationGranted) requestNotificationPermission()
        scope.launch {
            if (target.makeDefault) {
                app.settingsRepository.setDownloadFolder(target.relativeSubfolder)
                app.settingsRepository.setDownloadTreeUri(target.treeUri)
            }
            val displayName = SaveDestination.resolveDisplayName(target.fileName, metadata.title, option.outputExt)
            val job = DownloadJobEntity(
                id = UUID.randomUUID().toString(),
                sourceUrl = metadata.sourceUrl,
                title = displayName,
                platform = metadata.platform.displayName,
                qualityLabel = option.label,
                mimeType = option.mimeType,
                thumbnailUrl = metadata.thumbnailUrl,
                totalBytes = option.estimatedBytes,
                status = JobStatus.QUEUED,
            )
            app.repository.saveDownloadJob(job)
            if (FormatSelector.shouldUseDirectStream(option)) {
                val directUrl = option.directUrl!!
                val headers = buildMap<String, String> {
                    putAll(option.httpHeaders)
                }
                DownloadService.enqueueStream(
                    context = context,
                    job = job,
                    streamUrl = directUrl,
                    headers = headers,
                    isHls = directUrl.contains(".m3u8", ignoreCase = true),
                    fileName = displayName,
                    targetFolder = target.relativeSubfolder,
                    targetTreeUri = target.treeUri,
                )
            } else {
                DownloadService.enqueue(
                    context = context,
                    job = job,
                    option = option,
                    customFileName = displayName,
                    targetFolder = target.relativeSubfolder,
                    targetTreeUri = target.treeUri,
                )
            }
            pendingMetadata = null
            fetchErrorText = null
            snackbarHostState.showSnackbar("Download dimulai: $displayName")
        }
    }

    fun startStreamDownload(
        streamUrl: String,
        headers: Map<String, String>,
        isHls: Boolean,
        platformLabel: String,
        thumbnailUrl: String?,
        target: SaveTarget,
    ) {
        if (!notificationGranted) requestNotificationPermission()
        scope.launch {
            if (target.makeDefault) {
                app.settingsRepository.setDownloadFolder(target.relativeSubfolder)
                app.settingsRepository.setDownloadTreeUri(target.treeUri)
            }
            val safeName = SaveDestination.resolveDisplayName(target.fileName, CurlParser.suggestName(streamUrl), "mp4")
            val job = DownloadJobEntity(
                id = UUID.randomUUID().toString(),
                sourceUrl = streamUrl,
                title = safeName,
                platform = platformLabel,
                qualityLabel = if (isHls) "M3U8" else "MP4",
                mimeType = "video/mp4",
                thumbnailUrl = thumbnailUrl,
                status = JobStatus.QUEUED,
            )
            app.repository.saveDownloadJob(job)
            DownloadService.enqueueStream(
                context = context,
                job = job,
                streamUrl = streamUrl,
                headers = headers,
                isHls = isHls,
                fileName = safeName,
                targetFolder = target.relativeSubfolder,
                targetTreeUri = target.treeUri,
            )
            showStreamsSheet = false
            showManualInputSheet = false
            snackbarHostState.showSnackbar("Download dimulai: $safeName")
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

    val activeTranscript: TranscriptEntity? = activeTranscriptId?.let { id ->
        val transcriptList by app.repository.observeTranscripts().collectAsState(initial = emptyList())
        transcriptList.firstOrNull { it.id == id }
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
                            autostartDetected = autostartDetected,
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
                                isVisible = selectedRoute == "browser" && !showAdBlockSettings,
                                pendingOpenUrl = pendingBrowserUrl,
                                onConsumeOpenUrl = { pendingBrowserUrl = null },
                                burnTrigger = browserBurnTrigger,
                                adBlocker = app.adBlockerEngine,
                                filterScriptVersion = filterScriptVersion,
                                onOpenAdBlockSettings = { settingsSubRoute = SettingsSubRoute.AdBlock },
                                onAlwaysAllowRedirectHost = { host ->
                                    val norm = AdBlockConfig.normalizeHost(host)
                                    if (norm != null) {
                                        val nextAllowed = (adBlockConfig.customAllowedDomains + norm).sorted().joinToString("\n")
                                        val nextBlocked = (adBlockConfig.customBlockedDomains - norm).sorted().joinToString("\n")
                                        scope.launch {
                                            app.settingsRepository.setAdBlockCustomAllowed(nextAllowed)
                                            app.settingsRepository.setAdBlockCustomBlocked(nextBlocked)
                                        }
                                    }
                                },
                                onAlwaysBlockRedirectHost = { host ->
                                    val norm = AdBlockConfig.normalizeHost(host)
                                    if (norm != null) {
                                        val nextBlocked = (adBlockConfig.customBlockedDomains + norm).sorted().joinToString("\n")
                                        val nextAllowed = (adBlockConfig.customAllowedDomains - norm).sorted().joinToString("\n")
                                        scope.launch {
                                            app.settingsRepository.setAdBlockCustomBlocked(nextBlocked)
                                            app.settingsRepository.setAdBlockCustomAllowed(nextAllowed)
                                        }
                                    }
                                },
                                onDownloadCurrentPage = { pageUrl ->
                                    selectedRoute = "home"
                                    homeLinkText = pageUrl
                                    fetchLinkMetadata(pageUrl)
                                },
                                onStreamsChanged = { detectedStreams = app.streamDetector.listStreams() },
                                onOpenStreamsSheet = { showStreamsSheet = true },
                                onOpenManualInput = { showManualInputSheet = true },
                                onBurnData = { performBrowserCacheClear(fromBurn = true) },
                                hazeState = hazeState,
                                modifier = if (selectedRoute == "browser" && !showAdBlockSettings) {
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
                            "home" -> {
                                val homeActiveDownloads by app.repository.observeActiveDownloads().collectAsState(initial = emptyList())
                                HomeScreen(
                                    hazeState = hazeState,
                                    linkText = homeLinkText,
                                    onLinkTextChange = { homeLinkText = it },
                                    activeDownloads = homeActiveDownloads,
                                    fetchStatusText = fetchStatusText,
                                    fetchErrorText = fetchErrorText,
                                    needsBackgroundSetup = !notificationGranted || !batteryUnrestricted,
                                    onOpenBackgroundSetup = { showBackgroundSetup = true },
                                    onOpenSettings = {
                                        settingsSubRoute = SettingsSubRoute.None
                                        selectedRoute = "setelan"
                                    },
                                    onDismissError = { fetchErrorText = null },
                                    onDownloadClick = ::fetchLinkMetadata,
                                    onCancelDownload = { job ->
                                        DownloadService.cancel(context, job.id)
                                        scope.launch { historyViewModel.markCancelled(job.id) }
                                    },
                                    onTranscribeLinkClick = ::startTranscriptionFromUrl,
                                    onTranscribeFileClick = { audioPickerLauncher.launch("audio/*") },
                                )
                            }

                            "browser" -> Unit

                            "riwayat" -> {
                                val riwayatState by historyViewModel.uiState.collectAsState(initial = HistoryUiState())
                                val riwayatTranscripts by app.repository.observeTranscripts().collectAsState(initial = emptyList())
                                HistoryScreen(
                                    uiState = riwayatState,
                                    transcripts = riwayatTranscripts,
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
                                onDeleteSelectedJobs = { ids ->
                                    scope.launch {
                                        historyViewModel.deleteSelectedJobs(ids)
                                        snackbarHostState.showSnackbar("${ids.size} riwayat download dihapus. File tetap aman.")
                                    }
                                },
                                onDeleteSelectedTranscripts = { ids ->
                                    scope.launch {
                                        historyViewModel.deleteSelectedTranscripts(ids)
                                        snackbarHostState.showSnackbar("${ids.size} riwayat transkrip dihapus.")
                                    }
                                },
                                )
                            }

                            "setelan" -> SettingsScreen(
                                appVersionLabel = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                downloadFolder = SaveDestination.folderDisplayLabel(
                                    settings.downloadFolder,
                                    settings.downloadTreeUri.takeIf { it.isNotBlank() },
                                ),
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
                                onClearBrowserCache = { performBrowserCacheClear(fromBurn = false) },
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
                                adBlockStatusLabel = if (adBlockConfig.enabled) adBlockConfig.defaultMode.label else stringResource(R.string.status_off),
                                onOpenAdBlockSettings = { settingsSubRoute = SettingsSubRoute.AdBlock },
                                appUpdateMessage = appUpdateMessage,
                                appUpdateProgressPercent = appUpdateProgressPercent,
                                isCheckingAppUpdate = isCheckingAppUpdate,
                                isDownloadingAppUpdate = isDownloadingAppUpdate,
                                onCheckAppUpdate = {
                                    scope.launch {
                                        isCheckingAppUpdate = true
                                        appUpdateMessage = null
                                        appUpdateProgressPercent = null
                                        when (val res = AppUpdater.checkForUpdate(BuildConfig.VERSION_NAME)) {
                                            is UpdateCheckResult.UpdateAvailable -> {
                                                availableRelease = res.release
                                                appUpdateMessage = "Tersedia versi ${res.release.tagName}"
                                            }
                                            is UpdateCheckResult.UpToDate -> {
                                                appUpdateMessage = "Sudah versi terbaru (v${res.currentVersion})."
                                            }
                                            is UpdateCheckResult.NoReleaseYet -> {
                                                appUpdateMessage = res.message
                                            }
                                            is UpdateCheckResult.Error -> {
                                                appUpdateMessage = res.message
                                            }
                                        }
                                        isCheckingAppUpdate = false
                                    }
                                },
                                onPickDefaultFolder = {
                                    folderPickCallback = { pickedUri ->
                                        scope.launch {
                                            app.settingsRepository.setDownloadTreeUri(pickedUri)
                                            snackbarHostState.showSnackbar("Folder download default diperbarui.")
                                        }
                                    }
                                    folderPickerLauncher.launch(null)
                                },
                                browserCacheSizeLabel = browserCacheBytes?.let { FormatSelector.formatBytesHuman(it) ?: "0 KB" },
                                appLanguage = settings.appLanguage,
                                onSelectLanguage = { tag ->
                                    scope.launch {
                                        app.settingsRepository.setAppLanguage(tag)
                                        (context as? Activity)?.let { act ->
                                            AppLocaleApplier.apply(act, tag)
                                        }
                                    }
                                },
                                adBlockFilterCount = filterListStatus.loadedListCount,
                                backgroundReady = notificationGranted && batteryUnrestricted,
                                hasUpdateAvailable = availableRelease != null,
                                activeSubRoute = settingsSubRoute,
                                onNavigateSubRoute = { settingsSubRoute = it },
                            )
                        }
                    }
                }
        }

        if (showAdBlockSettings) {
            AdBlockerSettingsScreen(
                config = adBlockConfig,
                blockedCount = app.adBlockerEngine.blockedCount().also { _ -> adBlockCounterTick },
                filterStatus = filterListStatus,
                isRefreshingFilters = isRefreshingFilterLists,
                onToggleEnabled = { enabled ->
                    scope.launch { app.settingsRepository.setAdBlockEnabled(enabled) }
                },
                onSelectDefaultMode = { mode ->
                    scope.launch { app.settingsRepository.setAdBlockDefaultMode(mode.key) }
                },
                onToggleCosmetic = { enabled ->
                    scope.launch { app.settingsRepository.setAdBlockCosmeticFiltering(enabled) }
                },
                onToggleBlockPopups = { enabled ->
                    scope.launch { app.settingsRepository.setAdBlockBlockPopups(enabled) }
                },
                onToggleStrictRedirect = { enabled ->
                    scope.launch { app.settingsRepository.setAdBlockStrictRedirectGuard(enabled) }
                },
                onToggleBlockThirdPartyCookies = { enabled ->
                    scope.launch { app.settingsRepository.setAdBlockBlockThirdPartyCookies(enabled) }
                },
                onToggleFilterList = { listId, enabled ->
                    val next = adBlockConfig.enabledFilterListIds.toMutableSet()
                    if (enabled) next.add(listId) else next.remove(listId)
                    scope.launch { app.settingsRepository.setAdBlockFilterListIds(next.sorted().joinToString(",")) }
                },
                onSaveCustomFilterUrls = { raw ->
                    scope.launch { app.settingsRepository.setAdBlockCustomFilterUrls(raw) }
                },
                onRefreshFilterLists = {
                    scope.launch {
                        isRefreshingFilterLists = true
                        val (compiled, status) = app.filterListRepository.refreshNow(
                            enabledIds = adBlockConfig.enabledFilterListIds,
                            customUrls = adBlockConfig.customFilterListUrls,
                        )
                        app.adBlockerEngine.updateFilterSet(compiled, status)
                        filterListStatus = status
                        filterScriptVersion += 1
                        isRefreshingFilterLists = false
                    }
                },
                onSaveCustomBlocked = { raw ->
                    scope.launch { app.settingsRepository.setAdBlockCustomBlocked(raw) }
                },
                onSaveCustomAllowed = { raw ->
                    scope.launch { app.settingsRepository.setAdBlockCustomAllowed(raw) }
                },
                onRemoveCustomBlocked = { host ->
                    val next = (adBlockConfig.customBlockedDomains - host).sorted().joinToString("\n")
                    scope.launch { app.settingsRepository.setAdBlockCustomBlocked(next) }
                },
                onRemoveCustomAllowed = { host ->
                    val next = (adBlockConfig.customAllowedDomains - host).sorted().joinToString("\n")
                    scope.launch { app.settingsRepository.setAdBlockCustomAllowed(next) }
                },
                onImportUbolJson = { rawJson ->
                    runCatching {
                        val parsedCfg = AdBlockConfig.parseUbolSettingsJson(rawJson, adBlockConfig)
                        scope.launch {
                            app.settingsRepository.setAdBlockConfigJson(rawJson)
                            app.settingsRepository.setAdBlockDefaultMode(parsedCfg.defaultMode.key)
                        }
                        Unit
                    }
                },
                onResetCounter = {
                    app.adBlockerEngine.resetBlockedCount()
                    adBlockCounterTick += 1
                },
                onResetDefaults = {
                    scope.launch { app.settingsRepository.resetAdBlockDefaults() }
                },
                onBack = { settingsSubRoute = SettingsSubRoute.None },
                modifier = Modifier
                    .fillMaxSize()
                    .background(DanywhereColors.Background)
                    .statusBarsPadding(),
            )
        }

        val hideChrome = showBackgroundSetup || activeLoginPlatform != null || activeTranscript != null ||
            (selectedRoute == "setelan" && settingsSubRoute != SettingsSubRoute.None) || showAdBlockSettings
        if (!hideChrome) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp),
            )

            val localizedTabs = listOf(
                NavTabItem("home", stringResource(R.string.nav_home), Icons.Rounded.Home),
                NavTabItem("browser", stringResource(R.string.nav_browser), Icons.Rounded.Language),
                NavTabItem("riwayat", stringResource(R.string.nav_history), Icons.Rounded.History),
                NavTabItem("setelan", stringResource(R.string.nav_settings), Icons.Rounded.Settings),
            )
            GlassNavBar(
                items = localizedTabs,
                selectedRoute = selectedRoute,
                hazeState = hazeState,
                onSelect = { route ->
                    if (route != "setelan") settingsSubRoute = SettingsSubRoute.None
                    selectedRoute = route
                },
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
                    onConfirm = { option ->
                        pendingMetadata = null
                        pendingSaveRequest = PendingSaveRequest.YtDlp(meta, option)
                    },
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
                    onConfirm = { selected ->
                        pendingCarousel = null
                        pendingSaveRequest = PendingSaveRequest.Carousel(carousel, selected)
                    },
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
                        homeLinkText = link.url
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
                    onOpenInBrowser = { openUrlInBrowser(err.sourceUrl) },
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
                        showStreamsSheet = false
                        pendingSaveRequest = PendingSaveRequest.Stream(
                            streamUrl = stream.url,
                            headers = stream.headers,
                            isHls = stream.isHls,
                            suggestedName = stream.pageTitle?.takeIf { it.isNotBlank() } ?: CurlParser.suggestName(stream.url),
                            platformLabel = if (stream.isHls) "HLS" else "MP4",
                            thumbnailUrl = stream.thumbnailUrl,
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
                            val isHls = CurlParser.isHlsUrl(targetUrl)
                            showManualInputSheet = false
                            pendingSaveRequest = PendingSaveRequest.Stream(
                                streamUrl = targetUrl,
                                headers = parsed.headers,
                                isHls = isHls,
                                suggestedName = CurlParser.suggestName(targetUrl),
                                platformLabel = if (isHls) "HLS" else "MP4",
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

        pendingSaveRequest?.let { req ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { pendingSaveRequest = null },
                contentAlignment = Alignment.BottomCenter,
            ) {
                val previewThumb = when (req) {
                    is PendingSaveRequest.YtDlp -> req.metadata.thumbnailUrl
                    is PendingSaveRequest.Stream -> req.thumbnailUrl
                    is PendingSaveRequest.Carousel -> req.items.firstOrNull()?.thumbnailUrl
                }
                val previewPlay = when (req) {
                    is PendingSaveRequest.YtDlp -> req.metadata.previewUrl
                    is PendingSaveRequest.Stream -> req.streamUrl
                    is PendingSaveRequest.Carousel -> null
                }
                val previewHeaders = when (req) {
                    is PendingSaveRequest.YtDlp -> req.metadata.previewHeaders
                    is PendingSaveRequest.Stream -> req.headers
                    is PendingSaveRequest.Carousel -> emptyMap()
                }
                val previewIsHls = when (req) {
                    is PendingSaveRequest.YtDlp -> req.metadata.previewUrl?.contains(".m3u8", ignoreCase = true) == true
                    is PendingSaveRequest.Stream -> req.isHls
                    is PendingSaveRequest.Carousel -> false
                }
                val previewSubtitle = when (req) {
                    is PendingSaveRequest.YtDlp -> "${req.metadata.platform.displayName} • ${req.option.label}"
                    is PendingSaveRequest.Stream -> req.platformLabel
                    is PendingSaveRequest.Carousel -> "${req.result.platform.displayName} • ${req.items.size} item"
                }
                SaveDestinationSheet(
                    titleLabel = req.titleLabel,
                    initialBaseName = req.initialBaseName,
                    extensionBadge = req.extensionBadge,
                    isPrefixMode = req.isPrefixMode,
                    initialFolder = settings.downloadFolder,
                    initialTreeUri = settings.downloadTreeUri.takeIf { it.isNotBlank() },
                    hazeState = hazeState,
                    previewThumbnailUrl = previewThumb,
                    previewPlayUrl = previewPlay,
                    previewHeaders = previewHeaders,
                    previewIsHls = previewIsHls,
                    previewSubtitle = previewSubtitle,
                    onPickSystemFolder = { onPicked ->
                        folderPickCallback = onPicked
                        folderPickerLauncher.launch(null)
                    },
                    onDismiss = { pendingSaveRequest = null },
                    onConfirm = { target ->
                        pendingSaveRequest = null
                        when (req) {
                            is PendingSaveRequest.YtDlp -> startDownload(req.metadata, req.option, target)
                            is PendingSaveRequest.Stream -> startStreamDownload(
                                streamUrl = req.streamUrl,
                                headers = req.headers,
                                isHls = req.isHls,
                                platformLabel = req.platformLabel,
                                thumbnailUrl = req.thumbnailUrl,
                                target = target,
                            )
                            is PendingSaveRequest.Carousel -> downloadCarouselItems(req.result, req.items, target)
                        }
                    },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .clickable(enabled = false) {},
                )
            }
        }

        availableRelease?.let { rel ->
            val sizeLabel = FormatSelector.formatBytesHuman(rel.apkAsset.sizeBytes.takeIf { it > 0L }) ?: "-"
            AlertDialog(
                onDismissRequest = { if (!isDownloadingAppUpdate) availableRelease = null },
                title = { Text("Update ${rel.tagName} tersedia") },
                text = {
                    val notes = rel.releaseNotes.take(360).ifBlank { "Rilis terbaru siap dipasang." }
                    Text("Ukuran: $sizeLabel (download paralel 6 koneksi)\n\n$notes")
                },
                confirmButton = {
                    TextButton(
                        enabled = !isDownloadingAppUpdate,
                        onClick = {
                            if (!AppUpdater.canRequestPackageInstalls(context)) {
                                AppUpdater.openInstallPermissionSettings(context)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Izinkan instal dari sumber tidak dikenal, lalu ketuk Download lagi.")
                                }
                                return@TextButton
                            }
                            availableRelease = null
                            isDownloadingAppUpdate = true
                            appUpdateProgressPercent = 0
                            appUpdateMessage = "Menyiapkan download paralel..."
                            scope.launch {
                                val dl = runCatching {
                                    AppUpdater.downloadReleaseApk(context, rel) { prog ->
                                        appUpdateProgressPercent = prog.percent
                                        val spd = FormatSelector.formatBytesHuman(prog.speedBytesPerSec) ?: "0 KB"
                                        appUpdateMessage = "${prog.percent}% • $spd/s (${prog.connections} koneksi)"
                                    }
                                }
                                isDownloadingAppUpdate = false
                                dl.onSuccess { apk ->
                                    appUpdateProgressPercent = 100
                                    appUpdateMessage = "APK siap dipasang (${rel.tagName})."
                                    runCatching { AppUpdater.launchApkInstaller(context, apk) }
                                        .onFailure { err ->
                                            appUpdateMessage = "Gagal membuka installer: ${err.message}"
                                        }
                                }.onFailure { err ->
                                    appUpdateProgressPercent = null
                                    appUpdateMessage = "Gagal unduh APK: ${err.message}"
                                }
                            }
                        },
                    ) {
                        Text("Download & install")
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isDownloadingAppUpdate,
                        onClick = { availableRelease = null },
                    ) {
                        Text("Nanti")
                    }
                },
            )
        }
    }
}
