package dev.computindo.danywhere.ui.components

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle
import okhttp3.OkHttpClient

/**
 * Shared pre-download media preview for both Home and Browser flows.
 * - Shows a clear Coil thumbnail loaded with the real request headers (Cookie/Referer/User-Agent).
 * - For playable video/audio/HLS URLs, lets the user tap Putar to stream preview directly inside ExoPlayer.
 */
@OptIn(UnstableApi::class)
@Composable
fun MediaPreviewPlayer(
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    playableUrl: String? = null,
    headers: Map<String, String> = emptyMap(),
    isHls: Boolean = false,
    badgeLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var isPlayingInline by remember(playableUrl) { mutableStateOf(false) }
    var isBuffering by remember(playableUrl) { mutableStateOf(false) }
    var playbackError by remember(playableUrl) { mutableStateOf<String?>(null) }

    val imageRequest = remember(thumbnailUrl, headers) {
        thumbnailUrl?.takeIf { it.startsWith("http") }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .crossfade(true)
                .apply {
                    headers.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) addHeader(k, v)
                    }
                }
                .build()
        }
    }

    FlatPanel(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isPlayingInline && !playableUrl.isNullOrBlank()) {
                val player = remember(playableUrl, headers, isHls) {
                    val okClient = OkHttpClient.Builder()
                        .followRedirects(true)
                        .build()
                    val dsFactory = OkHttpDataSource.Factory(okClient).apply {
                        if (headers.isNotEmpty()) {
                            setDefaultRequestProperties(headers)
                        }
                        headers.entries.firstOrNull { it.key.equals("user-agent", ignoreCase = true) }?.let {
                            setUserAgent(it.value)
                        }
                    }
                    val itemBuilder = MediaItem.Builder().setUri(Uri.parse(playableUrl))
                    if (isHls || playableUrl.contains(".m3u8", ignoreCase = true)) {
                        itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                    }
                    ExoPlayer.Builder(context)
                        .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
                        .build()
                        .apply {
                            setMediaItem(itemBuilder.build())
                            playWhenReady = true
                            addListener(object : Player.Listener {
                                override fun onPlaybackStateChanged(playbackState: Int) {
                                    isBuffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
                                }

                                override fun onPlayerError(error: PlaybackException) {
                                    isBuffering = false
                                    playbackError = error.errorCodeName.ifBlank { "Gagal memutar preview" }
                                }
                            })
                            prepare()
                        }
                }

                DisposableEffect(player) {
                    onDispose {
                        runCatching { player.release() }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black),
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                useController = true
                                this.player = player
                            }
                        },
                        update = { pv ->
                            if (pv.player !== player) pv.player = player
                        },
                    )
                    if ((isBuffering || !playbackError.isNullOrBlank()) && imageRequest != null) {
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.25f)),
                        )
                    }
                    if (isBuffering && playbackError.isNullOrBlank()) {
                        androidx.compose.material3.CircularProgressIndicator(
                            color = DanywhereColors.AuroraCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(28.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                            .clickable {
                                isPlayingInline = false
                                playbackError = null
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Tutup preview",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                if (!playbackError.isNullOrBlank()) {
                    Text(
                        text = "Preview gagal diputar ($playbackError).",
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.Error,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!isPlayingInline) {
                    Box(
                        modifier = Modifier
                            .size(width = 88.dp, height = 64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(DanywhereColors.SurfaceContainer)
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                            .clickable(enabled = !playableUrl.isNullOrBlank()) {
                                playbackError = null
                                isPlayingInline = true
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (imageRequest != null) {
                            AsyncImage(
                                model = imageRequest,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                tint = DanywhereColors.OnSurfaceMuted,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        if (!playableUrl.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .border(1.dp, DanywhereColors.AuroraCyan.copy(alpha = 0.75f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Putar preview",
                                    tint = DanywhereColors.AuroraCyan,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (!badgeLabel.isNullOrBlank()) {
                        Text(
                            text = badgeLabel,
                            style = MonoSmallStyle,
                            color = DanywhereColors.AuroraCyan,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = title.ifBlank { "Preview media" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = DanywhereColors.OnSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = DanywhereColors.OnSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!playableUrl.isNullOrBlank() && !isPlayingInline) {
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(DanywhereColors.AuroraCyan.copy(alpha = 0.16f))
                            .border(1.dp, DanywhereColors.AuroraCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .clickable {
                                playbackError = null
                                isPlayingInline = true
                            }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Putar",
                            style = MaterialTheme.typography.labelSmall,
                            color = DanywhereColors.AuroraCyan,
                        )
                    }
                }
            }
        }
    }
}
