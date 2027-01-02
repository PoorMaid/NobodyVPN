package io.nekohasekai.sagernet.nobody.browser

import android.app.Activity
import android.content.Intent
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

object BrowserSearchIndex {

    data class Hit(val page: String, val snippet: String, val target: Class<*>?)

    private const val PREF = "nobody_search_index_v1"
    private const val KEY = "pages"

    private val classes = ConcurrentHashMap<String, Class<*>>()
    private val recorded = HashMap<String, MutableList<String>>()
    private var loaded = false
    private val lock = Any()

    private val pages: List<Triple<String, String, Class<*>>> = listOf(
        Triple(
            "浏览器设置",
            "下拉刷新 触发区域 手势 左边缘滑动返回 隐藏状态栏 高刷新率 网页缩放 缩放比例 无图 无图模式 广告拦截 第三方 Cookie DNT 禁止追踪 HTTPS 翻译 视频播放 下载方式 内建下载器 并发 线程 限速 完成后动作 阅读模式 强制深色 首页地址 搜索引擎 标签页模式 恢复会话 撤销关闭 退出清理 屏幕保护",
            BrowserSettingsActivity::class.java,
        ),
        Triple(
            "AI 设置",
            "AI 权限 全部放开 操作页面 执行脚本 跳转与标签 改浏览器设置 下载与剪贴板 动手前确认 密钥 接口地址 模型名 提示词 内置免费通道 悬浮球 回答风格",
            BrowserAiActivity::class.java,
        ),
        Triple(
            "AI 助手",
            "让 AI 做事 指令 AI 执行 历史记录 内置站点 悬浮球 通道 测试通道",
            BrowserAiAssistantActivity::class.java,
        ),
        Triple(
            "广告拦截",
            "拦截规则 广告 弹窗 拦截 白名单 订阅规则 更新规则",
            BrowserAdBlockActivity::class.java,
        ),
        Triple(
            "手势设置",
            "手势 左边缘 右边缘 双击 长按 滑动 返回 关闭标签 新建标签 刷新",
            BrowserGestureActivity::class.java,
        ),
        Triple(
            "外观与动效",
            "主题 深色 浅色 圆角 卡片圆角 动效 动画 极光背景 字体 字号",
            BrowserAppearanceActivity::class.java,
        ),
        Triple(
            "无障碍",
            "字体放大 字号 对比度 粗体 文本缩放 朗读 高对比",
            BrowserA11yActivity::class.java,
        ),
        Triple(
            "隐私浏览设置",
            "无痕 隐身 退出清理 Cookie 清理 历史 不记录 隐私",
            BrowserPrivacyModeActivity::class.java,
        ),
        Triple(
            "指纹防护",
            "指纹 反跟踪 画布 Canvas WebGL 时区 语言 屏幕",
            BrowserFingerprintActivity::class.java,
        ),
        Triple(
            "网页翻译",
            "翻译 逐段 原文 目标语言 引擎",
            BrowserTranslateActivity::class.java,
        ),
        Triple(
            "开发者工具",
            "DOM 检查 控制台 网络 请求 拦截 重发 抓包 调试",
            BrowserDevtoolsActivity::class.java,
        ),
        Triple(
            "网页编辑模式",
            "编辑模式 拖动 改文字 改数值 锁定 删除元素 改样式 透明度 层级 还原元素 页面数据台 网络拦截",
            BrowserEditorActivity::class.java,
        ),
        Triple(
            "脚本大全",
            "脚本 用户脚本 安装 管理 运行 JS",
            BrowserScriptLibActivity::class.java,
        ),
        Triple(
            "规则订阅",
            "规则 订阅 广告规则 hosts 分流",
            BrowserRulesActivity::class.java,
        ),
        Triple(
            "增强功能",
            "增强 实验 功能开关 媒体 嗅探 悬浮窗 画中画",
            BrowserExtrasActivity::class.java,
        ),
        Triple(
            "资源嗅探",
            "嗅探 检测 媒体 视频 音频 下载 链接 抓取",
            BrowserSniffActivity::class.java,
        ),
        Triple(
            "下载任务",
            "下载 任务 进度 速度 暂停 继续 重试 限速 分片",
            BrowserDownloaderActivity::class.java,
        ),
        Triple(
            "稍后读",
            "稍后读 收藏 待读 离线 保存",
            BrowserReadLaterActivity::class.java,
        ),
        Triple(
            "定制菜单",
            "菜单 定制 按钮 排序 显示 隐藏",
            BrowserMenuActivity::class.java,
        ),
        Triple(
            "数据与同步",
            "备份 恢复 同步 导入 导出 书签 历史",
            BrowserBackupActivity::class.java,
        ),
        Triple(
            "音乐播放器",
            "音乐 播放 在线 下载 歌 歌词 音源 榜单 搜索 队列 倍速 定时 音游 律动轨道",
            NbMusicActivity::class.java,
        ),
        Triple(
            "音源管理",
            "音源 接口 聚音 网易 酷我 云曲库 320K Audius 启用 关闭",
            NbMusicSourceActivity::class.java,
        ),
        Triple(
            "蜥蜴快程序",
            "快程序 一键安装 一键卸载 多选 应用 源 更新",
            NbKqActivity::class.java,
        ),
        Triple(
            "蜥蜴工具箱",
            "工具箱 工具 实用 设备 传感器 二维码 计时 笔记",
            NbToolboxActivity::class.java,
        ),
        Triple(
            "免费影视",
            "影视 电影 电视剧 播放 源 缓存",
            NbVodActivity::class.java,
        ),
        Triple(
            "RSS 阅读",
            "RSS 订阅 阅读 源 抓取",
            NbRssActivity::class.java,
        ),
    )

