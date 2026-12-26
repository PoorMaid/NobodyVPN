package io.nekohasekai.sagernet.nobody

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import io.nekohasekai.sagernet.nobody.browser.BrowserStore

object NbLocale {

    fun target(): LocaleListCompat = when (BrowserStore.language) {
        "zh" -> LocaleListCompat.forLanguageTags("zh-CN")
        "en" -> LocaleListCompat.forLanguageTags("en")
        else -> LocaleListCompat.getEmptyLocaleList()
    }

    fun applyNow() {
        val wanted = target()
        val current = AppCompatDelegate.getApplicationLocales()
        if (current == wanted) return
        runCatching { AppCompatDelegate.setApplicationLocales(wanted) }
    }

    fun label(): String = when (BrowserStore.language) {
        "zh" -> "简体中文"
        "en" -> "English"
        else -> "跟随系统"
    }
}