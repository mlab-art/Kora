package com.kora.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.kora.app.core.i18n.LocalAppLanguage
import com.kora.app.core.i18n.trSync
import com.kora.app.core.theme.AccentCrimson
import com.kora.app.core.theme.BackgroundDark
import com.kora.app.core.theme.GlassSubtleBorder
import com.kora.app.core.theme.SurfaceDark
import com.kora.app.core.theme.SurfaceVariantDark
import com.kora.app.core.theme.TextPrimary
import com.kora.app.core.theme.TextSecondary
import com.kora.app.core.ui.KoraBrandBadge
import com.kora.app.core.ui.LocalInterfaceMode
import com.kora.app.core.ui.SourceFaviconPreloader
import com.kora.app.core.ui.TvFocusableCard
import com.kora.app.core.ui.rememberIsAndroidTv
import com.kora.app.core.ui.rememberIsTvOrWide
import android.os.Build
import android.widget.Toast
import com.kora.app.data.downloads.DownloadDestination
import com.kora.app.data.downloads.FileManagerHelper
import com.kora.app.data.downloads.VideoDownloadManager
import com.kora.app.data.provider.BuiltInSources
import com.kora.app.data.provider.ProviderRegistry
import com.kora.app.data.settings.AppSettings
import com.kora.app.data.settings.SettingsRepository
import com.kora.app.domain.model.ContentOrientation
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SortOrder
import com.kora.app.domain.model.SourceType
import com.kora.app.domain.model.StreamOption
import com.kora.app.ui.screens.catalog.SourceCatalogScreen
import com.kora.app.ui.screens.downloads.DownloadsScreen
import com.kora.app.ui.screens.favorites.FavoritesScreen
import com.kora.app.ui.screens.player.DlnaCastManager
import com.kora.app.ui.screens.player.GoogleCastManager
import com.kora.app.ui.screens.player.KoraLanCast
import com.kora.app.ui.screens.player.VideoPlayerScreen
import com.kora.app.ui.screens.settings.SettingsScreen
import com.kora.app.ui.screens.sources.SourcesHubScreen
import kotlinx.coroutines.launch
import java.util.UUID

private data class ActivePlayback(
    val item: MediaItem,
    val streams: List<StreamOption>,
    val playlist: List<MediaItem> = emptyList(),
    val currentIndex: Int = -1,
    val loadedPages: Int = 1,
    val initialPositionMs: Long = 0L,
    val castRevision: Long = 0L
)

private data class PrefetchedLiveEntry(
    val streams: List<StreamOption>,
    val fetchedAtMs: Long
)

private const val LIVE_PREFETCH_TTL_MS = 30_000L

@Composable
fun KoraRoot(
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    biometricAvailable: Boolean,
    onLockNow: () -> Unit,
    onSuppressNextAutoLock: () -> Unit = {}
) {
    CompositionLocalProvider(LocalInterfaceMode provides settings.interfaceMode) {
        KoraRootContent(
            settings = settings,
            settingsRepository = settingsRepository,
            biometricAvailable = biometricAvailable,
            onLockNow = onLockNow,
            onSuppressNextAutoLock = onSuppressNextAutoLock
        )
    }
}

