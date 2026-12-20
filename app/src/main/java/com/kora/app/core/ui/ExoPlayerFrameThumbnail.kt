package com.kora.app.core.ui

import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.collection.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.kora.app.data.network.HttpClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore

object VideoFrameBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(90)
    val extractionSemaphore = Semaphore(permits = 2)

    fun get(url: String): ImageBitmap? = synchronized(cache) { cache[url] }

    fun put(url: String, bitmap: ImageBitmap) {
        synchronized(cache) { cache.put(url, bitmap) }
    }
}

/**
 * Extracts a crisp static thumbnail frame from any MP4/AV1/H264 preview URL using ExoPlayer + TextureView,
 * caches the resulting ImageBitmap in RAM, and immediately releases ExoPlayer.
 * Works reliably on Android TV hardware (including AV1 previews on xHamster & H264 previews on RedTube).
 */
@OptIn(UnstableApi::class)
@Composable
fun ExoPlayerFrameThumbnail(
    videoUrl: String,
    referer: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var capturedBitmap by remember(videoUrl) {
        mutableStateOf(VideoFrameBitmapCache.get(videoUrl))
    }
    var permitAcquired by remember(videoUrl) { mutableStateOf(false) }
    var failed by remember(videoUrl) { mutableStateOf(false) }

    if (capturedBitmap != null) {
        Image(
            bitmap = capturedBitmap!!,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
        return
    }

    if (failed) return

    // Queue extraction so at most 2 hardware decoders run simultaneously
    LaunchedEffect(videoUrl) {
        VideoFrameBitmapCache.extractionSemaphore.acquire()
        permitAcquired = true
    }

    DisposableEffect(videoUrl) {
        onDispose {
            if (permitAcquired) {
                permitAcquired = false
                runCatching { VideoFrameBitmapCache.extractionSemaphore.release() }
            }
        }
    }

    if (!permitAcquired) return

    var textureViewRef by remember(videoUrl) { mutableStateOf<TextureView?>(null) }
    var firstFrameReady by remember(videoUrl) { mutableStateOf(false) }

    val extractorPlayer = remember(videoUrl) {
        val dsFactory = OkHttpDataSource.Factory(HttpClient.client)
            .setDefaultRequestProperties(
                mapOf(
                    "User-Agent" to HttpClient.DEFAULT_USER_AGENT,
                    "Referer" to referer
                )
            )
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
            .build().apply {
                volume = 0f
                setMediaItem(Media3Item.fromUri(videoUrl))
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(extractorPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                extractorPlayer.pause()
                firstFrameReady = true
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        extractorPlayer.addListener(listener)
        onDispose {
            extractorPlayer.removeListener(listener)
            extractorPlayer.release()
        }
    }

    // Timeout guard so a stalled preview never holds a semaphore slot forever
    LaunchedEffect(videoUrl) {
        delay(8000)
        if (capturedBitmap == null) {
            failed = true
        }
    }

    LaunchedEffect(firstFrameReady) {
        if (firstFrameReady) {
            delay(100)
            val bmp = runCatching { textureViewRef?.getBitmap(384, 216) }.getOrNull()
            if (bmp != null) {
                val img = bmp.asImageBitmap()
                VideoFrameBitmapCache.put(videoUrl, img)
                capturedBitmap = img
            } else {
                failed = true
            }
            if (permitAcquired) {
                permitAcquired = false
                runCatching { VideoFrameBitmapCache.extractionSemaphore.release() }
            }
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            extractorPlayer.setVideoTextureView(this@apply)
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                    textureViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.01f) // Attached & laid out so SurfaceTexture renders, hidden until Bitmap is captured
        )
    }
}
