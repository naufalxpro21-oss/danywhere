package dev.computindo.danywhere.ui.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.R
import dev.computindo.danywhere.download.LinkParser
import dev.computindo.danywhere.download.ParsedLink
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.sniffer.AdBlockConfig
import dev.computindo.danywhere.sniffer.AdBlockerEngine
import dev.computindo.danywhere.sniffer.DetectedStream
import dev.computindo.danywhere.sniffer.StreamDetector
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.lang.ref.WeakReference
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private val QuickShortcuts = listOf(
    "Instagram" to "https://www.instagram.com/",
    "TikTok" to "https://www.tiktok.com/",
    "Facebook" to "https://m.facebook.com/",
    "X" to "https://x.com/",
    "YouTube" to "https://m.youtube.com/",
)

private class BrowserSwHolder(
    val adBlocker: AdBlockerEngine?,
    val detectorRef: WeakReference<StreamDetector>,
    val currentUrlRef: WeakReference<AtomicReference<String?>>,
    val userAgent: String,
    val onBlocked: WeakReference<() -> Unit>,
    val onStreamsChanged: WeakReference<() -> Unit>,
)

private class BrowserUiState(initialBlockedCount: Int) {
    var addressText by mutableStateOf("")
    var currentLoadedUrl by mutableStateOf<String?>(null)
    var homeForwardUrl by mutableStateOf<String?>(null)
    var loadProgress by mutableIntStateOf(0)
    var adBlockedCount by mutableIntStateOf(initialBlockedCount)
    var pendingRedirectPrompt by mutableStateOf<RedirectGuardVerdict.PromptUser?>(null)
    var shieldGlitchTick by mutableIntStateOf(0)
    var webViewGeneration by mutableIntStateOf(0)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)

    val allowedTempHosts: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    val currentUrlRef = AtomicReference<String?>(null)
    val webViewRef = AtomicReference<WebView?>(null)
    val swipeRefreshRef = AtomicReference<SwipeRefreshLayout?>(null)
    val scriptHandlerRef = AtomicReference<ScriptHandler?>(null)

    fun syncNavButtons(view: WebView?) {
        canGoBack = view?.canGoBack() == true || currentLoadedUrl != null
        canGoForward = view?.canGoForward() == true || (currentLoadedUrl == null && homeForwardUrl != null)
    }
}

private val browserSwInstalled = AtomicBoolean(false)

@Volatile
private var browserSwHolder: BrowserSwHolder? = null

