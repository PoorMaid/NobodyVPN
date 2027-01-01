package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbToolkit
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbToolboxActivity : BrowserPageActivity() {

    override val pageTitle: String = "蜥蜴工具箱"

    private var query = ""
    private var category = "全部"
    private var listHost: LinearLayout? = null
    private var chipRow: LinearLayout? = null

    override fun onBarExtra(bar: LinearLayout) {
        val info = TextView(this)
        info.text = "说明"
        info.textSize = 13f
        info.setTextColor(NbPalette.textSecondary(this))
        info.setPadding(dp(8), dp(2), dp(4), dp(2))
        info.setOnClickListener { showAbout() }
        bar.addView(info)
    }

    override fun onPageCreate() {
        section("蜥蜴工具箱", "共 " + NbToolkit.tools.size + " 个功能，分为 " + NbToolkit.cats.size + " 类；本机运算为主，联网项单独标注")
        val kqCard = NbKit.card(pageBody)
        NbB.row(kqCard, "快程序运行时", "云端官方程序集，安装后在本机离线运行，支持检查更新", "进入") {
            NbKqActivity.open(this)
        }
        NbB.row(kqCard, "蜥蜴小游戏", "五个离线小游戏：2048、贪吃蛇、打砖块、记忆翻牌、猜数字", "开玩") {
            NbGameActivity.open(this)
        }
        val search = NbKit.input(this, "搜索功能名或用途", "")
        search.setSingleLine(true)
        val searchCard = NbKit.card(pageBody)
        searchCard.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        io.nekohasekai.sagernet.nobody.core.NbTextGuard.attach(search) { text ->
            query = text.trim()
            renderList()
        }
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        scroll.addView(row)
        chipRow = row
        val all = listOf("全部") + NbToolkit.cats
        for (item in all) {
            val chip = TextView(this)
            chip.text = item
            chip.textSize = 13f
            chip.setPadding(dp(12), dp(7), dp(12), dp(7))
            chip.gravity = Gravity.CENTER
            chip.tag = item
            chip.setOnClickListener {
                category = item
                paintChips()
                renderList()
            }
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.rightMargin = dp(8)
            row.addView(chip, params)
        }
        pageBody.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        listHost = host
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        paintChips()
        renderList()
    }

    private fun paintChips() {
        val row = chipRow ?: return
        for (index in 0 until row.childCount) {
            val chip = row.getChildAt(index) as? TextView ?: continue
            val label = chip.tag as? String ?: continue
            val active = label == category
            chip.setTextColor(if (active) NbPalette.onAccent(this) else NbPalette.textPrimary(this))
            chip.background = if (active) {
                NbKit.tintedBackground(this, NbPalette.accent(this), 12)
            } else {
                NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            }
            chip.alpha = if (active) 1f else 0.72f
        }
    }

    private fun matched(list: List<NbToolkit.Tool>): List<NbToolkit.Tool> {
        if (query.isBlank()) return list
        val key = query.lowercase()
        return list.filter { it.keywords.lowercase().contains(key) }
    }

    private fun renderList() {
        val host = listHost ?: return
        host.removeAllViews()
        val favs = NbToolkit.favs()
        val all = NbToolkit.tools
        if (query.isBlank() && category == "全部" && favs.isNotEmpty()) {
            val items = all.filter { favs.contains(it.id) }
            if (items.isNotEmpty()) {
                NbB.section(host, "我的收藏", items.size.toString() + " 个常用功能")
                for (item in items) addRow(host, item, true)
            }
        }
        if (query.isBlank() && category == "全部") {
            val recentIds = NbToolkit.recent()
            val items = recentIds.mapNotNull { NbToolkit.byId(it) }
            if (items.isNotEmpty()) {
                NbB.section(host, "最近使用", "按使用时间排序")
                for (item in items) addRow(host, item, favs.contains(item.id))
            }
        }
        val cats = if (category == "全部") NbToolkit.cats else listOf(category)
        var total = 0
        for (cat in cats) {
            val items = matched(NbToolkit.ofCat(cat))
            if (items.isEmpty()) continue
            total += items.size
            NbB.section(host, cat, items.size.toString() + " 个功能")
            for (item in items) addRow(host, item, favs.contains(item.id))
        }
        if (total == 0) {
            NbB.empty(host, "没有匹配的功能", if (query.isBlank()) "换个分类看看" else "换一个关键词试试，例如“二维码”“汇率”“密码”")
        }
    }

    private fun addRow(host: LinearLayout, tool: NbToolkit.Tool, fav: Boolean) {
        val row = NbB.row(host, tool.title, tool.desc, if (fav) "已收藏" else null) { open(tool) }
        row.setOnLongClickListener {
            val added = NbToolkit.toggleFav(tool.id)
            NbUi.toast(this, if (added) "已收藏 " + tool.title else "已取消收藏 " + tool.title)
            renderList()
            true
        }
    }

    private fun open(tool: NbToolkit.Tool) {
        NbToolkit.touch(tool.id)
        if (tool.isWeb) {
            NbWebToolActivity.open(this, tool.title, tool.url)
            return
        }
        val page = tool.page
        if (page != null) {
            try {
                startActivity(Intent(this, page).putExtra("tool_id", tool.id))
            } catch (e: Throwable) {
                NbUi.toast(this, "无法打开该功能：" + (e.message ?: e.javaClass.simpleName))
            }
        } else {
            NbToolFormActivity.open(this, tool.id)
        }
    }

    private fun showAbout() {
        io.nekohasekai.sagernet.nobody.NbSheet.showDetail(
            this,
            "关于蜥蜴工具箱",
            "本机运算 · 无需登录",
            listOf(
                "功能总数：" + NbToolkit.tools.size + " 个，分为 " + NbToolkit.cats.size + " 个分类",
                "数据来源：编码、加密、进制、单位、历法与图像算法均在本机执行，不经过服务器",
                "联网项：汇率、IP 诊断、连通性、DNS、HTTP 调试与网速测试会访问公开接口，其余功能完全离线",
                "网页服务：网页服务类功能以官方站点为准，本页只负责打开，不在本地改写页面内容",
                "快程序：来自云端官方程序集的网页型程序，安装到本机后由内置运行环境加载，数据保存在本机目录",
                "隐私：不收集任何输入内容，笔记与待办只存在本机",
                "农历与节气：农历由系统 ICU 中国历法换算，节气采用常用近似算法",
                "星座与随机：娱乐向内容，不构成任何建议",
                "收藏：长按任意功能即可收藏或取消，收藏与最近使用会显示在首页",
            ),
            onCopy = { },
        )
    }

    companion object {
        fun open(context: Context) {
            try {
                context.startActivity(Intent(context, NbToolboxActivity::class.java))
            } catch (e: Throwable) {
                NbUi.toast(context, "无法打开工具箱")
            }
        }
    }
}
