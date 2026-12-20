package com.kora.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.kora.app.core.i18n.AppLanguage

enum class KoraDestination(
    val route: String,
    val label: String,
    val labelEn: String,
    val icon: ImageVector
) {
    SOURCES("sources", "Источники", "Sources", Icons.Rounded.GridView),
    FAVORITES("favorites", "Избранное", "Favorites", Icons.Rounded.Favorite),
    DOWNLOADS("downloads", "Загрузки", "Downloads", Icons.Rounded.Download),
    SETTINGS("settings", "Настройки", "Settings", Icons.Rounded.Settings);

    fun localizedLabel(lang: AppLanguage): String =
        if (lang == AppLanguage.EN) labelEn else label
}
