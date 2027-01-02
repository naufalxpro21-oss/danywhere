package dev.computindo.danywhere.ui.login

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.computindo.danywhere.data.cookies.CookieExporter
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.ui.browser.NavigationAction
import dev.computindo.danywhere.ui.browser.WebViewNavigationHelper
import dev.computindo.danywhere.ui.theme.DanywhereColors
import java.util.concurrent.atomic.AtomicReference

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginWebViewScreen(
    platform: Platform,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val startUrl = remember(platform) { CookieExporter.loginUrlForPlatform(platform) }
    val webViewRef = remember { AtomicReference<WebView?>(null) }
    var webViewGeneration by remember(platform) { mutableIntStateOf(0) }
    var loadProgress by remember(platform) { mutableIntStateOf(0) }
    var loadError by remember(platform) { mutableStateOf<String?>(null) }
    var sessionDetected by remember(platform) {
        mutableStateOf(runCatching { CookieExporter.hasSessionCookie(platform) }.getOrDefault(false))
    }
    var showIncompleteDialog by remember { mutableStateOf(false) }
    var autoCompleted by remember(platform) { mutableStateOf(false) }
    var activePopupWebView by remember(platform) { mutableStateOf<WebView?>(null) }
    var tiktokLeftLoginAtMs by remember(platform) { mutableStateOf(0L) }
    val pollRunnableRef = remember { AtomicReference<Runnable?>(null) }

    fun cancelPoll(wv: WebView?) {
        pollRunnableRef.getAndSet(null)?.let { r -> wv?.removeCallbacks(r) }
    }

    fun isTikTokReadyForAutoExit(currentUrl: String?): Boolean {
        if (!CookieExporter.hasSessionCookie(Platform.TIKTOK)) {
            tiktokLeftLoginAtMs = 0L
            return false
        }
        if (!isTikTokLoginCompleteUrl(currentUrl)) {
            tiktokLeftLoginAtMs = 0L
            return false
        }
        if (CookieExporter.hasTikTokEssentialCookies()) return true
        val now = System.currentTimeMillis()
        if (tiktokLeftLoginAtMs == 0L) {
            tiktokLeftLoginAtMs = now
            return false
        }
        return now - tiktokLeftLoginAtMs >= 2_000L
    }

    fun refreshSessionFlag(autoExitIfReady: Boolean = false) {
        val ready = runCatching { CookieExporter.hasSessionCookie(platform) }.getOrDefault(false)
        sessionDetected = ready
        if (!ready || !autoExitIfReady || autoCompleted || platform == Platform.WEB || activePopupWebView != null) {
            return
        }
        if (platform == Platform.TIKTOK && !isTikTokReadyForAutoExit(webViewRef.get()?.url)) {
            return
        }
        autoCompleted = true
        runCatching { CookieManager.getInstance().flush() }
        onDone()
    }

    fun scheduleSessionPoll(wv: WebView?) {
        if (wv == null || autoCompleted || platform == Platform.WEB) return
        cancelPoll(wv)
        var remaining = if (platform == Platform.TIKTOK) 20 else 10
        val runnable = object : Runnable {
            override fun run() {
                if (autoCompleted) return
                val ready = runCatching { CookieExporter.hasSessionCookie(platform) }.getOrDefault(false)
                sessionDetected = ready
                if (ready && activePopupWebView == null) {
                    val canExit = if (platform == Platform.TIKTOK) {
                        isTikTokReadyForAutoExit(wv.url)
                    } else {
                        true
                    }
                    if (canExit) {
                        autoCompleted = true
                        runCatching { CookieManager.getInstance().flush() }
                        onDone()
                        return
                    }
                }
                remaining -= 1
                if (remaining > 0) {
                    wv.postDelayed(this, 1_000L)
                }
            }
        }
        pollRunnableRef.set(runnable)
        wv.post(runnable)
    }

    fun closePopupWebView(popup: WebView?, flushAndPoll: Boolean) {
        val target = popup ?: activePopupWebView
        if (activePopupWebView == target) {
            activePopupWebView = null
        }
        runCatching { CookieManager.getInstance().flush() }
        target?.let { p ->
            runCatching {
                p.stopLoading()
                (p.parent as? ViewGroup)?.removeView(p)
                p.destroy()
            }
        }
        if (flushAndPoll) {
            refreshSessionFlag(autoExitIfReady = false)
            scheduleSessionPoll(webViewRef.get())
        }
    }

    fun reloadFresh() {
        loadError = null
        loadProgress = 0
        val wv = webViewRef.get()
        if (wv != null) {
            runCatching { wv.reload() }.onFailure { webViewGeneration += 1 }
        } else {
            webViewGeneration += 1
        }
    }

    BackHandler {
        val popup = activePopupWebView
        if (popup != null) {
            if (popup.canGoBack()) {
                popup.goBack()
            } else {
                closePopupWebView(popup, flushAndPoll = true)
            }
            return@BackHandler
        }
        val wv = webViewRef.get()
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onCancel()
        }
    }

    if (showIncompleteDialog) {
        AlertDialog(
            onDismissRequest = { showIncompleteDialog = false },
            title = { Text("Sesi login belum terdeteksi") },
            text = {
                val capturedNames = runCatching { CookieExporter.listCookieNamesForPlatform(platform) }.getOrDefault(emptyList())
                val diagLine = if (capturedNames.isEmpty()) {
                    "Belum ada cookie yang terbaca untuk ${platform.displayName}."
                } else {
                    "Cookie terbaca (${capturedNames.size}): ${capturedNames.take(10).joinToString(", ")}"
                }
                Text(
                    "Cookie login ${platform.displayName} belum lengkap. Selesaikan login (dan verifikasi 2FA kalau ada) dulu sebelum keluar.\n\n$diagLine",
                )
            },
            confirmButton = {
                TextButton(onClick = { showIncompleteDialog = false }) {
                    Text("Lanjut login", color = DanywhereColors.AuroraCyan)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showIncompleteDialog = false
                        runCatching { CookieManager.getInstance().flush() }
                        onDone()
                    },
                ) {
                    Text("Tetap keluar")
                }
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DanywhereColors.Background)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DanywhereColors.Surface.copy(alpha = 0.94f))
                .border(1.dp, Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "Batal",
                    tint = DanywhereColors.OnSurface,
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Login ${platform.displayName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = DanywhereColors.OnBackground,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (sessionDetected) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = DanywhereColors.AuroraEmerald,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Text(
                        text = if (sessionDetected) "Sesi terdeteksi — ketuk Selesai" else "Cookies hanya disimpan di HP ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (sessionDetected) DanywhereColors.AuroraEmerald else DanywhereColors.OnSurfaceMuted,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { reloadFresh() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Muat ulang",
                    tint = DanywhereColors.OnSurface,
                    modifier = Modifier.size(19.dp),
                )
            }

            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (sessionDetected) DanywhereColors.AuroraEmerald.copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.08f),
                    )
                    .border(
                        1.dp,
                        if (sessionDetected) DanywhereColors.AuroraEmerald.copy(alpha = 0.50f)
                        else Color.White.copy(alpha = 0.14f),
                        RoundedCornerShape(12.dp),
                    )
                    .clickable {
                        runCatching { CookieManager.getInstance().flush() }
                        val ready = runCatching {
                            if (platform == Platform.TIKTOK) {
                                CookieExporter.hasTikTokEssentialCookies()
                            } else {
                                CookieExporter.hasSessionCookie(platform)
                            }
                        }.getOrDefault(false)
                        sessionDetected = ready
                        if (ready || platform == Platform.WEB) {
                            onDone()
                        } else {
                            showIncompleteDialog = true
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = if (sessionDetected) DanywhereColors.AuroraEmerald else DanywhereColors.OnSurface,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Selesai",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (sessionDetected) DanywhereColors.AuroraEmerald else DanywhereColors.OnSurface,
                )
            }
        }

        if (loadProgress in 1..99) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Color.White.copy(alpha = 0.08f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(loadProgress / 100f)
                        .height(2.dp)
                        .background(DanywhereColors.AuroraCyan),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            key(platform, webViewGeneration) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            setBackgroundColor(AndroidColor.WHITE)

                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            // Clean only per-platform cookies before loading login URL (preserve other platforms & Browser)
                            stopLoading()
                            clearHistory()
                            if (!sessionDetected && platform != Platform.WEB) {
                                runCatching { CookieExporter.clearCookiesForPlatform(platform) }
                            }

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.setSupportMultipleWindows(true)
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.userAgentString = CookieExporter.sanitizedUserAgent(ctx)
                            settings.cacheMode = WebSettings.LOAD_DEFAULT

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    super.onProgressChanged(view, newProgress)
                                    loadProgress = newProgress.coerceIn(0, 100)
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: android.os.Message?,
                                ): Boolean {
                                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                    val popupUa = CookieExporter.sanitizedUserAgent(ctx)
                                    val popupWebView = WebView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        )
                                        setBackgroundColor(AndroidColor.WHITE)
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        settings.setSupportMultipleWindows(false)
                                        settings.javaScriptCanOpenWindowsAutomatically = false
                                        settings.userAgentString = popupUa
                                        val popupCm = CookieManager.getInstance()
                                        popupCm.setAcceptCookie(true)
                                        popupCm.setAcceptThirdPartyCookies(this, true)
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onCloseWindow(window: WebView?) {
                                                val target = window ?: this@apply
                                                target.post { closePopupWebView(target, flushAndPoll = true) }
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                popup: WebView?,
                                                request: WebResourceRequest?,
                                            ): Boolean {
                                                val target = request?.url?.toString()
                                                return when (val action = WebViewNavigationHelper.classifyNavigation(target)) {
                                                    NavigationAction.Allow -> false
                                                    is NavigationAction.LoadFallback -> {
                                                        popup?.loadUrl(action.url)
                                                        true
                                                    }
                                                    NavigationAction.Block -> true
                                                }
                                            }

                                            override fun onPageFinished(popup: WebView?, url: String?) {
                                                super.onPageFinished(popup, url)
                                                runCatching { popupCm.flush() }
                                                refreshSessionFlag(autoExitIfReady = false)
                                            }

                                            override fun onRenderProcessGone(
                                                popup: WebView?,
                                                detail: RenderProcessGoneDetail?,
                                            ): Boolean {
                                                val target = popup ?: this@apply
                                                target.post { closePopupWebView(target, flushAndPoll = true) }
                                                return true
                                            }
                                        }
                                    }
                                    activePopupWebView?.let { oldPopup ->
                                        closePopupWebView(oldPopup, flushAndPoll = false)
                                    }
                                    activePopupWebView = popupWebView
                                    transport.webView = popupWebView
                                    resultMsg.sendToTarget()
                                    return true
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val target = request?.url?.toString()
                                    return when (val action = WebViewNavigationHelper.classifyNavigation(target)) {
                                        NavigationAction.Allow -> false
                                        is NavigationAction.LoadFallback -> {
                                            view?.loadUrl(action.url)
                                            true
                                        }
                                        NavigationAction.Block -> true
                                    }
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    loadError = null
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    refreshSessionFlag(autoExitIfReady = false)
                                    scheduleSessionPoll(view)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    loadProgress = 100
                                    runCatching { cm.flush() }
                                    refreshSessionFlag(autoExitIfReady = false)
                                    scheduleSessionPoll(view)
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?,
                                ) {
                                    super.onReceivedHttpError(view, request, errorResponse)
                                    if (request?.isForMainFrame == true && errorResponse != null && errorResponse.statusCode >= 400) {
                                        val code = errorResponse.statusCode
                                        val reason = errorResponse.reasonPhrase.orEmpty().trim()
                                        val host = request.url?.host.orEmpty()
                                        loadError = if (reason.isNotBlank()) {
                                            "Server $host menolak permintaan login (HTTP $code $reason)."
                                        } else {
                                            "Server $host menolak permintaan login (HTTP $code)."
                                        }
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?,
                                ) {
                                    super.onReceivedError(view, request, error)
                                    if (request?.isForMainFrame == true) {
                                        val desc = error?.description?.toString().orEmpty()
                                        loadError = if (desc.isNotBlank()) {
                                            "Halaman login gagal dimuat ($desc)."
                                        } else {
                                            "Halaman login gagal dimuat. Cek koneksi lalu coba lagi."
                                        }
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?,
                                ): Boolean {
                                    cancelPoll(view)
                                    webViewRef.compareAndSet(view, null)
                                    loadError = "Renderer halaman berhenti. Ketuk Muat ulang untuk membuka lagi."
                                    return true
                                }
                            }
                            webViewRef.set(this)
                            loadUrl(startUrl)
                        }
                    },
                    onRelease = { wv ->
                        cancelPoll(wv)
                        closePopupWebView(activePopupWebView, flushAndPoll = false)
                        runCatching { CookieManager.getInstance().flush() }
                        webViewRef.compareAndSet(wv, null)
                        runCatching {
                            wv.stopLoading()
                            (wv.parent as? ViewGroup)?.removeView(wv)
                            wv.destroy()
                        }
                    },
                )
            }

            activePopupWebView?.let { popup ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DanywhereColors.Background),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(DanywhereColors.Surface.copy(alpha = 0.96f))
                            .border(1.dp, Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Verifikasi / Login eksternal",
                            style = MaterialTheme.typography.labelLarge,
                            color = DanywhereColors.OnSurface,
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable { closePopupWebView(popup, flushAndPoll = true) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Tutup popup",
                                tint = DanywhereColors.OnSurface,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    key(popup) {
                        AndroidView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            factory = {
                                (popup.parent as? ViewGroup)?.removeView(popup)
                                popup
                            },
                            update = {},
                        )
                    }
                }
            }

            if (loadError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DanywhereColors.Background)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = loadError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DanywhereColors.OnSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Muat ulang",
                        style = MaterialTheme.typography.labelLarge,
                        color = DanywhereColors.AuroraCyan,
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(DanywhereColors.AuroraCyan.copy(alpha = 0.14f))
                            .border(1.dp, DanywhereColors.AuroraCyan.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                            .clickable {
                                loadError = null
                                webViewGeneration += 1
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

private fun isTikTokLoginCompleteUrl(rawUrl: String?): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
    val host = uri.host?.lowercase().orEmpty()
    if (host != "tiktok.com" && !host.endsWith(".tiktok.com")) return false
    val path = uri.path?.lowercase().orEmpty()
    return !(path.startsWith("/login") ||
        path.startsWith("/passport") ||
        path.startsWith("/signup") ||
        path.startsWith("/register"))
}
