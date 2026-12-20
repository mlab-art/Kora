package com.kora.app.ui.screens.favorites

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kora.app.core.i18n.LocalAppLanguage
import com.kora.app.core.i18n.AppLanguage
import com.kora.app.core.i18n.tr
import com.kora.app.core.theme.AccentAmber
import com.kora.app.core.theme.AccentCrimson
import com.kora.app.core.theme.BackgroundDark
import com.kora.app.core.theme.LiveBadgeRed
import com.kora.app.core.theme.SurfaceDark
import com.kora.app.core.theme.SurfaceVariantDark
import com.kora.app.core.theme.TextPrimary
import com.kora.app.core.theme.TextSecondary
import com.kora.app.core.ui.TvFocusableCard
import com.kora.app.core.ui.rememberAdaptiveColumns
import com.kora.app.core.ui.rememberIsAndroidTv
import com.kora.app.data.network.HttpClient
import com.kora.app.data.provider.BuiltInSources
import com.kora.app.data.provider.ProviderRegistry
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SourceType
import com.kora.app.domain.model.StreamOption
import kotlinx.coroutines.launch

private enum class FavoriteFilter(val label: String, val labelEn: String) {
    ALL("Все", "All"),
    VIDEOS("Видео", "Videos"),
    LIVE("Live-камеры", "Live Cams");

    fun localized(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else label
}

@Composable
fun FavoritesScreen(
    favorites: List<MediaItem>,
    customSources: List<MediaSource>,
    isTvOrWide: Boolean,
    onRemoveFavorite: (MediaItem) -> Unit,
    onPlayResolved: (MediaItem, List<StreamOption>, List<MediaItem>, Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf(FavoriteFilter.ALL) }
    var resolving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var itemToDelete by remember { mutableStateOf<MediaItem?>(null) }

    val filtered = remember(favorites, filter) {
        when (filter) {
            FavoriteFilter.ALL -> favorites
            FavoriteFilter.VIDEOS -> favorites.filter { !it.isLive }
            FavoriteFilter.LIVE -> favorites.filter { it.isLive }
        }
    }

    val allSources = remember(customSources) { BuiltInSources.all + customSources }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                val lang = LocalAppLanguage.current
                Text(tr("Избранное", "Favorites"), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    text = tr("Долгое нажатие на карточку — удалить из избранного", "Long-press a card to remove from favorites"),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FavoriteFilter.entries.forEach { tab ->
                        val selected = filter == tab
                        TvFocusableCard(
                            onClick = { filter = tab },
                            containerColor = if (selected) AccentCrimson else SurfaceVariantDark,
                            focusedBorderColor = Color.White,
                            cornerRadius = 12.dp,
                            scaleOnFocus = false
                        ) {
                            Text(
                                text = tab.localized(lang),
                                color = if (selected) Color.White else TextPrimary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.StarBorder,
                            contentDescription = null,
                            tint = AccentAmber,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(tr("Пока пусто", "Empty for now"), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr("Нажмите звёздочку в плеере, чтобы сохранить видео или камеру", "Tap the star in the player to save a video or cam"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                val isTv = rememberIsAndroidTv()
                val columns = rememberAdaptiveColumns(isTv = isTv, phonePreferredColumns = 2, tvColumns = 4)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(filtered, key = { it.id }) { item ->
                        FavoriteCard(
                            item = item,
                            onLongPress = { itemToDelete = item },
                            onClick = {
                                val src = allSources.firstOrNull { it.id == item.sourceId }
                                    ?: MediaSource(
                                        id = item.sourceId,
                                        name = item.sourceId,
                                        shortBadge = item.sourceId.take(2).uppercase(),
                                        baseUrl = item.pageUrl.substringBefore("/", item.pageUrl),
                                        type = if (item.isLive) SourceType.LIVE_CAM else SourceType.VIDEO,
                                        accentHex = 0xFFFF2D55,
                                        secondaryHex = 0xFF151C28
                                    )
                                val provider = ProviderRegistry.getProvider(context, src)
                                resolving = true
                                errorMsg = null
                                scope.launch {
                                    runCatching { provider.resolveStreams(item) }
                                        .onSuccess { streams ->
                                            resolving = false
                                            if (streams.isNotEmpty()) {
                                                val idx = filtered.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                                onPlayResolved(item, streams, filtered, idx)
                                            } else {
                                                errorMsg = "Не удалось получить видеопоток"
                                            }
                                        }
                                        .onFailure { err ->
                                            resolving = false
                                            errorMsg = err.message ?: "Ошибка загрузки потока"
                                        }
                                }
                            }
                        )
                    }
                }
            }
        }

        itemToDelete?.let { target ->
            DeleteFavoriteDialog(
                item = target,
                onDismiss = { itemToDelete = null },
                onConfirmDelete = {
                    onRemoveFavorite(target)
                    itemToDelete = null
                }
            )
        }

        if (resolving) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = AccentCrimson)
                    Spacer(Modifier.height(12.dp))
                    Text("Получение видеопотока...", color = TextPrimary)
                }
            }
        }

        errorMsg?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(20.dp)
            ) {
                TvFocusableCard(
                    onClick = { errorMsg = null },
                    containerColor = AccentCrimson,
                    focusedBorderColor = Color.White,
                    cornerRadius = 14.dp
                ) {
                    Text(
                        text = "$msg (нажмите, чтобы скрыть)",
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteFavoriteDialog(
    item: MediaItem,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    val cancelFocus = remember { FocusRequester() }
    var sawFreshPress by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(80)
        runCatching { cancelFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceDark,
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.DirectionCenter || event.key == Key.Enter) {
                        when (event.type) {
                            KeyEventType.KeyDown -> {
                                if (event.nativeKeyEvent.repeatCount > 0) {
                                    true
                                } else {
                                    sawFreshPress = true
                                    false
                                }
                            }
                            KeyEventType.KeyUp -> !sawFreshPress
                            else -> false
                        }
                    } else false
                }
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Удалить из избранного?", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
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
                        onClick = onConfirmDelete,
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
                            Text("Удалить", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteCard(
    item: MediaItem,
    onLongPress: () -> Unit,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    var longPressConsumed by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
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
            width = if (isFocused) 2.5.dp else 1.dp,
            color = if (isFocused) AccentCrimson else Color.White.copy(alpha = 0.08f)
        ),
        shadowElevation = if (isFocused) 10.dp else 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(SurfaceVariantDark)
            ) {
                val request = remember(item.thumbnailUrl) {
                    ImageRequest.Builder(context)
                        .data(item.thumbnailUrl)
                        .addHeader("User-Agent", HttpClient.DEFAULT_USER_AGENT)
                        .addHeader("Accept", "image/jpeg,image/png,image/webp,*/*;q=0.8")
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                        )
                )

                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = AccentAmber,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(18.dp)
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

                item.durationLabel?.takeIf { it.isNotBlank() }?.let { dur ->
                    Text(
                        text = dur,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.7f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    }
}
