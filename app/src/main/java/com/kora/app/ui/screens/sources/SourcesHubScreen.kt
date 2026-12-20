package com.kora.app.ui.screens.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kora.app.core.i18n.tr
import com.kora.app.core.theme.AccentCrimson
import com.kora.app.core.theme.AccentCyan
import com.kora.app.core.theme.LiveBadgeRed
import com.kora.app.core.theme.SurfaceDark
import com.kora.app.core.theme.TextPrimary
import com.kora.app.core.theme.TextSecondary
import com.kora.app.core.ui.KoraBrandBadge
import com.kora.app.core.ui.SourceLogoBadge
import com.kora.app.core.ui.TvFocusableCard
import com.kora.app.core.ui.rememberAdaptiveColumns
import com.kora.app.core.ui.rememberIsAndroidTv
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SourceType

@Composable
fun SourcesHubScreen(
    videoSources: List<MediaSource>,
    liveCamSources: List<MediaSource>,
    isTvOrWide: Boolean,
    gridState: LazyGridState = rememberLazyGridState(),
    firstSourceFocus: FocusRequester = remember { FocusRequester() },
    leftNavFocus: FocusRequester? = null,
    lastOpenedSourceId: String? = null,
    onSourceClick: (MediaSource) -> Unit
) {
    val isTv = rememberIsAndroidTv()
    val columns = rememberAdaptiveColumns(isTv = isTv, phonePreferredColumns = 2, tvColumns = 4)
    val lastSourceFocus = remember { FocusRequester() }

    LaunchedEffect(lastOpenedSourceId, isTvOrWide) {
        // Restore TV D-Pad focus reliably (even after AnimatedContent / LazyVerticalGrid layout)
        // without jumping scroll position on Phone!
        if (isTvOrWide && lastOpenedSourceId != null) {
            val videoIdx = videoSources.indexOfFirst { it.id == lastOpenedSourceId }
            val liveIdx = liveCamSources.indexOfFirst { it.id == lastOpenedSourceId }
            val flatIndex = when {
                videoIdx >= 0 -> 2 + videoIdx
                liveIdx >= 0 -> 3 + videoSources.size + liveIdx
                else -> -1
            }
            val alreadyVisible = gridState.layoutInfo.visibleItemsInfo.any { it.index == flatIndex }
            if (flatIndex >= 0 && !alreadyVisible) {
                runCatching { gridState.scrollToItem(flatIndex) }
            }
            for (attempt in 0 until 5) {
                kotlinx.coroutines.delay(if (attempt == 0) 80L else 90L)
                val focused = runCatching {
                    lastSourceFocus.requestFocus()
                    true
                }.getOrDefault(false)
                if (focused) break
            }
        }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(columns),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = if (isTvOrWide) 28.dp else 16.dp,
            vertical = if (isTvOrWide) 24.dp else 16.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            HubHeader()
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            SectionTitle(
                title = tr("Видео", "Videos"),
                subtitle = tr("${videoSources.size} площадок", "${videoSources.size} sites")
            )
        }

        itemsIndexed(videoSources, key = { _, it -> it.id }) { index, source ->
            var cardMod: Modifier = Modifier
            if (index == 0) {
                cardMod = cardMod.focusRequester(firstSourceFocus)
            }
            if (source.id == lastOpenedSourceId) {
                cardMod = cardMod.focusRequester(lastSourceFocus)
            }
            if (leftNavFocus != null && index % columns == 0) {
                cardMod = cardMod.focusProperties { left = leftNavFocus }
            }
            SourceCard(
                source = source,
                isLastSelected = !isTvOrWide && source.id == lastOpenedSourceId,
                modifier = cardMod,
                onClick = { onSourceClick(source) }
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(Modifier.height(6.dp))
            SectionTitle(
                title = tr("Интим веб-камеры", "Live Webcams"),
                subtitle = tr("LIVE • ${liveCamSources.size} площадок", "LIVE • ${liveCamSources.size} sites")
            )
        }

        itemsIndexed(liveCamSources, key = { _, it -> it.id }) { index, source ->
            var cardMod: Modifier = Modifier
            if (source.id == lastOpenedSourceId) {
                cardMod = cardMod.focusRequester(lastSourceFocus)
            }
            if (leftNavFocus != null && index % columns == 0) {
                cardMod = cardMod.focusProperties { left = leftNavFocus }
            }
            SourceCard(
                source = source,
                isLastSelected = !isTvOrWide && source.id == lastOpenedSourceId,
                modifier = cardMod,
                onClick = { onSourceClick(source) }
            )
        }
    }
}

