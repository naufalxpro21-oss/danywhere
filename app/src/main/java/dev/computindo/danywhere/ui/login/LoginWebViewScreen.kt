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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DanywhereColors.Background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DanywhereColors.Surface.copy(alpha = 0.92f))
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

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Login ${platform.displayName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = DanywhereColors.OnBackground,
                )
                Text(
                    text = "Cookies hanya disimpan di HP ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DanywhereColors.OnSurfaceMuted,
                )
            }

            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DanywhereColors.AuroraEmerald.copy(alpha = 0.18f))
                    .border(1.dp, DanywhereColors.AuroraEmerald.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                    .clickable {
                        runCatching { CookieManager.getInstance().flush() }
                        onDone()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = DanywhereColors.AuroraEmerald,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Selesai",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.AuroraEmerald,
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
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            runCatching { cm.flush() }
                        }
                    }
                    loadUrl(startUrl)
                }
            },
        )
    }
}
