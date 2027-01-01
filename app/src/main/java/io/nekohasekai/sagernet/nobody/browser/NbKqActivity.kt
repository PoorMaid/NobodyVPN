package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbKqStore
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbToolNet
import io.nekohasekai.sagernet.nobody.ui.NbKit
import java.io.File

class NbKqActivity : BrowserPageActivity() {

    override val pageTitle: String = "蜥蜴快程序"

    private var catalog: List<NbKqStore.App> = emptyList()
    private var query = ""
    private var category = "全部"
    private var listHost: LinearLayout? = null
    private var chipRow: LinearLayout? = null
    private var statusView: TextView? = null
    private var busyPkg = ""
    private var statusText = ""
    private var loading = false
    private var pendingExport = ""
    private var storageStrip: LinearLayout? = null

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFrom(uri)
    }

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val pkg = pendingExport
        pendingExport = ""
        if (uri != null && pkg.isNotEmpty()) exportTo(pkg, uri)
    }

    override fun onBarExtra(bar: LinearLayout) {
        val info = TextView(this)
        info.text = "管理"
        info.textSize = 13f
        info.setTextColor(NbPalette.textSecondary(this))
        info.setPadding(dp(8), dp(2), dp(8), dp(2))
        info.setOnClickListener { showPageMenu() }
        bar.addView(info)
        val refresh = TextView(this)
        refresh.text = "刷新"
        refresh.textSize = 13f
        refresh.setTextColor(NbPalette.textSecondary(this))
        refresh.setPadding(dp(8), dp(2), dp(4), dp(2))
        refresh.setOnClickListener { loadCatalog(true) }
        bar.addView(refresh)
    }

    override fun onResume() {
        super.onResume()
        refreshStorageStrip()
    }

    private fun refreshStorageStrip() {
        val strip = storageStrip ?: return
        strip.visibility = if (NbKqStore.sharedAccessible()) android.view.View.GONE else android.view.View.VISIBLE
    }

    override fun onPageCreate() {
        section("蜥蜴快程序", "云端官方程序集，装好后在本机离线运行；每个程序有独立数据目录，每张卡片下面就是安装入口")
        val head = NbKit.card(pageBody)
        val storage = LinearLayout(this)
        storage.orientation = LinearLayout.HORIZONTAL
        storage.gravity = Gravity.CENTER_VERTICAL
        storage.setPadding(dp(12), dp(8), dp(12), dp(8))
        storage.background = NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
        val storageText = TextView(this)
        storageText.textSize = 11.5f
        storageText.setTextColor(NbPalette.textPrimary(this))
        storageText.text = "程序里的「文件管家」读不到手机文件？点右边打开「所有文件访问」权限即可"
        storage.addView(storageText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val grant = TextView(this)
        grant.text = "去开启"
        grant.textSize = 12.5f
        grant.setTextColor(NbPalette.accent(this))
        grant.setPadding(dp(10), dp(4), dp(4), dp(4))
        grant.setOnClickListener { BrowserFs.requestAll(this) }
        storage.addView(grant)
        storageStrip = storage
        head.addView(storage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        refreshStorageStrip()
        statusText = "正在读取云端目录…"
        val status = TextView(this)
        status.text = statusText
        status.textSize = 12.5f
        status.setTextColor(NbPalette.textSecondary(this))
        status.setPadding(0, 0, 0, dp(8))
        statusView = status
        head.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val row1 = LinearLayout(this)
        row1.orientation = LinearLayout.HORIZONTAL
        val check = NbKit.solidButton(row1, "检查更新") { loadCatalog(true) }
        val import = NbKit.solidButton(row1, "导入安装包") { importLauncher.launch(arrayOf("*/*")) }
        NbKit.attachAt(row1, check, 1f, 8)
        NbKit.attachAt(row1, import, 1f, 0)
        val rowParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rowParams.bottomMargin = dp(8)
        head.addView(row1, rowParams)
        val row2 = LinearLayout(this)
        row2.orientation = LinearLayout.HORIZONTAL
        val update = NbKit.solidButton(row2, "全部更新") { updateAll() }
        val exportAll = NbKit.solidButton(row2, "导出备份") { exportAll() }
        NbKit.attachAt(row2, update, 1f, 8)
        NbKit.attachAt(row2, exportAll, 1f, 0)
        head.addView(row2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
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
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        scroll.addView(chips)
        chipRow = chips
        pageBody.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        listHost = host
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint("安装包会做 SHA-256 校验；数据保存在本机，卸载即删除。装不上时会把是网络、校验还是包结构的问题写清楚")
        catalog = NbKqStore.cachedCatalog()
        rebuildChips()
        renderList()
        loadCatalog(false)
    }

    private fun loadCatalog(force: Boolean) {
        if (loading) return
        loading = true
        setStatus(if (force) "正在从云端刷新…" else "正在读取云端目录…")
        NbTask.io {
            val result = NbKqStore.catalog(force)
            val list = NbKqStore.cachedCatalog()
            NbUi.postAlive(this) {
                loading = false
                catalog = list
                setStatus(result.message + (if (result.detail.isBlank()) "" else " · " + result.detail))
                rebuildChips()
                renderList()
            }
        }
    }

    private fun setStatus(text: String) {
        statusText = text
        val view = statusView
        if (view != null) view.text = text else renderList()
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
        val installed = NbKqStore.installedApps()
        if (query.isBlank() && category == "全部") {
            NbB.section(host, "已安装", if (installed.isEmpty()) "还没有安装任何程序" else installed.size.toString() + " 个，点“打开”即可使用")
            if (installed.isEmpty()) {
                NbB.empty(host, "本机还没有安装快程序", "在下面挑一个点“安装”，或用顶部“导入安装包”选本地 .kqpg 文件")
            } else {
                for (item in installed) addRow(host, item)
            }
        }
        val key = query.lowercase()
        val items = catalog.filter { item ->
            val inCat = category == "全部" || item.category == category
            val hit = key.isEmpty() || item.name.lowercase().contains(key) || item.desc.lowercase().contains(key) ||
                item.pkg.contains(key) || item.category.contains(key)
            inCat && hit
        }
        if (items.isEmpty() && catalog.isEmpty()) {
            NbB.empty(host, "还没有拿到云端目录", "用顶部“检查更新”重试；也可以直接用“导入安装包”安装本地文件")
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
        val card = NbKit.card(host)
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(this)
        title.text = item.name
        title.textSize = 15f
        title.setTextColor(NbPalette.textPrimary(this))
        head.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val badge = TextView(this)
        badge.text = state
        badge.textSize = 12f
        badge.setTextColor(if (newer) NbPalette.accent(this) else NbPalette.textSecondary(this))
        head.addView(badge)
        card.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val meta = TextView(this)
        meta.text = item.category + " · " + item.version + (if (item.size > 0) " · " + NbToolNet.formatBytes(item.size) else "") +
            (if (item.merged.isNotEmpty()) " · 已合并 " + item.merged.size + " 个同名程序" else "")
        meta.textSize = 11.5f
        meta.setTextColor(NbPalette.textSecondary(this))
        meta.setPadding(0, dp(4), 0, 0)
        card.addView(meta)
        if (item.desc.isNotBlank()) {
            val desc = TextView(this)
            desc.text = item.desc
            desc.textSize = 12f
            desc.setTextColor(NbPalette.textSecondary(this))
            desc.setPadding(0, dp(6), 0, dp(8))
            card.addView(desc)
        }
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        val label = when {
            busyPkg == item.pkg -> "处理中…"
            newer -> "更新"
            has -> "打开"
            else -> "安装"
        }
        val primary = NbKit.solidButton(bar, label) { primaryAction(item, has, newer) }
        val menu = NbKit.solidButton(bar, "菜单") { showItemMenu(item, has, newer) }
        NbKit.attachAt(bar, primary, 1f, 8)
        NbKit.attachAt(bar, menu, 0.66f, 0)
        card.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.setOnClickListener { primaryAction(item, has, newer) }
        card.setOnLongClickListener {
            showItemMenu(item, has, newer)
            true
        }
    }

    private fun primaryAction(item: NbKqStore.App, has: Boolean, newer: Boolean) {
        when {
            busyPkg.isNotEmpty() -> NbUi.toast(this, "正在处理 " + busyPkg + "，稍等")
            newer -> install(item, true)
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
                val text = result.message + (if (result.detail.isBlank()) "" else "\n" + result.detail)
                if (result.ok) {
                    NbUi.toast(this, text)
                } else {
                    showFailure(item.name, text)
                }
                renderList()
                if (result.ok && openAfter) NbKqRunActivity.open(this, item.pkg)
            }
        }
    }

    private fun showFailure(name: String, text: String) {
        NbSheet.showDetail(
            this,
            "安装没有成功：" + name,
            "原因已经写在下面",
            text.split("\n").filter { it.isNotBlank() },
            onCopy = {
                val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                manager.setPrimaryClip(android.content.ClipData.newPlainText("kq", text))
                NbUi.toast(this, "已复制原因")
            },
        )
    }

    private fun showItemMenu(item: NbKqStore.App, has: Boolean, newer: Boolean) {
        val actions = ArrayList<NbSheet.Action>()
        if (has) {
            actions.add(NbSheet.Action(label = "打开", emphasized = true) { NbKqRunActivity.open(this, item.pkg) })
        }
        if (newer) {
            actions.add(NbSheet.Action(label = "更新到 " + item.version, emphasized = true) { install(item, false) })
            actions.add(NbSheet.Action(label = "更新并打开") { install(item, true) })
        }
        if (!has) {
            actions.add(NbSheet.Action(label = "安装并打开", emphasized = true) { install(item, true) })
            actions.add(NbSheet.Action(label = "只安装", detail = "安装完不自动打开") { install(item, false) })
        }
        if (has) {
            actions.add(NbSheet.Action(label = "导出安装包", detail = "备份成 zip，可换机再导入") { askExport(item.pkg) })
            actions.add(NbSheet.Action(label = "权限与数据", detail = "查看声明权限，逐项开关") { showPermissions(item) })
            actions.add(NbSheet.Action(label = "卸载", detail = "会删除该程序在本机的数据", danger = true) {
                NbSheet.showConfirm(this, "卸载 " + item.name, "程序本体与它的全部数据都会被删除", "卸载", "取消", danger = true) {
                    val result = NbKqStore.uninstall(item.pkg)
                    NbUi.toast(this, result.message)
                    renderList()
                }
            })
        }
        actions.add(NbSheet.Action(label = "程序信息", detail = item.pkg) { showDetail(item, has) })
        NbSheet.showMenu(this, item.name, item.desc, actions, searchable = false)
    }

    private fun showPermissions(item: NbKqStore.App) {
        val declared = NbKqStore.declaredPermissions(item.pkg)
        if (declared.isEmpty()) {
            NbSheet.showDetail(
                this,
                "权限：" + item.name,
                "宽松模式",
                listOf(
                    "这个程序的清单里没有声明任何权限，框架按宽松模式放行。",
                    "严格模式只对声明了权限清单的程序生效。",
                    "当前权限模式：" + if (NbKqStore.strictPermissions()) "严格（按声明放行）" else "宽松（全部放行）",
                ),
            )
            return
        }
        val denied = NbKqStore.deniedPermissions(item.pkg)
        val actions = ArrayList<NbSheet.Action>()
        for (key in declared) {
            actions.add(
                NbSheet.Action(
                    label = key,
                    detail = if (denied.contains(key)) "已关闭，程序调用会被拒绝" else "已允许",
                    checked = !denied.contains(key),
                    onToggle = { on ->
                        NbKqStore.setPermissionDenied(item.pkg, key, !on)
                        NbUi.toast(this, (if (on) "已允许 " else "已关闭 ") + key)
                    },
                ) { }
            )
        }
        actions.add(NbSheet.Action(label = "严格模式", detail = "只放行清单里声明的权限", checked = NbKqStore.strictPermissions(), onToggle = { on ->
            NbKqStore.setStrictPermissions(on)
            NbUi.toast(this, if (on) "已切换到严格模式" else "已切换到宽松模式")
        }) { })
        NbSheet.showMenu(this, "权限：" + item.name, "关闭后对应调用会被拒绝，程序里会看到明确的拒绝原因", actions, searchable = false)
    }

    private fun showDetail(item: NbKqStore.App, has: Boolean) {
        val lines = ArrayList<String>()
        lines.add("名称：" + item.name)
        lines.add("包名：" + item.pkg)
        lines.add("版本：" + item.version + "（内部号 " + item.vcode + "）")
        lines.add("分类：" + item.category)
        lines.add("体积：" + NbToolNet.formatBytes(item.size))
        lines.add("声明权限：" + if (item.perms.isEmpty()) "未声明" else item.perms.joinToString("、"))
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

    private fun askExport(pkg: String) {
        pendingExport = pkg
        exportLauncher.launch("NobodyKq-" + pkg + ".zip")
    }

    private fun exportTo(pkg: String, uri: Uri) {
        NbTask.io {
            val temp = File(cacheDir, "export_" + pkg + ".zip")
            val result = NbKqStore.exportPackage(pkg, temp)
            val copied = runCatching {
                if (!result.ok) return@runCatching false
                contentResolver.openOutputStream(uri)?.use { output -> temp.inputStream().use { it.copyTo(output) } } != null
            }.getOrDefault(false)
            temp.delete()
            NbUi.postAlive(this) {
                if (result.ok && copied) {
                    NbUi.toast(this, "已导出：" + result.detail)
                } else {
                    showFailure("导出安装包", if (result.ok) "写入目标文件失败，可能目标位置不可写" else result.message + "\n" + result.detail)
                }
            }
        }
    }

    private fun exportAll() {
        val installed = NbKqStore.installedApps()
        if (installed.isEmpty()) {
            NbUi.toast(this, "本机还没有安装快程序")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for (item in installed) {
            actions.add(NbSheet.Action(label = item.name, detail = item.version) { askExport(item.pkg) })
        }
        NbSheet.showMenu(this, "导出备份", "选一个程序导出成 zip，换机后再用导入安装包恢复", actions, searchable = true)
    }

    private fun importFrom(uri: Uri) {
        NbTask.io {
            val temp = File(cacheDir, "import_" + System.currentTimeMillis() + ".kqpg")
            val copied = runCatching {
                contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } } != null
            }.getOrDefault(false)
            if (!copied || temp.length() == 0L) {
                temp.delete()
                NbUi.postAlive(this) { showFailure("导入安装包", "读不到选中的文件，可能没有存储访问权限") }
                return@io
            }
            val result = NbKqStore.importFromFile(temp)
            temp.delete()
            NbUi.postAlive(this) {
                if (result.ok) {
                    NbUi.toast(this, result.message + " · " + result.detail)
                    catalog = NbKqStore.cachedCatalog()
                    rebuildChips()
                    renderList()
                } else {
                    showFailure("导入安装包", result.message + "\n" + result.detail)
                }
            }
        }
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
                var failed = 0
                for (item in pending) {
                    NbUi.postAlive(this) {
                        busyPkg = item.pkg
                        renderList()
                    }
                    val result = NbKqStore.install(item)
                    if (!result.ok) failed += 1
                    NbUi.postAlive(this) { NbUi.toast(this, item.name + "：" + if (result.ok) "已更新" else result.message) }
                }
                NbUi.postAlive(this) {
                    busyPkg = ""
                    renderList()
                    NbUi.toast(this, "更新结束，失败 " + failed + " 个")
                }
            }
        }
    }

    private fun uploadFlow() {
        val installed = NbKqStore.installedApps()
        if (installed.isEmpty()) {
            NbUi.toast(this, "本机还没有安装快程序，先装一个再上传")
            return
        }
        if (NbKqStore.uploadEndpoint().isBlank()) {
            askUploadEndpoint { uploadFlow() }
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        for (item in installed) {
            actions.add(NbSheet.Action(label = item.name, detail = item.version) { uploadOne(item.pkg, item.name) })
        }
        NbSheet.showMenu(this, "上传到云端", "把本机程序打包后传到自己的上传地址", actions, searchable = true)
    }

    private fun askUploadEndpoint(after: (() -> Unit)? = null) {
        NbSheet.showInput(
            this,
            "上传地址",
            "填一个能接收 multipart 上传的 https 地址，程序会以 file 字段上传 kqpg 包，并带上 pkg、version、sha256 等字段",
            NbKqStore.uploadEndpoint(),
            "https://example.com/upload",
            multiline = false,
        ) { value ->
            val url = value.trim()
            if (!url.startsWith("http")) {
                NbUi.toast(this, "地址要以 http 或 https 开头")
                return@showInput
            }
            NbKqStore.setUploadEndpoint(url)
            NbUi.toast(this, "上传地址已保存")
            after?.invoke()
        }
    }

    private fun uploadOne(pkg: String, name: String) {
        NbUi.toast(this, "正在打包 " + name + " …")
        NbTask.io {
            val result = NbKqStore.uploadPackage(pkg) { percent ->
                NbUi.postAlive(this) {
                    if (percent >= 100) NbUi.toast(this, name + "：已发送，正在等服务端返回")
                }
            }
            NbUi.postAlive(this) {
                if (result.ok) {
                    NbSheet.showDetail(
                        this,
                        "上传完成",
                        name,
                        listOf("包体：" + NbToolNet.formatBytes(result.bytes), "服务端返回：" + result.message.ifBlank { "无内容" }),
                    )
                } else {
                    showFailure("上传 " + name, result.message + "（HTTP " + result.code + "）")
                }
            }
        }
    }

    private fun installFromUrl() {
        NbSheet.showInput(this, "从网址安装", "安装包直链，通常以 .kqpg 结尾", "", "https://…/app.kqpg") { value ->
            val url = value.trim()
            if (!url.startsWith("http")) {
                NbUi.toast(this, "地址要以 http 或 https 开头")
            } else {
                setStatus("正在下载安装包…")
                NbTask.io {
                    val temp = File(cacheDir, "kq_url_" + System.currentTimeMillis() + ".kqpg")
                    val fetched = NbKqStore.fetch(url, temp)
                    val result = if (!fetched.ok) {
                        NbKqStore.Result(false, "下载失败", NbKqStore.failureHint(fetched.code) + " · " + fetched.message)
                    } else {
                        NbKqStore.importFromFile(temp)
                    }
                    runCatching { temp.delete() }
                    NbUi.postAlive(this) {
                        setStatus(result.message + (if (result.detail.isBlank()) "" else " · " + result.detail))
                        loadCatalog(false)
                    }
                }
            }
        }
    }

    private fun showPageMenu() {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(label = "导入安装包", detail = "选本地 .kqpg 或 zip 直接安装，不依赖网络") { importLauncher.launch(arrayOf("*/*")) })
        actions.add(NbSheet.Action(label = "从网址安装", detail = "填安装包直链，下载后自动装好") { installFromUrl() })
        actions.add(NbSheet.Action(label = "严格权限模式", detail = "只放行程序清单里声明过的权限", checked = NbKqStore.strictPermissions(), onToggle = { on ->
            NbKqStore.setStrictPermissions(on)
            NbUi.toast(this, if (on) "已切换到严格模式" else "已切换到宽松模式")
        }) { })
        actions.add(NbSheet.Action(label = "上传程序到云端", detail = if (NbKqStore.uploadEndpoint().isBlank()) "还没设置上传地址" else "传到 " + NbKqStore.uploadEndpoint().take(48)) { uploadFlow() })
        actions.add(NbSheet.Action(label = "上传地址", detail = "设置接收上传的服务器地址") { askUploadEndpoint() })
        actions.add(NbSheet.Action(label = "云端目录地址", detail = if (NbKqStore.catalogUrl() == NbKqStore.INDEX_URL) "使用官方程序集" else NbKqStore.catalogUrl().take(48)) {
            NbSheet.showInput(
                this,
                "云端目录地址",
                "指向一个 index.json，格式与官方程序集一致；留空则恢复官方地址",
                if (NbKqStore.catalogUrl() == NbKqStore.INDEX_URL) "" else NbKqStore.catalogUrl(),
                "https://example.com/kq/index.json",
            ) { value ->
                val url = value.trim()
                if (url.isBlank()) {
                    NbKqStore.clearCatalogUrl()
                    NbUi.toast(this, "已恢复官方程序集地址")
                    loadCatalog(true)
                } else if (!url.startsWith("http")) {
                    NbUi.toast(this, "地址要以 http 或 https 开头")
                } else {
                    NbKqStore.setCatalogUrl(url)
                    NbUi.toast(this, "已切换程序集地址")
                    loadCatalog(true)
                }
            }
        })
        actions.add(NbSheet.Action(label = "清理临时安装包") {
            val result = NbKqStore.clearCache()
            NbUi.toast(this, result.message)
        })
        actions.add(NbSheet.Action(label = "关于快程序", detail = "来源、校验与数据位置") {
            NbSheet.showDetail(
                this,
                "关于快程序",
                "官方程序集 · 本机离线运行",
                listOf(
                    "来源：田园蜥蜴工作室云端官方程序集，云端目录会做版本比对",
                    "校验：安装前对安装包做 SHA-256 校验，对不上就拒绝安装",
                    "位置：程序装在应用私有目录 files/kq/<包名>，数据在同目录 data 下，卸载即删除",
                    "权限：清单声明的能力逐项可控，严格模式下未声明的调用会被拒绝并给出原因",
                    "下载失败：会自动轮换多种客户端标识重试；仍被拒时写明原因，可改用导入安装包",
                ),
            )
        })
        NbSheet.showMenu(this, "快程序管理", "安装、导入、导出与权限都在这里", actions, searchable = false)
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
