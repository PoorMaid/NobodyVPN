package io.nekohasekai.sagernet.nobody.browser

object BrowserPanels {

    const val COMMON = "常用"
    const val DEV = "开发"
    const val MORE = "更多"
    const val DEBUG = "调试"
    const val PAGE = "页面"
    const val MEDIA = "媒体"
    const val DATA = "数据"
    const val OUTPUT = "输出与保存"
    const val SETTINGS = "设置与关于"

    const val RULES = "拦截与规则"

    val SETTINGS_IDS = listOf(
        "password",
        "backup",
        "account",
        "bottombar",
        "home_custom",
        "a11y",
        "about",
    )

    fun isSecondary(id: String): Boolean = id in SETTINGS_IDS
}