@Composable
fun BrowserScreen(
    detector: StreamDetector,
    detectedStreams: List<DetectedStream>,
    incognitoMode: Boolean,
    isVisible: Boolean = true,
    pendingOpenUrl: String? = null,
    onConsumeOpenUrl: () -> Unit = {},
    burnTrigger: Int = 0,
    adBlocker: AdBlockerEngine? = null,
    filterScriptVersion: Int = 0,
    onOpenAdBlockSettings: () -> Unit = {},
    onAlwaysAllowRedirectHost: (String) -> Unit = {},
    onAlwaysBlockRedirectHost: (String) -> Unit = {},
    onDownloadCurrentPage: (String) -> Unit = {},
    onStreamsChanged: () -> Unit,
    onOpenStreamsSheet: () -> Unit,
    onOpenManualInput: () -> Unit,
    onBurnData: () -> Unit = {},
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val ui = remember { BrowserUiState(adBlocker?.blockedCount() ?: 0) }
    val parsedCurrentPage = remember(ui.currentLoadedUrl) {
        ui.currentLoadedUrl?.let { LinkParser.parse(it) }
            ?.takeIf { it.platform != Platform.WEB }
    }
    val clearInput: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    LaunchedEffect(filterScriptVersion) {
        if (filterScriptVersion > 0) {
            ui.webViewRef.get()?.let { registerDocStartScript(it, ui.scriptHandlerRef, adBlocker) }
        }
    }

    LaunchedEffect(burnTrigger) {
        if (burnTrigger > 0) {
            resetBrowserTab(ui, true, detector, onStreamsChanged, clearInput)
        }
    }

    LaunchedEffect(incognitoMode) {
        ui.webViewRef.get()?.settings?.let { s ->
            if (incognitoMode) {
                s.cacheMode = WebSettings.LOAD_NO_CACHE
                @Suppress("DEPRECATION")
                s.saveFormData = false
                resetBrowserTab(ui, true, detector, onStreamsChanged, clearInput)
            } else {
                s.cacheMode = WebSettings.LOAD_DEFAULT
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            browserSwHolder = null
            if (incognitoMode) {
                detector.clear()
                onStreamsChanged()
            }
            destroyWebViewInstance(ui.webViewRef, clearStorageAndCache = incognitoMode)
        }
    }

    LaunchedEffect(pendingOpenUrl) {
        if (!pendingOpenUrl.isNullOrBlank()) {
            navigateBrowser(ui, pendingOpenUrl, detector, onStreamsChanged, clearInput)
            onConsumeOpenUrl()
        }
    }

    BackHandler(enabled = isVisible && ui.currentLoadedUrl != null) {
        val wv = ui.webViewRef.get()
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
            ui.canGoBack = true
            ui.canGoForward = wv.canGoForward()
        } else {
            returnToHomeState(ui, detector, onStreamsChanged, clearInput)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            BrowserTopChrome(
                ui = ui,
                incognitoMode = incognitoMode,
                adBlocker = adBlocker,
                hasDetectedStreams = detectedStreams.isNotEmpty(),
                onNavigate = { raw, clearForward ->
                    navigateBrowser(ui, raw, detector, onStreamsChanged, clearInput, clearForward)
                },
                onReturnHome = { returnToHomeState(ui, detector, onStreamsChanged, clearInput) },
                onBurnTab = {
                    resetBrowserTab(ui, true, detector, onStreamsChanged, clearInput)
                    onBurnData()
                },
                onOpenAdBlockSettings = onOpenAdBlockSettings,
                onOpenManualInput = onOpenManualInput,
            )

            if (ui.currentLoadedUrl == null) {
                BrowserHomeEmptyState(
                    incognitoMode = incognitoMode,
                    onShortcutClick = { url ->
                        navigateBrowser(ui, url, detector, onStreamsChanged, clearInput)
                    },
                )
            } else {
                BrowserWebViewSection(
                    ui = ui,
                    detector = detector,
                    incognitoMode = incognitoMode,
                    adBlocker = adBlocker,
                    onStreamsChanged = onStreamsChanged,
                )
            }
        }

        ui.pendingRedirectPrompt?.let { prompt ->
            BrowserRedirectPromptDialog(
                prompt = prompt,
                ui = ui,
                adBlocker = adBlocker,
                onAlwaysAllowRedirectHost = onAlwaysAllowRedirectHost,
                onAlwaysBlockRedirectHost = onAlwaysBlockRedirectHost,
            )
        }

        BrowserFloatingActionPill(
            detectedStreams = detectedStreams,
            parsedCurrentPage = parsedCurrentPage,
            onOpenStreamsSheet = onOpenStreamsSheet,
            onDownloadCurrentPage = onDownloadCurrentPage,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun BrowserTopChrome(
    ui: BrowserUiState,
    incognitoMode: Boolean,
    adBlocker: AdBlockerEngine?,
    hasDetectedStreams: Boolean,
    onNavigate: (String, Boolean) -> Unit,
    onReturnHome: () -> Unit,
    onBurnTab: () -> Unit,
    onOpenAdBlockSettings: () -> Unit,
    onOpenManualInput: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DanywhereColors.Background.copy(alpha = 0.88f))
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BrowserAddressBar(
            addressText = ui.addressText,
            incognitoMode = incognitoMode,
            isPageOpen = ui.currentLoadedUrl != null,
            loadProgress = ui.loadProgress,
            onAddressChange = { ui.addressText = it },
            onSubmit = { onNavigate(ui.addressText, true) },
            onStopOrReload = {
                if (ui.loadProgress in 1..99) {
                    ui.webViewRef.get()?.stopLoading()
                    ui.loadProgress = 0
                } else {
                    ui.webViewRef.get()?.reload()
                }
            },
        )
        BrowserToolbarRow(
            ui = ui,
            incognitoMode = incognitoMode,
            adBlocker = adBlocker,
            hasDetectedStreams = hasDetectedStreams,
            onNavigate = onNavigate,
            onReturnHome = onReturnHome,
            onBurnTab = onBurnTab,
            onOpenAdBlockSettings = onOpenAdBlockSettings,
            onOpenManualInput = onOpenManualInput,
        )
    }
    BrowserProgressBar(loadProgress = ui.loadProgress)
}

@Composable
private fun BrowserAddressBar(
    addressText: String,
    incognitoMode: Boolean,
    isPageOpen: Boolean,
    loadProgress: Int,
    onAddressChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onStopOrReload: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DanywhereColors.Surface.copy(alpha = 0.94f))
            .border(
                1.dp,
                if (incognitoMode) DanywhereColors.AuroraViolet.copy(alpha = 0.45f)
                else Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(14.dp),
            )
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (incognitoMode) {
            Icon(
                painter = painterResource(R.drawable.ic_incognito),
                contentDescription = stringResource(R.string.browser_incognito_badge),
                tint = DanywhereColors.AuroraViolet,
                modifier = Modifier.size(18.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = DanywhereColors.OnSurfaceMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            if (addressText.isEmpty()) {
                Text(
                    text = stringResource(R.string.browser_url_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DanywhereColors.OnSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = addressText,
                onValueChange = onAddressChange,
                singleLine = true,
                textStyle = MonoSmallStyle.copy(color = DanywhereColors.OnSurface),
                cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (addressText.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { onAddressChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_clear),
                    tint = DanywhereColors.OnSurfaceMuted,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        if (isPageOpen) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onStopOrReload),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (loadProgress in 1..99) Icons.Rounded.Close else Icons.Rounded.Refresh,
                    contentDescription = if (loadProgress in 1..99) stringResource(R.string.action_cancel) else stringResource(R.string.browser_refresh_desc),
                    tint = DanywhereColors.OnSurface,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun BrowserToolbarRow(
    ui: BrowserUiState,
    incognitoMode: Boolean,
    adBlocker: AdBlockerEngine?,
    hasDetectedStreams: Boolean,
    onNavigate: (String, Boolean) -> Unit,
    onReturnHome: () -> Unit,
    onBurnTab: () -> Unit,
    onOpenAdBlockSettings: () -> Unit,
    onOpenManualInput: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backEnabled = ui.canGoBack || ui.currentLoadedUrl != null
        val forwardEnabled = ui.canGoForward || (ui.currentLoadedUrl == null && ui.homeForwardUrl != null)
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrowserIconBtn(Icons.Rounded.ArrowBack, stringResource(R.string.browser_back_desc), backEnabled) {
                val wv = ui.webViewRef.get()
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                    ui.canGoBack = true
                    ui.canGoForward = wv.canGoForward()
                } else if (ui.currentLoadedUrl != null) {
                    onReturnHome()
                }
            }
            BrowserIconBtn(Icons.Rounded.ArrowForward, stringResource(R.string.browser_forward_desc), forwardEnabled) {
                val wv = ui.webViewRef.get()
                if (ui.currentLoadedUrl == null && ui.homeForwardUrl != null) {
                    val next = ui.homeForwardUrl!!
                    ui.homeForwardUrl = null
                    onNavigate(next, false)
                } else if (wv != null && wv.canGoForward()) {
                    wv.goForward()
                    ui.canGoBack = true
                    ui.canGoForward = wv.canGoForward()
                }
            }
            BrowserIconBtn(Icons.Rounded.Home, stringResource(R.string.nav_home), ui.currentLoadedUrl != null) {
                onReturnHome()
            }
            BrowserIconBtn(
                Icons.Rounded.LocalFireDepartment,
                stringResource(R.string.browser_burn_desc),
                ui.currentLoadedUrl != null || hasDetectedStreams || ui.homeForwardUrl != null,
            ) {
                onBurnTab()
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (incognitoMode) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(DanywhereColors.AuroraViolet.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_incognito),
                        contentDescription = stringResource(R.string.browser_incognito_badge),
                        tint = DanywhereColors.AuroraViolet,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (adBlocker != null) {
                AdBlockShieldButton(
                    adBlocker = adBlocker,
                    blockedCount = ui.adBlockedCount,
                    glitchTick = ui.shieldGlitchTick,
                    onClick = onOpenAdBlockSettings,
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DanywhereColors.Surface.copy(alpha = 0.90f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenManualInput),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_code),
                    contentDescription = stringResource(R.string.browser_manual_input_desc),
                    tint = DanywhereColors.AuroraCyan,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun AdBlockShieldButton(
    adBlocker: AdBlockerEngine,
    blockedCount: Int,
    glitchTick: Int,
    onClick: () -> Unit,
) {
    var glitchActive by remember { mutableStateOf(false) }
    val glitchOffsetX = remember { Animatable(0f) }
    val glitchAlpha = remember { Animatable(1f) }

    LaunchedEffect(glitchTick) {
        if (glitchTick == 0) return@LaunchedEffect
        glitchActive = true
        val offsets = listOf(-4f, 4f, -3f, 2.5f, -1.5f, 0f)
        offsets.forEachIndexed { idx, dx ->
            glitchOffsetX.animateTo(dx, animationSpec = tween(durationMillis = 42))
            glitchAlpha.animateTo(
                if (idx % 2 == 0) 0.55f else 1f,
                animationSpec = tween(durationMillis = 36),
            )
        }
        glitchAlpha.snapTo(1f)
        glitchOffsetX.snapTo(0f)
        glitchActive = false
    }

    val shieldBorderColor = if (glitchActive) {
        DanywhereColors.AuroraEmerald
    } else {
        Color.White.copy(alpha = 0.12f)
    }
    val shieldBgColor = if (glitchActive) {
        DanywhereColors.AuroraEmerald.copy(alpha = 0.24f)
    } else {
        DanywhereColors.Surface.copy(alpha = 0.90f)
    }
    Row(
        modifier = Modifier
            .graphicsLayer {
                translationX = glitchOffsetX.value
                alpha = glitchAlpha.value
            }
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(shieldBgColor)
            .border(1.dp, shieldBorderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Shield,
            contentDescription = stringResource(R.string.browser_adblock_desc),
            tint = if (adBlocker.currentConfig().enabled) DanywhereColors.AuroraEmerald else DanywhereColors.OnSurfaceMuted,
            modifier = Modifier.size(16.dp),
        )
        if (blockedCount > 0) {
            Text(
                text = if (blockedCount > 99) "99+" else "$blockedCount",
                style = MonoSmallStyle,
                color = DanywhereColors.AuroraEmerald,
            )
        }
    }
}

@Composable
private fun BrowserProgressBar(loadProgress: Int) {
    if (loadProgress in 1..99) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.White.copy(alpha = 0.06f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(loadProgress / 100f)
                    .height(2.dp)
                    .background(DanywhereColors.AuroraCyan),
            )
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.08f)),
        )
    }
}

@Composable
private fun BrowserHomeEmptyState(
    incognitoMode: Boolean,
    onShortcutClick: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (incognitoMode) stringResource(R.string.settings_incognito_title) else stringResource(R.string.nav_browser),
            style = MaterialTheme.typography.headlineMedium,
            color = DanywhereColors.OnBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            text = if (incognitoMode) {
                "Tanpa riwayat & cache lokal. Cookie login tetap berbagi dengan WebView."
            } else {
                "Buka situs untuk login atau putar video agar terdeteksi otomatis."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = DanywhereColors.OnSurfaceMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, bottom = 22.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            QuickShortcuts.forEach { (label, url) ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = DanywhereColors.OnSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(DanywhereColors.Surface.copy(alpha = 0.88f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .clickable { onShortcutClick(url) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }

        Text(
            text = "Punya link M3U8 atau cURL? Ketuk ikon kode di atas.",
            style = MaterialTheme.typography.bodySmall,
            color = DanywhereColors.OnSurfaceMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 20.dp),
        )
    }
}

@Composable
private fun BrowserWebViewSection(
    ui: BrowserUiState,
    detector: StreamDetector,
    incognitoMode: Boolean,
    adBlocker: AdBlockerEngine?,
    onStreamsChanged: () -> Unit,
) {
    key(ui.webViewGeneration) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 96.dp),
            factory = { ctx ->
                val swipeLayout = createBrowserSwipeLayout(ctx)
                val webView = createBrowserWebView(
                    ctx = ctx,
                    ui = ui,
                    detector = detector,
                    incognitoMode = incognitoMode,
                    adBlocker = adBlocker,
                    onStreamsChanged = onStreamsChanged,
                )
                swipeLayout.addView(webView)
                swipeLayout.setOnChildScrollUpCallback { _, _ ->
                    webView.canScrollVertically(-1)
                }
                swipeLayout.setOnRefreshListener {
                    webView.reload()
                }
                ui.swipeRefreshRef.set(swipeLayout)
                swipeLayout
            },
            onRelease = { swipeLayout ->
                releaseBrowserSwipeLayout(swipeLayout, ui)
            },
        )
    }
}

@Composable
private fun BrowserRedirectPromptDialog(
    prompt: RedirectGuardVerdict.PromptUser,
    ui: BrowserUiState,
    adBlocker: AdBlockerEngine?,
    onAlwaysAllowRedirectHost: (String) -> Unit,
    onAlwaysBlockRedirectHost: (String) -> Unit,
) {
    var alwaysAllow by remember(prompt) { mutableStateOf(false) }
    var alwaysBlock by remember(prompt) { mutableStateOf(false) }

    fun applyAlwaysBlock() {
        onAlwaysBlockRedirectHost(prompt.targetHost)
        adBlocker?.recordBlocked()
        ui.adBlockedCount = adBlocker?.blockedCount() ?: (ui.adBlockedCount + 1)
        ui.shieldGlitchTick += 1
    }

    AlertDialog(
        onDismissRequest = { ui.pendingRedirectPrompt = null },
        containerColor = DanywhereColors.Surface,
        titleContentColor = DanywhereColors.OnSurface,
        textContentColor = DanywhereColors.OnSurfaceMuted,
        title = {
            Text(
                text = "Buka popup?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = prompt.targetHost,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DanywhereColors.OnSurface,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = prompt.targetUrl,
                    style = MonoSmallStyle,
                    color = DanywhereColors.OnSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            val next = !alwaysAllow
                            alwaysAllow = next
                            if (next) alwaysBlock = false
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = alwaysAllow,
                        onCheckedChange = { checked ->
                            alwaysAllow = checked
                            if (checked) alwaysBlock = false
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = DanywhereColors.AuroraEmerald,
                            uncheckedColor = DanywhereColors.OnSurfaceMuted,
                        ),
                    )
                    Text(
                        text = "Selalu izinkan situs ini",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DanywhereColors.OnSurface,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            val next = !alwaysBlock
                            alwaysBlock = next
                            if (next) alwaysAllow = false
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = alwaysBlock,
                        onCheckedChange = { checked ->
                            alwaysBlock = checked
                            if (checked) alwaysAllow = false
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = DanywhereColors.AuroraViolet,
                            uncheckedColor = DanywhereColors.OnSurfaceMuted,
                        ),
                    )
                    Text(
                        text = "Selalu tolak situs ini",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DanywhereColors.OnSurface,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (alwaysBlock) applyAlwaysBlock()
                    ui.pendingRedirectPrompt = null
                },
            ) {
                Text(text = stringResource(R.string.action_cancel), color = DanywhereColors.OnSurfaceMuted)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        alwaysBlock -> applyAlwaysBlock()
                        alwaysAllow -> {
                            onAlwaysAllowRedirectHost(prompt.targetHost)
                            ui.allowedTempHosts.add(prompt.targetHost)
                            ui.webViewRef.get()?.loadUrl(prompt.targetUrl)
                        }
                        else -> {
                            ui.allowedTempHosts.add(prompt.targetHost)
                            ui.webViewRef.get()?.loadUrl(prompt.targetUrl)
                        }
                    }
                    ui.pendingRedirectPrompt = null
                },
            ) {
                Text(text = "Oke", color = DanywhereColors.AuroraCyan)
            }
        },
    )
}

@Composable
private fun BrowserFloatingActionPill(
    detectedStreams: List<DetectedStream>,
    parsedCurrentPage: ParsedLink?,
    onOpenStreamsSheet: () -> Unit,
    onDownloadCurrentPage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (detectedStreams.isNotEmpty()) {
        BrowserStreamsPill(
            lead = detectedStreams.first(),
            streamCount = detectedStreams.size,
            onClick = onOpenStreamsSheet,
            modifier = modifier,
        )
    } else if (parsedCurrentPage != null) {
        BrowserDownloadPagePill(
            parsedCurrentPage = parsedCurrentPage,
            onClick = { onDownloadCurrentPage(parsedCurrentPage.url) },
            modifier = modifier,
        )
    }
}

@Composable
private fun BrowserStreamsPill(
    lead: DetectedStream,
    streamCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 92.dp, start = 20.dp, end = 20.dp)
            .defaultMinSize(minHeight = 48.dp)
            .clip(CircleShape)
            .background(DanywhereColors.SurfaceGlass.copy(alpha = 0.94f))
            .border(1.dp, DanywhereColors.AuroraCyan.copy(alpha = 0.45f), CircleShape)
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(DanywhereColors.SurfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (!lead.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = lead.thumbnailUrl,
                    contentDescription = lead.pageTitle ?: "Preview stream",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.DownloadForOffline,
                    contentDescription = null,
                    tint = DanywhereColors.AuroraCyan,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = stringResource(R.string.browser_streams_detected_fmt, streamCount),
                style = MaterialTheme.typography.labelLarge,
                color = DanywhereColors.OnSurface,
                maxLines = 1,
            )
            val metaLine = lead.pageTitle?.takeIf { it.isNotBlank() }
                ?: lead.pageHost?.takeIf { it.isNotBlank() }
                ?: lead.host.ifBlank { lead.qualityHint }
            Text(
                text = metaLine,
                style = MaterialTheme.typography.labelSmall,
                color = DanywhereColors.OnSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ExpandLess,
            contentDescription = null,
            tint = DanywhereColors.OnSurface.copy(alpha = 0.8f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun BrowserDownloadPagePill(
    parsedCurrentPage: ParsedLink,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 92.dp, start = 20.dp, end = 20.dp)
            .defaultMinSize(minHeight = 46.dp)
            .clip(CircleShape)
            .background(DanywhereColors.SurfaceGlass.copy(alpha = 0.94f))
            .border(1.dp, DanywhereColors.AuroraCyan.copy(alpha = 0.45f), CircleShape)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.DownloadForOffline,
            contentDescription = null,
            tint = DanywhereColors.AuroraCyan,
            modifier = Modifier.size(20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = stringResource(R.string.browser_download_page),
                style = MaterialTheme.typography.labelLarge,
                color = DanywhereColors.OnSurface,
                maxLines = 1,
            )
            Text(
                text = "Ambil via ${parsedCurrentPage.platform.displayName}",
                style = MaterialTheme.typography.labelSmall,
                color = DanywhereColors.OnSurfaceMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BrowserIconBtn(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) DanywhereColors.OnSurface else DanywhereColors.OnSurfaceMuted.copy(alpha = 0.42f),
            modifier = Modifier.size(19.dp),
        )
    }
}

private fun registerDocStartScript(
    wv: WebView?,
    scriptHandlerRef: AtomicReference<ScriptHandler?>,
    adBlocker: AdBlockerEngine?,
) {
    scriptHandlerRef.getAndSet(null)?.let { old -> runCatching { old.remove() } }
    val docStartScript = adBlocker?.documentStartScript().orEmpty()
    if (wv != null && docStartScript.isNotBlank() &&
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    ) {
        runCatching {
            scriptHandlerRef.set(WebViewCompat.addDocumentStartJavaScript(wv, docStartScript, setOf("*")))
        }
    }
}

private fun destroyWebViewInstance(
    webViewRef: AtomicReference<WebView?>,
    clearStorageAndCache: Boolean,
) {
    webViewRef.getAndSet(null)?.let { wv ->
        runCatching {
            wv.stopLoading()
            if (clearStorageAndCache) {
                wv.clearCache(true)
                wv.clearHistory()
                wv.clearFormData()
            }
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        }
    }
}

private fun returnToHomeState(
    ui: BrowserUiState,
    detector: StreamDetector,
    onStreamsChanged: () -> Unit,
    clearInput: () -> Unit,
) {
    val last = ui.currentLoadedUrl
    if (!last.isNullOrBlank()) {
        ui.homeForwardUrl = last
    }
    destroyWebViewInstance(ui.webViewRef, clearStorageAndCache = false)
    ui.webViewGeneration += 1
    ui.addressText = ""
    ui.currentLoadedUrl = null
    ui.currentUrlRef.set(null)
    ui.loadProgress = 0
    ui.canGoBack = false
    ui.canGoForward = ui.homeForwardUrl != null
    detector.clear()
    onStreamsChanged()
    clearInput()
}

private fun resetBrowserTab(
    ui: BrowserUiState,
    clearStorageAndCache: Boolean,
    detector: StreamDetector,
    onStreamsChanged: () -> Unit,
    clearInput: () -> Unit,
) {
    destroyWebViewInstance(ui.webViewRef, clearStorageAndCache)
    if (clearStorageAndCache) {
        runCatching { WebStorage.getInstance().deleteAllData() }
        ui.homeForwardUrl = null
    }
    ui.webViewGeneration += 1
    ui.addressText = ""
    ui.currentLoadedUrl = null
    ui.currentUrlRef.set(null)
    ui.loadProgress = 0
    ui.canGoBack = false
    ui.canGoForward = false
    detector.clear()
    onStreamsChanged()
    clearInput()
}

private fun navigateBrowser(
    ui: BrowserUiState,
    raw: String,
    detector: StreamDetector,
    onStreamsChanged: () -> Unit,
    clearInput: () -> Unit,
    clearForwardHome: Boolean = true,
) {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return
    val url = when {
        trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
        else -> "https://duckduckgo.com/?q=${URLEncoder.encode(trimmed, "UTF-8")}"
    }
    if (clearForwardHome) {
        ui.homeForwardUrl = null
    }
    ui.addressText = url
    ui.currentLoadedUrl = url
    ui.currentUrlRef.set(url)
    ui.loadProgress = 10
    ui.canGoBack = true
    detector.clear()
    onStreamsChanged()
    clearInput()
    ui.webViewRef.get()?.loadUrl(url)
}

private fun createBrowserSwipeLayout(ctx: Context): SwipeRefreshLayout =
    SwipeRefreshLayout(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setColorSchemeColors(DanywhereColors.AuroraCyan.toArgb())
        setProgressBackgroundColorSchemeColor(DanywhereColors.Surface.toArgb())
    }

@SuppressLint("SetJavaScriptEnabled")
private fun createBrowserWebView(
    ctx: Context,
    ui: BrowserUiState,
    detector: StreamDetector,
    incognitoMode: Boolean,
    adBlocker: AdBlockerEngine?,
    onStreamsChanged: () -> Unit,
): WebView = WebView(ctx).apply {
    layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )
    val cm = CookieManager.getInstance()
    cm.setAcceptCookie(true)
    val userAgent = settings.userAgentString
    browserSwHolder = BrowserSwHolder(
        adBlocker = adBlocker,
        detectorRef = WeakReference(detector),
        currentUrlRef = WeakReference(ui.currentUrlRef),
        userAgent = userAgent,
        onBlocked = WeakReference {
            adBlocker?.let { blocker ->
                post { ui.adBlockedCount = blocker.blockedCount() }
            }
        },
        onStreamsChanged = WeakReference {
            post { onStreamsChanged() }
        },
    )
    val allowInitial3p = adBlocker?.currentConfig()
        ?.shouldAllowThirdPartyCookiesForHost(ui.currentLoadedUrl) ?: true
    cm.setAcceptThirdPartyCookies(this, allowInitial3p)
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    settings.useWideViewPort = true
    settings.loadWithOverviewMode = true
    settings.javaScriptCanOpenWindowsAutomatically = false
    settings.setSupportMultipleWindows(true)
    if (incognitoMode) {
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        @Suppress("DEPRECATION")
        settings.saveFormData = false
    } else {
        settings.cacheMode = WebSettings.LOAD_DEFAULT
    }

    // Layer 3: document_start scriptlets (early CSS + MutationObserver + anti-popunder/overlay)
    registerDocStartScript(this, ui.scriptHandlerRef, adBlocker)
    installServiceWorkerGuard()

    webChromeClient = createBrowserWebChromeClient(ui, adBlocker)
    webViewClient = createBrowserWebViewClient(ui, cm, userAgent, detector, adBlocker, onStreamsChanged)
    ui.webViewRef.set(this)
    ui.currentLoadedUrl?.let { loadUrl(it) }
}

private fun installServiceWorkerGuard() {
    if (!browserSwInstalled.compareAndSet(false, true)) return
    runCatching {
        ServiceWorkerController.getInstance().setServiceWorkerClient(
            object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest?): WebResourceResponse? {
                    val holder = browserSwHolder ?: return super.shouldInterceptRequest(request)
                    val reqUrl = request?.url?.toString()
                    val activeBlocker = holder.adBlocker
                    val curUrl = holder.currentUrlRef.get()?.get()
                    val accept = request?.requestHeaders?.get("Accept")
                        ?: request?.requestHeaders?.get("accept")
                    if (reqUrl != null && activeBlocker != null &&
                        activeBlocker.shouldBlockRequest(reqUrl, curUrl, request.isForMainFrame, accept)
                    ) {
                        val payload = activeBlocker.neutralResponseFor(reqUrl, accept)
                        holder.onBlocked.get()?.invoke()
                        return WebResourceResponse(
                            payload.mimeType,
                            payload.encoding,
                            200,
                            "OK",
                            emptyMap(),
                            ByteArrayInputStream(payload.body),
                        )
                    }
                    val activeDetector = holder.detectorRef.get()
                    if (reqUrl != null && activeDetector != null &&
                        StreamDetector.isCandidateMediaRequest(reqUrl, request.requestHeaders ?: emptyMap())
                    ) {
                        val added = activeDetector.inspect(
                            url = reqUrl,
                            requestHeaders = request.requestHeaders ?: emptyMap(),
                            fallbackUserAgent = holder.userAgent,
                            fallbackReferer = curUrl,
                            cookieHeader = runCatching { CookieManager.getInstance().getCookie(reqUrl) }.getOrNull(),
                        )
                        if (added != null) {
                            holder.onStreamsChanged.get()?.invoke()
                        }
                    }
                    return super.shouldInterceptRequest(request)
                }
            },
        )
    }
}

