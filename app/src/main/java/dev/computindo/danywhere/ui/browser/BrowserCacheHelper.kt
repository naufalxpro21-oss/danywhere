package dev.computindo.danywhere.ui.browser

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object BrowserCacheHelper {
    private fun cacheTargets(context: Context): List<File> = listOf(
        File(context.cacheDir, "WebView"),
        File(context.cacheDir, "carousel_tmp"),
        File(context.cacheDir, "image_cache"),
        File(context.dataDir, "app_webview/Default/Cache"),
        File(context.dataDir, "app_webview/Default/Code Cache"),
        File(context.dataDir, "app_webview/Default/GPUCache"),
        File(context.dataDir, "app_webview/Default/Service Worker"),
        File(context.dataDir, "app_webview/Default/IndexedDB"),
        File(context.dataDir, "app_webview/Default/Local Storage"),
        File(context.dataDir, "app_webview/Cache"),
        File(context.dataDir, "app_webview/GPUCache"),
    )

    suspend fun estimateCacheBytes(context: Context): Long = withContext(Dispatchers.IO) {
        cacheTargets(context).sumOf { dirSize(it) }
    }

    suspend fun clearBrowserCache(
        context: Context,
        includeCookies: Boolean = false,
    ): Long {
        var bytesFreed = 0L
        withContext(Dispatchers.IO) {
            cacheTargets(context).forEach { dir ->
                if (dir.exists()) {
                    bytesFreed += dirSize(dir)
                    dir.deleteRecursively()
                }
            }
        }
        withContext(Dispatchers.Main) {
            runCatching {
                val tempWebView = WebView(context)
                tempWebView.clearCache(true)
                tempWebView.clearHistory()
                tempWebView.clearFormData()
                tempWebView.destroy()
            }
            runCatching {
                WebStorage.getInstance().deleteAllData()
            }
            if (includeCookies) {
                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.removeAllCookies(null)
                    cm.flush()
                }
            }
        }
        return bytesFreed
    }

    private fun dirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }
}