@Composable
private fun KoraRootContent(
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    biometricAvailable: Boolean,
    onLockNow: () -> Unit,
    onSuppressNextAutoLock: () -> Unit = {}
) {
    val context = LocalContext.current
    val isAndroidTv = rememberIsAndroidTv()
    val isTvOrWide = rememberIsTvOrWide()
    var currentDestination by remember { mutableStateOf(KoraDestination.SOURCES) }
    var activeSource by remember { mutableStateOf<MediaSource?>(null) }
    var lastOpenedSourceId by remember { mutableStateOf<String?>(null) }
    var activePlayback by remember { mutableStateOf<ActivePlayback?>(null) }
    var pendingCastPayload by remember { mutableStateOf<com.kora.app.ui.screens.player.KoraCastPayload?>(null) }
    var sessionApprovedCastIp by remember { mutableStateOf<String?>(null) }
    var isSwitchingLive by remember { mutableStateOf(false) }
    var sessionMuted by remember { mutableStateOf(false) }
    val isMuteLocked = if (settings.rememberMuteState) settings.muteLocked else sessionMuted
    val prefetchedLiveStreams = remember { mutableMapOf<String, PrefetchedLiveEntry>() }

    val snackbarHostState = remember { SnackbarHostState() }
    val sourcesGridState = rememberLazyGridState()
    val firstSourceFocus = remember { FocusRequester() }
    val sourcesNavFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val allSources = remember(settings.customSources) { BuiltInSources.all + settings.customSources }

    fun updateMute(muted: Boolean) {
        sessionMuted = muted
        if (settings.rememberMuteState) {
            scope.launch { settingsRepository.setMuteLocked(muted) }
        }
    }

    // Initialize KoraLanCast persistence + Wi-Fi LAN socket routing on all devices.
    // SECURITY: Only open the LAN Cast receiver socket on actual Android TV (or explicit TV mode)
    // AND when enabled in Settings — never on a rotated phone or tablet in AUTO mode.
    val latestSettings by androidx.compose.runtime.rememberUpdatedState(settings)
    val latestSessionApprovedIp by androidx.compose.runtime.rememberUpdatedState(sessionApprovedCastIp)
    val lanCastReceiverActive = isAndroidTv && settings.lanCastReceiverEnabled

    fun startIncomingCastPlayback(payload: com.kora.app.ui.screens.player.KoraCastPayload) {
        updateMute(payload.muted)
        activePlayback = ActivePlayback(
            item = payload.item,
            streams = payload.streams,
            initialPositionMs = payload.positionMs,
            castRevision = System.currentTimeMillis()
        )
    }

    DisposableEffect(lanCastReceiverActive) {
        KoraLanCast.init(context)
        DlnaCastManager.init(context)
        GoogleCastManager.init(context)
        if (lanCastReceiverActive) {
            KoraLanCast.startReceiver(
                deviceName = Build.MODEL.ifBlank { "Kora TV" },
                isSenderAuthorized = { senderIp ->
                    val s = latestSettings
                    !s.lanCastRequireApproval ||
                        (senderIp.isNotBlank() && (senderIp in s.trustedCastSenders || senderIp == latestSessionApprovedIp))
                }
            ) { payload ->
                val s = latestSettings
                val ip = payload.senderIp
                val allowed = !s.lanCastRequireApproval ||
                    (ip.isNotBlank() && (ip in s.trustedCastSenders || ip == latestSessionApprovedIp))
                if (allowed) {
                    startIncomingCastPlayback(payload)
                } else {
                    pendingCastPayload = payload
                }
            }
        }
        onDispose {
            if (lanCastReceiverActive) {
                KoraLanCast.stopReceiver()
            }
        }
    }

    pendingCastPayload?.let { incoming ->
        val currentLang = LocalAppLanguage.current
        IncomingCastApprovalDialog(
            senderName = incoming.senderName.ifBlank { "Kora Phone" },
            senderIp = incoming.senderIp,
            videoTitle = incoming.item.title,
            lang = currentLang,
            onAllowAndRemember = {
                val ip = incoming.senderIp
                sessionApprovedCastIp = ip
                if (ip.isNotBlank()) {
                    scope.launch { settingsRepository.addTrustedCastSender(ip) }
                }
                pendingCastPayload = null
                startIncomingCastPlayback(incoming)
            },
            onAllowOnce = {
                sessionApprovedCastIp = incoming.senderIp
                pendingCastPayload = null
                startIncomingCastPlayback(incoming)
            },
            onDeny = {
                pendingCastPayload = null
            }
        )
    }

    // Immediately focus "Источники" on TV startup so 1 press Right jumps straight to PornHub
    LaunchedEffect(isTvOrWide, activeSource) {
        if (isTvOrWide && activeSource == null && lastOpenedSourceId == null && currentDestination == KoraDestination.SOURCES) {
            kotlinx.coroutines.delay(60)
            runCatching { sourcesNavFocus.requestFocus() }
        }
    }

    // Background prefetch for Next & Previous live cams (with 30s TTL to avoid expired tokens!)
    LaunchedEffect(activePlayback?.item?.id, activePlayback?.currentIndex) {
        val pb = activePlayback ?: return@LaunchedEffect
        if (!pb.item.isLive || pb.playlist.isEmpty()) return@LaunchedEffect
        val now = System.currentTimeMillis()
        val neighbors = listOf(pb.currentIndex + 1, pb.currentIndex - 1)
            .filter { it in pb.playlist.indices }
            .map { pb.playlist[it] }

        neighbors.forEach { neighbor ->
            val existing = prefetchedLiveStreams[neighbor.id]
            val isFresh = existing != null && (now - existing.fetchedAtMs) < LIVE_PREFETCH_TTL_MS
            if (!isFresh) {
                launch {
                    val src = activeSource ?: allSources.firstOrNull { it.id == neighbor.sourceId } ?: return@launch
                    val provider = ProviderRegistry.getProvider(context, src)
                    runCatching { provider.resolveStreams(neighbor) }
                        .onSuccess { streams ->
                            if (streams.isNotEmpty()) {
                                prefetchedLiveStreams[neighbor.id] = PrefetchedLiveEntry(
                                    streams = streams,
                                    fetchedAtMs = System.currentTimeMillis()
                                )
                            }
                        }
                }
            }
        }
    }

    fun switchLiveCam(playback: ActivePlayback, delta: Int, forceRefresh: Boolean = false) {
        if (isSwitchingLive) return
        val nextIdx = playback.currentIndex + delta
        if (nextIdx < 0) return

        // If user swiped past the last loaded live cam, automatically load the next page of cameras!
        if (nextIdx >= playback.playlist.size) {
            if (!playback.item.isLive || delta <= 0) return
            val src = activeSource ?: allSources.firstOrNull { it.id == playback.item.sourceId } ?: return
            val provider = ProviderRegistry.getProvider(context, src)
            val nextPage = (playback.loadedPages.coerceAtLeast(1)) + 1

            isSwitchingLive = true
            scope.launch {
                val moreItems = runCatching {
                    provider.getItems(
                        category = null,
                        sort = SortOrder.DEFAULT,
                        orientation = ContentOrientation.STRAIGHT,
                        page = nextPage
                    )
                }.getOrDefault(emptyList())

                val existingIds = playback.playlist.map { it.id }.toSet()
                val freshItems = moreItems.filter { it.id !in existingIds }
                if (freshItems.isEmpty()) {
                    isSwitchingLive = false
                    snackbarHostState.showSnackbar("Больше камер нет")
                    return@launch
                }

                val extendedPlaylist = playback.playlist + freshItems
                val targetItem = freshItems.first()
                val targetIdx = playback.playlist.size
                runCatching { provider.resolveStreams(targetItem) }
                    .onSuccess { streams ->
                        isSwitchingLive = false
                        if (streams.isNotEmpty()) {
                            prefetchedLiveStreams[targetItem.id] = PrefetchedLiveEntry(
                                streams = streams,
                                fetchedAtMs = System.currentTimeMillis()
                            )
                            activePlayback = ActivePlayback(
                                item = targetItem,
                                streams = streams,
                                playlist = extendedPlaylist,
                                currentIndex = targetIdx,
                                loadedPages = nextPage
                            )
                        } else {
                            snackbarHostState.showSnackbar("Камера «${targetItem.title}» недоступна")
                        }
                    }
                    .onFailure {
                        isSwitchingLive = false
                    }
            }
            return
        }

        val nextItem = playback.playlist[nextIdx]

        // Instant switch only if prefetched stream is fresh (< 30s) and not forced to refresh
        val cached = prefetchedLiveStreams[nextItem.id]
        val isFresh = !forceRefresh && cached != null &&
            (System.currentTimeMillis() - cached.fetchedAtMs) < LIVE_PREFETCH_TTL_MS
        if (isFresh && cached.streams.isNotEmpty()) {
            activePlayback = ActivePlayback(
                item = nextItem,
                streams = cached.streams,
                playlist = playback.playlist,
                currentIndex = nextIdx,
                loadedPages = playback.loadedPages
            )
            return
        }

        val src = activeSource ?: allSources.firstOrNull { it.id == nextItem.sourceId } ?: return
        val provider = ProviderRegistry.getProvider(context, src)

        isSwitchingLive = true
        scope.launch {
            runCatching { provider.resolveStreams(nextItem) }
                .onSuccess { streams ->
                    isSwitchingLive = false
                    if (streams.isNotEmpty()) {
                        prefetchedLiveStreams[nextItem.id] = PrefetchedLiveEntry(
                            streams = streams,
                            fetchedAtMs = System.currentTimeMillis()
                        )
                        activePlayback = ActivePlayback(
                            item = nextItem,
                            streams = streams,
                            playlist = playback.playlist,
                            currentIndex = nextIdx,
                            loadedPages = playback.loadedPages
                        )
                    } else {
                        snackbarHostState.showSnackbar("Камера «${nextItem.title}» недоступна")
                    }
                }
                .onFailure {
                    isSwitchingLive = false
                }
        }
    }

    fun refreshCurrentLiveStream(playback: ActivePlayback) {
        if (isSwitchingLive || !playback.item.pageUrl.startsWith("http")) return
        prefetchedLiveStreams.remove(playback.item.id)
        val src = allSources.firstOrNull { it.id == playback.item.sourceId } ?: activeSource ?: return
        val provider = ProviderRegistry.getProvider(context, src)
        isSwitchingLive = true
        scope.launch {
            runCatching { provider.resolveStreams(playback.item) }
                .onSuccess { freshStreams ->
                    isSwitchingLive = false
                    if (freshStreams.isNotEmpty()) {
                        activePlayback = playback.copy(streams = freshStreams)
                    }
                }
                .onFailure {
                    isSwitchingLive = false
                }
        }
    }

    // Pressing Back in Favorites / Downloads / Settings returns to Sources instead of closing the app
    BackHandler(
        enabled = activeSource == null &&
            activePlayback == null &&
            currentDestination != KoraDestination.SOURCES
    ) {
        currentDestination = KoraDestination.SOURCES
    }

    val onLaunchPlayback: (MediaItem, List<StreamOption>, List<MediaItem>, Int) -> Unit = { item, streams, playlist, index ->
        if (!settings.rememberMuteState) {
            sessionMuted = false
        }
        activePlayback = ActivePlayback(item, streams, playlist, index)
    }

    val handleDownloadStream: (MediaItem, StreamOption, DownloadDestination) -> Unit = { item, stream, destination ->
        if (destination == DownloadDestination.FILE_MANAGER) {
            Toast.makeText(
                context,
                "Скачивание видеофайла (${stream.quality}) — откроется проводник...",
                Toast.LENGTH_SHORT
            ).show()
            VideoDownloadManager.startDownload(
                item = item,
                stream = stream,
                destination = DownloadDestination.FILE_MANAGER,
                onExportReady = { file ->
                    FileManagerHelper.exportToFileManager(
                        context = context,
                        file = file,
                        preferredPackage = settings.defaultFileManagerPackage,
                        onBeforeLaunch = onSuppressNextAutoLock
                    )
                }
            )
        } else {
            VideoDownloadManager.startDownload(
                item = item,
                stream = stream,
                destination = DownloadDestination.PRIVATE_STORAGE
            )
            Toast.makeText(
                context,
                "Загрузка в защищённое хранилище (${stream.quality})",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // Keep SourceCatalogScreen mounted underneath VideoPlayerScreen so scroll & focus are preserved!
    activeSource?.let { source ->
        val favIds = remember(settings.favorites) {
            settings.favorites.flatMap { listOf(it.id, it.pageUrl) }.toSet()
        }
        Box(modifier = Modifier.fillMaxSize()) {
            SourceCatalogScreen(
                source = source,
                isTvOrWide = isTvOrWide,
                isPlayerVisible = activePlayback != null,
                minDurationMinutes = settings.minDurationMinutes,
                onChangeMinDuration = { mins ->
                    scope.launch { settingsRepository.setMinDurationMinutes(mins) }
                },
                defaultSortOrder = settings.sortOrderBySource[source.id] ?: SortOrder.DEFAULT,
                onChangeDefaultSortOrder = { sort ->
                    scope.launch { settingsRepository.setSortOrderForSource(source.id, sort) }
                },
                phoneGridColumns = settings.phoneGridColumns,
                onChangePhoneGridColumns = { cols ->
                    scope.launch { settingsRepository.setPhoneGridColumns(cols) }
                },
                favoriteIds = favIds,
                onToggleFavorite = { item ->
                    scope.launch { settingsRepository.toggleFavorite(item) }
                },
                onNavigateDestination = { dest ->
                    activePlayback = null
                    activeSource = null
                    currentDestination = dest
                },
                onBack = {
                    activePlayback = null
                    activeSource = null
                },
                onPlayResolved = onLaunchPlayback
            )

            activePlayback?.let { playback ->
                val isFav = settings.favorites.any { it.id == playback.item.id || it.pageUrl == playback.item.pageUrl }
                VideoPlayerScreen(
                    item = playback.item,
                    streams = playback.streams,
                    initialPositionMs = playback.initialPositionMs,
                    castRevision = playback.castRevision,
                    vlcGesturesEnabled = true,
                    alwaysBestQuality = settings.alwaysBestQuality,
                    isFavorite = isFav,
                    isMuteLocked = isMuteLocked,
                    onToggleMuteLocked = { updateMute(!isMuteLocked) },
                    onSetMuteLocked = { updateMute(it) },
                    hasPrevLive = playback.currentIndex > 0,
                    hasNextLive = playback.item.isLive || playback.currentIndex in 0 until playback.playlist.lastIndex,
                    isSwitchingLive = isSwitchingLive,
                    onPrevLive = { switchLiveCam(playback, -1) },
                    onNextLive = { switchLiveCam(playback, +1) },
                    onLiveStreamError = { refreshCurrentLiveStream(playback) },
                    onToggleFavorite = {
                        scope.launch { settingsRepository.toggleFavorite(playback.item) }
                    },
                    defaultFileManagerName = settings.defaultFileManagerName,
                    onDownloadStream = { stream, destination ->
                        handleDownloadStream(playback.item, stream, destination)
                    },
                    onSuppressNextAutoLock = onSuppressNextAutoLock,
                    onBack = { activePlayback = null }
                )
            }
        }
        return
    }

    // Fullscreen player when launched from Favorites or Downloads (offline)
    activePlayback?.let { playback ->
        val isFav = settings.favorites.any { it.id == playback.item.id || it.pageUrl == playback.item.pageUrl }
        VideoPlayerScreen(
            item = playback.item,
            streams = playback.streams,
            initialPositionMs = playback.initialPositionMs,
            castRevision = playback.castRevision,
            vlcGesturesEnabled = true,
            alwaysBestQuality = settings.alwaysBestQuality,
            isFavorite = isFav,
            isMuteLocked = isMuteLocked,
            onToggleMuteLocked = { updateMute(!isMuteLocked) },
            onSetMuteLocked = { updateMute(it) },
            hasPrevLive = playback.currentIndex > 0,
            hasNextLive = playback.currentIndex in 0 until playback.playlist.lastIndex,
            isSwitchingLive = isSwitchingLive,
            onPrevLive = { switchLiveCam(playback, -1) },
            onNextLive = { switchLiveCam(playback, +1) },
            onLiveStreamError = { refreshCurrentLiveStream(playback) },
            onToggleFavorite = {
                scope.launch { settingsRepository.toggleFavorite(playback.item) }
            },
            defaultFileManagerName = settings.defaultFileManagerName,
            onDownloadStream = { stream, destination ->
                handleDownloadStream(playback.item, stream, destination)
            },
            onSuppressNextAutoLock = onSuppressNextAutoLock,
            onBack = { activePlayback = null }
        )
        return
    }

    val content: @Composable (Modifier) -> Unit = { modifier ->
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(BackgroundDark)
                .pointerInput(isTvOrWide, currentDestination) {
                    if (isTvOrWide) return@pointerInput
                    var dragSumX = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragSumX = 0f },
                        onDragEnd = {
                            val entries = KoraDestination.entries
                            val idx = entries.indexOf(currentDestination)
                            if (dragSumX < -95f && idx < entries.lastIndex) {
                                currentDestination = entries[idx + 1]
                            } else if (dragSumX > 95f && idx > 0) {
                                currentDestination = entries[idx - 1]
                            }
                            dragSumX = 0f
                        },
                        onDragCancel = { dragSumX = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            dragSumX += dragAmount
                        }
                    )
                }
        ) {
            AnimatedContent(
                targetState = currentDestination,
                transitionSpec = {
                    val entries = KoraDestination.entries
                    val fromIdx = entries.indexOf(initialState)
                    val toIdx = entries.indexOf(targetState)
                    val dir = if (toIdx >= fromIdx) 1 else -1
                    (slideInHorizontally(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> dir * (fullWidth / 3) }
                    ) + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(
                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                            targetOffsetX = { fullWidth -> -dir * (fullWidth / 3) }
                        ) + fadeOut(tween(180)))
                },
                label = "main_tab_transition"
            ) { dest ->
                when (dest) {
                KoraDestination.SOURCES -> SourcesHubScreen(
                    videoSources = BuiltInSources.videoSources,
                    liveCamSources = BuiltInSources.liveCamSources,
                    isTvOrWide = isTvOrWide,
                    gridState = sourcesGridState,
                    firstSourceFocus = firstSourceFocus,
                    leftNavFocus = if (isTvOrWide) sourcesNavFocus else null,
                    lastOpenedSourceId = lastOpenedSourceId,
                    onSourceClick = { source ->
                        lastOpenedSourceId = source.id
                        activeSource = source
                    }
                )
                KoraDestination.FAVORITES -> FavoritesScreen(
                    favorites = settings.favorites,
                    customSources = settings.customSources,
                    isTvOrWide = isTvOrWide,
                    onRemoveFavorite = { item ->
                        scope.launch {
                            settingsRepository.removeFavorite(item.id)
                            snackbarHostState.showSnackbar("Удалено из избранного")
                        }
                    },
                    onPlayResolved = onLaunchPlayback
                )
                KoraDestination.DOWNLOADS -> DownloadsScreen(
                    settings = settings,
                    onPlayOffline = { downloaded ->
                        val localItem = MediaItem(
                            id = downloaded.id,
                            sourceId = downloaded.sourceId,
                            title = downloaded.title,
                            thumbnailUrl = downloaded.thumbnailUrl,
                            pageUrl = "file://${downloaded.filePath}",
                            durationLabel = downloaded.durationLabel,
                            qualityLabel = downloaded.quality,
                            isLive = false
                        )
                        val localStream = StreamOption(
                            quality = "${downloaded.quality} (Офлайн)",
                            url = "file://${downloaded.filePath}",
                            isHls = false
                        )
                        activePlayback = ActivePlayback(
                            item = localItem,
                            streams = listOf(localStream)
                        )
                    },
                    onSuppressNextAutoLock = onSuppressNextAutoLock
                )
                KoraDestination.SETTINGS -> SettingsScreen(
                    settings = settings,
                    biometricAvailable = biometricAvailable,
                    isAndroidTv = isAndroidTv,
                    onSetPin = { pin ->
                        scope.launch {
                            settingsRepository.setPin(pin)
                            snackbarHostState.showSnackbar("PIN-код установлен")
                        }
                    },
                    onToggleLock = { enabled ->
                        scope.launch { settingsRepository.setLockEnabled(enabled) }
                    },
                    onToggleBiometric = { enabled ->
                        scope.launch { settingsRepository.setBiometricEnabled(enabled) }
                    },
                    onToggleLockOnBackground = { enabled ->
                        scope.launch { settingsRepository.setLockOnBackground(enabled) }
                    },
                    onToggleSecureScreen = { enabled ->
                        scope.launch { settingsRepository.setSecureScreen(enabled) }
                    },
                    onSelectFileManager = { pkg, name ->
                        scope.launch {
                            settingsRepository.setDefaultFileManager(pkg, name)
                        }
                    },
                    onSelectInterfaceMode = { mode ->
                        scope.launch {
                            settingsRepository.setInterfaceMode(mode)
                        }
                    },
                    onSelectLanguage = { language ->
                        scope.launch {
                            settingsRepository.setAppLanguage(language)
                        }
                    },
                    onToggleAlwaysBestQuality = { enabled ->
                        scope.launch { settingsRepository.setAlwaysBestQuality(enabled) }
                    },
                    onToggleRememberMute = { enabled ->
                        if (!enabled) sessionMuted = false
                        scope.launch { settingsRepository.setRememberMuteState(enabled) }
                    },
                    onSelectMinDuration = { mins ->
                        scope.launch { settingsRepository.setMinDurationMinutes(mins) }
                    },
                    onToggleLanCastReceiver = { enabled ->
                        scope.launch { settingsRepository.setLanCastReceiverEnabled(enabled) }
                    },
                    onToggleLanCastRequireApproval = { require ->
                        scope.launch { settingsRepository.setLanCastRequireApproval(require) }
                    },
                    onClearTrustedCastSenders = {
                        sessionApprovedCastIp = null
                        scope.launch {
                            settingsRepository.clearTrustedCastSenders()
                            snackbarHostState.showSnackbar("Доверенные устройства сброшены")
                        }
                    },
                    onSuppressNextAutoLock = onSuppressNextAutoLock,
                    onLockNow = onLockNow
                )
            }
            }
        }
    }

    if (isTvOrWide) {
        Scaffold(
            containerColor = BackgroundDark,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .safeDrawingPadding()
            ) {
                NavigationRail(
                    containerColor = SurfaceDark,
                    modifier = Modifier
                        .fillMaxHeight()
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.key == Key.DirectionRight &&
                                currentDestination == KoraDestination.SOURCES
                            ) {
                                runCatching { firstSourceFocus.requestFocus() }
                                true
                            } else false
                        }
                ) {
                    Spacer(Modifier.height(16.dp))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 18.dp)
                    ) {
                        KoraBrandBadge(size = 38.dp)
                        Text(
                            text = "Kora",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary
                        )
                    }
                    val currentLang = LocalAppLanguage.current
                    KoraDestination.entries.forEach { dest ->
                        val destLabel = dest.localizedLabel(currentLang)
                        val itemMod = if (dest == KoraDestination.SOURCES) {
                            Modifier
                                .focusRequester(sourcesNavFocus)
                                .focusProperties {
                                    if (currentDestination == KoraDestination.SOURCES) {
                                        right = firstSourceFocus
                                    }
                                }
                        } else {
                            Modifier.focusProperties {
                                if (currentDestination == KoraDestination.SOURCES) {
                                    right = firstSourceFocus
                                }
                            }
                        }
                        NavigationRailItem(
                            selected = currentDestination == dest,
                            onClick = { currentDestination = dest },
                            modifier = itemMod,
                            icon = { Icon(dest.icon, contentDescription = destLabel) },
                            label = { Text(destLabel) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = AccentCrimson,
                                selectedTextColor = TextPrimary,
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary,
                                indicatorColor = AccentCrimson.copy(alpha = 0.16f)
                            )
                        )
                    }
                }
                content(Modifier.weight(1f))
            }
        }
    } else {
        Scaffold(
            containerColor = BackgroundDark,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(GlassSubtleBorder)
                    )
                    val currentLang = LocalAppLanguage.current
                    NavigationBar(containerColor = SurfaceDark) {
                        KoraDestination.entries.forEach { dest ->
                            val destLabel = dest.localizedLabel(currentLang)
                            NavigationBarItem(
                                selected = currentDestination == dest,
                                onClick = { currentDestination = dest },
                                icon = { Icon(dest.icon, contentDescription = destLabel) },
                                label = { Text(destLabel) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = AccentCrimson,
                                    selectedTextColor = TextPrimary,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                    indicatorColor = AccentCrimson.copy(alpha = 0.18f)
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            content(Modifier.padding(innerPadding))
        }
    }
}

@Composable
private fun IncomingCastApprovalDialog(
    senderName: String,
    senderIp: String,
    videoTitle: String,
    lang: com.kora.app.core.i18n.AppLanguage,
    onAllowAndRemember: () -> Unit,
    onAllowOnce: () -> Unit,
    onDeny: () -> Unit
) {
    val allowFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(80)
        runCatching { allowFocus.requestFocus() }
    }
    Dialog(onDismissRequest = onDeny) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceDark,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = trSync(lang, "Входящая трансляция", "Incoming Cast Request"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = trSync(
                        lang,
                        "Устройство «$senderName» (${senderIp.ifBlank { "Wi-Fi" }}) хочет воспроизвести видео на этом экране:",
                        "Device \"$senderName\" (${senderIp.ifBlank { "Wi-Fi" }}) wants to play a video on this screen:"
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                if (videoTitle.isNotBlank()) {
                    Text(
                        text = videoTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 2
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                TvFocusableCard(
                    onClick = onAllowAndRemember,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(allowFocus),
                    containerColor = AccentCrimson,
                    focusedBorderColor = Color.White,
                    cornerRadius = 12.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = trSync(lang, "Разрешить и запомнить", "Allow & Remember"),
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvFocusableCard(
                        onClick = onAllowOnce,
                        modifier = Modifier.weight(1f),
                        containerColor = SurfaceVariantDark,
                        focusedBorderColor = AccentCrimson,
                        cornerRadius = 12.dp
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp, horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = trSync(lang, "Один раз", "Allow Once"),
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    TvFocusableCard(
                        onClick = onDeny,
                        modifier = Modifier.weight(1f),
                        containerColor = SurfaceVariantDark,
                        focusedBorderColor = AccentCrimson,
                        cornerRadius = 12.dp
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp, horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = trSync(lang, "Отклонить", "Deny"),
                                color = TextSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