private fun createBrowserWebChromeClient(
    ui: BrowserUiState,
    adBlocker: AdBlockerEngine?,
): WebChromeClient = object : WebChromeClient() {
    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        ui.loadProgress = newProgress.coerceIn(0, 100)
    }

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?,
    ): Boolean {
        val parent = view ?: return false
        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
        val hit = runCatching { parent.hitTestResult }.getOrNull()
        val popupView = WebView(parent.context)
        popupView.settings.javaScriptEnabled = false
        popupView.webViewClient = createPopupGuardWebViewClient(
            parent = parent,
            isUserGesture = isUserGesture,
            hitType = hit?.type ?: 0,
            hitExtra = hit?.extra,
            ui = ui,
            adBlocker = adBlocker,
        )
        transport.webView = popupView
        resultMsg.sendToTarget()
        return true
    }
}

private fun createPopupGuardWebViewClient(
    parent: WebView,
    isUserGesture: Boolean,
    hitType: Int,
    hitExtra: String?,
    ui: BrowserUiState,
    adBlocker: AdBlockerEngine?,
): WebViewClient = object : WebViewClient() {
    override fun shouldOverrideUrlLoading(
        pv: WebView?,
        req: WebResourceRequest?,
    ): Boolean {
        val target = req?.url?.toString().orEmpty()
        if (target.isNotBlank()) {
            val verdict = WebViewNavigationHelper.evaluateRedirectGuard(
                targetUrl = target,
                currentPageUrl = ui.currentUrlRef.get(),
                hasGesture = isUserGesture || (req?.hasGesture() == true),
                hitTestType = hitType,
                hitTestExtra = hitExtra,
                isPopupWindow = true,
                adBlocker = adBlocker,
                allowedTempHosts = ui.allowedTempHosts,
            )
            when (verdict) {
                RedirectGuardVerdict.Allow -> {
                    if (WebViewNavigationHelper.classifyNavigation(target) is NavigationAction.Allow) {
                        parent.post { parent.loadUrl(target) }
                    }
                }
                is RedirectGuardVerdict.BlockSilent -> {
                    parent.post {
                        ui.adBlockedCount = adBlocker?.blockedCount() ?: ui.adBlockedCount
                        ui.shieldGlitchTick += 1
                    }
                }
                is RedirectGuardVerdict.PromptUser -> {
                    parent.post {
                        ui.pendingRedirectPrompt = verdict
                    }
                }
            }
        }
        pv?.post { runCatching { pv.destroy() } }
        return true
    }
}

