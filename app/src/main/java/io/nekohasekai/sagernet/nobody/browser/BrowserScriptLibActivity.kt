package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit

class BrowserScriptLibActivity : BrowserPageActivity() {

    override val pageTitle: String = "脚本大全"

    private var loading = false
    private var reqId = 0
    private var all: List<LibScript> = emptyList()
    private var error = ""
    private var note = ""
    private var online = false
    private var tried: List<Pair<String, String>> = emptyList()
    private var keyword = ""
    private var listHolder: LinearLayout? = null
    private var statusView: TextView? = null
    private var stamp = ""
    private val expanded = HashSet<String>()
    private val shown = HashMap<String, Int>()
    private val handler = NbUi.handler()
    private var searchTask: Runnable? = null

    override fun onPageCreate() {
        val seed = BrowserScriptLib.bundled()
        if (seed.isNotEmpty()) {
            all = seed
            note = "内置离线清单 · 共 " + seed.size + " 个脚本"
            online = false
        }
        build()
        refresh(true)
    }

    override fun onDestroy() {
        reqId++
        searchTask?.let { handler.removeCallbacks(it) }
        super.onDestroy()
    }

    private fun build() {
        pageBody.removeAllViews()
        listHolder = null
        statusView = null
        hint("脚本来自公开合集，装好后出现在「脚本」里，可随时停用或删除。列表断网也能用，联网后会自动更新。")
        val status = TextView(this)
        status.textSize = 12f
        status.setTextColor(NbPalette.textSecondary(this))
        status.setPadding(dp(6), dp(2), dp(6), dp(8))
        pageBody.addView(status)
        statusView = status
        row("脚本设置") { startActivity(android.content.Intent(this, BrowserScriptsActivity::class.java)) }
        row("脚本源", sourceSummary()) { pickMirror() }
        row("刷新列表", "重新拉取在线脚本清单，失败会保留当前列表") { refresh(false) }
        row("镜像状态", "看每个源这次的结果与失败原因") { showTried() }
        row("使用内置清单") { useBundled() }
        row("从剪贴板导入", "粘贴一份 scripts.json 内容，完全离线安装") { importClipboard() }
        row("自定义脚本源", if (BrowserStore.scriptLibSource.isBlank()) "当前使用公开源" else "已自定义") { editSource() }
        addSearch()
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        pageBody.addView(holder)
        listHolder = holder
        updateStatus()
        stamp = ""
        renderListSafe(true)
    }

