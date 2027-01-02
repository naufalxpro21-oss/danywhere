package dev.computindo.danywhere.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.computindo.danywhere.DanywhereApp
import dev.computindo.danywhere.R
import dev.computindo.danywhere.data.cookies.CookieExporter
import dev.computindo.danywhere.data.db.DownloadJobEntity
import dev.computindo.danywhere.data.db.JobStatus
import dev.computindo.danywhere.download.network.SafeRedirectInterceptor
import dev.computindo.danywhere.download.platform.CarouselMediaItem
import dev.computindo.danywhere.download.platform.CarouselResult
import dev.computindo.danywhere.download.platform.InstagramApiClient
import dev.computindo.danywhere.download.platform.InstagramWebViewExtractor
import dev.computindo.danywhere.download.platform.ThreadsExtractor
import dev.computindo.danywhere.download.platform.TikTokWebViewExtractor
import dev.computindo.danywhere.download.platform.XExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

sealed interface LinkResolveResult {
    data object InvalidLink : LinkResolveResult
    data class DirectStream(
        val streamUrl: String,
        val headers: Map<String, String>,
        val isHls: Boolean,
        val suggestedName: String,
        val platform: Platform,
        val thumbnailUrl: String? = null,
        val sourceUrl: String,
    ) : LinkResolveResult

    data class Metadata(val metadata: MediaMetadata) : LinkResolveResult
    data class Carousel(val result: CarouselResult) : LinkResolveResult
    data class LoginRequired(val error: LoginRequiredException) : LinkResolveResult
    data class Error(val message: String) : LinkResolveResult
}

data class CarouselDownloadSummary(
    val savedCount: Int,
    val folderLabel: String,
)

object MediaDownloadCoordinator {
    private val xExtractor by lazy { XExtractor() }
    private val safeCarouselClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(SafeRedirectInterceptor())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun resolveLink(
        context: Context,
        app: DanywhereApp,
        raw: String,
    ): LinkResolveResult {
        val parsed = LinkParser.parse(raw) ?: return LinkResolveResult.InvalidLink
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

        return try {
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
                        val headers = DownloadService.resolveStreamHeaders(
                            streamUrl = directUrl,
                            platform = Platform.THREADS,
                            existingHeaders = unified.videoHeaders,
                            cookieHeader = cookieHeader,
                            userAgent = platformUserAgent,
                            referer = ThreadsExtractor.REFERER,
                        )
                        return LinkResolveResult.DirectStream(
                            streamUrl = directUrl,
                            headers = headers,
                            isHls = directUrl.contains(".m3u8", ignoreCase = true),
                            suggestedName = unified.videoMetadata.title,
                            platform = Platform.THREADS,
                            thumbnailUrl = unified.videoMetadata.thumbnailUrl,
                            sourceUrl = parsed.url,
                        )
                    }
                    return LinkResolveResult.Metadata(unified.videoMetadata)
                }
                if (unified?.carousel != null) {
                    return LinkResolveResult.Carousel(unified.carousel)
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
                carouselAttempt.getOrNull()?.let { return LinkResolveResult.Carousel(it) }
                throw IllegalStateException(
                    threadsErr?.takeIf { it.isNotBlank() }
                        ?: carouselAttempt.exceptionOrNull()?.message
                        ?: context.getString(R.string.error_threads_unavailable),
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
                    xResult.metadata?.let { return LinkResolveResult.Metadata(it) }
                    xResult.carousel?.let { return LinkResolveResult.Carousel(it) }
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
                    val headers = DownloadService.resolveStreamHeaders(
                        streamUrl = directUrl,
                        platform = Platform.INSTAGRAM,
                        existingHeaders = emptyMap(),
                        cookieHeader = cookieHeader,
                        userAgent = platformUserAgent,
                        referer = "https://www.instagram.com/",
                    )
                    return LinkResolveResult.DirectStream(
                        streamUrl = directUrl,
                        headers = headers,
                        isHls = directUrl.contains(".m3u8", ignoreCase = true),
                        suggestedName = meta.title,
                        platform = Platform.INSTAGRAM,
                        thumbnailUrl = meta.thumbnailUrl,
                        sourceUrl = parsed.url,
                    )
                }
                pair?.second?.let { return LinkResolveResult.Carousel(it) }
            }

