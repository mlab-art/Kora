package com.kora.app.core.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf

enum class AppLanguage(val code: String, val nativeName: String) {
    RU("ru", "Русский"),
    EN("en", "English")
}

val LocalAppLanguage = compositionLocalOf { AppLanguage.RU }

@Composable
fun tr(ru: String, en: String): String =
    if (LocalAppLanguage.current == AppLanguage.EN) en else ru

fun trSync(lang: AppLanguage, ru: String, en: String): String =
    if (lang == AppLanguage.EN) en else ru
