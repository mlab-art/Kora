package com.kora.app.ui.screens.player

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.kora.app.core.i18n.tr
import com.kora.app.core.theme.AccentAmber
import com.kora.app.core.theme.AccentCrimson
import com.kora.app.core.theme.GlassOverlayBg
import com.kora.app.core.theme.GlassRimBrush
import com.kora.app.core.theme.GlassSheenBrush
import com.kora.app.core.theme.SurfaceDark
import com.kora.app.core.theme.SurfaceVariantDark
import com.kora.app.core.theme.TextPrimary
import com.kora.app.core.theme.TextSecondary
import com.kora.app.core.ui.TvFocusableCard
import com.kora.app.core.ui.rememberIsAndroidTv
import com.kora.app.data.downloads.DownloadDestination
import com.kora.app.data.network.HttpClient
import com.kora.app.data.network.JsonUtils
import com.kora.app.data.network.StripchatMouflonInterceptor
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.StreamOption
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class GestureMode { NONE, BRIGHTNESS, VOLUME, SEEK, LIVE_SWITCH }

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    item: MediaItem,
    streams: List<StreamOption>,
    initialPositionMs: Long = 0L,
    castRevision: Long = 0L,
    vlcGesturesEnabled: Boolean,
    alwaysBestQuality: Boolean = true,
    isFavorite: Boolean,
    isMuteLocked: Boolean = false,
    onToggleMuteLocked: () -> Unit = {},
    onSetMuteLocked: (Boolean) -> Unit = {},
    hasPrevLive: Boolean = false,
    hasNextLive: Boolean = false,
    isSwitchingLive: Boolean = false,
    onPrevLive: () -> Unit = {},
    onNextLive: () -> Unit = {},
    onLiveStreamError: () -> Unit = {},
    onToggleFavorite: () -> Unit,
    defaultFileManagerName: String = "",
    onDownloadStream: ((StreamOption, DownloadDestination) -> Unit)? = null,
    onSuppressNextAutoLock: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    // Always keep Phone UI on phones (even in landscape fullscreen!) and TV UI on Android TV / AOSP boxes
    val isTvOrWide = rememberIsAndroidTv()
    var isFullscreenLandscape by remember { mutableStateOf(false) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    // Apply landscape & immersive system bars when fullscreen is toggled on phone, and always restore on exit
    LaunchedEffect(isFullscreenLandscape) {
        val act = activity ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
        if (isFullscreenLandscape) {
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else if (!isTvOrWide) {
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(act.window, act.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    fun isLocalLanStreamUrl(url: String): Boolean =
        url.startsWith("http://192.168.") || url.startsWith("http://10.") || url.startsWith("http://172.")

    // Sanitize and sort streams from highest resolution (4K -> 1440p -> 1080p -> 720p -> ...)
    // For live cams cast via LAN relay, always keep the phone LAN relay stream first so IP-bound tokens never hit 403.
    val validStreams = remember(streams, item.isLive) {
        streams
            .filter { it.url.startsWith("http") || it.url.startsWith("file://") || it.url.startsWith("/") }
            .map { opt ->
                val cleanLabel = JsonUtils.normalizeQualityLabel(opt.quality, opt.isHls)
                opt.copy(quality = cleanLabel)
            }
            .distinctBy { it.url }
            .sortedWith(
                compareByDescending<StreamOption> { if (item.isLive && isLocalLanStreamUrl(it.url)) 1 else 0 }
                    .thenByDescending { JsonUtils.qualityRank(it.quality, it.isHls) }
            )
            .ifEmpty { streams }
    }

    // Best quality (4K/1440p/1080p) when alwaysBestQuality is enabled; live cams never auto-open quality picker
    val indexOf1080p = remember(validStreams) {
        val direct1080 = validStreams.indexOfFirst { !it.isHls && it.quality.contains("1080", ignoreCase = true) }
        if (direct1080 >= 0) direct1080 else validStreams.indexOfFirst { it.quality.contains("1080", ignoreCase = true) }
    }
    val initialStreamIndex = remember(validStreams, alwaysBestQuality, item.isLive) {
        when {
            item.isLive -> 0
            alwaysBestQuality -> 0
            indexOf1080p >= 0 -> indexOf1080p
            else -> 0
        }
    }
    var selectedStreamIndex by remember(validStreams) {
        mutableIntStateOf(initialStreamIndex)
    }
    val failedStreamIndices = remember(validStreams) { mutableSetOf<Int>() }
    var showQualityDialog by remember(validStreams, alwaysBestQuality, item.isLive) {
        mutableStateOf(!item.isLive && !alwaysBestQuality && indexOf1080p < 0 && validStreams.size > 1)
    }
    var showDownloadDestinationDialog by remember { mutableStateOf(false) }
    var pendingDownloadDestination by remember { mutableStateOf(DownloadDestination.PRIVATE_STORAGE) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    var showCastDialog by remember { mutableStateOf(false) }
    val playerScope = rememberCoroutineScope()

    val activeStream = validStreams.getOrElse(selectedStreamIndex) { validStreams.first() }
    val isLocalFile = activeStream.url.startsWith("file://") || activeStream.url.startsWith("/")
    val canDownload = !item.isLive && !isLocalFile && onDownloadStream != null

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    // Keep stable State instances (NO key!) so single-instance ExoPlayer listener & pointerInput(Unit) always write to the live states!
    var actualVideoWidth by remember { mutableIntStateOf(0) }
    var actualVideoHeight by remember { mutableIntStateOf(0) }
    var currentPosMs by remember { mutableLongStateOf(initialPositionMs) }
    var resumePositionMs by remember(item.id) { mutableLongStateOf(initialPositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var showControls by remember { mutableStateOf(true) }
    // Keep center Play/Pause hidden when opening ANY video or live cam so it never blocks the frame; show only after tap!
    var showCenterPlayButton by remember { mutableStateOf(false) }
    var controlsTouchTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(item.id) {
        showCenterPlayButton = false
    }

    // VLC Touch Gesture HUD states
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var gestureMode by remember { mutableStateOf(GestureMode.NONE) }
    var brightnessLevel by remember {
        val current = activity?.window?.attributes?.screenBrightness ?: -1f
        mutableFloatStateOf(if (current in 0f..1f) current else 0.5f)
    }
    var volumeLevel by remember {
        val vol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        mutableFloatStateOf(vol.toFloat() / maxVolume.toFloat())
    }
    var seekStartPosMs by remember { mutableLongStateOf(0L) }
    var seekDeltaMs by remember { mutableLongStateOf(0L) }
    var liveSwipeDeltaX by remember { mutableFloatStateOf(0f) }
    var touchDoubleTapHud by remember { mutableStateOf<String?>(null) }

    // Explicit FocusRequesters for deterministic TV D-Pad navigation
    val hiddenFocus = remember { FocusRequester() }
    val seekBarFocus = remember { FocusRequester() }
    val gearBtnFocus = remember { FocusRequester() }
    val muteBtnFocus = remember { FocusRequester() }
    val rewindBtnFocus = remember { FocusRequester() }
    val playBtnFocus = remember { FocusRequester() }
    val forwardBtnFocus = remember { FocusRequester() }
    val downloadBtnFocus = remember { FocusRequester() }
    val starBtnFocus = remember { FocusRequester() }

    val seekBarInteraction = remember { MutableInteractionSource() }
    val isSeekBarFocused by seekBarInteraction.collectIsFocusedAsState()

    val hasSeekBar = !item.isLive && durationMs > 0L

    // Back button: first closes dialogs, then hides controls overlay, then exits player
    BackHandler {
        when {
            showCastDialog -> showCastDialog = false
            showDownloadDialog -> showDownloadDialog = false
            showDownloadDestinationDialog -> showDownloadDestinationDialog = false
            showQualityDialog -> showQualityDialog = false
            showControls -> showControls = false
            else -> onBack()
        }
    }

    var liveReloadAttempted by remember(item.id, castRevision) { mutableStateOf(false) }
    val isWebEmbed = activeStream.isWebEmbed
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Keep ONE single ExoPlayer instance across camera/quality switches so Android TV SurfaceView never goes black!
    val exoPlayer = remember(item.isLive, isWebEmbed) {
        if (isWebEmbed) {
            null
        } else {
            val builder = ExoPlayer.Builder(context)
            if (item.isLive) {
                val fastLiveLoadControl = DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 2000,
                        /* maxBufferMs = */ 10000,
                        /* bufferForPlaybackMs = */ 500,
                        /* bufferForPlaybackAfterRebufferMs = */ 1000
                    )
                    .build()
                builder.setLoadControl(fastLiveLoadControl)
            }
            builder.build()
        }
    }

    val activeCastDevice by KoraLanCast.activeDevice.collectAsState()
    val activeCastItemId by KoraLanCast.activeItemId.collectAsState()
    val activeDlnaDevice by DlnaCastManager.activeDevice.collectAsState()
    val activeDlnaItemId by DlnaCastManager.activeItemId.collectAsState()
    val activeGoogleCastDevice by GoogleCastManager.activeDevice.collectAsState()
    val activeGoogleCastItemId by GoogleCastManager.activeItemId.collectAsState()
    val isControllingKoraTv = !isTvOrWide && activeCastDevice != null && activeCastItemId == item.id
    val isControllingDlnaTv = !isTvOrWide && activeDlnaDevice != null && activeDlnaItemId == item.id
    val isControllingGoogleCast = !isTvOrWide && activeGoogleCastDevice != null && activeGoogleCastItemId == item.id
    val isControllingCast = isControllingKoraTv || isControllingDlnaTv || isControllingGoogleCast
    val currentIsControllingCast by rememberUpdatedState(isControllingCast)
    val currentIsControllingKoraTv by rememberUpdatedState(isControllingKoraTv)
    val currentIsControllingDlnaTv by rememberUpdatedState(isControllingDlnaTv)
    val currentIsControllingGoogleCast by rememberUpdatedState(isControllingGoogleCast)

    // Swap media source cleanly on the SAME ExoPlayer instance whenever activeStream changes
    LaunchedEffect(exoPlayer, activeStream.url, isWebEmbed) {
        if (isWebEmbed || exoPlayer == null) return@LaunchedEffect
        isBuffering = true
        actualVideoWidth = 0
        actualVideoHeight = 0
        val mediaSource = if (activeStream.url.startsWith("file://") || activeStream.url.startsWith("/")) {
            val fileUri = if (activeStream.url.startsWith("/")) "file://${activeStream.url}" else activeStream.url
            DefaultMediaSourceFactory(context).createMediaSource(Media3Item.fromUri(fileUri))
        } else {
            val isLanRelay = activeStream.url.startsWith("http://192.168.") ||
                activeStream.url.startsWith("http://10.") ||
                activeStream.url.startsWith("http://172.")
            val okHttpForStream = when {
                isLanRelay -> {
                    val b = HttpClient.client.newBuilder()
                        .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
                    KoraLanCast.getLanSocketFactory()?.let { b.socketFactory(it) }
                    b.build()
                }
                activeStream.url.contains("doppiocdn", ignoreCase = true) -> {
                    HttpClient.client.newBuilder()
                        .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
                        .addInterceptor(StripchatMouflonInterceptor)
                        .build()
                }
                else -> HttpClient.client
            }
            val dsFactory = OkHttpDataSource.Factory(okHttpForStream)
                .setDefaultRequestProperties(activeStream.headers)
            DefaultMediaSourceFactory(dsFactory)
                .createMediaSource(Media3Item.fromUri(activeStream.url))
        }
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        exoPlayer.setMediaSource(mediaSource)
        if (resumePositionMs > 0L && !item.isLive) {
            exoPlayer.seekTo(resumePositionMs)
        }
        exoPlayer.playWhenReady = !isControllingCast
        exoPlayer.volume = if (isMuteLocked) 0f else 1f
        exoPlayer.prepare()
    }

    LaunchedEffect(exoPlayer, isMuteLocked) {
        exoPlayer?.volume = if (isMuteLocked) 0f else 1f
    }

    // Pause ExoPlayer automatically when app goes to background or phone screen is locked,
    // and enforce mute state again when returning from background/lock screen
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestMuteLocked = rememberUpdatedState(isMuteLocked)
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer?.pause()
                isPlaying = false
            } else if (event == Lifecycle.Event.ON_RESUME) {
                exoPlayer?.volume = if (latestMuteLocked.value) 0f else 1f
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Release ExoPlayer only when leaving the player screen completely
    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer?.release()
        }
    }

    // Re-bind Player.Listener whenever validStreams or item changes so onPlayerError NEVER holds stale
    // selectedStreamIndex / failedStreamIndices / validStreams / onLiveStreamError from a previous cast video!
    DisposableEffect(exoPlayer, validStreams, item.id) {
        if (exoPlayer == null) {
            return@DisposableEffect onDispose { }
        }
        val listener = object : Player.Listener {
            private fun applyVideoSize(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val rotated = videoSize.unappliedRotationDegrees == 90 || videoSize.unappliedRotationDegrees == 270
                    val effW = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt().coerceAtLeast(1)
                    val effH = videoSize.height
                    actualVideoWidth = if (rotated) effH else effW
                    actualVideoHeight = if (rotated) effW else effH
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    applyVideoSize(exoPlayer.videoSize)
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (!currentIsControllingCast) {
                    isPlaying = playing
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                applyVideoSize(videoSize)
            }

            override fun onPlayerError(error: PlaybackException) {
                failedStreamIndices.add(selectedStreamIndex)
                val httpCode = (error.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
                // When direct CDN rejects with 403/410/474 (different VPN / IP-bound token), jump IMMEDIATELY to
                // the phone's LAN relay stream instead of wasting 25+ seconds trying 7 other direct streams from the same CDN!
                val lanRelayIndex = if (httpCode == 403 || httpCode == 410 || httpCode == 474) {
                    validStreams.indices.firstOrNull { idx ->
                        idx !in failedStreamIndices && isLocalLanStreamUrl(validStreams[idx].url)
                    }
                } else null
                val nextIndex = lanRelayIndex
                    ?: validStreams.indices.firstOrNull { it !in failedStreamIndices }
                if (nextIndex != null) {
                    resumePositionMs = exoPlayer.currentPosition.coerceAtLeast(resumePositionMs)
                    selectedStreamIndex = nextIndex
                } else if (!liveReloadAttempted && item.pageUrl.startsWith("http")) {
                    // Re-resolve fresh stream tokens on this device (critical for live cams & IP-bound LAN Cast tokens!)
                    liveReloadAttempted = true
                    resumePositionMs = exoPlayer.currentPosition.coerceAtLeast(resumePositionMs)
                    onLiveStreamError()
                } else {
                    isBuffering = false
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    // Keep local phone player paused while actively casting this exact item to TV
    LaunchedEffect(exoPlayer, isControllingCast) {
        if (isControllingCast) {
            exoPlayer?.pause()
            isPlaying = true
        }
    }

    fun notifyRemoteSeek(positionMs: Long) {
        if (currentIsControllingKoraTv) KoraLanCast.sendSeekAsync(positionMs)
        if (currentIsControllingDlnaTv) DlnaCastManager.sendSeekAsync(positionMs)
        if (currentIsControllingGoogleCast) GoogleCastManager.sendSeekAsync(positionMs)
    }

    fun notifyRemotePlayback(playing: Boolean) {
        if (currentIsControllingKoraTv) KoraLanCast.sendPlaybackStateAsync(playing)
        if (currentIsControllingDlnaTv) DlnaCastManager.sendPlaybackStateAsync(playing)
        if (currentIsControllingGoogleCast) GoogleCastManager.sendPlaybackStateAsync(playing)
    }

    // TV side: handle live remote seek / play / pause commands from Kora Phone
    LaunchedEffect(exoPlayer, isTvOrWide) {
        if (!isTvOrWide || exoPlayer == null) return@LaunchedEffect
        KoraLanCast.remoteCommands.collect { cmd ->
            when (cmd) {
                is KoraRemoteCommand.Seek -> {
                    if (exoPlayer.playbackState == Player.STATE_IDLE) {
                        exoPlayer.prepare()
                    }
                    exoPlayer.seekTo(cmd.positionMs)
                    currentPosMs = cmd.positionMs
                }
                is KoraRemoteCommand.SetPlaying -> {
                    if (cmd.playing) exoPlayer.play() else exoPlayer.pause()
                    isPlaying = cmd.playing
                }
                is KoraRemoteCommand.SetMuted -> {
                    onSetMuteLocked(cmd.muted)
                    exoPlayer.volume = if (cmd.muted) 0f else 1f
                }
                is KoraRemoteCommand.SetVolume -> {
                    val targetVol = kotlin.math.round(cmd.fraction * maxVolume).toInt().coerceIn(0, maxVolume)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, AudioManager.FLAG_SHOW_UI)
                }
            }
        }
    }

    // TV side: when same video is re-cast with a fresh position, ensure prepared & seek immediately
    LaunchedEffect(castRevision) {
        if (isTvOrWide && castRevision > 0L && exoPlayer != null) {
            if (exoPlayer.playbackState == Player.STATE_IDLE) {
                exoPlayer.prepare()
            }
            if (initialPositionMs > 0L) {
                exoPlayer.seekTo(initialPositionMs)
                currentPosMs = initialPositionMs
            }
            exoPlayer.play()
            isPlaying = true
        }
    }

    fun togglePlayPause() {
        if (isWebEmbed) {
            webViewRef?.evaluateJavascript(
                "(function(){var v=document.querySelector('video');if(!v)return;if(v.paused){v.play();}else{v.pause();}})();"
            ) { }
            isPlaying = !isPlaying
            notifyRemotePlayback(isPlaying)
        } else if (currentIsControllingCast) {
            // Remote control mode: keep phone player paused, toggle playback ONLY on TV
            exoPlayer?.pause()
            val targetPlaying = !isPlaying
            isPlaying = targetPlaying
            notifyRemotePlayback(targetPlaying)
        } else {
            val player = exoPlayer ?: return
            val targetPlaying = !player.isPlaying
            if (targetPlaying) player.play() else player.pause()
            notifyRemotePlayback(targetPlaying)
        }
        controlsTouchTick++
    }

    DisposableEffect(Unit) {
        val originalBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
        onDispose {
            activity?.window?.let { win ->
                val lp = win.attributes
                lp.screenBrightness = originalBrightness
                win.attributes = lp
            }
        }
    }

    // Move focus immediately to SeekBar (or Play button for live streams) when controls appear,
    // and to hiddenFocus when controls hide so D-Pad keys keep working!
    // Never steal focus back to SeekBar if user already started navigating controls (e.g. moving Left to Mute).
    var userMovedControlsFocus by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(showControls, hasSeekBar, showQualityDialog) {
        if (showQualityDialog) return@LaunchedEffect
        delay(40)
        if (showControls) {
            if (!userMovedControlsFocus) {
                if (hasSeekBar) {
                    runCatching { seekBarFocus.requestFocus() }
                } else {
                    runCatching { playBtnFocus.requestFocus() }
                }
            }
        } else {
            userMovedControlsFocus = false
            runCatching { hiddenFocus.requestFocus() }
        }
    }

    LaunchedEffect(exoPlayer) {
        if (exoPlayer == null) return@LaunchedEffect
        while (true) {
            if (gestureMode != GestureMode.SEEK) {
                if (exoPlayer.duration > 0) durationMs = exoPlayer.duration
                if (currentIsControllingCast) {
                    if (isPlaying && !item.isLive && durationMs > 0L) {
                        currentPosMs = (currentPosMs + 500L).coerceAtMost(durationMs)
                    }
                } else {
                    currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                }
            }
            delay(500)
        }
    }

    // Auto-hide controls after 5 seconds of inactivity
    LaunchedEffect(showControls, isPlaying, showQualityDialog, controlsTouchTick) {
        if (showControls && isPlaying && !showQualityDialog) {
            delay(5000)
            showControls = false
        }
    }

    LaunchedEffect(touchDoubleTapHud) {
        if (touchDoubleTapHud != null) {
            delay(1000)
            touchDoubleTapHud = null
        }
    }

    fun seekRelative(deltaMs: Long, showTouchHud: Boolean = false) {
        val player = exoPlayer ?: return
        if (item.isLive || durationMs <= 0L) return
        val target = (player.currentPosition + deltaMs).coerceIn(0L, durationMs)
        player.seekTo(target)
        currentPosMs = target
        if (currentIsControllingKoraTv || currentIsControllingDlnaTv || currentIsControllingGoogleCast) notifyRemoteSeek(target)
        controlsTouchTick++
        if (showTouchHud) {
            val sign = if (deltaMs >= 0) "+" else "-"
            touchDoubleTapHud = "${formatTime(target)} ($sign${abs(deltaMs) / 1000}с)"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    if (showControls && (
                            event.key == Key.DirectionLeft ||
                                event.key == Key.DirectionRight ||
                                event.key == Key.DirectionUp ||
                                event.key == Key.DirectionDown
                            )
                    ) {
                        userMovedControlsFocus = true
                    }
                    // Back / Escape ALWAYS hides controls first (even when paused or on live cams)
                    if (event.key == Key.Back || event.key == Key.Escape) {
                        return@onPreviewKeyEvent when {
                            showQualityDialog -> {
                                showQualityDialog = false
                                true
                            }
                            showControls -> {
                                showControls = false
                                true
                            }
                            else -> {
                                onBack()
                                true
                            }
                        }
                    }

                    // Global physical Play / Pause / PlayPause keys — never pop up controls overlay if it was hidden!
                    when (event.key) {
                        Key.MediaPlay -> {
                            if (!isPlaying) togglePlayPause()
                            return@onPreviewKeyEvent true
                        }
                        Key.MediaPause -> {
                            if (isPlaying) togglePlayPause()
                            return@onPreviewKeyEvent true
                        }
                        Key.MediaPlayPause -> {
                            togglePlayPause()
                            return@onPreviewKeyEvent true
                        }
                        else -> Unit
                    }

                    // Global remote media keys for Live Cams: Next / Prev / Channel+ / Channel- / FF / RW
                    if (item.isLive && !isSwitchingLive) {
                        when (event.key) {
                            Key.MediaNext, Key.MediaFastForward, Key.MediaSkipForward, Key.ChannelUp, Key.PageUp -> {
                                if (hasNextLive) onNextLive()
                                return@onPreviewKeyEvent true
                            }
                            Key.MediaPrevious, Key.MediaRewind, Key.MediaSkipBackward, Key.ChannelDown, Key.PageDown -> {
                                if (hasPrevLive) onPrevLive()
                                return@onPreviewKeyEvent true
                            }
                            else -> Unit
                        }
                    }
                }
                false
            }
    ) {
        // Video surface: either ExoPlayer or Fullscreen WebView Live Embed
        if (isWebEmbed) {
            WebLiveEmbedPlayer(
                pageUrl = activeStream.url,
                onWebViewReady = { webViewRef = it },
                onLoadingStateChanged = { loading -> isBuffering = loading },
                modifier = Modifier.fillMaxSize()
            )
        } else if (exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        keepScreenOn = true
                        isClickable = false
                        isFocusable = false
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view -> view.player = exoPlayer },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Dedicated touch & swipe layer ABOVE PlayerView so taps/swipes are NEVER eaten by AndroidView
        val currentVlcEnabled by rememberUpdatedState(vlcGesturesEnabled)
        val currentDurationMs by rememberUpdatedState(durationMs)
        val currentIsLive by rememberUpdatedState(item.isLive)
        val currentHasNextLive by rememberUpdatedState(hasNextLive)
        val currentHasPrevLive by rememberUpdatedState(hasPrevLive)
        val currentIsSwitchingLive by rememberUpdatedState(isSwitchingLive)
        val currentIsMuteLocked by rememberUpdatedState(isMuteLocked)
        val currentOnNextLive by rememberUpdatedState(onNextLive)
        val currentOnPrevLive by rememberUpdatedState(onPrevLive)
        val currentExoPlayer by rememberUpdatedState(exoPlayer)
        val currentContainerSize by rememberUpdatedState(containerSize)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (showQualityDialog) {
                                // Dismiss quality menu first without reopening it on next tap
                                showQualityDialog = false
                            } else if (showControls) {
                                // Tapping video while controls are visible ALWAYS hides controls immediately (even right after Fullscreen!)
                                showControls = false
                                showQualityDialog = false
                            } else {
                                // Tapping video while controls are hidden reveals controls INCLUDING center Play/Pause
                                showControls = true
                                showCenterPlayButton = true
                            }
                            controlsTouchTick++
                        },
                        onDoubleTap = { offset ->
                            if (!currentIsLive && currentVlcEnabled && currentContainerSize.width > 0) {
                                if (offset.x < currentContainerSize.width / 2f) {
                                    seekRelative(-10_000L, showTouchHud = true)
                                } else {
                                    seekRelative(10_000L, showTouchHud = true)
                                }
                            } else {
                                togglePlayPause()
                                showControls = true
                                controlsTouchTick++
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    var dragAccumX = 0f
                    var dragAccumY = 0f
                    var dragStartX = 0f
                    var lastAppliedVol = -1
                    var liveSwitchFired = false
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            gestureMode = GestureMode.NONE
                            dragAccumX = 0f
                            dragAccumY = 0f
                            dragStartX = startOffset.x
                            liveSwitchFired = false
                            seekStartPosMs = currentExoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
                            seekDeltaMs = 0L
                            liveSwipeDeltaX = 0f
                            // Always sync live system volume & current brightness on drag start (zero jump!)
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            lastAppliedVol = curVol
                            volumeLevel = (curVol.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
                            val winBright = activity?.window?.attributes?.screenBrightness ?: -1f
                            brightnessLevel = if (winBright in 0f..1f) {
                                winBright
                            } else {
                                runCatching {
                                    Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
                                }.getOrDefault(0.5f).coerceIn(0.05f, 1f)
                            }
                        },
                        onDragEnd = {
                            when (gestureMode) {
                                GestureMode.SEEK -> {
                                    if (!currentIsLive && currentDurationMs > 0L) {
                                        val target = (seekStartPosMs + seekDeltaMs).coerceIn(0L, currentDurationMs)
                                        currentExoPlayer?.seekTo(target)
                                        currentPosMs = target
                                        if (currentIsControllingKoraTv || currentIsControllingDlnaTv || currentIsControllingGoogleCast) notifyRemoteSeek(target)
                                    }
                                }
                                GestureMode.LIVE_SWITCH -> {
                                    if (!liveSwitchFired && currentIsLive && !currentIsSwitchingLive) {
                                        if (liveSwipeDeltaX < -60f && currentHasNextLive) {
                                            currentOnNextLive()
                                        } else if (liveSwipeDeltaX > 60f && currentHasPrevLive) {
                                            currentOnPrevLive()
                                        }
                                    }
                                }
                                else -> Unit
                            }
                            gestureMode = GestureMode.NONE
                            liveSwipeDeltaX = 0f
                        },
                        onDragCancel = {
                            gestureMode = GestureMode.NONE
                            liveSwipeDeltaX = 0f
                        },
                        onDrag = { change, dragAmount ->
                            val sizeNow = currentContainerSize
                            if (sizeNow.width == 0 || sizeNow.height == 0) return@detectDragGestures
                            dragAccumX += dragAmount.x
                            dragAccumY += dragAmount.y

                            // 24px deadzone + clear directional bias before locking gesture mode
                            if (gestureMode == GestureMode.NONE) {
                                val dist = kotlin.math.hypot(dragAccumX.toDouble(), dragAccumY.toDouble()).toFloat()
                                if (dist < 24f) return@detectDragGestures
                                gestureMode = when {
                                    abs(dragAccumX) > abs(dragAccumY) * 1.15f -> {
                                        if (currentIsLive) GestureMode.LIVE_SWITCH
                                        else if (currentVlcEnabled) GestureMode.SEEK
                                        else GestureMode.NONE
                                    }
                                    abs(dragAccumY) >= abs(dragAccumX) && currentVlcEnabled -> {
                                        if (dragStartX < sizeNow.width / 2f) {
                                            GestureMode.BRIGHTNESS
                                        } else {
                                            GestureMode.VOLUME
                                        }
                                    }
                                    else -> GestureMode.NONE
                                }
                            }

                            if (gestureMode != GestureMode.NONE) {
                                change.consume()
                            }

                            val verticalRange = (sizeNow.height * 0.45f).coerceAtLeast(240f)
                            when (gestureMode) {
                                GestureMode.BRIGHTNESS -> {
                                    val delta = -dragAmount.y / verticalRange
                                    brightnessLevel = (brightnessLevel + delta).coerceIn(0.01f, 1.0f)
                                    activity?.window?.let { win ->
                                        val lp = win.attributes
                                        lp.screenBrightness = brightnessLevel
                                        win.attributes = lp
                                    }
                                }
                                GestureMode.VOLUME -> {
                                    if (!currentIsMuteLocked) {
                                        val delta = -dragAmount.y / verticalRange
                                        volumeLevel = (volumeLevel + delta).coerceIn(0f, 1f)
                                        if (currentIsControllingKoraTv) {
                                            KoraLanCast.sendVolumeAsync(volumeLevel)
                                        } else {
                                            val targetVol = kotlin.math.round(volumeLevel * maxVolume).toInt().coerceIn(0, maxVolume)
                                            if (targetVol != lastAppliedVol) {
                                                lastAppliedVol = targetVol
                                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                            }
                                        }
                                    }
                                }
                                GestureMode.SEEK -> {
                                    if (!currentIsLive && currentDurationMs > 0L) {
                                        val msPerPx = 90_000f / sizeNow.width.toFloat()
                                        seekDeltaMs += (dragAmount.x * msPerPx).toLong()
                                    }
                                }
                                GestureMode.LIVE_SWITCH -> {
                                    liveSwipeDeltaX += dragAmount.x
                                    // Instant responsive trigger once swipe crosses 90px
                                    if (!liveSwitchFired && !currentIsSwitchingLive) {
                                        if (liveSwipeDeltaX < -90f && currentHasNextLive) {
                                            liveSwitchFired = true
                                            currentOnNextLive()
                                        } else if (liveSwipeDeltaX > 90f && currentHasPrevLive) {
                                            liveSwitchFired = true
                                            currentOnPrevLive()
                                        }
                                    }
                                }
                                GestureMode.NONE -> Unit
                            }
                        }
                    )
                }
        )

        // Invisible key-catcher ONLY active when controls are hidden
        if (!showControls) {
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .focusRequester(hiddenFocus)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.DirectionRight -> {
                                    if (item.isLive) {
                                        if (hasNextLive && !isSwitchingLive) onNextLive()
                                    } else {
                                        showControls = true
                                        seekRelative(10_000L, showTouchHud = false)
                                    }
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (item.isLive) {
                                        if (hasPrevLive && !isSwitchingLive) onPrevLive()
                                    } else {
                                        showControls = true
                                        seekRelative(-10_000L, showTouchHud = false)
                                    }
                                    true
                                }
                                Key.MediaPlay -> {
                                    if (!isPlaying) togglePlayPause()
                                    true
                                }
                                Key.MediaPause -> {
                                    if (isPlaying) togglePlayPause()
                                    true
                                }
                                Key.MediaPlayPause -> {
                                    togglePlayPause()
                                    true
                                }
                                Key.DirectionCenter, Key.Enter -> {
                                    val wasPlaying = isPlaying
                                    togglePlayPause()
                                    if (wasPlaying) {
                                        showControls = true
                                    }
                                    true
                                }
                                Key.DirectionUp, Key.DirectionDown -> {
                                    showControls = true
                                    controlsTouchTick++
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            )
        }

        if (isBuffering || isSwitchingLive) {
            CircularProgressIndicator(
                color = AccentCrimson,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // VLC-style Touch Gesture HUD (only for touch swipes / double-tap, NOT D-Pad)
        when (gestureMode) {
            GestureMode.BRIGHTNESS -> {
                VlcMeterHud(
                    icon = Icons.Rounded.Brightness6,
                    label = tr("Яркость", "Brightness"),
                    percent = (brightnessLevel * 100).toInt(),
                    progress = brightnessLevel,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            GestureMode.VOLUME -> {
                if (isMuteLocked) {
                    // Compact tiny Liquid Glass pill when muted so it never obscures video
                    LiquidGlassPill(modifier = Modifier.align(Alignment.Center)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = tr("Без звука", "Muted"),
                                tint = AccentCrimson,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = tr("Без звука", "Muted"),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    VlcMeterHud(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        label = tr("Громкость", "Volume"),
                        percent = (volumeLevel * 100).toInt(),
                        progress = volumeLevel,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
            GestureMode.SEEK -> {
                if (!item.isLive && durationMs > 0L) {
                    val target = (seekStartPosMs + seekDeltaMs).coerceIn(0L, durationMs)
                    val sign = if (seekDeltaMs >= 0) "+" else "-"
                    VlcSeekHud(
                        text = "${formatTime(target)}  ($sign${formatTime(abs(seekDeltaMs))})",
                        forward = seekDeltaMs >= 0,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
            GestureMode.LIVE_SWITCH -> Unit
            GestureMode.NONE -> {
                touchDoubleTapHud?.let { hud ->
                    VlcSeekHud(
                        text = hud,
                        forward = hud.contains("+"),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }

        // Controls overlay
        if (showControls) {
            val shortQuality = remember(activeStream.quality, actualVideoHeight) {
                if (actualVideoHeight > 0) {
                    if (actualVideoHeight >= 2000) "4K" else "${actualVideoHeight}p"
                } else {
                    activeStream.quality.substringBefore(" ").ifBlank { activeStream.quality }
                }
            }

            if (!isTvOrWide) {
                // =====================================================================
                // YouTube / iPhone Minimalist Liquid Glass Player Overlay (Phone)
                // Portrait: scrub bar directly under video frame, quality below-left
                // Landscape: identical controls over fullscreen video
                // =====================================================================
                // Exact RESIZE_MODE_FIT geometry computed directly from live actualVideoWidth/Height (works on EVERY cam & video!)
                val hasDecodedSize = actualVideoWidth > 0 && actualVideoHeight > 0
                val videoAspect = if (hasDecodedSize) {
                    (actualVideoWidth.toFloat() / actualVideoHeight.toFloat()).coerceIn(0.42f, 2.5f)
                } else {
                    16f / 9f
                }
                val density = LocalDensity.current
                val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
                val neededBelowPx = with(density) { (if (hasSeekBar) 78.dp else 52.dp).toPx() }
                val containerW = containerSize.width.toFloat().coerceAtLeast(1f)
                val containerH = containerSize.height.toFloat().coerceAtLeast(1f)
                val renderedVideoH = minOf(containerH, containerW / videoAspect)
                val exactVideoTopPx = ((containerH - renderedVideoH) / 2f).coerceAtLeast(0f)
                // Hard guard: ONLY place scrub bar & quality below the video if they fit STRICTLY ABOVE the Android system navigation bar!
                val isPortraitBox = !isFullscreenLandscape &&
                    containerH > containerW &&
                    (exactVideoTopPx + renderedVideoH) <= (containerH - navBarBottomPx - neededBelowPx)

                val topActionsBar: @Composable (Modifier) -> Unit = { mod ->
                    Row(
                        modifier = mod
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassCircleButton(
                            onClick = onBack,
                            size = 38.dp
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Назад",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        // Cast button (YouTube-style top-right — highlighted coral while synced with Kora TV)
                        LiquidGlassCircleButton(
                            onClick = {
                                controlsTouchTick++
                                showCastDialog = true
                            },
                            size = 36.dp
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cast,
                                contentDescription = tr("Трансляция", "Cast"),
                                tint = if (isControllingCast) AccentCrimson else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (canDownload) {
                            LiquidGlassCircleButton(
                                onClick = {
                                    controlsTouchTick++
                                    showDownloadDestinationDialog = true
                                },
                                size = 36.dp
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Скачать",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Favorite star — furthest right
                        LiquidGlassCircleButton(
                            onClick = {
                                onToggleFavorite()
                                controlsTouchTick++
                            },
                            size = 36.dp
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = "Избранное",
                                tint = if (isFavorite) AccentAmber else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                val liveBadgePill: @Composable (Modifier) -> Unit = { mod ->
                    LiquidGlassPill(modifier = mod) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(AccentCrimson)
                            )
                            Text(
                                text = "LIVE",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                val inVideoBottomRow: @Composable (Modifier) -> Unit = { mod ->
                    Row(
                        modifier = mod
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Hide timer cleanly while quality picker is open so nothing jumps on screen
                        if (hasSeekBar && !showQualityDialog) {
                            LiquidGlassPill {
                                Text(
                                    text = "${formatTime(currentPosMs)} / ${formatTime(durationMs)}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }

                        // YouTube-style diagonal Fullscreen / Minimize button right inside bottom-right of video
                        LiquidGlassCircleButton(
                            onClick = {
                                isFullscreenLandscape = !isFullscreenLandscape
                                controlsTouchTick++
                            },
                            size = 36.dp
                        ) {
                            Icon(
                                imageVector = if (isFullscreenLandscape) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                                contentDescription = if (isFullscreenLandscape) "Свернуть" else "На весь экран",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                val qualityBelowLeft: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.Start,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassPill(
                            onClick = {
                                controlsTouchTick++
                                showQualityDialog = !showQualityDialog
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Качество",
                                    tint = if (showQualityDialog) AccentCrimson else Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = shortQuality,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        // Mute-lock button right next to Quality (persists across videos/cams until toggled off)
                        Spacer(Modifier.width(8.dp))
                        LiquidGlassCircleButton(
                            onClick = {
                                val nextMuted = !isMuteLocked
                                onToggleMuteLocked()
                                if (currentIsControllingKoraTv) {
                                    KoraLanCast.sendMuteStateAsync(nextMuted)
                                }
                                controlsTouchTick++
                            },
                            size = 32.dp
                        ) {
                            Icon(
                                imageVector = if (isMuteLocked) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isMuteLocked) "Звук заблокирован" else "Без звука",
                                tint = if (isMuteLocked) AccentCrimson else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (isPortraitBox) {
                    // Portrait: align video overlay PIXEL-FOR-PIXEL with ExoPlayer's centered video frame!
                    val videoTopDp = with(density) { exactVideoTopPx.toDp() }
                    val videoHeightDp = with(density) { renderedVideoH.toDp() }

                    Box(modifier = Modifier.fillMaxSize()) {
                        // Top bar pinned at top of screen for easy Back + Cast/Download/Favorite
                        topActionsBar(
                            Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                        )

                        // Positioned strictly from exactVideoTopPx so scrub bar lands 0dp below the video frame!
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = videoTopDp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(videoHeightDp)
                                    .background(Color.Black.copy(alpha = 0.16f))
                            ) {
                                // Red LIVE badge in top-left corner of video
                                if (item.isLive) {
                                    liveBadgePill(
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .padding(10.dp)
                                    )
                                }

                                // Center Play/Pause inside video (hidden initially until user taps; stays visible even on brief live rebuffer!)
                                if (showCenterPlayButton && !isSwitchingLive) {
                                    LiquidGlassCircleButton(
                                        onClick = { togglePlayPause() },
                                        size = 60.dp,
                                        emphasized = true,
                                        modifier = Modifier.align(Alignment.Center)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPlaying) "Пауза" else "Играть",
                                            tint = Color.White,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }

                                // Upward-expanding Liquid Glass quality menu (timer automatically shifts right so zero overlap!)
                                UpwardGlassQualityMenu(
                                    visible = showQualityDialog,
                                    streams = validStreams,
                                    selectedIndex = selectedStreamIndex,
                                    isTv = false,
                                    expandDownward = false,
                                    onSelect = { idx ->
                                        resumePositionMs = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
                                        selectedStreamIndex = idx
                                        showQualityDialog = false
                                        controlsTouchTick++
                                    },
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 12.dp, bottom = 8.dp)
                                )

                                // Timestamp (shifts right while quality menu is open!) + Diagonal Fullscreen
                                inVideoBottomRow(Modifier.align(Alignment.BottomCenter))
                            }

                            // Thin pink scrub bar DIRECTLY BELOW the video frame (not on top of the video!)
                            if (hasSeekBar) {
                                ThinPinkSeekBar(
                                    progress = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                                    onSeekFraction = { fraction ->
                                        val target = (fraction * durationMs).toLong().coerceIn(0L, durationMs)
                                        currentPosMs = target
                                        exoPlayer?.seekTo(target)
                                        if (currentIsControllingKoraTv || currentIsControllingDlnaTv || currentIsControllingGoogleCast) notifyRemoteSeek(target)
                                        controlsTouchTick++
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp)
                                )
                            }

                            // Quality pill + Mute-lock below-left
                            qualityBelowLeft()
                        }
                    }
                } else {
                    // Landscape Fullscreen (or vertical 9:16 video): identical controls over fullscreen
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.16f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                        ) {
                            topActionsBar(Modifier)
                            if (item.isLive) {
                                liveBadgePill(Modifier.padding(start = 12.dp, top = 2.dp))
                            }
                        }

                        if (showCenterPlayButton && !isSwitchingLive) {
                            LiquidGlassCircleButton(
                                onClick = { togglePlayPause() },
                                size = 64.dp,
                                emphasized = true,
                                modifier = Modifier.align(Alignment.Center)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Пауза" else "Играть",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 6.dp)
                        ) {
                            inVideoBottomRow(Modifier)
                            if (hasSeekBar) {
                                ThinPinkSeekBar(
                                    progress = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                                    onSeekFraction = { fraction ->
                                        val target = (fraction * durationMs).toLong().coerceIn(0L, durationMs)
                                        currentPosMs = target
                                        exoPlayer?.seekTo(target)
                                        if (currentIsControllingKoraTv || currentIsControllingDlnaTv || currentIsControllingGoogleCast) notifyRemoteSeek(target)
                                        controlsTouchTick++
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp)
                                )
                            }
                            qualityBelowLeft()
                        }

                        // Tightly anchored directly above the bottom-left gear button (zero wasted gap!)
                        UpwardGlassQualityMenu(
                            visible = showQualityDialog,
                            streams = validStreams,
                            selectedIndex = selectedStreamIndex,
                            isTv = false,
                            onSelect = { idx ->
                                resumePositionMs = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
                                selectedStreamIndex = idx
                                showQualityDialog = false
                                controlsTouchTick++
                            },
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .navigationBarsPadding()
                                .padding(start = 12.dp, bottom = 78.dp)
                        )
                    }
                }
            } else {
            // =====================================================================
            // Android TV / Wide Liquid Glass Player Overlay (matches Phone design + full D-Pad navigation!)
            // =====================================================================
            // Soft veil so white icons stay crisp over bright video scenes
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.18f))
            )

            // Top bar: Title (+ LIVE pill for cams) — no Back button on TV (remote has physical Back)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                if (item.isLive) {
                    LiquidGlassPill {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(AccentCrimson)
                            )
                            Text(
                                text = "LIVE",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Bottom bar: Timer pill + Thin Pink D-Pad SeekBar (no outer frame) + Quality / Transport / Download & Favorite
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasSeekBar) {
                    // Timer pill right above the thin pink scrub bar (hidden while quality menu is open, matching Phone!)
                    if (!showQualityDialog) {
                        LiquidGlassPill {
                            Text(
                                text = "${formatTime(currentPosMs)} / ${formatTime(durationMs)}",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    } else {
                        Spacer(Modifier.height(28.dp))
                    }

                    // D-Pad focusable Thin Pink Scrub Bar — clean pink line + dot with ZERO outer frame (Down -> Gear)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(seekBarFocus)
                            .focusProperties {
                                down = gearBtnFocus
                            }
                            .focusable(interactionSource = seekBarInteraction)
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown) {
                                    controlsTouchTick++
                                    when (event.key) {
                                        Key.DirectionLeft -> {
                                            seekRelative(-10_000L, showTouchHud = false)
                                            true
                                        }
                                        Key.DirectionRight -> {
                                            seekRelative(10_000L, showTouchHud = false)
                                            true
                                        }
                                        Key.DirectionCenter, Key.Enter, Key.MediaPlayPause -> {
                                            togglePlayPause()
                                            true
                                        }
                                        else -> false
                                    }
                                } else false
                            }
                    ) {
                        ThinPinkSeekBar(
                            progress = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                            isFocused = isSeekBarFocused,
                            onSeekFraction = { fraction ->
                                val target = (fraction * durationMs).toLong().coerceIn(0L, durationMs)
                                currentPosMs = target
                                exoPlayer?.seekTo(target)
                                controlsTouchTick++
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Bottom row: Quality pill on LEFT + transport circles in CENTER + Download & Favorite on RIGHT
                val displayedQuality = remember(activeStream.quality, actualVideoHeight) {
                    if (actualVideoHeight > 0) {
                        if (actualVideoHeight >= 2000) "4K" else "${actualVideoHeight}p"
                    } else {
                        activeStream.quality.substringBefore(" ").ifBlank { activeStream.quality }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.align(Alignment.CenterStart),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassPill(
                            onClick = {
                                showQualityDialog = !showQualityDialog
                                controlsTouchTick++
                            },
                            modifier = Modifier
                                .focusRequester(gearBtnFocus)
                                .focusProperties {
                                    if (hasSeekBar) up = seekBarFocus
                                    right = muteBtnFocus
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Качество",
                                    tint = if (showQualityDialog) AccentCrimson else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = displayedQuality,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        LiquidGlassCircleButton(
                            onClick = {
                                onToggleMuteLocked()
                                controlsTouchTick++
                            },
                            size = 40.dp,
                            modifier = Modifier
                                .focusRequester(muteBtnFocus)
                                .focusProperties {
                                    if (hasSeekBar) up = seekBarFocus
                                    left = gearBtnFocus
                                    right = if (!item.isLive || hasPrevLive) rewindBtnFocus else playBtnFocus
                                }
                        ) {
                            Icon(
                                imageVector = if (isMuteLocked) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isMuteLocked) tr("Включить звук", "Unmute") else tr("Без звука", "Mute"),
                                tint = if (isMuteLocked) AccentCrimson else Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!item.isLive) {
                            LiquidGlassCircleButton(
                                onClick = { seekRelative(-10_000L, showTouchHud = false) },
                                size = 46.dp,
                                modifier = Modifier
                                    .focusRequester(rewindBtnFocus)
                                    .focusProperties {
                                        if (hasSeekBar) up = seekBarFocus
                                        left = muteBtnFocus
                                        right = playBtnFocus
                                    }
                            ) {
                                Icon(Icons.Rounded.FastRewind, contentDescription = "-10с", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        } else if (hasPrevLive) {
                            LiquidGlassCircleButton(
                                onClick = { if (!isSwitchingLive) onPrevLive() },
                                size = 46.dp,
                                modifier = Modifier
                                    .focusRequester(rewindBtnFocus)
                                    .focusProperties {
                                        left = muteBtnFocus
                                        right = playBtnFocus
                                    }
                            ) {
                                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Предыдущая камера", tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }

                        LiquidGlassCircleButton(
                            onClick = { togglePlayPause() },
                            size = 54.dp,
                            emphasized = true,
                            modifier = Modifier
                                .focusRequester(playBtnFocus)
                                .focusProperties {
                                    if (hasSeekBar) up = seekBarFocus
                                    left = if (!item.isLive || hasPrevLive) rewindBtnFocus else muteBtnFocus
                                    right = if (!item.isLive || hasNextLive) forwardBtnFocus
                                    else if (canDownload) downloadBtnFocus else starBtnFocus
                                }
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Пауза" else "Играть",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        if (!item.isLive) {
                            LiquidGlassCircleButton(
                                onClick = { seekRelative(10_000L, showTouchHud = false) },
                                size = 46.dp,
                                modifier = Modifier
                                    .focusRequester(forwardBtnFocus)
                                    .focusProperties {
                                        if (hasSeekBar) up = seekBarFocus
                                        left = playBtnFocus
                                        right = if (canDownload) downloadBtnFocus else starBtnFocus
                                    }
                            ) {
                                Icon(Icons.Rounded.FastForward, contentDescription = "+10с", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        } else if (hasNextLive) {
                            LiquidGlassCircleButton(
                                onClick = { if (!isSwitchingLive) onNextLive() },
                                size = 46.dp,
                                modifier = Modifier
                                    .focusRequester(forwardBtnFocus)
                                    .focusProperties {
                                        left = playBtnFocus
                                        right = starBtnFocus
                                    }
                            ) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = "Следующая камера", tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                    }

                    // Bottom-right: Download & Favorite buttons (as before on TV)
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canDownload) {
                            LiquidGlassCircleButton(
                                onClick = {
                                    controlsTouchTick++
                                    showDownloadDestinationDialog = true
                                },
                                size = 44.dp,
                                modifier = Modifier
                                    .focusRequester(downloadBtnFocus)
                                    .focusProperties {
                                        if (hasSeekBar) up = seekBarFocus
                                        left = if (!item.isLive || hasNextLive) forwardBtnFocus else playBtnFocus
                                        right = starBtnFocus
                                    }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Скачать",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        LiquidGlassCircleButton(
                            onClick = {
                                onToggleFavorite()
                                controlsTouchTick++
                            },
                            size = 44.dp,
                            modifier = Modifier
                                .focusRequester(starBtnFocus)
                                .focusProperties {
                                    if (hasSeekBar) up = seekBarFocus
                                    left = if (canDownload) downloadBtnFocus
                                    else if (!item.isLive || hasNextLive) forwardBtnFocus else playBtnFocus
                                }
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = "Избранное",
                                tint = if (isFavorite) AccentAmber else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
            }
        }

        // Android TV: Upward-expanding Liquid Glass quality menu cleanly ABOVE the thin pink scrub bar (matching Phone!)
        if (isTvOrWide) {
            UpwardGlassQualityMenu(
                visible = showQualityDialog,
                streams = validStreams,
                selectedIndex = selectedStreamIndex,
                isTv = true,
                onSelect = { index ->
                    resumePositionMs = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
                    selectedStreamIndex = index
                    showQualityDialog = false
                    controlsTouchTick++
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 24.dp, bottom = if (hasSeekBar) 108.dp else 78.dp)
            )
        }

        // Step 1: Choose download destination (Protected storage vs File manager directly as video file)
        if (showDownloadDestinationDialog) {
            val firstOptionFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                if (isTvOrWide) {
                    delay(60)
                    runCatching { firstOptionFocus.requestFocus() }
                }
            }
            val fmLabel = defaultFileManagerName.ifBlank { "проводник" }
            Dialog(onDismissRequest = { showDownloadDestinationDialog = false }) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceDark,
                    border = BorderStroke(1.dp, GlassRimBrush),
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = tr("Скачать видео", "Download Video"),
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr("Выберите способ сохранения", "Choose where to save"),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        // Option 1: Protected storage inside Kora
                        TvFocusableCard(
                            onClick = {
                                showDownloadDestinationDialog = false
                                pendingDownloadDestination = DownloadDestination.PRIVATE_STORAGE
                                if (validStreams.size <= 1) {
                                    onDownloadStream?.invoke(activeStream, DownloadDestination.PRIVATE_STORAGE)
                                } else {
                                    showDownloadDialog = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(firstOptionFocus),
                            containerColor = AccentCrimson.copy(alpha = 0.18f),
                            focusedBorderColor = AccentCrimson,
                            unfocusedBorderColor = Color.Transparent,
                            cornerRadius = 14.dp,
                            scaleOnFocus = false
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = AccentCrimson,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("В защищённое хранилище", "Protected Storage"),
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = tr("Приватная папка Kora, скрытая от галереи", "Private Kora folder hidden from Gallery"),
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }

                        // Option 2: Download directly as video file & open File Manager
                        TvFocusableCard(
                            onClick = {
                                showDownloadDestinationDialog = false
                                pendingDownloadDestination = DownloadDestination.FILE_MANAGER
                                if (validStreams.size <= 1) {
                                    onDownloadStream?.invoke(activeStream, DownloadDestination.FILE_MANAGER)
                                } else {
                                    showDownloadDialog = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = SurfaceVariantDark,
                            focusedBorderColor = AccentCrimson,
                            unfocusedBorderColor = Color.Transparent,
                            cornerRadius = 14.dp,
                            scaleOnFocus = false
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("Через файл-менеджер (видеофайл)", "Via File Manager (Video File)"),
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = tr("Скачать и сразу открыть $fmLabel для сохранения", "Download & open $fmLabel to save"),
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Step 2: Download quality selector dialog
        if (showDownloadDialog) {
            val qualitySubtitle = if (pendingDownloadDestination == DownloadDestination.FILE_MANAGER) {
                "Выберите качество для сохранения видеофайла через проводник"
            } else {
                "Выберите качество для сохранения в защищённое хранилище"
            }
            QualityPickerDialog(
                streams = validStreams,
                selectedIndex = selectedStreamIndex,
                title = "Качество загрузки",
                subtitle = qualitySubtitle,
                onDismiss = { showDownloadDialog = false },
                onSelect = { index ->
                    showDownloadDialog = false
                    onDownloadStream?.invoke(validStreams[index], pendingDownloadDestination)
                }
            )
        }

        // Cast / Kora TV, Google Cast (Chromecast / Android TV) & Smart TV (Samsung, LG, DLNA) dialog (phone)
        if (showCastDialog) {
            val castScope = rememberCoroutineScope()
            var discoveredKoraDevices by remember { mutableStateOf<List<KoraCastDevice>>(emptyList()) }
            var discoveredGoogleCastDevices by remember { mutableStateOf<List<GoogleCastDevice>>(emptyList()) }
            var discoveredSmartTvs by remember { mutableStateOf<List<DlnaTvDevice>>(emptyList()) }
            var scanningDevices by remember { mutableStateOf(true) }
            var sendingToKey by remember { mutableStateOf<String?>(null) }

            val sentPrefix = tr("Отправлено на", "Sent to")
            val failedPrefix = tr("Не удалось подключиться к", "Failed to connect to")
            val castingPrefix = tr("Трансляция на", "Casting to")
            val castFailedPrefix = tr("Не удалось запустить на", "Failed to cast to")

            suspend fun rescanAllTvs() {
                scanningDevices = true
                coroutineScope {
                    val koraDeferred = async { KoraLanCast.discoverDevices() }
                    val googleCastDeferred = async { GoogleCastManager.discoverCastDevices(context) }
                    val dlnaDeferred = async { DlnaCastManager.discoverSmartTvs(context) }
                    discoveredKoraDevices = koraDeferred.await()
                    discoveredGoogleCastDevices = googleCastDeferred.await()
                    discoveredSmartTvs = dlnaDeferred.await()
                }
                scanningDevices = false
            }

            LaunchedEffect(Unit) {
                rescanAllTvs()
            }

            Dialog(onDismissRequest = { showCastDialog = false }) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceDark,
                    border = BorderStroke(1.dp, GlassRimBrush),
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = tr("Трансляция на ТВ", "Cast to TV"),
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(
                                "Поддерживаются Kora TV, Google Cast (Chromecast / Android TV) и Smart TV (Samsung, LG по DLNA — без VPN на ТВ)",
                                "Supports Kora TV, Google Cast (Chromecast / Android TV) and Smart TVs (Samsung, LG via DLNA — no VPN needed on TV)"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        val hasAnyTv = (discoveredKoraDevices.isNotEmpty() && !isLocalFile) ||
                            discoveredGoogleCastDevices.isNotEmpty() ||
                            discoveredSmartTvs.isNotEmpty()

                        if (scanningDevices) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 6.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = AccentCrimson,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = tr("Поиск Kora TV, Chromecast и Smart TV...", "Searching for Kora TV, Chromecast & Smart TVs..."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        } else if (hasAnyTv) {
                            // 1. Kora TV devices (Android TV boxes)
                            if (!isLocalFile) {
                                discoveredKoraDevices.forEach { device ->
                                    val key = "kora:${device.host}"
                                    val isSending = sendingToKey == key
                                    TvFocusableCard(
                                        onClick = {
                                            if (sendingToKey != null) return@TvFocusableCard
                                            sendingToKey = key
                                            val posNow = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: currentPosMs
                                            castScope.launch {
                                                val ok = KoraLanCast.sendToDevice(
                                                    device = device,
                                                    item = item,
                                                    streams = validStreams,
                                                    positionMs = posNow,
                                                    muted = isMuteLocked
                                                )
                                                sendingToKey = null
                                                if (ok) {
                                                    exoPlayer?.pause()
                                                    isPlaying = false
                                                    showCastDialog = false
                                                    Toast.makeText(
                                                        context,
                                                        "$sentPrefix ${device.name}",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                } else {
                                                    Toast.makeText(
                                                        context,
                                                        "$failedPrefix ${device.name}",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        containerColor = AccentCrimson.copy(alpha = 0.24f),
                                        focusedBorderColor = AccentCrimson,
                                        unfocusedBorderColor = AccentCrimson.copy(alpha = 0.5f),
                                        cornerRadius = 14.dp,
                                        scaleOnFocus = false
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Cast,
                                                contentDescription = null,
                                                tint = AccentCrimson,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${device.name} (Kora TV)",
                                                    color = TextPrimary,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = if (isSending) tr("Отправка потока...", "Sending stream...") else "${device.host} • ${tr("Прямая передача", "Direct cast")}",
                                                    color = TextSecondary,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // 2. Google Cast devices (Chromecast, Mi Box, Shield, Google TV / Android TV)
                            discoveredGoogleCastDevices.forEach { castDev ->
                                val key = "gcast:${castDev.routeId}"
                                val isSending = sendingToKey == key
                                TvFocusableCard(
                                    onClick = {
                                        if (sendingToKey != null) return@TvFocusableCard
                                        sendingToKey = key
                                        val posNow = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: currentPosMs
                                        playerScope.launch {
                                            val ok = GoogleCastManager.castToDevice(
                                                context = context,
                                                device = castDev,
                                                item = item,
                                                streams = validStreams,
                                                positionMs = posNow
                                            )
                                            sendingToKey = null
                                            if (ok) {
                                                exoPlayer?.pause()
                                                isPlaying = false
                                                showCastDialog = false
                                                Toast.makeText(
                                                    context,
                                                    "$castingPrefix ${castDev.name}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "$castFailedPrefix ${castDev.name}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    containerColor = Color.White.copy(alpha = 0.11f),
                                    focusedBorderColor = AccentCrimson,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                                    cornerRadius = 14.dp,
                                    scaleOnFocus = false
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Cast,
                                            contentDescription = null,
                                            tint = AccentAmber,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = castDev.name,
                                                color = TextPrimary,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = if (isSending) tr("Подключение Google Cast...", "Connecting Google Cast...") else "${castDev.description} • Google Cast",
                                                color = TextSecondary,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            }

                            // 3. Smart TVs via DLNA / UPnP (Samsung, LG, Sony, Philips, etc. — proxied through Phone VPN!)
                            discoveredSmartTvs.forEach { tv ->
                                val key = "dlna:${tv.id}"
                                val isSending = sendingToKey == key
                                TvFocusableCard(
                                    onClick = {
                                        if (sendingToKey != null) return@TvFocusableCard
                                        sendingToKey = key
                                        val posNow = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: currentPosMs
                                        castScope.launch {
                                            val ok = DlnaCastManager.castToSmartTv(
                                                context = context,
                                                device = tv,
                                                item = item,
                                                streams = validStreams,
                                                positionMs = posNow
                                            )
                                            sendingToKey = null
                                            if (ok) {
                                                exoPlayer?.pause()
                                                isPlaying = false
                                                showCastDialog = false
                                                Toast.makeText(
                                                    context,
                                                    "$castingPrefix ${tv.name}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "$castFailedPrefix ${tv.name}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    containerColor = Color.White.copy(alpha = 0.09f),
                                    focusedBorderColor = AccentCrimson,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
                                    cornerRadius = 14.dp,
                                    scaleOnFocus = false
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Cast,
                                            contentDescription = null,
                                            tint = TextPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tv.name,
                                                color = TextPrimary,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            val subtitle = if (isSending) {
                                                tr("Запуск трансляции...", "Starting stream...")
                                            } else {
                                                val brand = tv.manufacturer.ifBlank { "Smart TV" }
                                                "${tv.host} • $brand (DLNA)"
                                            }
                                            Text(
                                                text = subtitle,
                                                color = TextSecondary,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            TvFocusableCard(
                                onClick = {
                                    castScope.launch { rescanAllTvs() }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = Color.White.copy(alpha = 0.05f),
                                focusedBorderColor = AccentCrimson,
                                cornerRadius = 12.dp,
                                scaleOnFocus = false
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    Text(
                                        text = tr("ТВ не найдены в Wi-Fi — повторить поиск", "No TVs found on Wi-Fi — tap to rescan"),
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(
                                        text = tr("Включите телевизор или откройте Kora на приставке", "Turn on your Smart TV or open Kora on your TV box"),
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }

                        TvFocusableCard(
                            onClick = {
                                showCastDialog = false
                                CastHelper.openSystemCastSettings(context, onSuppressNextAutoLock)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = SurfaceVariantDark,
                            focusedBorderColor = AccentCrimson,
                            cornerRadius = 12.dp,
                            scaleOnFocus = false
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                Text(
                                    tr("Трансляция экрана (Smart View / Cast)", "Screen Mirroring (Smart View / Cast)"),
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    tr("Системный выбор ТВ (Miracast / Smart View)", "System TV picker (Miracast / Smart View)"),
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        TvFocusableCard(
                            onClick = {
                                exoPlayer?.pause()
                                isPlaying = false
                                showCastDialog = false
                                playerScope.launch {
                                    CastHelper.castStreamUrl(context, item, activeStream, onSuppressNextAutoLock)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = SurfaceVariantDark,
                            focusedBorderColor = AccentCrimson,
                            cornerRadius = 12.dp,
                            scaleOnFocus = false
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                Text(
                                    tr("Отправить поток в другое приложение", "Send Stream to Another App"),
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    tr("VLC, Web Video Caster, BubbleUPnP, DLNA и др.", "VLC, Web Video Caster, BubbleUPnP, DLNA, etc."),
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Upward-expanding Liquid Glass quality menu anchored directly above the bottom-left gear button
 * (works identically on Phone and Android TV with full D-Pad focus support).
 */
@Composable
private fun UpwardGlassQualityMenu(
    visible: Boolean,
    streams: List<StreamOption>,
    selectedIndex: Int,
    isTv: Boolean,
    expandDownward: Boolean = false,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible && isTv) {
            delay(60)
            runCatching { selectedFocus.requestFocus() }
        }
    }

    val anchorEdge = if (expandDownward) Alignment.Top else Alignment.Bottom
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(expandFrom = anchorEdge),
        exit = fadeOut() + shrinkVertically(shrinkTowards = anchorEdge),
        modifier = modifier
    ) {
        val menuShape = RoundedCornerShape(16.dp)
        Column(
            modifier = Modifier
                .width(if (isTv) 184.dp else 108.dp)
                .heightIn(max = if (isTv) 300.dp else 220.dp)
                .clip(menuShape)
                .background(if (isTv) SurfaceDark.copy(alpha = 0.92f) else GlassOverlayBg)
                .background(GlassSheenBrush)
                .border(BorderStroke(1.dp, GlassRimBrush), menuShape)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            streams.forEachIndexed { idx, opt ->
                val isSel = idx == selectedIndex
                val label = if (isTv) {
                    opt.quality.trim().ifBlank { if (opt.isHls) "Auto (HLS)" else "HD (MP4)" }
                } else {
                    opt.quality
                        .replace(" (MP4)", "", ignoreCase = true)
                        .replace(" (HLS)", " HLS", ignoreCase = true)
                        .trim()
                        .ifBlank { if (opt.isHls) "Auto" else "HD" }
                }
                val itemMod = if (isTv && (idx == selectedIndex || (selectedIndex !in streams.indices && idx == 0))) {
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(selectedFocus)
                } else {
                    Modifier.fillMaxWidth()
                }
                // Truly borderless clean rows (ZERO inner rectangles when unfocused!)
                val rowInteraction = remember { MutableInteractionSource() }
                val rowFocused by rowInteraction.collectIsFocusedAsState()
                val rowShape = RoundedCornerShape(10.dp)
                val rowBg = when {
                    rowFocused -> AccentCrimson.copy(alpha = 0.45f)
                    isSel -> AccentCrimson.copy(alpha = 0.28f)
                    else -> Color.Transparent
                }
                Row(
                    modifier = itemMod
                        .clip(rowShape)
                        .background(rowBg)
                        .let { m ->
                            if (rowFocused) m.border(BorderStroke(1.5.dp, Color.White), rowShape) else m
                        }
                        .focusable(interactionSource = rowInteraction)
                        .clickable(
                            interactionSource = rowInteraction,
                            indication = null,
                            onClick = { onSelect(idx) }
                        )
                        .padding(horizontal = if (isTv) 12.dp else 10.dp, vertical = if (isTv) 9.dp else 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        color = if (isSel || rowFocused) Color.White else Color.White.copy(alpha = 0.86f),
                        fontSize = if (isTv) 14.sp else 12.sp,
                        fontWeight = if (isSel || rowFocused) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSel) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = if (rowFocused) Color.White else AccentCrimson,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Sleek thin pink/crimson scrub bar with a small round dot thumb (no thick Material3 vertical bar).
 */
@Composable
private fun ThinPinkSeekBar(
    progress: Float,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    isFocused: Boolean = false
) {
    var barWidthPx by remember { mutableIntStateOf(1) }
    val clamped = progress.coerceIn(0f, 1f)
    val trackHeight = if (isFocused) 4.dp else 3.dp
    val dotSizeDp = if (isFocused) 15.dp else 12.dp

    Box(
        modifier = modifier
            .height(26.dp)
            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeekFraction((offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onSeekFraction((change.position.x / barWidthPx.toFloat()).coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Inactive thin track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = if (isFocused) 0.36f else 0.28f))
        )
        // Active thin pink/crimson track
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(trackHeight)
                .clip(RoundedCornerShape(2.dp))
                .background(AccentCrimson)
        )
        // Small round pink dot thumb (subtle white ring when focused on TV, zero outer box!)
        androidx.compose.foundation.Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val radius = dotSizeDp.toPx() / 2f
            val centerX = (clamped * size.width).coerceIn(radius, (size.width - radius).coerceAtLeast(radius))
            drawCircle(
                color = AccentCrimson,
                radius = radius,
                center = androidx.compose.ui.geometry.Offset(centerX, size.height / 2f)
            )
            drawCircle(
                color = Color.White.copy(alpha = if (isFocused) 0.95f else 0.6f),
                radius = radius,
                center = androidx.compose.ui.geometry.Offset(centerX, size.height / 2f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = (if (isFocused) 1.8.dp else 1.dp).toPx())
            )
        }
    }
}

/**
 * iPhone / iOS Liquid Glass circular translucent button with specular glass rim
 * + crisp high-contrast white focus ring on Android TV D-Pad.
 */
@Composable
private fun LiquidGlassCircleButton(
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val fillBrush = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (emphasized) 0.28f else 0.18f),
            Color.White.copy(alpha = if (emphasized) 0.12f else 0.08f)
        )
    )
    val rimBrush = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (emphasized) 0.65f else 0.45f),
            Color.White.copy(alpha = 0.12f)
        )
    )
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (isFocused) AccentCrimson.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.24f))
            .background(fillBrush)
            .border(
                if (isFocused) BorderStroke(2.dp, Color.White) else BorderStroke(1.dp, rimBrush),
                CircleShape
            )
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * iPhone / iOS Liquid Glass translucent capsule pill with TV D-Pad focus highlight when clickable.
 */
@Composable
private fun LiquidGlassPill(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val fillBrush = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.18f),
            Color.White.copy(alpha = 0.08f)
        )
    )
    val rimBrush = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.48f),
            Color.White.copy(alpha = 0.12f)
        )
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (isFocused) AccentCrimson.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.26f))
            .background(fillBrush)
            .border(
                if (isFocused) BorderStroke(2.dp, Color.White) else BorderStroke(1.dp, rimBrush),
                shape
            )
            .let { m ->
                if (onClick != null) {
                    m.focusable(interactionSource = interaction)
                        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else m
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * High-contrast TV-focused player button: unmistakable white border, bright background shift,
 * and scale bounce when focused with a remote control.
 */
@Composable
private fun PlayerActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.12f else 1f,
        label = "playerBtnScale"
    )

    val bgColor = when {
        isPrimary && isFocused -> AccentCrimson
        isPrimary -> AccentCrimson.copy(alpha = 0.85f)
        isFocused -> AccentCrimson.copy(alpha = 0.9f)
        else -> SurfaceDark.copy(alpha = 0.82f)
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .scale(scale)
            .focusable(interactionSource = interactionSource),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(
            width = if (isFocused) 3.dp else 1.dp,
            color = if (isFocused) Color.White else Color.White.copy(alpha = 0.16f)
        ),
        shadowElevation = if (isFocused) 14.dp else 2.dp,
        interactionSource = interactionSource
    ) {
        Box(
            modifier = Modifier.padding(
                horizontal = if (isPrimary) 24.dp else 13.dp,
                vertical = if (isPrimary) 12.dp else 10.dp
            ),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

@Composable
private fun QualityPickerDialog(
    streams: List<StreamOption>,
    selectedIndex: Int,
    title: String = "Выбор качества",
    subtitle: String = "По умолчанию выбирается 1080p, если доступно",
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceDark,
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 340.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(2.dp))

                androidx.compose.foundation.lazy.LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    items(streams.size) { index ->
                        val option = streams[index]
                        val isSelected = index == selectedIndex
                        val label = option.quality.trim().ifBlank {
                            if (option.isHls) "Auto (HLS)" else "HD (MP4)"
                        }
                        val mod = if (index == selectedIndex || (selectedIndex !in streams.indices && index == 0)) {
                            Modifier
                                .fillMaxWidth()
                                .focusRequester(firstFocus)
                        } else {
                            Modifier.fillMaxWidth()
                        }
                        TvFocusableCard(
                            onClick = { onSelect(index) },
                            modifier = mod,
                            containerColor = if (isSelected) AccentCrimson.copy(alpha = 0.24f) else SurfaceVariantDark,
                            focusedBorderColor = AccentCrimson,
                            cornerRadius = 12.dp,
                            scaleOnFocus = false
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Выбрано",
                                        tint = AccentCrimson,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VlcMeterHud(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    percent: Int,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(22.dp)
    val fillBrush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.08f))
    )
    val rimBrush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.12f))
    )
    Column(
        modifier = modifier
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.28f))
            .background(fillBrush)
            .border(BorderStroke(1.dp, rimBrush), shape)
            .padding(horizontal = 22.dp, vertical = 16.dp)
            .width(170.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(6.dp))
        Text("$label: $percent%", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            color = AccentCrimson,
            trackColor = Color.White.copy(alpha = 0.25f),
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
        )
    }
}

@Composable
private fun VlcSeekHud(
    text: String,
    forward: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    val fillBrush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.08f))
    )
    val rimBrush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.52f), Color.White.copy(alpha = 0.12f))
    )
    Row(
        modifier = modifier
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.26f))
            .background(fillBrush)
            .border(BorderStroke(1.dp, rimBrush), shape)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (forward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
            contentDescription = null,
            tint = AccentCrimson,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebLiveEmbedPlayer(
    pageUrl: String,
    onWebViewReady: (WebView) -> Unit,
    onLoadingStateChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val desktopUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    var loadedUrl by remember { mutableStateOf("") }
    var webViewHolder by remember { mutableStateOf<WebView?>(null) }

    val isolateVideoJs = remember {
        """
        (function() {
            try {
                // 1. Auto-click 18+ age verification & consent buttons (EN & RU)
                var selectors = [
                    '[data-testid="age-verification-confirm"]',
                    'button.visitors-agreement-accept',
                    'button.btn-visitors-agreement-accept',
                    '.age-verification button',
                    'button[class*="accept"]',
                    'button[class*="confirm"]'
                ];
                for (var s = 0; s < selectors.length; s++) {
                    var el = document.querySelector(selectors[s]);
                    if (el && el.offsetParent !== null) { el.click(); }
                }
                var btns = document.querySelectorAll('button, a');
                for (var i = 0; i < btns.length; i++) {
                    var t = (btns[i].innerText || '').trim().toLowerCase();
                    if (t.indexOf('18') !== -1 && (
                        t.indexOf('enter') !== -1 || t.indexOf('older') !== -1 ||
                        t.indexOf('agree') !== -1 || t.indexOf('continue') !== -1 ||
                        t.indexOf('войти') !== -1 || t.indexOf('мне есть') !== -1 ||
                        t.indexOf('продолжить') !== -1
                    )) {
                        btns[i].click();
                    }
                }

                // 2. Isolate the active <video> fullscreen with CSS visibility so site UI/chat/banners disappear
                if (!document.getElementById('vx-clean-style')) {
                    var st = document.createElement('style');
                    st.id = 'vx-clean-style';
                    st.textContent = 'html, body { background: #000 !important; overflow: hidden !important; margin: 0 !important; padding: 0 !important; } ' +
                        'body * { visibility: hidden !important; } ' +
                        'video { visibility: visible !important; position: fixed !important; top: 0 !important; left: 0 !important; ' +
                        'width: 100vw !important; height: 100vh !important; max-width: 100vw !important; max-height: 100vh !important; ' +
                        'object-fit: contain !important; background: #000 !important; z-index: 2147483647 !important; pointer-events: none !important; }';
                    (document.head || document.documentElement).appendChild(st);
                }

                // 3. Unmute and start playback on the largest <video> element
                var vids = document.querySelectorAll('video');
                var active = null;
                for (var j = 0; j < vids.length; j++) {
                    if (vids[j].readyState >= 1 || vids[j].src || vids[j].currentSrc) {
                        active = vids[j];
                        break;
                    }
                }
                if (active) {
                    active.muted = false;
                    active.volume = 1.0;
                    if (active.paused) {
                        active.play().catch(function(){});
                    }
                    return active.readyState >= 2 ? 'PLAYING' : 'LOADING';
                }
                return 'NO_VIDEO';
            } catch (e) {
                return 'ERR';
            }
        })();
        """.trimIndent()
    }

    LaunchedEffect(pageUrl, webViewHolder) {
        val wv = webViewHolder ?: return@LaunchedEffect
        if (loadedUrl != pageUrl) {
            loadedUrl = pageUrl
            onLoadingStateChanged(true)
            wv.loadUrl(pageUrl)
        }
        // Poll & keep video isolated + playing cleanly
        while (true) {
            delay(750)
            wv.evaluateJavascript(isolateVideoJs) { result ->
                if (result?.contains("PLAYING") == true) {
                    onLoadingStateChanged(false)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewHolder?.stopLoading()
            webViewHolder?.destroy()
            webViewHolder = null
        }
    }

    AndroidView(
        factory = { ctx ->
            CookieManager.getInstance().setAcceptCookie(true)
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                isFocusable = false
                isFocusableInTouchMode = false
                keepScreenOn = true
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    userAgentString = desktopUa
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        view?.evaluateJavascript(isolateVideoJs, null)
                    }
                }
                webViewHolder = this
                onWebViewReady(this)
            }
        },
        modifier = modifier
    )
}
