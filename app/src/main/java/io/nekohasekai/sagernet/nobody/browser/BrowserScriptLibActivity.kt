package io.nekohasekai.sagernet.nobody.browser

import android.graphics.Typeface
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask

class BrowserScriptLibActivity : BrowserPageActivity() {

    override val pageTitle: String = "脚本大全"

    private var loading = false
    private var reqId = 0
    private var all: List<LibScript> = emptyList()
    private var error = ""
    private var note = ""
    private var keyword = ""
    private var listHolder: LinearLayout? = null
    private var stamp = ""
    private val expanded = HashSet<String>()

    override fun onPageCreate() {
        load()
    }

    private fun load() {
        if (loading) return
        loading = true
        pageBody.removeAllViews()
        hint("从公开脚本库拉取常用浏览器脚本，安装后会出现在「脚本」里，可随时停用或删除。")
        row("脚本设置") { startActivity(android.content.Intent(this, BrowserScriptsActivity::class.java)) }
        row("刷新列表") { load() }
        row("使用内置清单") { useBundled() }
        row("自定义脚本源", if (BrowserStore.scriptLibSource.isBlank()) "当前使用公开源" else "已自定义") { editSource() }
        hint("正在拉取脚本库…网络较慢时会自动改用内置清单")
        val token = ++reqId
        NbTask.io {
            val result = BrowserScriptLib.load()
            NbUi.post {
                if (!NbUi.alive(this) || token != reqId) return@post
                loading = false
                all = result.list
                note = result.note
                error = if (result.list.isEmpty()) result.note else ""
                render()
            }
        }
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
            load()
        })
        for (mirror in BrowserScriptLib.mirrors) {
            actions.add(NbSheet.Action(
                mirror.label,
                checked = current == mirror.url,
                detail = mirror.url,
            ) {
                BrowserStore.scriptLibMirror = mirror.url
                BrowserStore.scriptLibSource = ""
                toast("已切换到 " + mirror.label)
                load()
            })
        }
        actions.add(NbSheet.Action("自定义地址…", detail = "自己填一个返回 JSON 的清单地址") { editSource() })
        actions.add(NbSheet.Action("测试全部镜像", detail = "逐个连接并报告可用性与脚本数量") { testMirrors() })
        NbSheet.showMenu(this, "脚本源", "国内直连 GitHub 常被阻断，优先用 jsDelivr 与反代镜像", actions, searchable = false)
    }

    private fun testMirrors() {
        toast("正在逐个测试镜像…")
        NbTask.io {
            val results = BrowserScriptLib.mirrors.map { it.label + "：" + BrowserScriptLib.testMirror(it.url) to it.url }
            NbUi.post {
                if (!NbUi.alive(this)) return@post
                val actions = results.map { item ->
                    NbSheet.Action(item.first.substringBefore("："), detail = item.first.substringAfter("：")) {
                        BrowserStore.scriptLibMirror = item.second
                        BrowserStore.scriptLibSource = ""
                        toast("已切换到该镜像")
                        load()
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
                load()
            }
            .show()
    }

    private fun useBundled() {
        reqId++
        loading = false
        val list = BrowserScriptLib.bundled()
        all = list
        note = "内置离线清单 · 共 " + list.size + " 个脚本"
        error = if (list.isEmpty()) "内置清单不可用" else ""
        render()
    }

    private fun render() {
        pageBody.removeAllViews()
        listHolder = null
        hint(if (note.isBlank()) "脚本来自公开合集，安装后立即启用，可在「脚本设置」里停用或删除。" else "数据来源：" + note)
        row("脚本设置") { startActivity(android.content.Intent(this, BrowserScriptsActivity::class.java)) }
        row("脚本源", sourceSummary()) { pickMirror() }
        row("刷新列表") { load() }
        row("使用内置清单") { useBundled() }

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
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                keyword = s?.toString().orEmpty()
                stamp = ""
                renderList()
            }
        })

        if (all.isEmpty()) {
            hint(if (error.isBlank()) "脚本库暂时没有内容，点「刷新列表」再试" else error)
            return
        }
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        pageBody.addView(holder)
        listHolder = holder
        stamp = ""
        renderList()
    }

    private fun renderList() {
        val holder = listHolder ?: return
        val key = keyword + ":" + expanded.sorted().joinToString(",")
        if (key == stamp) return
        stamp = key
        holder.removeAllViews()
        val filtered = if (keyword.isBlank()) all else all.filter {
            it.name.contains(keyword, true) || it.description.contains(keyword, true)
        }
        if (filtered.isEmpty()) {
            holder.addView(hintView("没有匹配「" + keyword + "」的脚本"))
            return
        }
        val groups = filtered.groupBy { BrowserScriptLib.categorize(it.name, it.description) }
        holder.addView(hintView("共 " + filtered.size + " 个脚本，分 " + groups.size + " 类"))
        for ((category, items) in groups) {
            val open = expanded.contains(category) || keyword.isNotBlank()
            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            head.setPadding(dp(6), dp(12), dp(6), dp(6))
            val title = TextView(this)
            title.text = category
            title.textSize = 13f
            title.typeface = Typeface.DEFAULT_BOLD
            title.setTextColor(NbPalette.accent(this))
            head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val counter = TextView(this)
            counter.text = items.size.toString() + (if (open) " 个  ▾" else " 个  ▸")
            counter.textSize = 12f
            counter.setTextColor(NbPalette.textSecondary(this))
            head.addView(counter)
            if (keyword.isBlank()) {
                head.setOnClickListener {
                    if (open) expanded.remove(category) else expanded.add(category)
                    stamp = ""
                    renderList()
                }
            }
            holder.addView(head)
            val visible = if (open) items else items.take(6)
            for (item in visible) {
                holder.addView(scriptRow(holder, item))
            }
            if (!open && items.size > visible.size) {
                holder.addView(NbB.action(holder, "展开 " + category + "（还有 " + (items.size - visible.size) + " 个）") {
                    expanded.add(category)
                    stamp = ""
                    renderList()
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

    private fun scriptRow(holder: LinearLayout, item: LibScript): LinearLayout {
        val installed = ScriptStore.list().any { it.name == item.name }
        val row = NbB.row(holder, item.name, if (installed) "已安装 · 轻触重新安装" else item.description.ifBlank { "轻触查看并安装" })
        row.setOnClickListener { showInstall(item) }
        return row
    }

    private fun showInstall(item: LibScript) {
        MaterialAlertDialogBuilder(this)
            .setTitle(item.name)
            .setMessage(item.description.ifBlank { "该脚本没有写说明。" } + "\n\n安装后会立即启用，可在「脚本设置」里随时关闭。")
            .setNeutralButton("在浏览器打开") { _, _ ->
                val target = item.urls.firstOrNull()
                if (target.isNullOrBlank()) {
                    toast("这个脚本没有提供地址")
                } else {
                    startActivity(android.content.Intent(this, BrowserActivity::class.java).putExtra(BrowserActivity.EXTRA_URL, target))
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("安装") { _, _ ->
                toast("开始下载")
                NbTask.io {
                    val failure = BrowserScriptLib.download(item)
                    NbUi.post {
                        if (!NbUi.alive(this)) return@post
                        toast(failure ?: ("已安装：" + item.name))
                    }
                }
            }
            .show()
    }
}