private fun createBrowserWebViewClient(
    ui: BrowserUiState,
    cm: CookieManager,
    userAgent: String,
    detector: StreamDetector,
    adBlocker: AdBlockerEngine?,
    onStreamsChanged: () -> Unit,
): WebViewClient = object : WebViewClient() {
    override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?,
    ): Boolean {
        val target = request?.url?.toString()
        if (!target.isNullOrBlank()) {
            val hit = runCatching { view?.hitTestResult }.getOrNull()
            val verdict = WebViewNavigationHelper.evaluateRedirectGuard(
                targetUrl = target,
                currentPageUrl = ui.currentUrlRef.get(),
                hasGesture = request.hasGesture(),
                hitTestType = hit?.type ?: 0,
                hitTestExtra = hit?.extra,
                isPopupWindow = false,
                adBlocker = adBlocker,
                allowedTempHosts = ui.allowedTempHosts,
            )
            when (verdict) {
                RedirectGuardVerdict.Allow -> Unit
                is RedirectGuardVerdict.BlockSilent -> {
                    ui.adBlockedCount = adBlocker?.blockedCount() ?: ui.adBlockedCount
                    ui.shieldGlitchTick += 1
                    return true
                }
                is RedirectGuardVerdict.PromptUser -> {
                    ui.pendingRedirectPrompt = verdict
                    return true
                }
            }
        }
        return when (val action = WebViewNavigationHelper.classifyNavigation(target)) {
            NavigationAction.Allow -> false
            is NavigationAction.LoadFallback -> {
                view?.loadUrl(action.url)
                true
            }
            NavigationAction.Block -> true
        }
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?,
    ): WebResourceResponse? {
        val reqUrl = request?.url?.toString()
        val accept = request?.requestHeaders?.get("Accept")
            ?: request?.requestHeaders?.get("accept")
        val reqHost = AdBlockConfig.normalizeHost(reqUrl)
        val isTempAllowedMainFrame = request?.isForMainFrame == true &&
            reqHost != null &&
            synchronized(ui.allowedTempHosts) {
                ui.allowedTempHosts.any { h -> reqHost == h || reqHost.endsWith(".$h") }
            }
        if (reqUrl != null && adBlocker != null && !isTempAllowedMainFrame &&
            adBlocker.shouldBlockRequest(reqUrl, ui.currentUrlRef.get(), request.isForMainFrame, accept)
        ) {
            val payload = adBlocker.neutralResponseFor(reqUrl, accept)
            view?.post { ui.adBlockedCount = adBlocker.blockedCount() }
            return WebResourceResponse(
                payload.mimeType,
                payload.encoding,
                200,
                "OK",
                emptyMap(),
                ByteArrayInputStream(payload.body),
            )
        }
        if (reqUrl != null && StreamDetector.isCandidateMediaRequest(reqUrl, request.requestHeaders ?: emptyMap())) {
            val added = detector.inspect(
                url = reqUrl,
                requestHeaders = request.requestHeaders ?: emptyMap(),
                fallbackUserAgent = userAgent,
                fallbackReferer = ui.currentUrlRef.get(),
                cookieHeader = runCatching { cm.getCookie(reqUrl) }.getOrNull(),
            )
            if (added != null) {
                view?.post { onStreamsChanged() }
            }
        }
        return super.shouldInterceptRequest(view, request)
    }

    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
        super.doUpdateVisitedHistory(view, url, isReload)
        applyVisitedUrl(ui, url)
        ui.syncNavButtons(view)
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (url == "about:blank") {
            applyVisitedUrl(ui, url)
        } else if (!url.isNullOrBlank()) {
            applyVisitedUrl(ui, url)
            val allow3p = adBlocker?.currentConfig()
                ?.shouldAllowThirdPartyCookiesForHost(url) ?: true
            view?.let { cm.setAcceptThirdPartyCookies(it, allow3p) }
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                adBlocker?.documentStartScript()?.takeIf { it.isNotBlank() }?.let { js ->
                    view?.evaluateJavascript(js, null)
                }
            }
        }
        ui.syncNavButtons(view)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        if (url == "about:blank") {
            applyVisitedUrl(ui, url)
        } else if (!url.isNullOrBlank()) {
            applyVisitedUrl(ui, url)
            val pageTitle = view?.title?.trim()
            probeDomMedia(view, url, pageTitle, cm, detector, onStreamsChanged)
            view?.postDelayed({
                if (ui.currentUrlRef.get() == url) {
                    probeDomMedia(view, url, pageTitle, cm, detector, onStreamsChanged)
                }
            }, 2_000L)
            adBlocker?.cosmeticInjectionJs(url)?.let { cssJs ->
                view?.evaluateJavascript(cssJs, null)
            }
        }
        ui.loadProgress = 100
        ui.swipeRefreshRef.get()?.isRefreshing = false
        ui.syncNavButtons(view)
        runCatching { cm.flush() }
    }

    override fun onRenderProcessGone(
        view: WebView?,
        detail: RenderProcessGoneDetail?,
    ): Boolean {
        ui.swipeRefreshRef.get()?.isRefreshing = false
        ui.webViewRef.compareAndSet(view, null)
        ui.webViewGeneration += 1
        return true
    }
}

