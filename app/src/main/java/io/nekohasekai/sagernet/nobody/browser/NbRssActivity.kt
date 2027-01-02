package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.util.Locale

class NbRssActivity : BrowserPageActivity() {

    override val pageTitle: String = "RSS 阅读"

    private data class Feed(val title: String, val url: String, val category: String, val desc: String)

    private data class Entry(val title: String, val link: String, val date: String)

    private var categories: List<String> = emptyList()
    private var feeds: List<Feed> = emptyList()
    private var host: LinearLayout? = null
    private var stateView: TextView? = null
    private var category = "全部"
    private var keyword = ""
    private var currentFeed: Feed? = null
    private var entries: List<Entry> = emptyList()
    private var loading = false
    private var feedPage = 1
    private var entryPage = 1
    private val pageSize = 24

    override fun onBarExtra(bar: LinearLayout) {
        val add = TextView(this)
        add.text = "加源"
        add.textSize = 13f
        add.setTextColor(NbPalette.textSecondary(this))
        add.setPadding(dp(8), dp(2), dp(8), dp(2))
        add.setOnClickListener { addFeed() }
        bar.addView(add)
        val about = TextView(this)
        about.text = "说明"
        about.textSize = 13f
        about.setTextColor(NbPalette.textSecondary(this))
        about.setPadding(dp(8), dp(2), dp(4), dp(2))
        about.setOnClickListener {
            NbSheet.showDetail(
                this,
                "RSS 阅读",
                "内置 " + feeds.size + " 个公开源 · 可自行添加",
                listOf(
                    "内置的来源都是公开 RSS 地址，按分类整理，点开即拉取最新条目。",
                    "条目点一下用内置浏览器打开原文，不跳外部应用。",
                    "可以自己加源：填名称和 RSS 地址即可，会保存在本机。",
                    "拉取失败会显示 HTTP 状态或解析错误原因，不会留空白。",
                    "只在本机缓存列表，不上传任何阅读记录。",
                ),
            )
        }
        bar.addView(about)
    }

    override fun onPageCreate() {
        section("RSS 阅读", "内置公开源，按分类挑；也能自己加源")
        loadBuiltin()
        val search = NbKit.input(this, "搜索源名称或分类", "")
        search.setSingleLine(true)
        val searchCard = NbKit.card(pageBody)
        searchCard.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        io.nekohasekai.sagernet.nobody.core.NbTextGuard.attach(search) { text ->
            keyword = text.trim()
            if (currentFeed == null) renderFeeds() else renderEntries()
        }
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        scroll.addView(chips)
        pageBody.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        chipRow = chips
        rebuildChips()
        val card = NbKit.card(pageBody)
        val state = TextView(this)
        state.text = "选择下面的源开始阅读"
        state.textSize = 11.5f
        state.setTextColor(NbPalette.textSecondary(this))
        stateView = state
        card.addView(state)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        host = list
        card.addView(list)
        renderFeeds()
    }

    private var chipRow: LinearLayout? = null

    private fun loadBuiltin() {
        val text = runCatching { assets.open("rss/sources.json").bufferedReader().use { it.readText() } }.getOrNull()
        if (text == null) {
            feeds = emptyList()
            categories = emptyList()
            return
        }
        val json = runCatching { JSONObject(text) }.getOrNull()
        if (json == null) {
            feeds = emptyList()
            categories = emptyList()
            return
        }
        val cats = json.optJSONArray("c") ?: JSONArray()
        categories = (0 until cats.length()).mapNotNull { cats.optString(it).ifBlank { null } }
        val list = json.optJSONArray("f") ?: JSONArray()
        val built = ArrayList<Feed>()
        for (index in 0 until list.length()) {
            val item = list.optJSONArray(index) ?: continue
            val title = item.optString(0)
            val url = item.optString(1)
            if (title.isBlank() || !url.startsWith("http")) continue
            built.add(Feed(title, url, item.optString(2).ifBlank { "其它" }, item.optString(3)))
        }
        feeds = built + customFeeds()
    }

    private fun customFeeds(): List<Feed> {
        val raw = prefs().getString("custom", "") ?: ""
        if (raw.isBlank()) return emptyList()
        val json = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Feed>()
        for (index in 0 until json.length()) {
            val item = json.optJSONArray(index) ?: continue
            val title = item.optString(0)
            val url = item.optString(1)
            if (title.isBlank() || url.isBlank()) continue
            out.add(Feed(title, url, "我的源", "自定义添加"))
        }
        return out
    }

    private fun prefs() = getSharedPreferences("nobody_rss", Context.MODE_PRIVATE)

    private fun rebuildChips() {
        val row = chipRow ?: return
        row.removeAllViews()
        val all = listOf("全部", "我的源") + categories
        if (!all.contains(category)) category = "全部"
        for (name in all) {
            val chip = TextView(this)
            chip.text = name
            chip.textSize = 12.5f
            chip.setPadding(dp(12), dp(6), dp(12), dp(6))
            chip.gravity = Gravity.CENTER
            chip.tag = name
            chip.setOnClickListener {
                category = name
                currentFeed = null
                entries = emptyList()
                keyword = ""
                feedPage = 1
                entryPage = 1
                paintChips()
                rebuildChips()
                renderFeeds()
            }
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.rightMargin = dp(8)
            row.addView(chip, params)
        }
        paintChips()
    }

