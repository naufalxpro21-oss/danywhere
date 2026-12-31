package dev.computindo.danywhere.ui.login

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.computindo.danywhere.data.cookies.CookieExporter
import dev.computindo.danywhere.download.Platform
import dev.computindo.danywhere.ui.theme.DanywhereColors

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginWebViewScreen(
    platform: Platform,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val startUrl = CookieExporter.loginUrlForPlatform(platform)
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var sessionDetected by remember(platform) {
        mutableStateOf(CookieExporter.hasSessionCookie(platform))
    }
    var showIncompleteDialog by remember { mutableStateOf(false) }

    DisposableEffect(platform) {
        onDispose {
            runCatching { CookieManager.getInstance().flush() }
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    if (showIncompleteDialog) {
        AlertDialog(
            onDismissRequest = { showIncompleteDialog = false },
            title = { Text("Sesi login belum terdeteksi") },
            text = {
                Text(
                    "Cookie login ${platform.displayName} belum lengkap. Selesaikan login (dan verifikasi 2FA kalau ada) dulu sebelum keluar.",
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
            .background(DanywhereColors.Background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DanywhereColors.Surface.copy(alpha = 0.94f))
                .border(1.dp, Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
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
                        val ready = CookieExporter.hasSessionCookie(platform)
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

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(this, true)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            runCatching { cm.flush() }
                            sessionDetected = CookieExporter.hasSessionCookie(platform)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            runCatching { cm.flush() }
                            sessionDetected = CookieExporter.hasSessionCookie(platform)
                        }
                    }
                    webViewRef = this
                    loadUrl(startUrl)
                }
            },
        )
    }
}