private fun applyVisitedUrl(ui: BrowserUiState, url: String?) {
    if (url == "about:blank") {
        ui.currentUrlRef.set(null)
        ui.addressText = ""
        ui.currentLoadedUrl = null
    } else if (!url.isNullOrBlank()) {
        ui.currentUrlRef.set(url)
        ui.addressText = url
        ui.currentLoadedUrl = url
    }
}

private fun probeDomMedia(
    targetView: WebView?,
    url: String,
    pageTitle: String?,
    cm: CookieManager,
    detector: StreamDetector,
    onStreamsChanged: () -> Unit,
) {
    if (targetView == null) return
    targetView.evaluateJavascript(DOM_MEDIA_PROBE_JS) { raw ->
        val unquoted = runCatching {
            JSONObject("{\"v\":$raw}").optString("v")
        }.getOrNull() ?: return@evaluateJavascript
        val obj = runCatching { JSONObject(unquoted) }.getOrNull()
            ?: return@evaluateJavascript
        val cleaned = obj.optString("thumb").takeIf { it.startsWith("http") }
        var changed = detector.updatePageMetadata(url, pageTitle, cleaned)
        val mediaArr = obj.optJSONArray("media")
        if (mediaArr != null) {
            val pageHost = AdBlockConfig.normalizeHost(url)
            val pageCookie = runCatching { cm.getCookie(url) }.getOrNull()
            val currentUa = runCatching { targetView.settings.userAgentString }.getOrNull()
            for (i in 0 until mediaArr.length()) {
                val mUrl = mediaArr.optString(i).trim()
                if (!mUrl.startsWith("http") || mUrl.startsWith("blob:")) continue
                val added = detector.inspect(
                    url = mUrl,
                    fallbackUserAgent = currentUa,
                    fallbackReferer = url,
                    cookieHeader = pageCookie,
                    pageTitle = pageTitle,
                    thumbnailUrl = cleaned,
                    pageHost = pageHost,
                    forceMediaCandidate = true,
                )
                if (added != null) changed = true
            }
        }
        if (changed) {
            targetView.post { onStreamsChanged() }
        }
    }
}

