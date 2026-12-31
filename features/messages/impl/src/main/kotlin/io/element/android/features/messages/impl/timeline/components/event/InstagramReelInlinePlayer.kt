/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.InstagramReelMedia
import io.element.android.features.beeperbridge.api.LocalBeeperInstagramReelResolver
import io.element.android.libraries.designsystem.utils.OnLifecycleEvent
import java.io.File

private val INSTAGRAM_REEL_URL_REGEX = Regex(
    """https?://(?:www\.)?instagram\.com/(?:reel|reels)/[A-Za-z0-9_-]+[^\s)\]"'<>]*""",
    RegexOption.IGNORE_CASE,
)

fun extractInstagramReelUrl(text: String?): String? {
    if (text.isNullOrBlank()) return null
    return INSTAGRAM_REEL_URL_REGEX.find(text)?.value
}

@OptIn(UnstableApi::class)
private object InstagramReelStreamCache {
    private const val CACHE_DIR_NAME = "media3_reels_cache"
    private const val MAX_CACHE_BYTES = 150L * 1024L * 1024L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MIN_BUFFER_MS = 10_000
    private const val MAX_BUFFER_MS = 30_000
    private const val BUFFER_FOR_PLAYBACK_MS = 500
    private const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 1_000

    @Volatile
    private var cacheInstance: SimpleCache? = null

    fun getCache(context: Context): SimpleCache {
        return cacheInstance ?: synchronized(this) {
            cacheInstance ?: SimpleCache(
                File(context.applicationContext.cacheDir, CACHE_DIR_NAME),
                LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
                StandaloneDatabaseProvider(context.applicationContext),
            ).also { cacheInstance = it }
        }
    }

    fun buildMediaSourceFactory(context: Context): DefaultMediaSourceFactory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(READ_TIMEOUT_MS)
        val cacheFactory = CacheDataSource.Factory()
            .setCache(getCache(context))
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return DefaultMediaSourceFactory(cacheFactory)
    }

    fun buildFastLoadControl(): DefaultLoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                BUFFER_FOR_PLAYBACK_MS,
                BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }
}

@Composable
fun InstagramReelCard(
    reelUrl: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resolver = LocalBeeperInstagramReelResolver.current

    var media by remember(reelUrl) { mutableStateOf<InstagramReelMedia?>(null) }
    var isLoading by remember(reelUrl) { mutableStateOf(resolver != null) }
    var isPlaying by remember(reelUrl) { mutableStateOf(false) }
    var isFullscreen by remember(reelUrl) { mutableStateOf(false) }
    var failed by remember(reelUrl) { mutableStateOf(resolver == null) }

    LaunchedEffect(reelUrl, resolver) {
        if (resolver == null) {
            isLoading = false
            failed = true
            return@LaunchedEffect
        }
        isLoading = true
        failed = false
        val result = resolver.resolveReel(reelUrl)
        result.onSuccess {
            media = it
            isLoading = false
        }.onFailure {
            failed = true
            isLoading = false
        }
    }

    val currentMedia = media
    val cacheKey = currentMedia?.shortcode?.takeIf { it.isNotBlank() }?.let { "ig_reel:$it" }
        ?: reelUrl.substringBefore("?").trimEnd('/')
    val sharedExoPlayer = if (isPlaying && currentMedia != null) {
        rememberReelExoPlayer(
            videoUrl = currentMedia.videoUrl,
            cacheKey = cacheKey,
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .width(240.dp)
            .height(360.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF121212)),
    ) {
        if (sharedExoPlayer != null && !isFullscreen) {
            ReelPlayerSurface(
                exoPlayer = sharedExoPlayer,
                modifier = Modifier.fillMaxSize(),
            )
            IconButton(
                onClick = { isFullscreen = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
            ) {
                Icon(
                    imageVector = CompoundIcons.Expand(),
                    contentDescription = "Pantalla completa",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = { openInInstagram(context, reelUrl) },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
            ) {
                Icon(
                    imageVector = CompoundIcons.PopOut(),
                    contentDescription = "Abrir en Instagram",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        if (currentMedia != null) {
                            isPlaying = true
                        } else {
                            openInInstagram(context, reelUrl)
                        }
                    },
            ) {
                val thumbUrl = currentMedia?.thumbnailUrl
                if (!thumbUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbUrl,
                        contentDescription = "Vista previa de Reel",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0xFF2C1338), Color(0xFF141414)),
                                )
                            ),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.45f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.55f),
                                )
                            )
                        ),
                )

                // Top bar: author badge + external open button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Text(
                            text = currentMedia?.author?.let { "@$it" } ?: "Instagram Reel",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = { openInInstagram(context, reelUrl) },
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                    ) {
                        Icon(
                            imageVector = CompoundIcons.PopOut(),
                            contentDescription = "Abrir en Instagram",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                // Center action: loading spinner, play button, or fallback open prompt
                Box(modifier = Modifier.align(Alignment.Center)) {
                    when {
                        isLoading -> {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        currentMedia != null -> {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.6f)),
                            ) {
                                Icon(
                                    imageVector = CompoundIcons.VideoCallSolid(),
                                    contentDescription = "Reproducir Reel",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        failed -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f)),
                                ) {
                                    Icon(
                                        imageVector = CompoundIcons.PopOut(),
                                        contentDescription = "Abrir Reel en Instagram",
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Abrir en Instagram",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isFullscreen && sharedExoPlayer != null) {
        Dialog(
            onDismissRequest = { isFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                ReelPlayerSurface(
                    exoPlayer = sharedExoPlayer,
                    modifier = Modifier.fillMaxSize(),
                )
                IconButton(
                    onClick = { isFullscreen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f)),
                ) {
                    Icon(
                        imageVector = CompoundIcons.Close(),
                        contentDescription = "Cerrar pantalla completa",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun rememberReelExoPlayer(
    videoUrl: String,
    cacheKey: String,
): ExoPlayer {
    val context = LocalContext.current
    val exoPlayer = remember(videoUrl, cacheKey) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(InstagramReelStreamCache.buildMediaSourceFactory(context))
            .setLoadControl(InstagramReelStreamCache.buildFastLoadControl())
            .build()
            .apply {
                val mediaItem = MediaItem.Builder()
                    .setUri(videoUrl)
                    .setCustomCacheKey(cacheKey)
                    .build()
                setMediaItem(mediaItem)
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    OnLifecycleEvent { _, event ->
        if (event == Lifecycle.Event.ON_PAUSE && exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    return exoPlayer
}

@Composable
private fun ReelPlayerSurface(
    exoPlayer: ExoPlayer,
    modifier: Modifier = Modifier,
) {
    var isBuffering by remember(exoPlayer) {
        mutableStateOf(exoPlayer.playbackState == Player.STATE_BUFFERING)
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            onRelease = { view ->
                view.player = null
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (isBuffering) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(36.dp),
            )
        }
    }
}

private fun openInInstagram(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