@Composable
private fun HubHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        KoraBrandBadge(size = 40.dp)
        Column {
            Text(
                text = "Kora",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Text(
                text = tr("Видео и Live-камеры", "Videos & Live Webcams"),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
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
    }
}

@Composable
private fun SourceCard(
    source: MediaSource,
    isLastSelected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = Color(source.accentHex)
    val secondary = Color(source.secondaryHex)

    TvFocusableCard(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(118.dp),
        containerColor = secondary,
        focusedBorderColor = accent,
        unfocusedBorderColor = if (isLastSelected) AccentCrimson else accent.copy(alpha = 0.25f)
    ) { isFocused ->
        val highlighted = isFocused || isLastSelected
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            secondary,
                            accent.copy(alpha = if (highlighted) 0.34f else 0.16f)
                        )
                    )
                )
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.align(Alignment.TopStart),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SourceLogoBadge(
                    source = source,
                    size = 46.dp,
                    cornerRadius = 12.dp
                )

                Spacer(Modifier.weight(1f))

                if (source.type == SourceType.LIVE_CAM) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(LiveBadgeRed.copy(alpha = 0.2f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(LiveBadgeRed)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "LIVE",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (source.isCustom) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = accent.copy(alpha = 0.9f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(modifier = Modifier.align(Alignment.BottomStart)) {
                Text(
                    text = source.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = source.baseUrl.removePrefix("https://").removePrefix("www."),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AddSiteCard(onClick: () -> Unit) {
    TvFocusableCard(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(118.dp),
        containerColor = SurfaceDark,
        focusedBorderColor = AccentCyan,
        unfocusedBorderColor = Color.White.copy(alpha = 0.14f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = tr("Добавить сайт", "Add Site"),
                tint = AccentCyan,
                modifier = Modifier.size(30.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = tr("Добавить сайт", "Add Site"),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = tr("Авто-парсинг видео", "Auto video parsing"),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun AddCustomSiteDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, url: String, type: SourceType) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(SourceType.VIDEO) }

    val focusManager = LocalFocusManager.current
    val urlFocus = remember { FocusRequester() }
    val nameFocus = remember { FocusRequester() }
    val videoChipFocus = remember { FocusRequester() }
    val liveChipFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }

    val canSubmit = url.isNotBlank()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SurfaceDark,
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = tr("Добавить свой сайт", "Add Custom Site"),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(tr("URL сайта (например, site.com)", "Site URL (e.g. site.com)")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(urlFocus)
                        .focusProperties { down = nameFocus }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                nameFocus.requestFocus()
                                true
                            } else {
                                false
                            }
                        }
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("Название (необязательно)", "Name (optional)")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(nameFocus)
                        .focusProperties {
                            up = urlFocus
                            down = videoChipFocus
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.DirectionDown -> {
                                        videoChipFocus.requestFocus()
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        urlFocus.requestFocus()
                                        true
                                    }
                                    else -> false
                                }
                            } else {
                                false
                            }
                        }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvFocusableCard(
                        onClick = { type = SourceType.VIDEO },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(videoChipFocus)
                            .focusProperties {
                                up = nameFocus
                                right = liveChipFocus
                                down = cancelFocus
                            },
                        containerColor = if (type == SourceType.VIDEO) {
                            AccentCrimson.copy(alpha = 0.28f)
                        } else {
                            Color.White.copy(alpha = 0.06f)
                        },
                        focusedBorderColor = AccentCrimson,
                        cornerRadius = 12.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.PlayCircle,
                                contentDescription = null,
                                tint = if (type == SourceType.VIDEO) AccentCrimson else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tr("Видео", "Videos"),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                    }

                    TvFocusableCard(
                        onClick = { type = SourceType.LIVE_CAM },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(liveChipFocus)
                            .focusProperties {
                                up = nameFocus
                                left = videoChipFocus
                                down = if (canSubmit) confirmFocus else cancelFocus
                            },
                        containerColor = if (type == SourceType.LIVE_CAM) {
                            AccentCrimson.copy(alpha = 0.28f)
                        } else {
                            Color.White.copy(alpha = 0.06f)
                        },
                        focusedBorderColor = AccentCrimson,
                        cornerRadius = 12.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = if (type == SourceType.LIVE_CAM) AccentCrimson else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tr("Live-камеры", "Live Cams"),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvFocusableCard(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(cancelFocus)
                            .focusProperties {
                                up = videoChipFocus
                                right = confirmFocus
                            },
                        containerColor = Color.White.copy(alpha = 0.08f),
                        focusedBorderColor = Color.White,
                        cornerRadius = 12.dp
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("Отмена", "Cancel"),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                    }

                    TvFocusableCard(
                        onClick = {
                            if (canSubmit) {
                                focusManager.clearFocus()
                                onConfirm(name, url, type)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(confirmFocus)
                            .focusProperties {
                                up = liveChipFocus
                                left = cancelFocus
                            },
                        containerColor = if (canSubmit) {
                            AccentCrimson
                        } else {
                            AccentCrimson.copy(alpha = 0.25f)
                        },
                        focusedBorderColor = Color.White,
                        cornerRadius = 12.dp
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("Добавить", "Add"),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (canSubmit) Color.White else TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