private fun releaseBrowserSwipeLayout(swipeLayout: SwipeRefreshLayout, ui: BrowserUiState) {
    ui.scriptHandlerRef.getAndSet(null)?.let { old -> runCatching { old.remove() } }
    ui.swipeRefreshRef.compareAndSet(swipeLayout, null)
    val wv = (0 until swipeLayout.childCount)
        .map { swipeLayout.getChildAt(it) }
        .filterIsInstance<WebView>()
        .firstOrNull()
    if (wv != null) {
        ui.webViewRef.compareAndSet(wv, null)
        runCatching {
            wv.stopLoading()
            swipeLayout.removeView(wv)
            wv.destroy()
        }
    }
}

private val DOM_MEDIA_PROBE_JS = """
    (function() {
      try {
        var m = document.querySelector('meta[property="og:image"]');
        var vp = document.querySelector('video[poster]');
        var thumb = (m && m.content) || (vp && vp.poster) || '';
        var media = [];
        var seen = {};
        function addUrl(u) {
          if (!u || typeof u !== 'string') return;
          if (u.indexOf('http') !== 0 || u.indexOf('blob:') === 0) return;
          if (seen[u]) return;
          seen[u] = true;
          media.push(u);
        }
        document.querySelectorAll('video, video > source').forEach(function(el) {
          addUrl(el.currentSrc || el.src || '');
        });
        if (window.performance && performance.getEntriesByType) {
          performance.getEntriesByType('resource').forEach(function(e) {
            var name = e && e.name ? String(e.name) : '';
            var init = e && e.initiatorType ? String(e.initiatorType).toLowerCase() : '';
            if (init === 'video' || init === 'audio' ||
                name.toLowerCase().indexOf('.m3u8') !== -1 ||
                name.toLowerCase().indexOf('.mp4') !== -1) {
              addUrl(name);
            }
          });
        }
        return JSON.stringify({ thumb: thumb, media: media });
      } catch (err) {
        return JSON.stringify({ thumb: '', media: [] });
      }
    })();
""".trimIndent()