package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore
import io.nekohasekai.sagernet.R

object BrowserMenuConfig {

    data class Entry(val id: String, val title: String, val icon: Int)

    val mainItems: List<Entry> = listOf(
        Entry("workbench", "工具箱", R.drawable.ic_baseline_layers_24),
        Entry("autofill", "自动填充账号", R.drawable.ic_action_lock),
        Entry("password", "密码管理", R.drawable.ic_action_lock),
        Entry("backup", "导入 / 导出", R.drawable.ic_baseline_save_24),
        Entry("account", "账号与同步", R.drawable.ic_action_copyright),
        Entry("bottombar", "底部栏定制", R.drawable.ic_baseline_layers_24),
        Entry("home_custom", "首页定制", R.drawable.ic_baseline_home_24),
        Entry("scripts", "脚本", R.drawable.ic_baseline_code_24),
        Entry("about", "关于", R.drawable.ic_action_description),
        Entry("new_tab", "新标签", R.drawable.ic_baseline_layers_24),
        Entry("recent", "恢复关闭的标签", R.drawable.ic_baseline_layers_24),
        Entry("incognito", "隐身", R.drawable.ic_action_lock),
        Entry("tabs", "标签页", R.drawable.ic_baseline_layers_24),
        Entry("a11y", "无障碍", R.drawable.ic_action_settings),
        Entry("refresh", "刷新网页", R.drawable.ic_baseline_refresh_24),
        Entry("home", "主页", R.drawable.ic_baseline_home_24),
        Entry("add_bookmark", "添加书签", R.drawable.ic_baseline_favorite_24),
        Entry("bookmarks", "书签", R.drawable.ic_nobody_star),
        Entry("history", "历史", R.drawable.ic_action_description),
        Entry("downloads", "下载", R.drawable.ic_baseline_download_24),
        Entry("archive", "保存离线页面", R.drawable.ic_action_description),
        Entry("copy_link", "复制链接", R.drawable.ic_baseline_link_24),
        Entry("download_page", "下载页面", R.drawable.ic_baseline_download_24),
        Entry("find", "页内查找", R.drawable.ic_baseline_manage_search_24),
        Entry("zoom", "缩放", R.drawable.ic_baseline_manage_search_24),
        Entry("force_copy", "自由复制", R.drawable.ic_action_copyright),
        Entry("share", "分享", R.drawable.ic_baseline_link_24),
        Entry("save_page", "保存网页", R.drawable.ic_baseline_save_24),
        Entry("source", "源码", R.drawable.ic_baseline_code_24),
        Entry("reader", "阅读模式", R.drawable.ic_action_description),
        Entry("translate", "翻译", R.drawable.ic_baseline_code_24),
        Entry("quick", "添加主页收藏", R.drawable.ic_baseline_home_24),
        Entry("immersive", "沉浸模式", R.drawable.ic_baseline_layers_24),
        Entry("video_enhance", "视频增强", R.drawable.ic_baseline_layers_24),
        Entry("window", "窗口管理", R.drawable.ic_baseline_layers_24),
        Entry("site", "网站设定", R.drawable.ic_action_settings),
        Entry("shortcut", "添加到桌面", R.drawable.ic_baseline_home_24),
        Entry("devtools", "开发工具", R.drawable.ic_baseline_code_24),
        Entry("autorefresh", "自动刷新", R.drawable.ic_baseline_refresh_24),
        Entry("adblock", "广告拦截设置", R.drawable.ic_baseline_bug_report_24),
        Entry("ai", "AI", R.drawable.ic_action_description),
        Entry("sniff", "资源嗅探", R.drawable.ic_baseline_layers_24),
        Entry("speed", "视频倍速", R.drawable.ic_baseline_layers_24),
        Entry("videodl", "视频下载", R.drawable.ic_baseline_download_24),
        Entry("pip", "小窗播放", R.drawable.ic_baseline_layers_24),
        Entry("desktop", "电脑模式", R.drawable.ic_baseline_android_24),
        Entry("adblock_toggle", "广告拦截开关", R.drawable.ic_baseline_bug_report_24),
        Entry("no_image", "无图模式", R.drawable.ic_baseline_layers_24),
        Entry("clear_history", "清除历史", R.drawable.ic_action_description),
        Entry("back", "后退", R.drawable.baseline_arrow_back_24),
        Entry("forward", "前进", R.drawable.baseline_arrow_forward_24),
        Entry("settings", "设置", R.drawable.ic_action_settings),
        Entry("otherapp", "其它应用打开", R.drawable.ic_baseline_android_24),
        Entry("print", "打印 / 保存 PDF", R.drawable.ic_baseline_save_24),
        Entry("game", "游戏模式", R.drawable.ic_baseline_layers_24),
        Entry("tts", "朗读网页", R.drawable.ic_action_description),
        Entry("set_home", "设为主页", R.drawable.ic_baseline_home_24),
    )

    val PINNED = emptySet<String>()

    val PAGE_LEVEL = setOf("add_bookmark", "bookmarks", "history", "downloads")

    val PAGE_LEVEL_ORDER = listOf("add_bookmark", "bookmarks", "history", "downloads")

    val DEFAULT_MAIN = emptyList<String>()

