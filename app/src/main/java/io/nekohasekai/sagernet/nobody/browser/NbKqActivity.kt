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
import io.nekohasekai.sagernet.nobody.core.NbKqStore
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbToolNet
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbKqActivity : BrowserPageActivity() {

    override val pageTitle: String = "蜥蜴快程序"

    private var catalog: List<NbKqStore.App> = emptyList()
    private var query = ""
    private var category = "全部"
    private var listHost: LinearLayout? = null
    private var chipRow: LinearLayout? = null
    private var busyPkg = ""
    private var statusText = ""
    private var loading = false

    override fun onBarExtra(bar: LinearLayout) {
        val refresh = TextView(this)
        refresh.text = "刷新"
        refresh.textSize = 13f
        refresh.setTextColor(NbPalette.textSecondary(this))
        refresh.setPadding(dp(8), dp(2), dp(4), dp(2))
        refresh.setOnClickListener { loadCatalog(true) }
        bar.addView(refresh)
    }

    override fun onPageCreate() {
        section("蜥蜴快程序", "云端官方程序集，安装后就在本机离线运行；每个程序都有独立数据目录与权限边界")
        val head = NbKit.card(pageBody)
        statusText = "正在读取云端目录…"
        NbB.row(head, "程序集状态", statusText)
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        val check = NbKit.solidButton(actions, "检查更新") { loadCatalog(true) }
        val update = NbKit.button(actions, "全部更新") { updateAll() }
        NbKit.attachAt(actions, check, 1f, 8)
        NbKit.attachAt(actions, update, 1f, 0)
        pageBody.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val search = NbKit.input(this, "搜索程序名或用途", "")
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
        pageBody.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        listHost = host
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint("这些程序由田园蜥蜴工作室发布，安装包会做 SHA-256 校验；数据保存在本机，卸载即删除")
        catalog = NbKqStore.cachedCatalog()
        rebuildChips()
        renderList()
        loadCatalog(false)
    }

    private fun loadCatalog(force: Boolean) {
        if (loading) return
        loading = true
        statusText = if (force) "正在从云端刷新…" else "正在读取云端目录…"
        renderList()
        NbTask.io {
            val result = NbKqStore.catalog(force)
            val list = NbKqStore.cachedCatalog()
            NbUi.postAlive(this) {
                loading = false
                catalog = list
                statusText = result.message + (if (result.detail.isBlank()) "" else " · " + result.detail)
                rebuildChips()
                renderList()
            }
        }
    }

    private fun rebuildChips() {
        val row = chipRow ?: return
        row.removeAllViews()
        val cats = listOf("全部") + NbKqStore.categories(catalog)
        if (!cats.contains(category)) category = "全部"
        for (item in cats) {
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
        paintChips()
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

    private fun renderList() {
        val host = listHost ?: return
        host.removeAllViews()
        NbB.section(host, "程序集状态", statusText)
        val installed = NbKqStore.installedApps()
        if (query.isBlank() && category == "全部" && installed.isNotEmpty()) {
            NbB.section(host, "已安装", installed.size.toString() + " 个，点开即用")
            for (item in installed) addRow(host, item)
        }
        val key = query.lowercase()
        val items = catalog.filter { item ->
            val inCat = category == "全部" || item.category == category
            val hit = key.isEmpty() || item.name.lowercase().contains(key) || item.desc.lowercase().contains(key) || item.pkg.contains(key) || item.category.contains(key)
            inCat && hit && !(query.isBlank() && category == "全部" && NbKqStore.isInstalled(item.pkg))
        }
        if (items.isEmpty() && catalog.isEmpty()) {
            NbB.empty(host, "还没有拿到云端目录", "点右上角“刷新”重试；首次使用需要联网")
            return
        }
        if (items.isNotEmpty()) {
            NbB.section(host, if (category == "全部") "全部程序" else category, items.size.toString() + " 个可安装")
            for (item in items) addRow(host, item)
        } else if (catalog.isNotEmpty()) {
            NbB.empty(host, "没有匹配的程序", "换一个关键词或分类试试")
        }
    }

    private fun addRow(host: LinearLayout, item: NbKqStore.App) {
        val has = NbKqStore.isInstalled(item.pkg)
        val newer = has && item.vcode > NbKqStore.installedVcode(item.pkg)
        val state = when {
            busyPkg == item.pkg -> "处理中…"
            newer -> "可更新"
            has -> "已安装"
            else -> NbToolNet.formatBytes(item.size)
        }
        val subtitle = item.category + " · " + item.version + (if (item.size > 0) " · " + NbToolNet.formatBytes(item.size) else "") +
            (if (item.merged.isNotEmpty()) " · 已合并 " + item.merged.size + " 个同名程序" else "")
        val row = NbB.row(host, item.name, subtitle, state) { onTap(item, has, newer) }
        row.setOnLongClickListener {
            showItemMenu(item, has, newer)
            true
        }
        if (item.desc.isNotBlank()) {
            val desc = TextView(this)
            desc.text = item.desc
            desc.textSize = 11.5f
            desc.setTextColor(NbPalette.textSecondary(this))
            desc.setPadding(dp(16), 0, dp(16), dp(10))
            host.addView(desc)
        }
    }

    private fun onTap(item: NbKqStore.App, has: Boolean, newer: Boolean) {
        when {
            busyPkg.isNotEmpty() -> NbUi.toast(this, "正在处理 " + busyPkg + "，稍等")
            newer -> showItemMenu(item, has, newer)
            has -> NbKqRunActivity.open(this, item.pkg)
            else -> install(item, true)
        }
    }

    private fun install(item: NbKqStore.App, openAfter: Boolean) {
        if (busyPkg.isNotEmpty()) return
        busyPkg = item.pkg
        renderList()
        NbTask.io {
            val result = NbKqStore.install(item)
            NbUi.postAlive(this) {
                busyPkg = ""
                NbUi.toast(this, if (result.ok) result.message else result.message + " · " + result.detail)
                renderList()
                if (result.ok && openAfter) NbKqRunActivity.open(this, item.pkg)
            }
        }
    }

    private fun showItemMenu(item: NbKqStore.App, has: Boolean, newer: Boolean) {
        val actions = ArrayList<NbSheet.Action>()
        if (has) {
            actions.add(NbSheet.Action(label = "打开", emphasized = true) { NbKqRunActivity.open(this, item.pkg) })
        }
        if (!has) {
            actions.add(NbSheet.Action(label = "安装并打开", emphasized = true) { install(item, true) })
            actions.add(NbSheet.Action(label = "只安装", detail = "安装完不自动打开") { install(item, false) })
        } else if (newer) {
            actions.add(NbSheet.Action(label = "更新到 " + item.version, emphasized = true) { install(item, false) })
        }
        if (has) {
            actions.add(NbSheet.Action(label = "卸载", detail = "会删除该程序在本机的数据", danger = true) {
                NbSheet.showConfirm(this, "卸载 " + item.name, "程序本体与它的全部数据都会被删除", "卸载", "取消", danger = true) {
                    val result = NbKqStore.uninstall(item.pkg)
                    NbUi.toast(this, result.message)
                    renderList()
                }
            })
            actions.add(NbSheet.Action(label = "占用空间", detail = NbToolNet.formatBytes(NbKqStore.sizeOnDisk(item.pkg))) { })
        }
        actions.add(NbSheet.Action(label = "程序信息", detail = item.pkg) { showDetail(item, has) })
        NbSheet.showMenu(this, item.name, item.desc, actions, searchable = false)
    }

    private fun showDetail(item: NbKqStore.App, has: Boolean) {
        val lines = ArrayList<String>()
        lines.add("名称：" + item.name)
        lines.add("包名：" + item.pkg)
        lines.add("版本：" + item.version + "（内部号 " + item.vcode + "）")
        lines.add("分类：" + item.category)
        lines.add("体积：" + NbToolNet.formatBytes(item.size))
        lines.add("权限：" + if (item.perms.isEmpty()) "未声明" else item.perms.joinToString("、"))
        lines.add("说明：" + item.desc)
        if (has) {
            lines.add("本机版本：" + NbKqStore.installedVersion(item.pkg))
            lines.add("占用空间：" + NbToolNet.formatBytes(NbKqStore.sizeOnDisk(item.pkg)))
        }
        if (item.merged.isNotEmpty()) lines.add("同名合并：" + item.merged.joinToString("、"))
        NbSheet.showDetail(this, item.name, "官方程序集条目", lines, onCopy = {
            val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("kq", item.pkg + " " + item.name + " " + item.version))
            NbUi.toast(this, "已复制")
        })
    }

    private fun updateAll() {
        if (busyPkg.isNotEmpty()) {
            NbUi.toast(this, "正在处理 " + busyPkg)
            return
        }
        val pending = catalog.filter { item -> NbKqStore.isInstalled(item.pkg) && item.vcode > NbKqStore.installedVcode(item.pkg) }
        if (pending.isEmpty()) {
            NbUi.toast(this, "已安装的程序都是最新版本")
            return
        }
        NbSheet.showConfirm(this, "更新全部", "有 " + pending.size + " 个程序可以更新，会依次下载安装", "开始更新", "取消") {
            NbTask.io {
                for (item in pending) {
                    NbUi.postAlive(this) {
                        busyPkg = item.pkg
                        renderList()
                    }
                    val result = NbKqStore.install(item)
                    NbUi.postAlive(this) { NbUi.toast(this, item.name + "：" + result.message) }
                }
                NbUi.postAlive(this) {
                    busyPkg = ""
                    renderList()
                }
            }
        }
    }

    companion object {
        fun open(context: Context) {
            try {
                context.startActivity(Intent(context, NbKqActivity::class.java))
            } catch (e: Throwable) {
                NbUi.toast(context, "无法打开快程序列表")
            }
        }
    }
}
