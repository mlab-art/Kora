package com.kora.app.ui.screens.catalog

import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.kora.app.core.i18n.AppLanguage
import com.kora.app.core.i18n.LocalAppLanguage
import com.kora.app.core.i18n.tr
import com.kora.app.core.theme.AccentAmber
import com.kora.app.core.theme.AccentCrimson
import com.kora.app.core.theme.BackgroundDark
import com.kora.app.core.theme.GlassOverlayBg
import com.kora.app.core.theme.GlassRimBrush
import com.kora.app.core.theme.GlassSheenBrush
import com.kora.app.core.theme.GlassSubtleBorder
import com.kora.app.core.theme.LiveBadgeRed
import com.kora.app.core.theme.SurfaceDark
import com.kora.app.core.theme.SurfaceVariantDark
import com.kora.app.core.theme.TextPrimary
import com.kora.app.core.theme.TextSecondary
import com.kora.app.core.ui.ExoPlayerFrameThumbnail
import com.kora.app.core.ui.SourceLogoBadge
import com.kora.app.core.ui.TvFocusableCard
import com.kora.app.core.ui.rememberAdaptiveColumns
import com.kora.app.core.ui.rememberIsAndroidTv
import com.kora.app.data.network.HttpClient
import com.kora.app.data.provider.ProviderRegistry
import com.kora.app.domain.model.ContentOrientation
import com.kora.app.domain.model.MediaCategory
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SortOrder
import com.kora.app.domain.model.SourceType
import com.kora.app.domain.model.StreamOption
import com.kora.app.ui.navigation.KoraDestination
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class FilterSubScreen { MAIN, SORT, CATEGORY }

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceCatalogScreen(
    source: MediaSource,
    isTvOrWide: Boolean,
    isPlayerVisible: Boolean = false,
    minDurationMinutes: Int = 0,
    onChangeMinDuration: (Int) -> Unit = {},
    defaultSortOrder: SortOrder = SortOrder.DEFAULT,
    onChangeDefaultSortOrder: (SortOrder) -> Unit = {},
    phoneGridColumns: Int = 2,
    onChangePhoneGridColumns: (Int) -> Unit = {},
    favoriteIds: Set<String> = emptySet(),
    onToggleFavorite: (MediaItem) -> Unit = {},
    onNavigateDestination: (KoraDestination) -> Unit = {},
    onBack: () -> Unit,
    onPlayResolved: (MediaItem, List<StreamOption>, List<MediaItem>, Int) -> Unit
) {
    val context = LocalContext.current
    val provider = remember(source.id) { ProviderRegistry.getProvider(context, source) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var categories by remember(source.id) { mutableStateOf<List<MediaCategory>>(emptyList()) }
    var selectedCategory by remember(source.id) { mutableStateOf<MediaCategory?>(null) }
    var selectedSort by remember(source.id) { mutableStateOf(defaultSortOrder) }
    var selectedOrientation by remember(source.id) { mutableStateOf(ContentOrientation.STRAIGHT) }
    var searchVisible by remember(source.id) { mutableStateOf(false) }
    var searchQuery by remember(source.id) { mutableStateOf(TextFieldValue("")) }
    var activeSearch by remember(source.id) { mutableStateOf<String?>(null) }

    var filterPanelOpen by remember(source.id) { mutableStateOf(false) }
    var filterSubScreen by remember(source.id) { mutableStateOf(FilterSubScreen.MAIN) }
    var navDrawerOpen by remember(source.id) { mutableStateOf(false) }
    var longPressedItem by remember(source.id) { mutableStateOf<MediaItem?>(null) }

    var items by remember(source.id) { mutableStateOf<List<MediaItem>>(emptyList()) }
    var currentPage by remember(source.id) { mutableIntStateOf(1) }
    var isLoading by remember(source.id) { mutableStateOf(true) }
    var isLoadingMore by remember(source.id) { mutableStateOf(false) }
    var errorMessage by remember(source.id) { mutableStateOf<String?>(null) }
    var resolvingItem by remember(source.id) { mutableStateOf<MediaItem?>(null) }
    var resolveError by remember(source.id) { mutableStateOf<String?>(null) }

    var lastPlayedItemId by remember(source.id) { mutableStateOf<String?>(null) }
    val lastPlayedFocus = remember { FocusRequester() }
    var drawerReturnItemId by remember(source.id) { mutableStateOf<String?>(null) }
    val drawerReturnFocus = remember { FocusRequester() }
    val firstVideoFocus = remember { FocusRequester() }
    val searchFieldFocus = remember { FocusRequester() }
    var wasPlayerVisible by remember { mutableStateOf(false) }
    var wasAnyDrawerOpen by remember { mutableStateOf(false) }

    val isLiveCamSource = source.type == SourceType.LIVE_CAM
    val supportedOrientations = remember(provider) { provider.supportedOrientations }
    val supportsOrientationFilter = !isLiveCamSource && supportedOrientations.size > 1

    LaunchedEffect(isPlayerVisible) {
        if (wasPlayerVisible && !isPlayerVisible && lastPlayedItemId != null) {
            delay(80)
            runCatching { lastPlayedFocus.requestFocus() }
        }
        wasPlayerVisible = isPlayerVisible
    }

    // Restore focus to the exact video card when closing the left App Menu or right Filter Drawer
    val anyDrawerOpen = navDrawerOpen || filterPanelOpen
    LaunchedEffect(anyDrawerOpen) {
        if (wasAnyDrawerOpen && !anyDrawerOpen && drawerReturnItemId != null) {
            delay(80)
            runCatching { drawerReturnFocus.requestFocus() }
        }
        wasAnyDrawerOpen = anyDrawerOpen
    }

    // Auto-focus search input with cursor placed at the END of existing query
    LaunchedEffect(searchVisible) {
        if (searchVisible) {
            val end = searchQuery.text.length
            searchQuery = searchQuery.copy(selection = TextRange(end))
            delay(80)
            runCatching { searchFieldFocus.requestFocus() }
        }
    }

    // Auto-focus the 1st video on Android TV as soon as a catalog page finishes loading
    val isTvForAutoFocus = rememberIsAndroidTv()
    LaunchedEffect(isTvForAutoFocus, isLoading, items.firstOrNull()?.id) {
        if (isTvForAutoFocus && !isLoading && items.isNotEmpty() && !isPlayerVisible && !filterPanelOpen && !searchVisible) {
            val targetId = lastPlayedItemId
            if (targetId == null || items.none { it.id == targetId }) {
                delay(90)
                runCatching { firstVideoFocus.requestFocus() }
            }
        }
    }

    BackHandler(enabled = !isPlayerVisible) {
        when {
            longPressedItem != null -> {
                longPressedItem = null
            }
            navDrawerOpen -> {
                navDrawerOpen = false
            }
            filterPanelOpen && filterSubScreen != FilterSubScreen.MAIN -> {
                filterSubScreen = FilterSubScreen.MAIN
            }
            filterPanelOpen -> {
                filterPanelOpen = false
                filterSubScreen = FilterSubScreen.MAIN
            }
            searchVisible -> {
                searchVisible = false
            }
            activeSearch != null -> {
                activeSearch = null
                searchQuery = TextFieldValue("")
            }
            selectedCategory != null -> {
                selectedCategory = null
            }
            else -> onBack()
        }
    }

    fun filterByDuration(list: List<MediaItem>): List<MediaItem> {
        if (isLiveCamSource || minDurationMinutes <= 0) return list
        val minSeconds = minDurationMinutes * 60
        return list.filter { item ->
            val secs = item.durationSeconds()
            secs == null || secs >= minSeconds
        }
    }

    var loadJob by remember(source.id) { mutableStateOf<Job?>(null) }
    var loadGeneration by remember(source.id) { mutableIntStateOf(0) }

    fun loadPage(page: Int, append: Boolean) {
        if (!append) {
            loadJob?.cancel()
        }
        val gen = if (!append) ++loadGeneration else loadGeneration
        val targetOrientation = selectedOrientation
        val targetCategory = selectedCategory
        val targetSort = selectedSort
        val query = activeSearch

        loadJob = scope.launch {
            if (append) isLoadingMore = true else isLoading = true
            errorMessage = null
            runCatching {
                var pageToFetch = page
                val collected = mutableListOf<MediaItem>()
                val maxExtraPages = if (!isLiveCamSource && minDurationMinutes > 0) 2 else 0

                for (attempt in 0..maxExtraPages) {
                    val raw = if (!query.isNullOrBlank()) {
                        provider.search(query, targetOrientation, pageToFetch)
                    } else {
                        provider.getItems(targetCategory, targetSort, targetOrientation, pageToFetch)
                    }
                    collected.addAll(filterByDuration(raw))
                    if (collected.size >= 18 || raw.isEmpty()) break
                    pageToFetch++
                }
                pageToFetch to collected.toList()
            }.onSuccess { (lastFetchedPage, fetched) ->
                if (gen != loadGeneration) return@launch
                items = if (append) {
                    (items + fetched).distinctBy { it.id }
                } else {
                    fetched.distinctBy { it.id }
                }
                currentPage = lastFetchedPage
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                if (gen != loadGeneration) return@launch
                errorMessage = err.message ?: "Ошибка загрузки данных"
            }
            if (gen == loadGeneration) {
                isLoading = false
                isLoadingMore = false
            }
        }
    }

    LaunchedEffect(source.id) {
        launch {
            runCatching { provider.getCategories() }
                .onSuccess { list ->
                    categories = list
                        .map { cat -> cat.copy(title = cleanCategoryTitle(cat.title)) }
                        .filter { it.title.length >= 2 && it.title.any { ch -> ch.isLetter() } }
                        .distinctBy { it.id }
                        .distinctBy { it.title.lowercase() }
                }
        }
    }

    LaunchedEffect(source.id, selectedOrientation) {
        val host = runCatching { java.net.URI(source.baseUrl).host.orEmpty().removePrefix("www.") }.getOrDefault("")
        if (host.isNotBlank()) {
            HttpClient.clearCookiesForHost(host)
        }
    }

    LaunchedEffect(source.id, selectedCategory, selectedSort, selectedOrientation, activeSearch, minDurationMinutes) {
        loadPage(1, append = false)
    }

    val lang = LocalAppLanguage.current
    val sortLabel = when (selectedSort) {
        SortOrder.DEFAULT -> tr("По умолчанию", "Default")
        SortOrder.POPULAR -> tr("Популярные", "Popular")
        SortOrder.NEWEST -> tr("Новинки", "Newest")
        SortOrder.TOP_RATED -> tr("Топ", "Top Rated")
    }
    val categoryLabel = selectedCategory?.title ?: tr("Все", "All")
    fun localizedOrientationLabel(orientation: ContentOrientation): String {
        val raw = provider.orientationLabel(orientation)
        if (lang != AppLanguage.EN) return raw
        return when (raw) {
            "Обычная" -> "Straight"
            "Геи" -> "Gay"
            "Трансы" -> "Trans"
            "Бисексуалы" -> "Bisexual"
            else -> raw
        }
    }
    val hasActiveFilter = selectedCategory != null ||
        selectedSort != SortOrder.DEFAULT ||
        selectedOrientation != ContentOrientation.STRAIGHT ||
        activeSearch != null

    val isTv = rememberIsAndroidTv()
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val isPhone = !isTv && screenWidthDp < 600
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Seamless unified obsidian-graphite top bar with subtle hairline divider
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BackgroundDark)
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TvFocusableCard(
                    onClick = onBack,
                    containerColor = SurfaceVariantDark,
                    focusedBorderColor = AccentCrimson,
                    cornerRadius = 12.dp
                ) {
                    Box(modifier = Modifier.padding(10.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад",
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                SourceLogoBadge(
                    source = source,
                    size = 36.dp,
                    cornerRadius = 10.dp
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            activeSearch != null -> tr("Поиск: «$activeSearch»", "Search: \"$activeSearch\"")
                            isLiveCamSource -> categoryLabel
                            supportsOrientationFilter -> "$sortLabel • ${localizedOrientationLabel(selectedOrientation)} • $categoryLabel"
                            else -> "$sortLabel • $categoryLabel"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hasActiveFilter) AccentCrimson else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TvFocusableCard(
                    onClick = {
                        if (searchVisible && activeSearch != null) {
                            searchQuery = TextFieldValue("")
                            activeSearch = null
                            searchVisible = false
                        } else {
                            searchVisible = !searchVisible
                        }
                    },
                    containerColor = if (searchVisible) AccentCrimson.copy(alpha = 0.24f) else SurfaceVariantDark,
                    focusedBorderColor = AccentCrimson,
                    cornerRadius = 12.dp
                ) {
                    Box(modifier = Modifier.padding(10.dp)) {
                        Icon(
                            imageVector = if (searchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Поиск",
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                TvFocusableCard(
                    onClick = {
                        filterSubScreen = FilterSubScreen.MAIN
                        filterPanelOpen = !filterPanelOpen
                    },
                    containerColor = if (filterPanelOpen || hasActiveFilter) {
                        AccentCrimson.copy(alpha = 0.24f)
                    } else {
                        SurfaceVariantDark
                    },
                    focusedBorderColor = AccentCrimson,
                    cornerRadius = 12.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Фильтр",
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        if (isTvOrWide) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tr("Фильтр", "Filter"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(GlassSubtleBorder)
            )
            }

            if (searchVisible) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BackgroundDark)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(tr("Поиск по ${source.name}...", "Search ${source.name}...")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                activeSearch = searchQuery.text.trim().ifBlank { null }
                                searchVisible = false
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(searchFieldFocus)
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                    focusManager.moveFocus(FocusDirection.Down)
                                    true
                                } else false
                            }
                    )
                    TvFocusableCard(
                        onClick = {
                            activeSearch = searchQuery.text.trim().ifBlank { null }
                            searchVisible = false
                            focusManager.clearFocus()
                        },
                        containerColor = AccentCrimson,
                        focusedBorderColor = Color.White,
                        cornerRadius = 12.dp
                    ) {
                        Text(
                            text = tr("Найти", "Search"),
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }
                }
            }

            // Content area (full height without horizontal chip clutter)
            when {
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = AccentCrimson)
                            Spacer(Modifier.height(12.dp))
                            Text(tr("Загрузка каталога...", "Loading catalog..."), color = TextSecondary)
                        }
                    }
                }

                errorMessage != null && items.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = AccentCrimson,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Не удалось загрузить ${source.name}",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Проверьте интернет или включите VPN.\n($errorMessage)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                            Spacer(Modifier.height(16.dp))
                            TvFocusableCard(
                                onClick = { loadPage(1, append = false) },
                                containerColor = AccentCrimson,
                                focusedBorderColor = Color.White,
                                cornerRadius = 12.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Повторить", color = Color.White, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                items.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(tr("Ничего не найдено", "Nothing found"), color = TextSecondary)
                    }
                }

                else -> {
                    val columns = rememberAdaptiveColumns(
                        isTv = isTv,
                        phonePreferredColumns = phoneGridColumns,
                        tvColumns = 4
                    )
                    val isSingleColumn = !isTv && columns == 1
                    val isCompactCard = isPhone && (columns >= 3 || screenWidthDp < 370)
                    val gridHorizPad = when {
                        isSingleColumn -> 8.dp
                        isCompactCard -> 10.dp
                        else -> 16.dp
                    }
                    val gridSpacingX = if (isCompactCard) 8.dp else 12.dp
                    val gridSpacingY = if (isCompactCard) 10.dp else 14.dp
                    val gridState = rememberLazyGridState()
                    val itemFocusRequesters = remember(source.id) { mutableMapOf<Int, FocusRequester>() }
                    val loadMoreFocus = remember { FocusRequester() }
                    var pendingFocusIndex by remember(source.id) { mutableStateOf<Int?>(null) }
                    var lastFocusedColumn by remember(source.id) { mutableIntStateOf(0) }
                    var touchedPreviewItemId by remember(source.id) { mutableStateOf<String?>(null) }

                    LaunchedEffect(pendingFocusIndex, items.size) {
                        val target = pendingFocusIndex ?: return@LaunchedEffect
                        if (target !in items.indices) return@LaunchedEffect
                        // Ensure target row is visible in the viewport, then lock focus strictly onto that exact column index
                        val visibleIndices = gridState.layoutInfo.visibleItemsInfo.map { it.index }
                        if (target !in visibleIndices) {
                            gridState.scrollToItem((target - columns).coerceAtLeast(0))
                        }
                        repeat(5) {
                            val ok = runCatching { itemFocusRequesters[target]?.requestFocus() }.isSuccess
                            if (ok) {
                                pendingFocusIndex = null
                                return@LaunchedEffect
                            }
                            delay(28)
                        }
                        pendingFocusIndex = null
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = gridHorizPad,
                            top = 14.dp,
                            end = gridHorizPad,
                            bottom = 24.dp + navBottomDp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(gridSpacingX),
                        verticalArrangement = Arrangement.spacedBy(gridSpacingY)
                    ) {
                        itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                            val isLeftEdgeCard = isTv && (index % columns == 0)
                            val isRightEdgeCard = isTv && ((index + 1) % columns == 0 || index == items.lastIndex)
                            val itemRequester = remember(index) {
                                itemFocusRequesters.getOrPut(index) { FocusRequester() }
                            }
                            var cardModifier: Modifier = Modifier
                                .focusRequester(itemRequester)
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown) {
                                        when {
                                            isTv && event.key == Key.DirectionDown -> {
                                                lastFocusedColumn = index % columns
                                                val nextIndex = index + columns
                                                val currentRow = index / columns
                                                val lastRow = items.lastIndex / columns
                                                when {
                                                    nextIndex < items.size -> {
                                                        val immediate = runCatching {
                                                            itemFocusRequesters[nextIndex]?.requestFocus()
                                                        }.isSuccess
                                                        if (!immediate) pendingFocusIndex = nextIndex
                                                    }
                                                    currentRow < lastRow -> {
                                                        // Partial last row exists below: land on its last card instead of skipping straight to Load More
                                                        val target = items.lastIndex
                                                        val immediate = runCatching {
                                                            itemFocusRequesters[target]?.requestFocus()
                                                        }.isSuccess
                                                        if (!immediate) pendingFocusIndex = target
                                                    }
                                                    else -> {
                                                        runCatching { loadMoreFocus.requestFocus() }
                                                    }
                                                }
                                                true
                                            }
                                            isTv && event.key == Key.DirectionUp -> {
                                                lastFocusedColumn = index % columns
                                                val prevIndex = index - columns
                                                if (prevIndex >= 0) {
                                                    val immediate = runCatching {
                                                        itemFocusRequesters[prevIndex]?.requestFocus()
                                                    }.isSuccess
                                                    if (!immediate) {
                                                        pendingFocusIndex = prevIndex
                                                    }
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            isRightEdgeCard && event.key == Key.DirectionRight -> {
                                                drawerReturnItemId = item.id
                                                filterSubScreen = FilterSubScreen.MAIN
                                                filterPanelOpen = true
                                                true
                                            }
                                            isLeftEdgeCard && event.key == Key.DirectionLeft -> {
                                                drawerReturnItemId = item.id
                                                navDrawerOpen = true
                                                true
                                            }
                                            else -> false
                                        }
                                    } else false
                                }
                            if (index == 0) {
                                cardModifier = cardModifier.focusRequester(firstVideoFocus)
                            }
                            if (item.id == lastPlayedItemId) {
                                cardModifier = cardModifier.focusRequester(lastPlayedFocus)
                            }
                            if (item.id == drawerReturnItemId) {
                                cardModifier = cardModifier.focusRequester(drawerReturnFocus)
                            }

                            MediaCard(
                                item = item,
                                refererUrl = source.baseUrl,
                                isFavorite = item.id in favoriteIds || item.pageUrl in favoriteIds,
                                allowMiniPreview = !isPlayerVisible && !navDrawerOpen && !filterPanelOpen && longPressedItem == null,
                                compact = isCompactCard,
                                singleColumn = isSingleColumn,
                                isTouchPreviewActive = isSingleColumn && touchedPreviewItemId == item.id,
                                onTouchPreview = { touchedPreviewItemId = item.id },
                                modifier = cardModifier,
                                onLongPress = { longPressedItem = item },
                                onClick = {
                                    lastPlayedItemId = item.id
                                    resolvingItem = item
                                    resolveError = null
                                    scope.launch {
                                        runCatching { provider.resolveStreams(item) }
                                            .onSuccess { streams ->
                                                resolvingItem = null
                                                if (streams.isNotEmpty()) {
                                                    onPlayResolved(item, streams, items, index)
                                                } else {
                                                    resolveError = "Не удалось извлечь видеопоток со страницы"
                                                }
                                            }
                                            .onFailure { err ->
                                                resolvingItem = null
                                                resolveError = err.message ?: "Ошибка извлечения потока"
                                            }
                                    }
                                }
                            )
                        }

                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoadingMore) {
                                    CircularProgressIndicator(
                                        color = AccentCrimson,
                                        modifier = Modifier.size(28.dp)
                                    )
                                } else {
                                    TvFocusableCard(
                                        onClick = {
                                            val firstNewIndex = items.size
                                            pendingFocusIndex = if (firstNewIndex % columns == 0) {
                                                firstNewIndex + lastFocusedColumn
                                            } else {
                                                firstNewIndex
                                            }
                                            loadPage(currentPage + 1, append = true)
                                        },
                                        modifier = Modifier
                                            .focusRequester(loadMoreFocus)
                                            .onPreviewKeyEvent { event ->
                                                if (isTv && event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp && items.isNotEmpty()) {
                                                    val lastRowStart = ((items.lastIndex) / columns) * columns
                                                    val target = (lastRowStart + lastFocusedColumn).coerceAtMost(items.lastIndex)
                                                    val ok = runCatching { itemFocusRequesters[target]?.requestFocus() }.isSuccess
                                                    if (!ok) pendingFocusIndex = target
                                                    true
                                                } else false
                                            },
                                        containerColor = SurfaceVariantDark,
                                        focusedBorderColor = AccentCrimson,
                                        cornerRadius = 14.dp
                                    ) {
                                        Text(
                                            text = tr("Загрузить ещё", "Load more"),
                                            color = TextPrimary,
                                            style = MaterialTheme.typography.titleMedium,
                                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Unified sleek right-side slide-over "Фильтр" drawer (Liquid Glass floating card on Phone, full panel on TV)
        AnimatedVisibility(
            visible = filterPanelOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (isTvOrWide) 0.55f else 0.28f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        filterPanelOpen = false
                        filterSubScreen = FilterSubScreen.MAIN
                    }
            )
        }

        AnimatedVisibility(
            visible = filterPanelOpen,
            enter = slideInHorizontally(initialOffsetX = { it }),
            exit = slideOutHorizontally(targetOffsetX = { it }),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            val phoneGlassShape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
            val drawerMod = if (isTvOrWide) {
                Modifier
                    .fillMaxHeight()
                    .width(330.dp)
                    .background(SurfaceDark.copy(alpha = 0.96f))
                    .background(GlassSheenBrush)
                    .border(BorderStroke(1.dp, GlassSubtleBorder))
            } else {
                Modifier
                    .fillMaxHeight()
                    .width(252.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(vertical = 10.dp)
                    .clip(phoneGlassShape)
                    .background(GlassOverlayBg)
                    .background(GlassSheenBrush)
                    .border(BorderStroke(1.dp, GlassRimBrush), phoneGlassShape)
            }
            Box(
                modifier = drawerMod
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    if (filterSubScreen != FilterSubScreen.MAIN) {
                                        filterSubScreen = FilterSubScreen.MAIN
                                    } else {
                                        filterPanelOpen = false
                                    }
                                    true
                                }
                                Key.DirectionRight -> {
                                    // Keep focus locked inside the right-side drawer
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
                    .padding(horizontal = 18.dp, vertical = 22.dp)
            ) {
                FilterPanelContent(
                    subScreen = filterSubScreen,
                    isLiveCamSource = isLiveCamSource,
                    supportedOrientations = supportedOrientations,
                    orientationLabelProvider = { localizedOrientationLabel(it) },
                    showPhoneGridOption = isPhone,
                    phoneGridColumns = phoneGridColumns,
                    onSelectPhoneGridColumns = onChangePhoneGridColumns,
                    sortLabel = sortLabel,
                    selectedSort = selectedSort,
                    selectedOrientation = selectedOrientation,
                    minDurationMinutes = minDurationMinutes,
                    categoryLabel = categoryLabel,
                    selectedCategory = selectedCategory,
                    categories = categories,
                    activeSearch = activeSearch,
                    hasActiveFilter = hasActiveFilter,
                    onOpenSearch = {
                        filterPanelOpen = false
                        filterSubScreen = FilterSubScreen.MAIN
                        searchVisible = true
                    },
                    onCancelSearch = {
                        activeSearch = null
                        searchQuery = TextFieldValue("")
                        filterSubScreen = FilterSubScreen.MAIN
                        filterPanelOpen = false
                    },
                    onSubScreenChange = { filterSubScreen = it },
                    onSelectSort = { sort ->
                        selectedSort = sort
                        onChangeDefaultSortOrder(sort)
                    },
                    onSelectOrientation = { orientation ->
                        selectedCategory = null
                        selectedOrientation = orientation
                    },
                    onSelectMinDuration = onChangeMinDuration,
                    onSelectCategory = { cat ->
                        activeSearch = null
                        selectedCategory = cat
                        filterSubScreen = FilterSubScreen.MAIN
                        filterPanelOpen = false
                    },
                    onResetFilters = {
                        selectedCategory = null
                        selectedSort = SortOrder.DEFAULT
                        onChangeDefaultSortOrder(SortOrder.DEFAULT)
                        selectedOrientation = ContentOrientation.STRAIGHT
                        activeSearch = null
                        searchQuery = TextFieldValue("")
                        filterSubScreen = FilterSubScreen.MAIN
                        filterPanelOpen = false
                    }
                )
            }
        }

        // Left-side slide-out App Navigation Drawer (triggered by pressing Left on leftmost video column)
        if (isTvOrWide) {
            AnimatedVisibility(
                visible = navDrawerOpen,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { navDrawerOpen = false }
                )
            }

            AnimatedVisibility(
                visible = navDrawerOpen,
                enter = slideInHorizontally(initialOffsetX = { -it }),
                exit = slideOutHorizontally(targetOffsetX = { -it }),
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                val navFirstFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    delay(60)
                    runCatching { navFirstFocus.requestFocus() }
                }

                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(260.dp)
                        .background(SurfaceDark)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.DirectionRight -> {
                                        navDrawerOpen = false
                                        true
                                    }
                                    Key.DirectionLeft -> true
                                    else -> false
                                }
                            } else false
                        }
                        .padding(horizontal = 18.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Kora",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = AccentCrimson,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    KoraDestination.entries.forEachIndexed { idx, dest ->
                        TvFocusableCard(
                            onClick = {
                                navDrawerOpen = false
                                onNavigateDestination(dest)
                            },
                            modifier = if (idx == 0) {
                                Modifier
                                    .fillMaxWidth()
                                    .focusRequester(navFirstFocus)
                            } else {
                                Modifier.fillMaxWidth()
                            },
                            containerColor = SurfaceVariantDark,
                            focusedBorderColor = AccentCrimson,
                            cornerRadius = 14.dp,
                            scaleOnFocus = false
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(dest.icon, contentDescription = dest.label, tint = AccentCrimson)
                                Text(dest.label, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            }
                        }
                    }
                }
            }
        }

        // Long-press quick action dialog: Add/Remove Favorite
        longPressedItem?.let { target ->
            val alreadyFav = target.id in favoriteIds || target.pageUrl in favoriteIds
            CatalogFavoriteDialog(
                item = target,
                isFavorite = alreadyFav,
                onDismiss = { longPressedItem = null },
                onConfirm = {
                    onToggleFavorite(target)
                    longPressedItem = null
                }
            )
        }

        // Stream resolving overlay
        if (resolvingItem != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = AccentCrimson)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Получение видеопотока...",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
            }
        }

        if (resolveError != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(20.dp)
            ) {
                TvFocusableCard(
                    onClick = { resolveError = null },
                    containerColor = AccentCrimson,
                    focusedBorderColor = Color.White,
                    cornerRadius = 14.dp
                ) {
                    Text(
                        text = "$resolveError (нажмите, чтобы скрыть)",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterPanelContent(
    subScreen: FilterSubScreen,
    isLiveCamSource: Boolean,
    supportedOrientations: List<ContentOrientation>,
    orientationLabelProvider: (ContentOrientation) -> String,
    showPhoneGridOption: Boolean,
    phoneGridColumns: Int,
    onSelectPhoneGridColumns: (Int) -> Unit,
    sortLabel: String,
    selectedSort: SortOrder,
    selectedOrientation: ContentOrientation,
    minDurationMinutes: Int,
    categoryLabel: String,
    selectedCategory: MediaCategory?,
    categories: List<MediaCategory>,
    activeSearch: String?,
    hasActiveFilter: Boolean,
    onOpenSearch: () -> Unit,
    onCancelSearch: () -> Unit,
    onSubScreenChange: (FilterSubScreen) -> Unit,
    onSelectSort: (SortOrder) -> Unit,
    onSelectOrientation: (ContentOrientation) -> Unit,
    onSelectMinDuration: (Int) -> Unit,
    onSelectCategory: (MediaCategory?) -> Unit,
    onResetFilters: () -> Unit
) {
    val firstItemFocus = remember { FocusRequester() }
    LaunchedEffect(subScreen) {
        delay(60)
        runCatching { firstItemFocus.requestFocus() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        when (subScreen) {
            FilterSubScreen.MAIN -> {
                Text(
                    text = tr("Фильтр", "Filter"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    modifier = Modifier.padding(bottom = 14.dp)
                )

                val blockShape = RoundedCornerShape(14.dp)
                val blockBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                val blockBg = Color.White.copy(alpha = 0.04f)
                var orientationExpanded by remember { mutableStateOf(false) }
                var sortExpanded by remember { mutableStateOf(false) }
                var durationExpanded by remember { mutableStateOf(false) }

                val sortOptions = listOf(
                    SortOrder.DEFAULT to tr("По умолчанию", "Default"),
                    SortOrder.POPULAR to tr("Популярные", "Popular"),
                    SortOrder.NEWEST to tr("Новинки", "Newest"),
                    SortOrder.TOP_RATED to tr("Топ", "Top Rated")
                )
                val durationChoices = listOf(0, 5, 10, 15, 20, 30)
                val currentDurText = if (minDurationMinutes == 0) {
                    tr("Любая", "Any")
                } else {
                    tr("От $minDurationMinutes мин", "$minDurationMinutes+ min")
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Block 1: Website-style search bar with magnifying glass icon
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(blockShape)
                                .background(blockBg)
                                .border(blockBorder, blockShape)
                        ) {
                            FilterGlassRow(
                                onClick = onOpenSearch,
                                selected = !activeSearch.isNullOrBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(firstItemFocus)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = "Поиск",
                                        tint = if (!activeSearch.isNullOrBlank()) AccentCrimson else Color.White.copy(alpha = 0.72f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Text(
                                        text = activeSearch?.takeIf { it.isNotBlank() } ?: tr("Поиск...", "Search..."),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (!activeSearch.isNullOrBlank()) TextPrimary else Color.White.copy(alpha = 0.55f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!activeSearch.isNullOrBlank()) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Сбросить поиск",
                                            tint = Color.White.copy(alpha = 0.75f),
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clickable { onCancelSearch() }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Block 2: Category (own outlined block)
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(blockShape)
                                .background(blockBg)
                                .border(blockBorder, blockShape)
                        ) {
                            FilterMenuRow(
                                title = tr("Категория", "Category"),
                                subtitle = categoryLabel,
                                showArrow = true,
                                onClick = { onSubScreenChange(FilterSubScreen.CATEGORY) }
                            )
                        }
                    }

                    // Video-only collapsible blocks: Orientation (♀♂, only if site supports >1), Sort Order, Duration
                    if (!isLiveCamSource) {
                        // Block 3: Orientation with ♀♂ gender icon (only shown when this site actually supports Gay/Trans)
                        if (supportedOrientations.size > 1) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(blockShape)
                                    .background(blockBg)
                                    .border(blockBorder, blockShape)
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterGlassRow(
                                    onClick = { orientationExpanded = !orientationExpanded },
                                    selected = selectedOrientation != ContentOrientation.STRAIGHT,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        GenderSymbolIcon(
                                            tint = if (selectedOrientation != ContentOrientation.STRAIGHT) AccentCrimson else Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Text(
                                            text = orientationLabelProvider(selectedOrientation),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = if (orientationExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.72f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = orientationExpanded) {
                                    Column(
                                        modifier = Modifier.padding(top = 2.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        supportedOrientations.forEach { orientation ->
                                            FilterOptionRow(
                                                title = orientationLabelProvider(orientation),
                                                selected = selectedOrientation == orientation,
                                                onClick = {
                                                    onSelectOrientation(orientation)
                                                    orientationExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }

                        // Block 4: Sort Order (collapsible button showing current order, expands to Popular / Newest / Top)
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(blockShape)
                                    .background(blockBg)
                                    .border(blockBorder, blockShape)
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterGlassRow(
                                    onClick = { sortExpanded = !sortExpanded },
                                    selected = selectedSort != SortOrder.DEFAULT,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tr("Порядок", "Sort by"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White.copy(alpha = 0.58f)
                                            )
                                            Text(
                                                text = sortLabel,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = TextPrimary
                                            )
                                        }
                                        Icon(
                                            imageVector = if (sortExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.72f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = sortExpanded) {
                                    Column(
                                        modifier = Modifier.padding(top = 2.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        sortOptions.forEach { (order, label) ->
                                            FilterOptionRow(
                                                title = label,
                                                selected = selectedSort == order,
                                                onClick = {
                                                    onSelectSort(order)
                                                    sortExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Block 5: Duration (collapsible)
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(blockShape)
                                    .background(blockBg)
                                    .border(blockBorder, blockShape)
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterGlassRow(
                                    onClick = { durationExpanded = !durationExpanded },
                                    selected = minDurationMinutes > 0,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tr("Длительность", "Duration"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White.copy(alpha = 0.58f)
                                            )
                                            Text(
                                                text = currentDurText,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = TextPrimary
                                            )
                                        }
                                        Icon(
                                            imageVector = if (durationExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.72f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = durationExpanded) {
                                    Column(
                                        modifier = Modifier.padding(top = 2.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        durationChoices.forEach { mins ->
                                            FilterOptionRow(
                                                title = if (mins == 0) tr("Любая", "Any") else tr("От $mins мин", "$mins+ min"),
                                                selected = minDurationMinutes == mins,
                                                onClick = {
                                                    onSelectMinDuration(mins)
                                                    durationExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Block 6: Phone-only grid column selector (2 vs 3 columns)
                    if (showPhoneGridOption) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(blockShape)
                                    .background(blockBg)
                                    .border(blockBorder, blockShape)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = tr("Сетка видео", "Video Grid"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        1 to tr("1 столбец", "1 column"),
                                        2 to tr("2 столбца", "2 columns"),
                                        3 to tr("3 столбца", "3 columns")
                                    ).forEach { (cols, label) ->
                                        val selected = phoneGridColumns == cols
                                        val pillShape = RoundedCornerShape(10.dp)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(pillShape)
                                                .background(
                                                    if (selected) AccentCrimson.copy(alpha = 0.24f)
                                                    else Color.White.copy(alpha = 0.05f)
                                                )
                                                .border(
                                                    BorderStroke(
                                                        1.dp,
                                                        if (selected) AccentCrimson.copy(alpha = 0.7f)
                                                        else Color.White.copy(alpha = 0.12f)
                                                    ),
                                                    pillShape
                                                )
                                                .clickable { onSelectPhoneGridColumns(cols) }
                                                .padding(vertical = 8.dp, horizontal = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = label,
                                                color = if (selected) Color.White else TextSecondary,
                                                fontSize = 11.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (hasActiveFilter) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(blockShape)
                                    .background(blockBg)
                                    .border(blockBorder, blockShape)
                            ) {
                                FilterGlassRow(
                                    onClick = onResetFilters,
                                    selected = false,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 11.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = tr("Сбросить всё", "Reset all"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            FilterSubScreen.SORT -> {
                FilterSubHeader(
                    title = "Ориентация и сортировка",
                    onBack = { onSubScreenChange(FilterSubScreen.MAIN) }
                )
                Spacer(Modifier.height(12.dp))
                val sortOptions = listOf(
                    SortOrder.DEFAULT to "По умолчанию",
                    SortOrder.POPULAR to "Популярные",
                    SortOrder.NEWEST to "Новинки",
                    SortOrder.TOP_RATED to "Топ"
                )
                val blockShape = RoundedCornerShape(16.dp)
                val blockBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Orientation block (rounded thin glass outline)
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(blockShape)
                                .background(Color.White.copy(alpha = 0.03f))
                                .border(blockBorder, blockShape)
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Ориентация",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)
                            )
                            ContentOrientation.entries.forEachIndexed { idx, orientation ->
                                FilterOptionRow(
                                    title = orientation.label,
                                    selected = selectedOrientation == orientation,
                                    modifier = if (idx == 0) Modifier.focusRequester(firstItemFocus) else Modifier,
                                    onClick = { onSelectOrientation(orientation) }
                                )
                            }
                        }
                    }

                    // Sort order block (rounded thin glass outline)
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(blockShape)
                                .background(Color.White.copy(alpha = 0.03f))
                                .border(blockBorder, blockShape)
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Порядок",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)
                            )
                            sortOptions.forEach { (order, label) ->
                                FilterOptionRow(
                                    title = label,
                                    selected = selectedSort == order,
                                    onClick = { onSelectSort(order) }
                                )
                            }
                        }
                    }

                    // Collapsible Min duration block (rounded thin glass outline)
                    item {
                        var durationExpanded by remember { mutableStateOf(false) }
                        val durationChoices = listOf(0, 5, 10, 15, 20, 30)
                        val currentDurText = if (minDurationMinutes == 0) "Любая" else "От $minDurationMinutes мин"

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(blockShape)
                                .background(Color.White.copy(alpha = 0.03f))
                                .border(blockBorder, blockShape)
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Длительность",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
                            )
                            FilterGlassRow(
                                onClick = { durationExpanded = !durationExpanded },
                                selected = minDurationMinutes > 0,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = currentDurText,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Icon(
                                        imageVector = if (durationExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.72f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            AnimatedVisibility(visible = durationExpanded) {
                                Column(
                                    modifier = Modifier.padding(top = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    durationChoices.forEach { mins ->
                                        FilterOptionRow(
                                            title = if (mins == 0) "Любая" else "От $mins мин",
                                            selected = minDurationMinutes == mins,
                                            onClick = {
                                                onSelectMinDuration(mins)
                                                durationExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            FilterSubScreen.CATEGORY -> {
                val categoryListState = rememberLazyListState()
                val selectedCategoryFocus = remember { FocusRequester() }
                val selectedIdx = remember(selectedCategory, categories) {
                    if (selectedCategory == null) {
                        0
                    } else {
                        val idx = categories.indexOfFirst { it.id == selectedCategory.id }
                        if (idx >= 0) idx + 1 else 0
                    }
                }

                LaunchedEffect(selectedIdx) {
                    if (selectedIdx > 0) {
                        categoryListState.scrollToItem((selectedIdx - 2).coerceAtLeast(0))
                    }
                    delay(70)
                    runCatching { selectedCategoryFocus.requestFocus() }
                }

                FilterSubHeader(
                    title = tr("Категория", "Category"),
                    onBack = { onSubScreenChange(FilterSubScreen.MAIN) }
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    state = categoryListState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "cat_all") {
                        FilterOptionRow(
                            title = tr("Все", "All"),
                            selected = selectedCategory == null,
                            modifier = if (selectedIdx == 0) Modifier.focusRequester(selectedCategoryFocus) else Modifier,
                            onClick = { onSelectCategory(null) }
                        )
                    }
                    items(categories, key = { it.id }) { cat ->
                        val isSelected = selectedCategory?.id == cat.id
                        FilterOptionRow(
                            title = cat.title,
                            selected = isSelected,
                            modifier = if (isSelected) Modifier.focusRequester(selectedCategoryFocus) else Modifier,
                            onClick = { onSelectCategory(cat) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Crisp vector Venus (♀) + Mars (♂) gender icon for the Orientation filter block.
 */
@Composable
private fun GenderSymbolIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 1.6.dp.toPx(),
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
        val r = w * 0.21f

        // Left: Female symbol (♀) — circle + cross below
        val fCx = w * 0.30f
        val fCy = h * 0.36f
        drawCircle(color = tint, radius = r, center = androidx.compose.ui.geometry.Offset(fCx, fCy), style = stroke)
        drawLine(
            color = tint,
            start = androidx.compose.ui.geometry.Offset(fCx, fCy + r),
            end = androidx.compose.ui.geometry.Offset(fCx, h * 0.88f),
            strokeWidth = stroke.width,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = androidx.compose.ui.geometry.Offset(fCx - r * 0.65f, h * 0.72f),
            end = androidx.compose.ui.geometry.Offset(fCx + r * 0.65f, h * 0.72f),
            strokeWidth = stroke.width,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )

        // Right: Male symbol (♂) — circle + diagonal arrow top-right
        val mCx = w * 0.66f
        val mCy = h * 0.56f
        drawCircle(color = tint, radius = r, center = androidx.compose.ui.geometry.Offset(mCx, mCy), style = stroke)
        val diag = r * 0.71f
        val tipX = w * 0.90f
        val tipY = h * 0.18f
        drawLine(
            color = tint,
            start = androidx.compose.ui.geometry.Offset(mCx + diag, mCy - diag),
            end = androidx.compose.ui.geometry.Offset(tipX, tipY),
            strokeWidth = stroke.width,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = androidx.compose.ui.geometry.Offset(tipX, tipY),
            end = androidx.compose.ui.geometry.Offset(tipX - w * 0.16f, tipY),
            strokeWidth = stroke.width,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = androidx.compose.ui.geometry.Offset(tipX, tipY),
            end = androidx.compose.ui.geometry.Offset(tipX, tipY + h * 0.16f),
            strokeWidth = stroke.width,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
    }
}

/**
 * Truly borderless clean row for Filter panels on both Phone and TV (ZERO inner rectangles when unfocused).
 */
@Composable
private fun FilterGlassRow(
    onClick: () -> Unit,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    // Calm, eye-friendly smoked highlight on focus (no harsh crimson strobe when scrolling fast with TV remote!)
    val bg = when {
        focused && selected -> AccentCrimson.copy(alpha = 0.24f)
        focused -> Color.White.copy(alpha = 0.13f)
        selected -> AccentCrimson.copy(alpha = 0.14f)
        else -> Color.Transparent
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .let { m ->
                if (focused) m.border(BorderStroke(1.dp, Color.White.copy(alpha = 0.34f)), shape) else m
            }
            .focusable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
    ) {
        content()
    }
}

@Composable
private fun FilterSubHeader(
    title: String,
    onBack: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FilterGlassRow(
            onClick = onBack
        ) {
            Box(modifier = Modifier.padding(8.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Назад",
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary
        )
    }
}

@Composable
private fun FilterMenuRow(
    title: String,
    subtitle: String,
    showArrow: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    FilterGlassRow(
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showArrow) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.68f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun FilterOptionRow(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    FilterGlassRow(
        onClick = onClick,
        selected = selected,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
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

@Composable
private fun CatalogFavoriteDialog(
    item: MediaItem,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val cancelFocus = remember { FocusRequester() }
    var sawFreshPress by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(80)
        runCatching { cancelFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceDark,
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.DirectionCenter || event.key == Key.Enter) {
                        when (event.type) {
                            KeyEventType.KeyDown -> {
                                if (event.nativeKeyEvent.repeatCount > 0) {
                                    true // swallow held long-press repeats
                                } else {
                                    sawFreshPress = true
                                    false
                                }
                            }
                            KeyEventType.KeyUp -> {
                                !sawFreshPress // swallow leftover KeyUp from long-press
                            }
                            else -> false
                        }
                    } else false
                }
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = if (isFavorite) "Удалить из избранного?" else "Добавить в избранное?",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvFocusableCard(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(cancelFocus),
                        containerColor = SurfaceVariantDark,
                        focusedBorderColor = Color.White,
                        cornerRadius = 12.dp,
                        scaleOnFocus = false
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Отмена", color = TextPrimary, fontWeight = FontWeight.Medium)
                        }
                    }
                    TvFocusableCard(
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f),
                        containerColor = AccentCrimson,
                        focusedBorderColor = Color.White,
                        cornerRadius = 12.dp,
                        scaleOnFocus = false
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isFavorite) "Удалить" else "В избранное",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCard(
    item: MediaItem,
    refererUrl: String = item.pageUrl,
    isFavorite: Boolean = false,
    allowMiniPreview: Boolean = true,
    compact: Boolean = false,
    singleColumn: Boolean = false,
    isTouchPreviewActive: Boolean = false,
    onTouchPreview: () -> Unit = {},
    modifier: Modifier = Modifier,
    onLongPress: () -> Unit = {},
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    var longPressConsumed by remember { mutableStateOf(false) }

    val isHighlighted = isFocused || isTouchPreviewActive

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(item.id, singleColumn) {
                if (!singleColumn) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed }) {
                            onTouchPreview()
                        }
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.key == Key.DirectionCenter || event.key == Key.Enter) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount >= 1) {
                        if (!longPressConsumed) {
                            longPressConsumed = true
                            onLongPress()
                        }
                        true
                    } else if (event.type == KeyEventType.KeyUp && longPressConsumed) {
                        longPressConsumed = false
                        true
                    } else false
                } else if (event.type == KeyEventType.KeyDown && event.key == Key.Menu) {
                    onLongPress()
                    true
                } else false
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress
            )
            .focusable(interactionSource = interactionSource),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceDark,
        border = BorderStroke(
            width = if (isHighlighted) 2.5.dp else 1.dp,
            color = if (isHighlighted) AccentCrimson else Color.White.copy(alpha = 0.08f)
        ),
        shadowElevation = if (isHighlighted) 10.dp else 2.dp
    ) {
        var showMiniPreview by remember(item.id) { mutableStateOf(false) }

        LaunchedEffect(isFocused, isTouchPreviewActive, allowMiniPreview, item.previewVideoUrl) {
            if (allowMiniPreview && !item.previewVideoUrl.isNullOrBlank()) {
                when {
                    isTouchPreviewActive -> {
                        delay(220)
                        showMiniPreview = true
                    }
                    isFocused -> {
                        delay(850)
                        showMiniPreview = true
                    }
                    else -> {
                        showMiniPreview = false
                    }
                }
            } else {
                showMiniPreview = false
            }
        }

        val screenHeightDp = LocalConfiguration.current.screenHeightDp
        val mediaBoxModifier = if (singleColumn) {
            val targetHeight = (((screenHeightDp - 110).coerceAtLeast(460) * 0.48f) - 62f)
                .coerceIn(220f, 440f)
                .dp
            Modifier
                .fillMaxWidth()
                .height(targetHeight)
        } else {
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = mediaBoxModifier
                    .background(SurfaceVariantDark)
            ) {
                // Subtle placeholder icon shown while thumbnail loads or if external CDN times out
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = null,
                    tint = TextSecondary.copy(alpha = 0.22f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                )
                val cardContext = LocalContext.current
                val previewUrl = item.previewVideoUrl?.takeIf { it.startsWith("http") }
                var useExoFrameFallback by remember(item.id) { mutableStateOf(false) }

                if (useExoFrameFallback && previewUrl != null) {
                    ExoPlayerFrameThumbnail(
                        videoUrl = previewUrl,
                        referer = refererUrl,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    val imageRequest = remember(item.thumbnailUrl, refererUrl, singleColumn) {
                        ImageRequest.Builder(cardContext)
                            .data(item.thumbnailUrl)
                            .size(if (singleColumn) 960 else 480, if (singleColumn) 540 else 270)
                            .addHeader("Referer", refererUrl)
                            .addHeader("User-Agent", HttpClient.DEFAULT_USER_AGENT)
                            .addHeader("Accept", "image/jpeg,image/png,image/webp,*/*;q=0.8")
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        onError = { err ->
                            Log.w("KoraImg", "Failed ${item.thumbnailUrl}: ${err.result.throwable}")
                            if (previewUrl != null) {
                                useExoFrameFallback = true
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (showMiniPreview && !item.previewVideoUrl.isNullOrBlank()) {
                    CardMiniPreviewPlayer(
                        previewUrl = item.previewVideoUrl,
                        referer = refererUrl,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "В избранном",
                        tint = AccentAmber,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = if (item.isLive) 56.dp else 8.dp, top = 8.dp)
                            .size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                )

                if (item.isLive) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(LiveBadgeRed)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                item.qualityLabel?.takeIf { it.isNotBlank() }?.let { q ->
                    Text(
                        text = q,
                        color = Color.White,
                        fontSize = if (compact) 8.5.sp else 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (compact) 4.dp else 8.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 2.dp)
                    )
                }

                if (item.viewersCount != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(if (compact) 4.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(if (compact) 11.dp else 13.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = item.viewersCount.toString(),
                            color = Color.White,
                            fontSize = if (compact) 9.5.sp else 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    item.durationLabel?.takeIf { it.isNotBlank() }?.let { dur ->
                        Text(
                            text = dur,
                            color = Color.White,
                            fontSize = if (compact) 9.5.sp else 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(if (compact) 4.dp else 8.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.Black.copy(alpha = 0.7f))
                                .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Text(
                text = item.title,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
                fontSize = when {
                    compact -> 11.sp
                    singleColumn -> 14.sp
                    else -> 13.sp
                },
                lineHeight = when {
                    compact -> 14.sp
                    singleColumn -> 19.sp
                    else -> 17.sp
                },
                color = TextPrimary,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    horizontal = if (compact) 6.dp else 10.dp,
                    vertical = if (compact) 6.dp else 8.dp
                )
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun CardMiniPreviewPlayer(
    previewUrl: String,
    referer: String,
    onError: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasRenderedFrame by remember(previewUrl) { mutableStateOf(false) }

    val previewPlayer = remember(previewUrl) {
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
                repeatMode = Player.REPEAT_MODE_ONE
                setMediaItem(Media3Item.fromUri(previewUrl))
                playWhenReady = true
                prepare()
            }
    }

    LaunchedEffect(previewUrl) {
        delay(2500)
        if (!hasRenderedFrame) {
            onError()
        }
    }

    DisposableEffect(previewPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                hasRenderedFrame = true
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                onError()
            }
        }
        previewPlayer.addListener(listener)
        onDispose {
            previewPlayer.removeListener(listener)
            previewPlayer.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = previewPlayer
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        },
        modifier = modifier.alpha(if (hasRenderedFrame) 1f else 0f)
    )
}

private fun cleanCategoryTitle(raw: String): String {
    return raw
        .replace(Regex("""\s*[\(\[][\d\s\u00A0.,kKmMbB+]+[\)\]]\s*"""), " ")
        .replace(Regex("""[\s\u00A0]+\d[\d\s\u00A0.,]*[kKmMbB+]?(?:\s*(?:videos?|видео))?\s*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
}
