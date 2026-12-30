package dev.computindo.danywhere.ui.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.sniffer.DetectedStream
import dev.computindo.danywhere.sniffer.StreamDetector
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle
import java.util.concurrent.atomic.AtomicReference

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    detector: StreamDetector,
    detectedStreams: List<DetectedStream>,
    incognitoMode: Boolean,
    burnTrigger: Int = 0,
    onStreamsChanged: () -> Unit,
    onOpenStreamsSheet: () -> Unit,
    onOpenManualInput: () -> Unit,
    onBurnData: () -> Unit = {},
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var addressText by remember { mutableStateOf("") }
    var currentLoadedUrl by remember { mutableStateOf<String?>(null) }
    val currentUrlRef = remember { AtomicReference<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }

    fun resetBrowserTab(clearStorageAndCache: Boolean) {
        webViewRef?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.loadUrl("about:blank")
                if (clearStorageAndCache) {
                    wv.clearCache(true)
                    wv.clearHistory()
                    wv.clearFormData()
                    WebStorage.getInstance().deleteAllData()
                }
            }
        }
        addressText = ""
        currentLoadedUrl = null
        currentUrlRef.set(null)
        canGoBack = false
        canGoForward = false
        detector.clear()
        onStreamsChanged()
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    LaunchedEffect(burnTrigger) {
        if (burnTrigger > 0) {
            resetBrowserTab(clearStorageAndCache = true)
        }
    }

    LaunchedEffect(incognitoMode) {
        webViewRef?.settings?.let { s ->
            if (incognitoMode) {
                s.cacheMode = WebSettings.LOAD_NO_CACHE
                @Suppress("DEPRECATION")
                s.saveFormData = false
                resetBrowserTab(clearStorageAndCache = true)
            } else {
                s.cacheMode = WebSettings.LOAD_DEFAULT
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    if (incognitoMode) {
                        wv.clearCache(true)
                        wv.clearHistory()
                        wv.clearFormData()
                        WebStorage.getInstance().deleteAllData()
                        detector.clear()
                        onStreamsChanged()
                    }
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    fun navigate(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val url = when {
            trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://duckduckgo.com/?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
        }
        addressText = url
        currentLoadedUrl = url
        currentUrlRef.set(url)
        detector.clear()
        onStreamsChanged()
        focusManager.clearFocus()
        keyboardController?.hide()
        webViewRef?.loadUrl(url)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Browser Top Chrome
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DanywhereColors.Background.copy(alpha = 0.72f))
                    .border(1.dp, Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(DanywhereColors.Surface.copy(alpha = 0.90f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = DanywhereColors.OnSurfaceMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (addressText.isEmpty()) {
                            Text(
                                text = "Ketik alamat web atau tempel link...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DanywhereColors.OnSurfaceMuted,
                            )
                        }
                        BasicTextField(
                            value = addressText,
                            onValueChange = { addressText = it },
                            singleLine = true,
                            textStyle = MonoSmallStyle.copy(color = DanywhereColors.OnSurface),
                            cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { navigate(addressText) }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (addressText.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable { addressText = "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Hapus URL",
                                tint = DanywhereColors.OnSurfaceMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BrowserIconBtn(Icons.Rounded.ArrowBack, "Kembali", canGoBack) {
                            webViewRef?.let { wv ->
                                if (wv.canGoBack()) {
                                    wv.goBack()
                                }
                                canGoBack = wv.canGoBack()
                                canGoForward = wv.canGoForward()
                            }
                        }
                        BrowserIconBtn(Icons.Rounded.ArrowForward, "Maju", canGoForward) {
                            webViewRef?.let { wv ->
                                if (wv.canGoForward()) {
                                    wv.goForward()
                                }
                                canGoBack = wv.canGoBack()
                                canGoForward = wv.canGoForward()
                            }
                        }
                        BrowserIconBtn(Icons.Rounded.Refresh, "Muat ulang", currentLoadedUrl != null) {
                            webViewRef?.reload()
                        }
                        BrowserIconBtn(Icons.Rounded.LocalFireDepartment, "Burn tab & cache", currentLoadedUrl != null || detectedStreams.isNotEmpty()) {
                            resetBrowserTab(clearStorageAndCache = true)
                            onBurnData()
                        }
                    }

                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(DanywhereColors.Surface.copy(alpha = 0.85f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenManualInput)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (incognitoMode) {
                            Text(
                                text = "Incognito",
                                style = MaterialTheme.typography.labelSmall,
                                color = DanywhereColors.AuroraViolet,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = DanywhereColors.AuroraCyan,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Input manual",
                            style = MaterialTheme.typography.labelSmall,
                            color = DanywhereColors.AuroraCyan,
                        )
                    }
                }
            }

            if (currentLoadedUrl == null) {
                // Browser Empty State matching browser_kosong mockup
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 20.dp, end = 20.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FlatPanel(
                        modifier = Modifier.size(64.dp),
                        shape = RoundedCornerShape(18.dp),
                        borderColor = Color.White.copy(alpha = 0.14f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TravelExplore,
                            contentDescription = null,
                            tint = DanywhereColors.AuroraCyan,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(30.dp),
                        )
                    }
                    Text(
                        text = "Buka situs atau login di sini",
                        style = MaterialTheme.typography.headlineMedium,
                        color = DanywhereColors.OnBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    Text(
                        text = "Pakai browser ini buat ambil video yang butuh login atau deteksi stream otomatis.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DanywhereColors.OnSurface.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StepHint("1", DanywhereColors.AuroraViolet, "Ketik alamat web di atas lalu login ke akunmu kalau kontennya private.")
                        StepHint("2", DanywhereColors.AuroraCyan, "Putar videonya sebentar sampai muncul pill Video terdeteksi di bawah.")
                        StepHint("3", DanywhereColors.AuroraEmerald, "Punya link M3U8 atau cURL? Ketuk Input manual di pojok kanan atas.")
                    }
                }
            } else {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 96.dp),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            val userAgent = settings.userAgentString
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            if (incognitoMode) {
                                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                @Suppress("DEPRECATION")
                                settings.saveFormData = false
                            } else {
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                            }

                            runCatching {
                                ServiceWorkerController.getInstance().setServiceWorkerClient(
                                    object : ServiceWorkerClient() {
                                        override fun shouldInterceptRequest(request: WebResourceRequest?): WebResourceResponse? {
                                            val reqUrl = request?.url?.toString()
                                            if (reqUrl != null && StreamDetector.isCandidateMediaUrl(reqUrl)) {
                                                val added = detector.inspect(
                                                    url = reqUrl,
                                                    requestHeaders = request.requestHeaders ?: emptyMap(),
                                                    fallbackUserAgent = userAgent,
                                                    fallbackReferer = currentUrlRef.get(),
                                                    cookieHeader = runCatching { cm.getCookie(reqUrl) }.getOrNull(),
                                                )
                                                if (added != null) {
                                                    post { onStreamsChanged() }
                                                }
                                            }
                                            return super.shouldInterceptRequest(request)
                                        }
                                    },
                                )
                            }

                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString()
                                    if (reqUrl != null && StreamDetector.isCandidateMediaUrl(reqUrl)) {
                                        val added = detector.inspect(
                                            url = reqUrl,
                                            requestHeaders = request.requestHeaders ?: emptyMap(),
                                            fallbackUserAgent = userAgent,
                                            fallbackReferer = currentUrlRef.get(),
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
                                    if (!url.isNullOrBlank() && url != "about:blank") {
                                        currentUrlRef.set(url)
                                        addressText = url
                                        currentLoadedUrl = url
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    if (!url.isNullOrBlank() && url != "about:blank") {
                                        currentUrlRef.set(url)
                                        addressText = url
                                        currentLoadedUrl = url
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    if (!url.isNullOrBlank() && url != "about:blank") {
                                        currentUrlRef.set(url)
                                        addressText = url
                                        currentLoadedUrl = url
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                    runCatching { cm.flush() }
                                }
                            }
                            webViewRef = this
                            currentLoadedUrl?.let { loadUrl(it) }
                        }
                    },
                )
            }
        }

        if (detectedStreams.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 104.dp)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(CircleShape)
                    .background(DanywhereColors.SurfaceGlass.copy(alpha = 0.90f))
                    .border(1.dp, DanywhereColors.AuroraCyan.copy(alpha = 0.50f), CircleShape)
                    .clickable(onClick = onOpenStreamsSheet)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(DanywhereColors.AuroraEmerald),
                )
                Icon(
                    imageVector = Icons.Rounded.DownloadForOffline,
                    contentDescription = null,
                    tint = DanywhereColors.AuroraCyan,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Video terdeteksi (${detectedStreams.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = DanywhereColors.OnSurface,
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandLess,
                    contentDescription = null,
                    tint = DanywhereColors.OnSurface.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun BrowserIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(DanywhereColors.Surface.copy(alpha = if (enabled) 0.85f else 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) DanywhereColors.OnSurface else DanywhereColors.OnSurfaceMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun StepHint(number: String, color: Color, text: String) {
    FlatPanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(color.copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = number, style = MonoSmallStyle, color = color)
            }
            Text(text = text, style = MaterialTheme.typography.bodySmall, color = DanywhereColors.OnSurface)
        }
    }
}
