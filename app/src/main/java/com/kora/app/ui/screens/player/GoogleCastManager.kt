package com.kora.app.ui.screens.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.common.images.WebImage
import com.kora.app.data.provider.BuiltInSources
import com.kora.app.data.provider.ProviderRegistry
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.StreamOption
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class GoogleCastDevice(
    val routeId: String,
    val name: String,
    val description: String
)

/**
 * Direct Google Cast (Chromecast / Android TV / Google TV) discovery & media controller.
 * Streams video through LocalStreamProxy + CastProxyService so Chromecast needs NO VPN
 * and works with protected Referer/Origin streams and live cams.
 * Gracefully no-ops on AOSP devices without Google Play Services.
 */
object GoogleCastManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var seekJob: Job? = null

    @Volatile
    private var appContext: Context? = null

    private val _activeDevice = MutableStateFlow<GoogleCastDevice?>(null)
    val activeDevice: StateFlow<GoogleCastDevice?> = _activeDevice.asStateFlow()

    private val _activeItemId = MutableStateFlow<String?>(null)
    val activeItemId: StateFlow<String?> = _activeItemId.asStateFlow()

    private val selector: MediaRouteSelector by lazy {
        MediaRouteSelector.Builder()
            .addControlCategory(
                CastMediaControlIntent.categoryForCast(
                    CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
                )
            )
            .build()
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun disconnectSession() {
        _activeDevice.value = null
        _activeItemId.value = null
    }

    private fun getCastContext(context: Context): CastContext? {
        return runCatching {
            @Suppress("DEPRECATION")
            CastContext.getSharedInstance(context.applicationContext)
        }.onFailure {
            Log.d("KoraGoogleCast", "Google Cast unavailable on this device: ${it.message}")
        }.getOrNull()
    }

    suspend fun discoverCastDevices(
        context: Context,
        scanMs: Long = 1800L
    ): List<GoogleCastDevice> = withContext(Dispatchers.Main.immediate) {
        init(context)
        if (getCastContext(context) == null) return@withContext emptyList()

        val router = runCatching { MediaRouter.getInstance(context.applicationContext) }.getOrNull()
            ?: return@withContext emptyList()

        val found = LinkedHashMap<String, GoogleCastDevice>()
        fun collectRoutes() {
            router.routes.forEach { route ->
                if (!route.isDefault && route.isEnabled && route.matchesSelector(selector)) {
                    found[route.id] = GoogleCastDevice(
                        routeId = route.id,
                        name = route.name.ifBlank { "Chromecast" },
                        description = route.description?.takeIf { it.isNotBlank() } ?: "Google Cast"
                    )
                }
            }
        }

        val cb = object : MediaRouter.Callback() {
            override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = collectRoutes()
            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = collectRoutes()
        }

        collectRoutes()
        runCatching {
            router.addCallback(selector, cb, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        }
        try {
            delay(scanMs)
            collectRoutes()
        } finally {
            runCatching { router.removeCallback(cb) }
        }
        found.values.toList()
    }

    suspend fun castToDevice(
        context: Context,
        device: GoogleCastDevice,
        item: MediaItem,
        streams: List<StreamOption>,
        positionMs: Long = 0L
    ): Boolean {
        init(context)
        val castContext = withContext(Dispatchers.Main.immediate) { getCastContext(context) } ?: return false

        // 1. Prepare LocalStreamProxy URL on IO (with fresh token for live cams + VPN tunneling!)
        val proxyInfo = withContext(Dispatchers.IO) {
            val localIp = DlnaCastManager.getLocalWifiIp(context) ?: return@withContext null
            val effectiveStreams = if (item.isLive && item.pageUrl.startsWith("http")) {
                val src = BuiltInSources.all.firstOrNull { it.id == item.sourceId }
                val fresh = if (src != null) {
                    runCatching { ProviderRegistry.getProvider(context, src).resolveStreams(item) }.getOrNull()
                } else null
                if (!fresh.isNullOrEmpty()) fresh else streams
            } else {
                streams
            }

            // Chromecast Default Media Receiver natively plays both MP4 and HLS (.m3u8) with full seeking!
            val chosen = effectiveStreams.firstOrNull { !it.isHls && !it.isWebEmbed && !it.url.contains(".m3u8", true) }
                ?: effectiveStreams.firstOrNull { !it.isWebEmbed }
                ?: return@withContext null

            LocalStreamProxy.registerStream(
                stream = chosen,
                localWifiIp = localIp,
                preferNativeHls = true,
                context = context,
                item = item
            )
        } ?: return false

        // 2. Connect (or reuse) CastSession on Main thread
        return withContext(Dispatchers.Main.immediate) {
            val sessionManager = castContext.sessionManager
            val router = MediaRouter.getInstance(context.applicationContext)
            val targetRoute = router.routes.firstOrNull { it.id == device.routeId }

            var session: CastSession? = sessionManager.currentCastSession
            val alreadySameRoute = session != null &&
                session.isConnected &&
                (targetRoute == null || router.selectedRoute.id == targetRoute.id)

            if (!alreadySameRoute) {
                if (targetRoute == null) {
                    Log.w("KoraGoogleCast", "Route ${device.name} no longer available")
                    return@withContext false
                }
                val sessionReady = CompletableDeferred<CastSession?>()
                val listener = object : SessionManagerListener<CastSession> {
                    override fun onSessionStarting(s: CastSession) {}
                    override fun onSessionStarted(s: CastSession, sessionId: String) {
                        if (!sessionReady.isCompleted) sessionReady.complete(s)
                    }
                    override fun onSessionStartFailed(s: CastSession, error: Int) {
                        Log.w("KoraGoogleCast", "Session start failed: code=$error")
                        if (!sessionReady.isCompleted) sessionReady.complete(null)
                    }
                    override fun onSessionEnding(s: CastSession) {}
                    override fun onSessionEnded(s: CastSession, error: Int) {}
                    override fun onSessionResuming(s: CastSession, sessionId: String) {}
                    override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) {
                        if (!sessionReady.isCompleted) sessionReady.complete(s)
                    }
                    override fun onSessionResumeFailed(s: CastSession, error: Int) {
                        if (!sessionReady.isCompleted) sessionReady.complete(null)
                    }
                    override fun onSessionSuspended(s: CastSession, reason: Int) {}
                }

                sessionManager.addSessionManagerListener(listener, CastSession::class.java)
                try {
                    router.selectRoute(targetRoute)
                    session = withTimeoutOrNull(12_000L) { sessionReady.await() }
                } finally {
                    sessionManager.removeSessionManagerListener(listener, CastSession::class.java)
                }
            }

            val activeSession = session ?: return@withContext false
            val remoteClient = activeSession.remoteMediaClient ?: return@withContext false

            val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
                putString(MediaMetadata.KEY_TITLE, item.title.ifBlank { "Kora Video" })
                if (item.thumbnailUrl.startsWith("http")) {
                    addImage(WebImage(Uri.parse(item.thumbnailUrl)))
                }
            }

            val mediaInfo = MediaInfo.Builder(proxyInfo.proxyUrl)
                .setStreamType(if (item.isLive) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
                .setContentType(proxyInfo.mimeType)
                .setMetadata(metadata)
                .build()

            val loadRequest = MediaLoadRequestData.Builder()
                .setMediaInfo(mediaInfo)
                .setAutoplay(true)
                .setCurrentTime(if (item.isLive) 0L else positionMs.coerceAtLeast(0L))
                .build()

            Log.d("KoraGoogleCast", "Loading '${item.title}' (${proxyInfo.mimeType}) via ${proxyInfo.proxyUrl} -> ${device.name}")
            remoteClient.load(loadRequest)

            KoraLanCast.disconnectSession()
            DlnaCastManager.disconnectSession()
            _activeDevice.value = device
            _activeItemId.value = item.id
            true
        }
    }

    fun sendSeekAsync(positionMs: Long) {
        if (_activeDevice.value == null) return
        val ctx = appContext ?: return
        seekJob?.cancel()
        seekJob = scope.launch {
            delay(220)
            val remote = getCastContext(ctx)?.sessionManager?.currentCastSession?.remoteMediaClient ?: return@launch
            val opts = MediaSeekOptions.Builder()
                .setPosition(positionMs.coerceAtLeast(0L))
                .build()
            remote.seek(opts)
        }
    }

    fun sendPlaybackStateAsync(playing: Boolean) {
        if (_activeDevice.value == null) return
        val ctx = appContext ?: return
        scope.launch {
            val remote = getCastContext(ctx)?.sessionManager?.currentCastSession?.remoteMediaClient ?: return@launch
            if (playing) remote.play() else remote.pause()
        }
    }
}