    private fun paintChips() {
        val row = chipRow ?: return
        for (index in 0 until row.childCount) {
            val chip = row.getChildAt(index) as? TextView ?: continue
            val name = chip.tag as? String ?: continue
            val active = name == category
            chip.setTextColor(if (active) NbPalette.onAccent(this) else NbPalette.textPrimary(this))
            chip.background = if (active) {
                NbKit.tintedBackground(this, NbPalette.accent(this), 12)
            } else {
                NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            }
            chip.alpha = if (active) 1f else 0.72f
        }
    }

    private fun renderFeeds() {
        val list = host ?: return
        list.removeAllViews()
        try {
            val key = keyword.lowercase()
            val matched = feeds.filter { feed ->
                val inCat = category == "全部" || feed.category == category
                val hit = key.isEmpty() || feed.title.lowercase().contains(key) ||
                    feed.category.lowercase().contains(key) || feed.url.contains(key)
                inCat && hit
            }
            stateView?.text = if (category == "全部") {
                "共 " + feeds.size + " 个源，选一个开始"
            } else {
                category + " · " + matched.size + " 个源"
            }
            if (matched.isEmpty()) {
                list.addView(emptyText("没有匹配的源", "换个关键词，点右上角「加源」也可以自己填 RSS 地址"))
                return
            }
            val total = minOf(matched.size, feedPage * pageSize)
            for (feed in matched.subList(0, total)) {
                list.addView(feedRow(list, feed))
            }
            if (total < matched.size) {
                list.addView(moreRow("还有 " + (matched.size - total) + " 个源 · 点这里继续加载") {
                    feedPage += 1
                    renderFeeds()
                })
            }
        } catch (error: Throwable) {
            list.removeAllViews()
            list.addView(emptyText("源列表渲染中断", error.message ?: error.javaClass.simpleName))
        }
    }