    val DEFAULT_SECTION = mapOf(
        "bookmarks" to "收藏与下载",
        "history" to "收藏与下载",
        "downloads" to "收藏与下载",
        "add_bookmark" to "收藏与历史",
        "archive" to "下载与离线",
        "site" to "网站管理",
        "shortcut" to "网站管理",
        "tabs" to "窗口",
        "new_tab" to "窗口",
        "recent" to "窗口",
        "incognito" to "窗口",
        "adblock_toggle" to "常用开关",
        "desktop" to "常用开关",
        "reader" to "常用开关",
        "no_image" to "常用开关",
        "clear_history" to "数据清理",
        "settings" to "设置",
    )

    private const val MAIN_VERSION = 7

    private val LEGACY_MAIN = listOf(
        "add_bookmark", "bookmarks", "history", "downloads", "site", "tabs", "new_tab",
        "incognito", "refresh", "share", "clear", "clear_history", "workbench",
    )

    private val LEGACY_MAIN_V2 = listOf(
        "add_bookmark", "bookmarks", "history", "downloads", "site", "shortcut", "tabs",
        "new_tab", "incognito", "adblock_toggle", "no_image", "clear", "clear_history",
    )

    private val LEGACY_MAIN_V4 = listOf(
        "add_bookmark", "bookmarks", "history", "downloads",
    )

    private val LEGACY_MAIN_V3 = listOf(
        "bookmarks", "history", "downloads", "add_bookmark", "site", "shortcut", "tabs",
        "new_tab", "incognito", "adblock_toggle", "no_image", "clear_history",
    )

    fun migrate() {
        val saved = parse(BrowserStore.menuMain)
        val stale = saved.isNotEmpty() && saved.contains("capture") && !saved.contains("bookmarks")
        val legacy = saved.isEmpty() || stale || saved.toSet() == LEGACY_MAIN.toSet() ||
            saved.toSet() == LEGACY_MAIN_V2.toSet() || saved.toSet() == LEGACY_MAIN_V3.toSet() ||
            saved.toSet() == LEGACY_MAIN_V4.toSet()
        val trimmed = if (legacy) emptyList() else saved.filter { it !in PAGE_LEVEL }
        val next = trimmed.joinToString(",")
        if (next != BrowserStore.menuMain) BrowserStore.menuMain = next
        if (BrowserStore.menuMainVersion < MAIN_VERSION) BrowserStore.menuMainVersion = MAIN_VERSION
    }

    fun isCustomized(): Boolean = parse(BrowserStore.menuMain).isNotEmpty()

    val longItems: List<Entry> = listOf(
        Entry("open_link", "打开链接", R.drawable.ic_baseline_link_24),
        Entry("copy_link", "复制链接", R.drawable.ic_baseline_link_24),
        Entry("download_page", "下载链接", R.drawable.ic_baseline_download_24),
        Entry("share", "分享", R.drawable.ic_baseline_link_24),
        Entry("other_app", "其它应用打开", R.drawable.ic_baseline_android_24),
        Entry("player", "外置播放器", R.drawable.ic_baseline_layers_24),
        Entry("background", "后台打开", R.drawable.ic_baseline_layers_24),
        Entry("open_image", "打开图片", R.drawable.ic_baseline_link_24),
        Entry("reverse", "以图搜图", R.drawable.ic_baseline_manage_search_24),
        Entry("save_image", "保存图片", R.drawable.ic_baseline_download_24),
        Entry("copy_image", "复制图片地址", R.drawable.ic_baseline_link_24),
        Entry("page_info", "页面信息", R.drawable.ic_action_description),
        Entry("free_copy", "自由复制", R.drawable.ic_action_copyright),
        Entry("mark_ad", "标记广告", R.drawable.ic_baseline_bug_report_24),
        Entry("new_tab", "新标签打开", R.drawable.ic_baseline_layers_24),
        Entry("copy_link_text", "复制链接文字", R.drawable.ic_action_copyright),
        Entry("qr", "识别二维码", R.drawable.ic_baseline_manage_search_24),
        Entry("viewer", "看图模式", R.drawable.ic_baseline_manage_search_24),
        Entry("share_image", "分享图片", R.drawable.ic_baseline_link_24),
        Entry("copy_bitmap", "复制图片", R.drawable.ic_action_copyright),
        Entry("download_image", "下载图片", R.drawable.ic_baseline_download_24),
    )

    private fun parse(raw: String): List<String> =
        raw.split(",").map { it.trim() }.filter { it.isNotBlank() }

    fun mainSelected(): List<String> {
        val saved = parse(BrowserStore.menuMain)
        if (saved.isEmpty()) return DEFAULT_MAIN
        val known = mainItems.map { it.id }
        return saved.filter { it in known }
    }

    fun longSelected(): List<String> {
        val saved = parse(BrowserStore.menuLong)
        if (saved.isEmpty()) return longItems.map { it.id }
        val known = longItems.map { it.id }
        return saved.filter { it in known }
    }

    fun saveMain(ids: List<String>) {
        BrowserStore.menuMain = ids.joinToString(",")
    }

    fun saveLong(ids: List<String>) {
        BrowserStore.menuLong = ids.joinToString(",")
    }

    fun resetMain() {
        BrowserStore.menuMain = ""
    }

    fun resetLong() {
        BrowserStore.menuLong = ""
    }

    fun mainTitle(id: String): String = mainItems.firstOrNull { it.id == id }?.title ?: id

    fun longTitle(id: String): String = longItems.firstOrNull { it.id == id }?.title ?: id
}