            if (parsed.platform == Platform.TIKTOK) {
                val fastMedia = runCatching {
                    TikTokWebViewExtractor.fetchFastViaHttp(
                        url = parsed.url,
                        cookieHeader = cookieHeader,
                        userAgent = platformUserAgent,
                    )
                }.getOrNull()
                fastMedia?.toCarouselResult(parsed.url)?.let { return LinkResolveResult.Carousel(it) }
                fastMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                    val headers = DownloadService.resolveStreamHeaders(
                        streamUrl = directUrl,
                        platform = Platform.TIKTOK,
                        existingHeaders = fastMedia.headers,
                        cookieHeader = cookieHeader,
                        userAgent = platformUserAgent,
                        referer = TikTokWebViewExtractor.REFERER,
                    )
                    return LinkResolveResult.DirectStream(
                        streamUrl = directUrl,
                        headers = headers,
                        isHls = directUrl.contains(".m3u8", ignoreCase = true),
                        suggestedName = meta.title,
                        platform = Platform.TIKTOK,
                        thumbnailUrl = meta.thumbnailUrl,
                        sourceUrl = parsed.url,
                    )
                }
                if (parsed.url.contains("/photo/", ignoreCase = true)) {
                    val wvMedia = runCatching {
                        TikTokWebViewExtractor.extract(context, parsed.url)
                    }.getOrNull()
                    wvMedia?.toCarouselResult(parsed.url)?.let { return LinkResolveResult.Carousel(it) }
                    return LinkResolveResult.Error(context.getString(R.string.error_tiktok_slideshow))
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
            LinkResolveResult.Metadata(meta)
        } catch (e: LoginRequiredException) {
            handleLoginRequiredFallback(context, parsed, cookieHeader, platformUserAgent, e)
        } catch (t: Throwable) {
            handleGenericFallback(context, app, parsed, cookieHeader, platformUserAgent, t)
        }
    }

    private suspend fun handleLoginRequiredFallback(
        context: Context,
        parsed: ParsedLink,
        cookieHeader: String?,
        platformUserAgent: String?,
        e: LoginRequiredException,
    ): LinkResolveResult {
        val hasActiveSession = CookieExporter.hasSessionCookie(e.platform)
        if (e.platform == Platform.TIKTOK) {
            val wvMedia = runCatching {
                TikTokWebViewExtractor.extract(context, parsed.url)
            }.getOrNull()
            wvMedia?.toCarouselResult(parsed.url)?.let { return LinkResolveResult.Carousel(it) }
            wvMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                val headers = DownloadService.resolveStreamHeaders(
                    streamUrl = directUrl,
                    platform = Platform.TIKTOK,
                    existingHeaders = wvMedia.headers,
                    cookieHeader = cookieHeader,
                    userAgent = platformUserAgent,
                    referer = TikTokWebViewExtractor.REFERER,
                )
                return LinkResolveResult.DirectStream(
                    streamUrl = directUrl,
                    headers = headers,
                    isHls = directUrl.contains(".m3u8", ignoreCase = true),
                    suggestedName = meta.title,
                    platform = Platform.TIKTOK,
                    thumbnailUrl = meta.thumbnailUrl,
                    sourceUrl = parsed.url,
                )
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
                val headers = DownloadService.resolveStreamHeaders(
                    streamUrl = directUrl,
                    platform = Platform.INSTAGRAM,
                    existingHeaders = emptyMap(),
                    cookieHeader = cookieHeader,
                    userAgent = platformUserAgent,
                    referer = "https://www.instagram.com/",
                )
                return LinkResolveResult.DirectStream(
                    streamUrl = directUrl,
                    headers = headers,
                    isHls = directUrl.contains(".m3u8", ignoreCase = true),
                    suggestedName = meta.title,
                    platform = Platform.INSTAGRAM,
                    thumbnailUrl = meta.thumbnailUrl,
                    sourceUrl = parsed.url,
                )
            }
            pair?.second?.let { return LinkResolveResult.Carousel(it) }

            val wvMedia = runCatching {
                InstagramWebViewExtractor.extract(context, parsed.url)
            }.getOrNull()
            wvMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                val headers = DownloadService.resolveStreamHeaders(
                    streamUrl = directUrl,
                    platform = Platform.INSTAGRAM,
                    existingHeaders = emptyMap(),
                    cookieHeader = cookieHeader,
                    userAgent = platformUserAgent,
                    referer = "https://www.instagram.com/",
                )
                return LinkResolveResult.DirectStream(
                    streamUrl = directUrl,
                    headers = headers,
                    isHls = directUrl.contains(".m3u8", ignoreCase = true),
                    suggestedName = meta.title,
                    platform = Platform.INSTAGRAM,
                    thumbnailUrl = meta.thumbnailUrl,
                    sourceUrl = parsed.url,
                )
            }
            wvMedia?.toCarouselResult(parsed.url)?.let { return LinkResolveResult.Carousel(it) }

            if (e.usedCookies && hasActiveSession) {
                val apiErr = apiAttempt.exceptionOrNull()?.message.orEmpty()
                val msg = if (apiErr.isNotBlank()) {
                    context.getString(R.string.error_ig_session_rejected_fmt, apiErr)
                } else {
                    context.getString(R.string.error_ig_session_restricted)
                }
                return LinkResolveResult.Error(msg)
            }
        }
        return if (e.usedCookies && hasActiveSession) {
            LinkResolveResult.Error(
                context.getString(R.string.error_platform_session_rejected_fmt, e.platform.displayName),
            )
        } else {
            LinkResolveResult.LoginRequired(e)
        }
    }

    private suspend fun handleGenericFallback(
        context: Context,
        app: DanywhereApp,
        parsed: ParsedLink,
        cookieHeader: String?,
        platformUserAgent: String?,
        t: Throwable,
    ): LinkResolveResult {
        val rawMsg = t.message.orEmpty()
        if (parsed.platform == Platform.TIKTOK) {
            val wvMedia = runCatching {
                TikTokWebViewExtractor.extract(context, parsed.url)
            }.getOrNull()
            wvMedia?.toCarouselResult(parsed.url)?.let { return LinkResolveResult.Carousel(it) }
            wvMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                val headers = DownloadService.resolveStreamHeaders(
                    streamUrl = directUrl,
                    platform = Platform.TIKTOK,
                    existingHeaders = wvMedia.headers,
                    cookieHeader = cookieHeader,
                    userAgent = platformUserAgent,
                    referer = TikTokWebViewExtractor.REFERER,
                )
                return LinkResolveResult.DirectStream(
                    streamUrl = directUrl,
                    headers = headers,
                    isHls = directUrl.contains(".m3u8", ignoreCase = true),
                    suggestedName = meta.title,
                    platform = Platform.TIKTOK,
                    thumbnailUrl = meta.thumbnailUrl,
                    sourceUrl = parsed.url,
                )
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
            carouselAttempt.getOrNull()?.let { return LinkResolveResult.Carousel(it) }
            if (parsed.platform == Platform.INSTAGRAM) {
                val wvMedia = runCatching {
                    InstagramWebViewExtractor.extract(context, parsed.url)
                }.getOrNull()
                wvMedia?.toCarouselResult(parsed.url)?.let { return LinkResolveResult.Carousel(it) }
                wvMedia?.toVideoPair(parsed.url)?.let { (directUrl, meta) ->
                    val headers = DownloadService.resolveStreamHeaders(
                        streamUrl = directUrl,
                        platform = Platform.INSTAGRAM,
                        existingHeaders = emptyMap(),
                        cookieHeader = cookieHeader,
                        userAgent = platformUserAgent,
                        referer = "https://www.instagram.com/",
                    )
                    return LinkResolveResult.DirectStream(
                        streamUrl = directUrl,
                        headers = headers,
                        isHls = directUrl.contains(".m3u8", ignoreCase = true),
                        suggestedName = meta.title,
                        platform = Platform.INSTAGRAM,
                        thumbnailUrl = meta.thumbnailUrl,
                        sourceUrl = parsed.url,
                    )
                }
            }
            if (YtDlpEngine.isPhotoOnlyMessage(rawMsg)) {
                val fallbackErr = carouselAttempt.exceptionOrNull()?.message.orEmpty()
                return LinkResolveResult.Error(
                    fallbackErr.ifBlank { context.getString(R.string.error_photo_carousel_unavailable) },
                )
            }
        }
        if (parsed.platform == Platform.INSTAGRAM &&
            !CookieExporter.hasSessionCookie(Platform.INSTAGRAM) &&
            (rawMsg.contains("private", ignoreCase = true) ||
                rawMsg.contains("login", ignoreCase = true) ||
                rawMsg.contains("empty media", ignoreCase = true) ||
                rawMsg.contains("not granting access", ignoreCase = true))
        ) {
            return LinkResolveResult.LoginRequired(
                LoginRequiredException(
                    sourceUrl = parsed.url,
                    platform = Platform.INSTAGRAM,
                    usedCookies = !cookieHeader.isNullOrBlank(),
                    message = context.getString(R.string.error_ig_login_required),
                ),
            )
        }
        return LinkResolveResult.Error(YtDlpEngine.extractReadableError(rawMsg))
    }

    suspend fun enqueueMetadataDownload(
        context: Context,
        app: DanywhereApp,
        metadata: MediaMetadata,
        option: DownloadFormatOption,
        target: SaveTarget,
    ): String {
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
            val cookieHeader = CookieExporter.exportCookieHeaderForPlatform(metadata.platform)
            val platformUa = if (
                metadata.platform == Platform.TIKTOK ||
                metadata.platform == Platform.INSTAGRAM ||
                metadata.platform == Platform.THREADS ||
                metadata.platform == Platform.X
            ) {
                CookieExporter.sanitizedUserAgent(context)
            } else {
                null
            }
            val referer = when (metadata.platform) {
                Platform.TIKTOK -> TikTokWebViewExtractor.REFERER
                Platform.INSTAGRAM -> "https://www.instagram.com/"
                Platform.THREADS -> ThreadsExtractor.REFERER
                else -> null
            }
            val headers = DownloadService.resolveStreamHeaders(
                streamUrl = directUrl,
                platform = metadata.platform,
                existingHeaders = option.httpHeaders,
                cookieHeader = cookieHeader,
                userAgent = platformUa,
                referer = referer,
            )
            DownloadService.enqueueStream(
                context = context,
                job = job,
                streamUrl = directUrl,
                headers = headers,
                isHls = directUrl.contains(".m3u8", ignoreCase = true),
                fileName = displayName,
                targetFolder = target.relativeSubfolder,
                targetTreeUri = target.treeUri,
                sourceUrl = metadata.sourceUrl,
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
        return displayName
    }

    suspend fun enqueueDirectStream(
        context: Context,
        app: DanywhereApp,
        stream: LinkResolveResult.DirectStream,
        target: SaveTarget,
    ): String {
        if (target.makeDefault) {
            app.settingsRepository.setDownloadFolder(target.relativeSubfolder)
            app.settingsRepository.setDownloadTreeUri(target.treeUri)
        }
        val safeName = SaveDestination.resolveDisplayName(target.fileName, stream.suggestedName, "mp4")
        val job = DownloadJobEntity(
            id = UUID.randomUUID().toString(),
            sourceUrl = stream.sourceUrl,
            title = safeName,
            platform = stream.platform.displayName,
            qualityLabel = if (stream.isHls) "M3U8" else "MP4",
            mimeType = "video/mp4",
            thumbnailUrl = stream.thumbnailUrl,
            status = JobStatus.QUEUED,
        )
        app.repository.saveDownloadJob(job)
        DownloadService.enqueueStream(
            context = context,
            job = job,
            streamUrl = stream.streamUrl,
            headers = stream.headers,
            isHls = stream.isHls,
            fileName = safeName,
            targetFolder = target.relativeSubfolder,
            targetTreeUri = target.treeUri,
            sourceUrl = stream.sourceUrl,
        )
        return safeName
    }

    suspend fun defaultSaveTarget(app: DanywhereApp, fileName: String = ""): SaveTarget {
        val settings = app.settingsRepository.settings.first()
        return SaveTarget(
            fileName = fileName,
            relativeSubfolder = settings.downloadFolder,
            treeUri = settings.downloadTreeUri.takeIf { it.isNotBlank() },
            makeDefault = false,
        )
    }

    suspend fun downloadCarouselItems(
        context: Context,
        app: DanywhereApp,
        result: CarouselResult,
        items: List<CarouselMediaItem>,
        target: SaveTarget,
    ): CarouselDownloadSummary {
        if (items.isEmpty()) {
            return CarouselDownloadSummary(
                savedCount = 0,
                folderLabel = SaveDestination.folderDisplayLabel(target.relativeSubfolder, target.treeUri),
            )
        }
        if (target.makeDefault) {
            app.settingsRepository.setDownloadFolder(target.relativeSubfolder)
            app.settingsRepository.setDownloadTreeUri(target.treeUri)
        }
        val cookieHeader = CookieExporter.exportCookieHeaderForPlatform(result.platform)
        val ua = CookieExporter.defaultUserAgent(context)
        var savedCount = 0
        var firstSavedUri: Uri? = null
        var firstSavedMime = "image/jpeg"
        var firstPreviewBitmap: Bitmap? = null
        val folderLabel = SaveDestination.folderDisplayLabel(target.relativeSubfolder, target.treeUri)

        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "carousel_tmp").apply { mkdirs() }
            items.forEachIndexed { idx, item ->
                runCatching {
                    val reqBuilder = Request.Builder().url(item.downloadUrl)
                        .header("User-Agent", ua)
                    if (!cookieHeader.isNullOrBlank() &&
                        DownloadService.shouldAttachPlatformCookie(item.downloadUrl, result.platform)
                    ) {
                        reqBuilder.header("Cookie", cookieHeader)
                    }
                    safeCarouselClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val body = resp.body ?: error("empty body")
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
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.createNotificationChannel(
                        NotificationChannel(
                            DownloadService.CHANNEL_ID,
                            context.getString(R.string.notif_channel_downloads),
                            NotificationManager.IMPORTANCE_LOW,
                        ),
                    )
                    NotificationManagerCompat.from(context).notify(notifId, builder.build())
                }
            }
        }
        return CarouselDownloadSummary(savedCount = savedCount, folderLabel = folderLabel)
    }
}