    fun install() {
        NbSheet.crossSearch = { activity, word -> items(activity, word) }
    }

    fun register(page: String, type: Class<*>) {
        if (page.isBlank()) return
        classes[page] = type
    }

    fun record(page: String, texts: List<String>) {
        if (page.isBlank() || texts.isEmpty()) return
        val clean = texts.map { it.trim() }.filter { it.length in 2..60 }.distinct().take(160)
        if (clean.isEmpty()) return
        synchronized(lock) {
            ensureLoaded()
            recorded[page] = clean.toMutableList()
        }
        persist()
    }

    fun hits(word: String, limit: Int = 20): List<Hit> {
        val query = word.trim().lowercase()
        if (query.length < 1) return emptyList()
        val out = ArrayList<Hit>()
        val seen = HashSet<String>()
        for (page in pages) {
            val title = page.first
            val keys = page.second
            if (title.lowercase().contains(query) || keys.lowercase().contains(query)) {
                val snippet = pickSnippet(title + " " + keys, query) ?: title
                if (seen.add(title + "|" + snippet)) out.add(Hit(title, snippet, page.third))
            }
        }
        val rows = synchronized(lock) { ensureLoaded(); HashMap(recorded) }
        var rowHits = 0
        for ((page, texts) in rows) {
            if (rowHits >= limit) break
            val hit = texts.firstOrNull { it.lowercase().contains(query) } ?: continue
            if (seen.add(page + "|" + hit)) {
                out.add(Hit(page, hit, classes[page]))
                rowHits++
            }
        }
        return out.take(limit)
    }

    fun items(activity: Activity, word: String): List<NbSheet.BoardItem> =
        hits(word).map { hit ->
            NbSheet.BoardItem(
                label = short(hit.snippet),
                desc = hit.page,
                icon = R.drawable.ic_baseline_manage_search_24,
                group = "全站搜索",
            ) { open(activity, hit, word) }
        }

    fun present(activity: Activity) {
        NbSheet.showInput(
            activity,
            "搜索功能与设置",
            "输入开关名、功能名或一句话，例如：下拉刷新、无图、第三方 Cookie、AI 权限、限速。搜到的项点一下直达，并在页面上高亮那一行",
            "",
            "要搜什么",
        ) { text ->
            val word = text.trim()
            if (word.isEmpty()) return@showInput
            showHits(activity, word)
        }
    }

    fun showHits(activity: Activity, word: String) {
        val list = hits(word, 30)
        if (list.isEmpty()) {
            NbSheet.showConfirm(
                activity,
                "没有搜到「" + word + "」",
                "可以换个说法：搜索开关名（无图）、功能名（下拉刷新）、页面名（AI 设置），或者直接说你想干什么。",
                confirm = "重新搜索",
                cancel = "关闭",
            ) { present(activity) }
            return
        }
        NbSheet.showBoard(
            activity,
            "搜索「" + word + "」",
            "找到 " + list.size + " 项，点一下跳到对应页面并高亮那一行",
            list.map { hit ->
                NbSheet.BoardItem(hit.snippet, hit.page, R.drawable.ic_baseline_manage_search_24, "结果") {
                    open(activity, hit, word)
                }
            },
        )
    }

    private fun open(activity: Activity, hit: Hit, word: String) {
        val target = hit.target ?: classes[hit.page]
        if (target == null) {
            NbSheet.showConfirm(activity, hit.page, "这个页面还没登记跳转方式，先在工具面板里打开一次就能记住。", "知道了", "关闭", onConfirm = {})
            return
        }
        runCatching {
            val intent = Intent(activity, target)
            intent.putExtra(BrowserPageActivity.EXTRA_FOCUS, word)
            activity.startActivity(intent)
        }
    }

    private fun short(text: String): String = if (text.length <= 16) text else text.substring(0, 15) + "…"

    private fun pickSnippet(source: String, query: String): String? {
        val index = source.lowercase().indexOf(query)
        if (index < 0) return null
        val start = (index - 8).coerceAtLeast(0)
        val end = (index + query.length + 14).coerceAtMost(source.length)
        val piece = source.substring(start, end).replace(Regex("\\s+"), " ").trim()
        return piece.ifBlank { null }
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching {
            val raw = app.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE).getString(KEY, "")
            if (raw.isNullOrBlank()) return
            val json = JSONObject(raw)
            val names = json.keys()
            while (names.hasNext()) {
                val page = names.next()
                val array = json.optJSONArray(page) ?: continue
                val list = ArrayList<String>()
                for (index in 0 until array.length()) {
                    val text = array.optString(index)
                    if (text.isNotBlank()) list.add(text)
                }
                if (list.isNotEmpty()) recorded[page] = list
            }
        }
    }

    private fun persist() {
        runCatching {
            val json = JSONObject()
            synchronized(lock) {
                for ((page, texts) in recorded) {
                    val array = JSONArray()
                    for (text in texts) array.put(text)
                    json.put(page, array)
                }
            }
            app.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, json.toString())
                .apply()
        }
    }
}