    private fun feedRow(parent: LinearLayout, feed: Feed): LinearLayout {
        val card = NbKit.card(parent)
        val title = TextView(this)
        title.text = feed.title
        title.textSize = 13.5f
        title.setTextColor(NbPalette.textPrimary(this))
        card.addView(title)
        val sub = TextView(this)
        sub.text = feed.category + (if (feed.desc.isBlank()) "" else " · " + feed.desc)
        sub.textSize = 11.5f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, 0)
        card.addView(sub)
        card.setOnClickListener { openFeed(feed) }
        return card
    }

    private fun moreRow(text: String, onClick: () -> Unit): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 12.5f
        view.gravity = Gravity.CENTER
        view.setTextColor(NbPalette.accent(this))
        view.setPadding(dp(6), dp(12), dp(6), dp(12))
        view.setOnClickListener { onClick() }
        return view
    }

    private fun emptyText(title: String, desc: String): TextView {
        val view = TextView(this)
        view.text = title + "\n" + desc
        view.textSize = 12.5f
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(dp(4), dp(12), dp(4), dp(12))
        return view
    }

    private fun openFeed(feed: Feed) {
        if (loading) return
        loading = true
        currentFeed = feed
        stateView?.text = "正在拉取 " + feed.title + " …"
        val list = host ?: return
        list.removeAllViews()
        NbTask.io {
            val result = fetchFeed(feed.url)
            NbUi.postAlive(this) {
                loading = false
                if (!result.first) {
                    stateView?.text = result.second
                    list.removeAllViews()
                    list.addView(emptyText("这个源没拉到内容", result.second + "\n点左上角返回列表，或换一个源"))
                    return@postAlive
                }
                val items = parse(result.second)
                if (items.isEmpty()) {
                    stateView?.text = "解析不到条目"
                    list.removeAllViews()
                    list.addView(emptyText("返回内容里没有条目", "这个地址可能不是 RSS，换一个源试试"))
                    return@postAlive
                }
                entries = items
                entryPage = 1
                renderEntries()
            }
        }
        val back = TextView(this)
        back.text = "← 返回源列表"
        back.textSize = 12.5f
        back.setTextColor(NbPalette.accent(this))
        back.setPadding(0, dp(6), 0, dp(6))
        back.setOnClickListener {
            currentFeed = null
            entries = emptyList()
            renderFeeds()
        }
        list.addView(back)
    }

    private fun renderFeeds() {
        val list = host ?: return
        list.removeAllViews()
        try {
            val key = keyword.lowercase()
            val matched = feeds.filter { feed ->
                val inCat = category == "全部" || feed.category == category
                val hit = key.isEmpty() || feed.title.lowercase().contains(key) ||
                    feed.category.lowercase().contains(key) || feed.url.contains(key)
                inCat && hit
            }
            stateView?.text = if (category == "全部") {
                "共 " + feeds.size + " 个源，选一个开始"
            } else {
                category + " · " + matched.size + " 个源"
            }
            if (matched.isEmpty()) {
                list.addView(emptyText("没有匹配的源", "换个关键词，点右上角「加源」也可以自己填 RSS 地址"))
                return
            }
            val total = minOf(matched.size, feedPage * pageSize)
            for (feed in matched.subList(0, total)) {
                list.addView(feedRow(feed))
            }
            if (total < matched.size) {
                list.addView(moreRow("还有 " + (matched.size - total) + " 个源 · 点这里继续加载") {
                    feedPage += 1
                    renderFeeds()
                })
            }
        } catch (error: Throwable) {
            list.removeAllViews()
            list.addView(emptyText("源列表渲染中断", error.message ?: error.javaClass.simpleName))
        }
    }

    private fun feedRow(feed: Feed): LinearLayout {
        val card = NbKit.card(host ?: return NbKit.card(this))
        val title = TextView(this)
        title.text = feed.title
        title.textSize = 13.5f
        title.setTextColor(NbPalette.textPrimary(this))
        card.addView(title)
        val sub = TextView(this)
        sub.text = feed.category + (if (feed.desc.isBlank()) "" else " · " + feed.desc)
        sub.textSize = 11.5f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, 0)
        card.addView(sub)
        card.setOnClickListener { openFeed(feed) }
        return card
    }

    private fun moreRow(text: String, onClick: () -> Unit): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 12.5f
        view.gravity = Gravity.CENTER
        view.setTextColor(NbPalette.accent(this))
        view.setPadding(dp(6), dp(12), dp(6), dp(12))
        view.setOnClickListener { onClick() }
        return view
    }

    private fun fetchFeed(url: String): Pair<Boolean, String> {
        val text = runCatching { BrowserMedia.fetchText(url, 20000) }.getOrElse {
            return false to ("请求失败：" + (it.message ?: it.javaClass.simpleName))
        }
        if (!text.contains("<rss") && !text.contains("<feed") && !text.contains("<rdf")) {
            return false to "返回内容不是 RSS/Atom，可能是网页或错误页"
        }
        return true to text
    }

    private fun parse(xml: String): List<Entry> {
        val out = ArrayList<Entry>()
        runCatching {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = false
            val parser = factory.newPullParser()
            parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), null)
            var title = ""
            var link = ""
            var date = ""
            var depth = 0
            var inItem = false
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name?.lowercase(Locale.US).orEmpty()
                        if (tag == "item" || tag == "entry") {
                            inItem = true
                            title = ""
                            link = ""
                            date = ""
                            depth = 0
                        } else if (inItem) {
                            depth++
                            if (tag == "link") {
                                val href = parser.getAttributeValue(null, "href")
                                if (!href.isNullOrBlank()) link = href.trim()
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inItem) {
                            pending = parser.text
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name?.lowercase(Locale.US).orEmpty()
                        if (!inItem) continue
                        if (tag == "item" || tag == "entry") {
                            inItem = false
                            if (title.isNotBlank()) out.add(Entry(title.trim(), link.trim(), date.trim()))
                        } else {
                            if (tag == "title") title = pending.orEmpty().trim()
                            if (tag == "link") {
                                val text = pending.orEmpty().trim()
                                if (link.isBlank() && text.startsWith("http")) link = text
                            }
                            if (tag == "pubdate" || tag == "published" || tag == "updated" || tag == "dc:date") date = pending.orEmpty().trim()
                            depth--
                        }
                    }
                }
                parser.next()
            }
        }
        return out
    }

    private var pending: String? = null

    private fun addFeed() {
        NbSheet.showInput(this, "添加 RSS 源", "填名称与 RSS 地址，保存在本机", "", "名称，例如：某博客", onSave = { title ->
            val name = title.trim()
            if (name.isEmpty()) {
                NbUi.toast(this, "名称不能为空")
                return@showInput
            }
            NbSheet.showInput(this, "RSS 地址", "以 https:// 开头的 feed 或 rss 地址", "", "https://example.com/feed", onSave = { url ->
                val address = url.trim()
                if (!address.startsWith("http")) {
                    NbUi.toast(this, "地址要以 http 或 https 开头")
                    return@showInput
                }
                val raw = prefs().getString("custom", "") ?: ""
                val json = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
                json.put(JSONArray().put(name).put(address))
                prefs().edit().putString("custom", json.toString()).apply()
                loadBuiltin()
                rebuildChips()
                renderFeeds()
                NbUi.toast(this, "已添加：" + name)
            })
        })
    }

    override fun onBackPressed() {
        if (currentFeed != null) {
            currentFeed = null
            entries = emptyList()
            renderFeeds()
            return
        }
        super.onBackPressed()
    }

    companion object {
        fun open(context: Context) {
            runCatching { context.startActivity(Intent(context, NbRssActivity::class.java)) }
                .onFailure { NbUi.toast(context, "无法打开 RSS 阅读") }
        }
    }
}
