package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.widget.HorizontalScrollView
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserDevtoolsActivity : BrowserPageActivity() {

    override val pageTitle: String = "开发者工具"

    private val handler = io.nekohasekai.sagernet.nobody.NbUi.handler()
    private val tabs = arrayOf("元素", "控制台", "网络", "存储")
    private val panels = arrayOfNulls<LinearLayout>(4)
    private val lists = arrayOfNulls<LinearLayout>(4)
    private val stamps = arrayOf("", "", "", "")
    private var tabIndex = 1
    private var tabBar: LinearLayout? = null
    private var consoleInput: EditText? = null
    private var domLimit = 300

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1200L)
        }
    }

    override fun onPageCreate() {
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        section("当前页面", title.ifBlank { if (url.isBlank()) "还没有打开网页" else url })
        if (url.isNotBlank()) hint(url)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        pageBody.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        tabBar = bar
        for (index in tabs.indices) {
            val chip = TextView(this)
            chip.text = tabs[index]
            chip.textSize = 13f
            chip.gravity = Gravity.CENTER
            chip.setPadding(dp(8), dp(8), dp(8), dp(8))
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.setMargins(dp(2), dp(8), dp(2), dp(6))
            bar.addView(chip, params)
            chip.setOnClickListener { switchTab(index) }
        }

        switchRow(
            "允许电脑端调试",
            "开启后可在电脑 Chrome 打开 chrome://inspect 连接本机",
            BrowserStore.allowDebug,
        ) { enabled ->
            BrowserStore.allowDebug = enabled
            android.webkit.WebView.setWebContentsDebuggingEnabled(enabled)
            toast(if (enabled) "已允许电脑端调试" else "已关闭电脑端调试")
        }

        switchRow(
            "记录页面控制台",
            "关闭后网页 console 输出不再写入列表",
            BrowserStore.consoleEnabled,
        ) { enabled ->
            BrowserStore.consoleEnabled = enabled
            toast(if (enabled) "已开启控制台记录" else "已关闭控制台记录")
        }

        switchRow(
            "全局拦截资源请求",
            "开启后连图片、样式、脚本等资源请求也会记录，会略微增加开销，不需要时请关闭",
            BrowserStore.devtoolsIntercept,
        ) { enabled ->
            BrowserStore.devtoolsIntercept = enabled
            toast(if (enabled) "已开启全局拦截，重新加载网页生效" else "已关闭全局拦截")
        }

        buildDomPanel()
        buildConsolePanel()
        buildNetPanel()
        buildStorePanel()

        switchTab(tabIndex)
    }

    private fun newPanel(): LinearLayout {
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        pageBody.addView(panel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return panel
    }

    private fun newToolbar(panel: LinearLayout): LinearLayout {
        val toolbar = LinearLayout(this)
        toolbar.orientation = LinearLayout.HORIZONTAL
        panel.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return toolbar
    }

    private fun newList(panel: LinearLayout): LinearLayout {
        val cardView = NbB.card(panel)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(10), dp(6), dp(10), dp(10))
        cardView.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return list
    }

    private fun buildDomPanel() {
        val panel = newPanel()
        panels[0] = panel
        val toolbar = newToolbar(panel)
        toolbar.addView(actionText("抓取元素树") { grabDom() })
        toolbar.addView(actionText("复制 HTML") {
            DevtoolsAgent.evaluate("document.documentElement.outerHTML") { html ->
                copyToClipboard(html)
                toast(if (html.isBlank()) "页面还没有内容" else "已复制 HTML")
            }
        })
        lists[0] = newList(panel)
    }

    private fun buildConsolePanel() {
        val panel = newPanel()
        panels[1] = panel
        val frame = NbB.card(panel)
        val input = EditText(this)
        input.hint = "输入 JavaScript，回车或点「执行」"
        input.textSize = 13f
        input.typeface = Typeface.MONOSPACE
        input.setSingleLine(false)
        input.minLines = 1
        input.maxLines = 4
        input.isVerticalScrollBarEnabled = true
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.setTextColor(NbPalette.textPrimary(this))
        input.setHintTextColor(NbPalette.textSecondary(this))
        input.setBackgroundColor(0x00000000)
        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        frame.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        line.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val runButton = NbB.solidButton(line, "执行") { runInput() }
        val runParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        runParams.leftMargin = dp(8)
        line.addView(runButton, runParams)
        input.setText(ConsoleDraft.text)
        input.setSelection(input.text.length)
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEND) {
                runInput()
                true
            } else {
                false
            }
        }
        input.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                runInput()
                true
            } else {
                false
            }
        }
        consoleInput = input

        val tip = TextView(this)
        tip.text = "回车直接运行；要换行就在「展开编辑」里写多行再保存执行。结果带耗时，输入不会丢。"
        tip.textSize = 11.5f
        tip.setTextColor(NbPalette.textSecondary(this))
        tip.setPadding(0, dp(6), 0, dp(2))
        panel.addView(tip)

        val toolbar = newToolbar(panel)
        val scroller = HorizontalScrollView(this)
        scroller.isHorizontalScrollBarEnabled = false
        val strip = LinearLayout(this)
        strip.orientation = LinearLayout.HORIZONTAL
        scroller.addView(strip)
        toolbar.addView(scroller, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        strip.addView(actionText("展开编辑") { expandEditor() })
        strip.addView(actionText("历史") { showHistory() })
        strip.addView(actionText("跳到最新") { scrollToTail() })
        strip.addView(actionText("清空") {
            BrowserConsole.clear()
            stamps[1] = ""
            refresh()
        })
        strip.addView(actionText("复制全部") {
            val dump = BrowserConsole.dump()
            if (dump.isBlank()) {
                toast("控制台是空的")
            } else {
                copyToClipboard(dump)
                toast("已复制")
            }
        })
        lists[1] = newList(panel)
    }

    private fun scrollToResults() {
        val list = lists[1] ?: return
        val cardView = list.parent as? View ?: return
        val scroll = pageBody.parent as? ScrollView ?: return
        scroll.post { scroll.smoothScrollTo(0, maxOf(0, cardView.top - dp(8))) }
    }

    private fun expandEditor() {
        val editor = EditText(this)
        editor.setText(ConsoleDraft.text)
        editor.textSize = 13f
        editor.typeface = Typeface.MONOSPACE
        editor.setTextColor(NbPalette.textPrimary(this))
        editor.setHintTextColor(NbPalette.textSecondary(this))
        editor.minLines = 8
        editor.maxLines = 16
        editor.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        editor.setPadding(dp(10), dp(8), dp(10), dp(8))
        editor.setBackgroundColor(0x00000000)
        val holder = LinearLayout(this)
        holder.setPadding(dp(8), dp(4), dp(8), dp(4))
        holder.addView(editor, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        NbUi.show(
            this,
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("编辑脚本")
                .setView(holder)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton("只保存") { _, _ ->
                    ConsoleDraft.text = editor.text.toString()
                    consoleInput?.setText(editor.text.toString().replace("\n", " "))
                    toast("已保存，点执行运行")
                }
                .setPositiveButton("保存并执行") { _, _ ->
                    ConsoleDraft.text = editor.text.toString()
                    consoleInput?.setText(editor.text.toString().replace("\n", " "))
                    runInput()
                }
        )
    }

    private fun buildNetPanel() {
        val panel = newPanel()
        panels[2] = panel
        val toolbar = newToolbar(panel)
        toolbar.addView(actionText("刷新") {
            stamps[2] = ""
            refresh()
        })
        toolbar.addView(actionText("清空") {
            DevtoolsStore.clearNet()
            stamps[2] = ""
            refresh()
        })
        lists[2] = newList(panel)
    }

    private fun buildStorePanel() {
        val panel = newPanel()
        panels[3] = panel
        val toolbar = newToolbar(panel)
        toolbar.addView(actionText("抓取存储") { grabStore() })
        toolbar.addView(actionText("清空 localStorage") {
            DevtoolsAgent.clearStore("localStorage")
            toast("已清空 localStorage")
        })
        toolbar.addView(actionText("清空 cookie") {
            DevtoolsAgent.clearStore("cookie")
            DevtoolsStore.clearStore()
            stamps[3] = ""
            refresh()
            toast("已清空 cookie")
        })
        lists[3] = newList(panel)
    }

    private fun switchTab(index: Int) {
        tabIndex = index.coerceIn(0, 3)
        for (i in panels.indices) {
            panels[i]?.visibility = if (i == tabIndex) View.VISIBLE else View.GONE
        }
        paintTabs()
        stamps[tabIndex] = ""
        refresh()
    }

    private fun paintTabs() {
        val bar = tabBar ?: return
        val accent = NbPalette.accent(this)
        val onAccent = NbPalette.onAccent(this)
        for (index in 0 until bar.childCount) {
            val chip = bar.getChildAt(index) as TextView
            if (index == tabIndex) {
                chip.setBackgroundColor(accent)
                chip.setTextColor(onAccent)
                chip.typeface = Typeface.DEFAULT_BOLD
            } else {
                chip.setBackgroundColor(0x00000000)
                chip.setTextColor(NbPalette.textSecondary(this))
                chip.typeface = Typeface.DEFAULT
            }
        }
    }

    private fun refresh() {
        val list = lists[tabIndex] ?: return
        val key = when (tabIndex) {
            0 -> DevtoolsStore.domStamp.toString() + ":" + DevtoolsStore.dom().size
            1 -> BrowserConsole.list().size.toString()
            2 -> DevtoolsStore.nets().size.toString()
            else -> DevtoolsStore.store().size.toString()
        }
        if (key == stamps[tabIndex]) return
        stamps[tabIndex] = key
        list.removeAllViews()
        when (tabIndex) {
            0 -> fillDom(list)
            1 -> fillConsole(list)
            2 -> fillNet(list)
            else -> fillStore(list)
        }
    }

    private fun fillDom(list: LinearLayout) {
        val nodes = DevtoolsStore.dom()
        if (nodes.isEmpty()) {
            list.addView(textHint("还没有抓取。点上面的「抓取元素树」，会读取当前网页的 DOM 结构。"))
            return
        }
        for (node in nodes.take(domLimit)) {
            val row = TextView(this)
            val id = if (node.id.isBlank()) "" else "#" + node.id
            val cls = if (node.classes.isBlank()) "" else "." + node.classes.trim().replace(" ", ".")
            row.text = "<" + node.tag + id + cls + ">" + if (node.text.isBlank()) "" else "  " + node.text
            row.textSize = 12f
            row.typeface = Typeface.MONOSPACE
            row.maxLines = 2
            row.setTextColor(NbPalette.textPrimary(this))
            row.setPadding(dp(node.depth * 10), dp(3), 0, dp(3))
            row.setOnClickListener { showNode(node) }
            list.addView(row)
        }
        if (nodes.size > domLimit) {
            val more = actionText("显示更多（还有 " + (nodes.size - domLimit) + " 个）") {
                domLimit += 300
                stamps[0] = ""
                refresh()
            }
            list.addView(more)
        }
    }

    private fun fillConsole(list: LinearLayout) {
        val entries = BrowserConsole.list()
        if (entries.isEmpty()) {
            list.addView(textHint("还没有日志。网页的 console 输出、脚本报错、未捕获的 Promise 异常会出现在这里。"))
            return
        }
        val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        for (item in entries.takeLast(120)) {
            val row = TextView(this)
            row.text = formatter.format(Date(item.at)) + "  [" + item.level + "]  " + item.message
            row.textSize = 12f
            row.typeface = Typeface.MONOSPACE
            row.setTextColor(
                when (item.level) {
                    "ERROR" -> NbPalette.danger(this)
                    "WARNING" -> 0xFFE0A030.toInt()
                    else -> NbPalette.textPrimary(this)
                }
            )
            row.setPadding(0, dp(3), 0, dp(3))
            list.addView(row)
        }
    }

    private fun fillNet(list: LinearLayout) {
        val entries = DevtoolsStore.nets()
        if (entries.isEmpty()) {
            list.addView(textHint("还没有网络记录。页面里的 fetch 与 XMLHttpRequest 请求会自动出现在这里。"))
            return
        }
        for (item in entries.asReversed().take(80)) {
            val row = TextView(this)
            val status = if (item.status == 0) "进行中" else item.status.toString()
            row.text = item.method + "  " + status + "  " + item.kind + "  " + item.cost + "ms  " + item.size + "B\n" + item.url
            row.textSize = 12f
            row.typeface = Typeface.MONOSPACE
            row.maxLines = 3
            row.setTextColor(
                when {
                    item.failed || item.status >= 400 -> NbPalette.danger(this)
                    item.kind == "resource" -> NbPalette.textSecondary(this)
                    else -> NbPalette.textPrimary(this)
                }
            )
            row.setPadding(0, dp(4), 0, dp(4))
            row.setOnClickListener { showNet(item) }
            list.addView(row)
        }
    }

    private fun fillStore(list: LinearLayout) {
        val items = DevtoolsStore.store()
        if (items.isEmpty()) {
            list.addView(textHint("还没有抓取。点上面的「抓取存储」，会读取当前网页的 localStorage、sessionStorage 与 cookie。"))
            return
        }
        val groups = items.groupBy { it.scope }
        for (entry in groups) {
            val title = TextView(this)
            title.text = entry.key + "  " + entry.value.size + " 项"
            title.textSize = 12.5f
            title.typeface = Typeface.DEFAULT_BOLD
            title.setTextColor(NbPalette.accent(this))
            title.setPadding(0, dp(6), 0, dp(2))
            list.addView(title)
            for (item in entry.value) {
                val row = TextView(this)
                row.text = item.key + " = " + item.value
                row.textSize = 11f
                row.typeface = Typeface.MONOSPACE
                row.maxLines = 3
                row.setTextColor(NbPalette.textPrimary(this))
                row.setPadding(0, dp(3), 0, dp(3))
                row.setOnClickListener {
                    copyToClipboard(item.value)
                    toast("已复制 " + item.key)
                }
                list.addView(row)
            }
        }
    }

    private fun showHistory() {
        if (ConsoleDraft.history.isEmpty()) {
            toast("还没有执行过脚本")
            return
        }
        val items = ConsoleDraft.history.toTypedArray()
        NbUi.show(
            this,
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("命令历史")
                .setItems(items) { _, which ->
                    consoleInput?.setText(items[which])
                    consoleInput?.setSelection(items[which].length)
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun scrollToTail() {
        val scroll = pageBody.parent as? ScrollView ?: return
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun grabDom() {
        if (DevtoolsAgent.web() == null) {
            toast("请先在浏览器打开一个网页")
            return
        }
        DevtoolsAgent.collectDom()
        domLimit = 300
        handler.postDelayed({
            if (DevtoolsStore.dom().isEmpty()) {
                toast("没有拿到元素，请在网页上刷新一次再试")
            }
        }, 1600L)
    }

    private fun grabStore() {
        if (DevtoolsAgent.web() == null) {
            toast("请先在浏览器打开一个网页")
            return
        }
        DevtoolsAgent.collectStore()
        handler.postDelayed({
            if (DevtoolsStore.store().isEmpty()) {
                toast("没有拿到存储，请在网页上刷新一次再试")
            }
        }, 1600L)
    }

    private fun runInput() {
        val code = consoleInput?.text?.toString()?.trim().orEmpty()
        if (code.isEmpty()) {
            toast("先输入要执行的脚本")
            return
        }
        if (DevtoolsAgent.web() == null) {
            toast("请先在浏览器打开一个网页")
            return
        }
        val startAt = System.currentTimeMillis()
        val script = "(function(){try{var r=eval(" + JSONObject.quote(code) + ");" +
            "if(r===undefined)return 'undefined';" +
            "if(typeof r==='object')return JSON.stringify(r);" +
            "return String(r);}catch(e){return 'Error: '+e.message;}})()"
        DevtoolsAgent.evaluate(script) { result ->
            ConsoleDraft.push(code)
            BrowserConsole.add("INFO", "> " + code, "", 0)
            BrowserConsole.add("INFO", result + "  (" + (System.currentTimeMillis() - startAt) + "ms)", "", 0)
            stamps[1] = ""
            if (NbUi.alive(this)) {
                refresh()
                scrollToResults()
            }
        }
    }

    private fun showNode(node: DomNode) {
        val body = StringBuilder()
        body.append("<").append(node.tag).append(">").append('\n')
        if (node.id.isNotBlank()) body.append("id = ").append(node.id).append('\n')
        if (node.classes.isNotBlank()) body.append("class = ").append(node.classes).append('\n')
        body.append("尺寸 = ").append(node.width).append(" × ").append(node.height).append('\n')
        if (node.text.isNotBlank()) body.append("文本 = ").append(node.text).append('\n')
        if (node.attrs.isNotBlank()) body.append("属性 = ").append(node.attrs)
        NbUi.show(
            this,
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("节点详情")
                .setMessage(body.toString())
                .setPositiveButton("关闭", null)
                .setNeutralButton("在页面高亮") { _, _ ->
                    DevtoolsAgent.highlight(node.index)
                    toast("已在页面标出该节点")
                }
        )
    }

    private fun showNet(item: NetRecord) {
        val body = StringBuilder()
        body.append("方法  ").append(item.method).append('\n')
        body.append("状态  ").append(if (item.status == 0) "没有状态码（资源请求或进行中）" else item.status.toString()).append('\n')
        body.append("耗时  ").append(item.cost).append(" ms").append('\n')
        body.append("大小  ").append(item.size).append(" B").append('\n')
        body.append("类型  ").append(item.kind).append('\n')
        body.append("地址  ").append(item.url).append("\n\n")
        if (item.response.isBlank()) body.append("没有响应内容") else body.append(item.response)
        NbUi.show(
            this,
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("请求详情")
                .setMessage(body.toString())
                .setPositiveButton("关闭", null)
                .setNeutralButton("复制") { _, _ ->
                    copyToClipboard(item.url + "\n\n" + item.response)
                }
        )
    }

    private fun textHint(content: String): TextView = TextView(this).apply {
        text = content
        textSize = 12.5f
        setTextColor(NbPalette.textSecondary(this@BrowserDevtoolsActivity))
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun actionText(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 12.5f
        setTextColor(NbPalette.accent(this@BrowserDevtoolsActivity))
        setPadding(0, dp(6), dp(18), dp(6))
        setOnClickListener { onClick() }
    }

    private fun copyToClipboard(text: String) {
        val manager = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        manager.setPrimaryClip(android.content.ClipData.newPlainText("devtools", text))
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 600L)
    }

    override fun onPause() {
        ConsoleDraft.text = consoleInput?.text?.toString().orEmpty()
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        ConsoleDraft.text = consoleInput?.text?.toString().orEmpty()
        handler.removeCallbacksAndMessages(null)
        consoleInput = null
        tabBar = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
    }
}