    private fun addSearch() {
        val input = EditText(this)
        input.hint = "搜索脚本名称或说明"
        input.textSize = 13.5f
        input.setTextColor(NbPalette.textPrimary(this))
        input.setHintTextColor(NbPalette.textSecondary(this))
        input.setBackgroundColor(0x00000000)
        input.setText(keyword)
        input.setSelection(input.text.length)
        val cardView = card()
        cardView.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                keyword = s?.toString().orEmpty()
                searchTask?.let { handler.removeCallbacks(it) }
                val task = Runnable {
                    stamp = ""
                    renderListSafe(false)
                }
                searchTask = task
                handler.postDelayed(task, 240)
            }
        })
    }

    private fun updateStatus() {
        val view = statusView ?: return
        val head = when {
            loading -> "正在刷新在线清单…"
            online -> note
            note.isNotBlank() -> note
            else -> "还没有加载"
        }
        val detail = if (tried.isEmpty()) "" else " · " + tried.count { it.second.startsWith("可用") } + "/" + tried.size + " 个源可用"
        view.text = head + detail
    }

    private fun sourceSummary(): String {
        val custom = BrowserStore.scriptLibSource
        if (custom.isNotBlank()) return "自定义地址"
        val mirror = BrowserStore.scriptLibMirror
        if (mirror.isNotBlank()) return BrowserScriptLib.mirrorLabel(mirror)
        val last = BrowserStore.scriptLibLastGood
        if (last.isNotBlank()) return "自动 · 上次 " + BrowserScriptLib.mirrorLabel(last)
        return "自动 · 全部镜像并发"
    }

    private fun refresh(quiet: Boolean) {
        if (loading) {
            if (!quiet) toast("正在刷新，稍等")
            return
        }
        loading = true
        updateStatus()
        if (!quiet) toast("正在刷新在线清单")
        val token = ++reqId
        NbTask.io {
            val result = BrowserScriptLib.load()
            NbUi.post {
                if (!NbUi.alive(this) || token != reqId) return@post
                loading = false
                tried = result.tried
                if (result.list.isNotEmpty()) {
                    all = result.list
                    note = result.note
                    online = result.online
                    error = ""
                } else {
                    error = result.note
                    if (all.isEmpty()) note = result.note
                }
                updateStatus()
                stamp = ""
                renderListSafe(true)
                if (!quiet) toast(if (online) "已更新：" + all.size + " 个脚本" else "在线源没连上，先用内置清单；连上节点再来刷新会更快")
            }
        }
    }

    private fun showTried() {
        if (tried.isEmpty()) {
            toast("还没有这次的结果，先点「刷新列表」")
            return
        }
        val actions = tried.map { item ->
            NbSheet.Action(
                item.first,
                detail = item.second,
                badge = if (item.second.startsWith("可用")) "通" else "断",
            ) {
                NbUi.toast(this, item.first + "：" + item.second)
            }
        }
        NbSheet.showMenu(this, "镜像状态", "这次刷新每个源的结果", actions, searchable = false)
    }

    private fun pickMirror() {
        val current = BrowserStore.scriptLibMirror
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(
            "自动选择",
            checked = current.isBlank() && BrowserStore.scriptLibSource.isBlank(),
            detail = "全部镜像同时发起，谁先返回用谁，并记住可用的那个",
        ) {
            BrowserStore.scriptLibMirror = ""
            BrowserStore.scriptLibSource = ""
            toast("已切换为自动选择")
            refresh(false)
        })
        for (mirror in BrowserScriptLib.mirrors) {
            actions.add(NbSheet.Action(
                mirror.label,
                checked = current == mirror.url,
                detail = mirror.url + (if (mirror.domestic) "（国内直连）" else ""),
            ) {
                BrowserStore.scriptLibMirror = mirror.url
                BrowserStore.scriptLibSource = ""
                toast("已切换到 " + mirror.label)
                refresh(false)
            })
        }
        actions.add(NbSheet.Action("自定义地址…", detail = "自己填一个返回 JSON 的清单地址") { editSource() })
        actions.add(NbSheet.Action("测试全部镜像", detail = "逐个连一次，报告可用性与耗时") { testMirrors() })
        NbSheet.showMenu(this, "脚本源", "国内直连 GitHub 常被阻断，优先用 jsDelivr 国内与反代", actions, searchable = false)
    }

    private fun testMirrors() {
        toast("正在逐个测试镜像…")
        NbTask.io {
            val results = BrowserScriptLib.testAll()
            NbUi.post {
                if (!NbUi.alive(this)) return@post
                if (results.isEmpty()) {
                    toast("全部镜像都不通")
                    return@post
                }
                val actions = results.map { item ->
                    NbSheet.Action(
                        item.first,
                        detail = item.second,
                        badge = if (item.second.startsWith("可用")) "通" else "断",
                    ) {
                        BrowserStore.scriptLibMirror = item.third
                        BrowserStore.scriptLibSource = ""
                        toast("已切换到 " + item.first)
                        refresh(false)
                    }
                }
                NbSheet.showMenu(this, "镜像测试结果", "轻触使用某个镜像", actions, searchable = false)
            }
        }
    }

    private fun editSource() {
        val input = NbB.input(this, "https://…/scripts.json", BrowserStore.scriptLibSource)
        MaterialAlertDialogBuilder(this)
            .setTitle("自定义脚本源")
            .setMessage("填写一个返回 JSON 的脚本清单地址，留空恢复公开源。")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                BrowserStore.scriptLibSource = input.text.toString().trim()
                toast("已保存脚本源")
                refresh(false)
            }
            .show()
    }

    private fun importClipboard() {
        val text = runCatching {
            val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        }.getOrDefault("")
        if (text.isBlank() || !text.trimStart().startsWith("{")) {
            toast("剪贴板里没有脚本清单内容")
            return
        }
        val list = BrowserScriptLib.parseText(text)
        if (list.isEmpty()) {
            toast("这份内容解析不出脚本")
            return
        }
        reqId++
        loading = false
        all = list
        note = "剪贴板导入 · 共 " + list.size + " 个脚本"
        online = false
        error = ""
        tried = emptyList()
        updateStatus()
        stamp = ""
        renderListSafe(true)
        toast("已导入 " + list.size + " 个脚本")
    }

    private fun useBundled() {
        reqId++
        loading = false
        val list = BrowserScriptLib.bundled()
        all = list
        note = "内置离线清单 · 共 " + list.size + " 个脚本"
        online = false
        error = if (list.isEmpty()) "内置清单不可用" else ""
        updateStatus()
        stamp = ""
        renderListSafe(true)
        toast(if (list.isEmpty()) "内置清单读不出来" else "已切换到内置清单")
    }

    private fun renderListSafe(force: Boolean) {
        try {
            renderList(force)
        } catch (t: Throwable) {
            val holder = listHolder ?: return
            holder.removeAllViews()
            holder.addView(hintView("列表渲染异常：" + (t.message ?: t.javaClass.simpleName)))
        }
    }

    private fun renderList(force: Boolean) {
        val holder = listHolder ?: return
        val key = keyword + "|" + expanded.sorted().joinToString(",") + "|" + shown.entries.sortedBy { it.key }.joinToString(",") + "|" + all.size
        if (!force && key == stamp) return
        stamp = key
        holder.removeAllViews()
        if (all.isEmpty()) {
            val box = NbB.card(holder)
            NbB.empty(
                box,
                "脚本库暂无可显示内容",
                if (error.isBlank()) "在线清单尚未拉取成功，可先载入内置清单再刷新" else error,
            )
            val bundled = NbB.solidButton(box, "载入内置清单") { useBundled() }
            NbKit.attach(box, bundled, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            NbB.button(box, "重新拉取在线清单") { refresh(false) }
            NbB.button(box, "查看镜像状态") { showTried() }
            return
        }
        val filtered = if (keyword.isBlank()) all else all.filter {
            it.name.contains(keyword, true) || it.description.contains(keyword, true)
        }
        if (filtered.isEmpty()) {
            holder.addView(hintView("没有匹配「" + keyword + "」的脚本"))
            return
        }
        val groups = filtered.groupBy { BrowserScriptLib.categorize(it.name, it.description) }
        val counter = TextView(this)
        counter.text = "共 " + filtered.size + " 个脚本 · " + groups.size + " 类"
        counter.textSize = 12f
        counter.setTextColor(NbPalette.textSecondary(this))
        counter.setPadding(dp(6), dp(4), dp(6), dp(6))
        holder.addView(counter)
        for ((category, items) in groups) {
            val open = expanded.contains(category) || keyword.isNotBlank()
            val limit = if (open) (shown[category] ?: PAGE) else PAGE
            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = android.view.Gravity.CENTER_VERTICAL
            head.setPadding(dp(6), dp(12), dp(6), dp(6))
            val title = TextView(this)
            title.text = category
            title.textSize = 13f
            title.typeface = Typeface.DEFAULT_BOLD
            title.setTextColor(NbPalette.accent(this))
            head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val badge = TextView(this)
            badge.text = items.size.toString() + (if (open) " 个  ▾" else " 个  ▸")
            badge.textSize = 12f
            badge.setTextColor(NbPalette.textSecondary(this))
            head.addView(badge)
            if (keyword.isBlank()) {
                head.setOnClickListener {
                    if (open) {
                        expanded.remove(category)
                        shown.remove(category)
                    } else {
                        expanded.add(category)
                        shown[category] = PAGE
                    }
                    stamp = ""
                    renderListSafe(false)
                }
            }
            holder.addView(head)
            for (item in items.take(limit.coerceAtMost(items.size))) {
                scriptRow(holder, item)
            }
            val rest = items.size - limit.coerceAtMost(items.size)
            if (rest > 0) {
                holder.addView(NbB.action(holder, "再看 " + minOf(rest, PAGE) + " 个（还剩 " + rest + " 个）") {
                    shown[category] = (limit + PAGE)
                    stamp = ""
                    renderListSafe(false)
                })
            }
        }
        holder.addView(hintView(if (note.isBlank()) "数据来源：公开脚本库" else "数据来源：" + note))
    }

    private fun hintView(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 12f
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(dp(4), dp(6), dp(4), dp(6))
        return view
    }

    private fun scriptRow(holder: LinearLayout, item: LibScript) {
        val installed = ScriptStore.list().any { it.name == item.name }
        val row = NbB.row(holder, item.name, if (installed) "已安装 · 轻触重新安装" else item.description.ifBlank { "轻触查看并安装" })
        row.setOnClickListener { showInstall(item) }
    }

    private fun showInstall(item: LibScript) {
        val installed = ScriptStore.list().any { it.name == item.name }
        MaterialAlertDialogBuilder(this)
            .setTitle(item.name)
            .setMessage(item.description.ifBlank { "该脚本没有写说明。" } + "\n\n安装后会立即启用，可在「脚本设置」里随时关闭。")
            .setNeutralButton("在浏览器打开") { _, _ ->
                val target = item.urls.firstOrNull()
                if (target.isNullOrBlank()) {
                    toast("这个脚本没有提供地址")
                } else {
                    startActivity(android.content.Intent(this, BrowserActivity::class.java).putExtra(BrowserActivity.EXTRA_URL, BrowserScriptLib.prettyUrl(target)))
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(if (installed) "重新安装" else "安装") { _, _ ->
                toast("开始下载")
                NbTask.io {
                    val failure = BrowserScriptLib.download(item)
                    NbUi.post {
                        if (!NbUi.alive(this)) return@post
                        toast(failure ?: ("已安装：" + item.name))
                        if (failure == null) {
                            stamp = ""
                            renderListSafe(true)
                        }
                    }
                }
            }
            .show()
    }

    private companion object {
        const val PAGE = 10
    }
}