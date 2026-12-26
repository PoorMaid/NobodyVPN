package io.nekohasekai.sagernet.nobody.browser

import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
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

    private val handler = Handler(Looper.getMainLooper())
    private var host: LinearLayout? = null
    private var tabIndex = 1
    private var consoleInput: EditText? = null
    private var stamp = ""

    private val tabs = arrayOf("元素", "控制台", "网络", "存储")

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1200L)
        }
    }

    override fun onPageCreate() {
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        section("当前页面", title.ifBlank { if (url.isBlank()) "还没有打开网页" else url })
        if (url.isNotBlank()) hint(url)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        pageBody.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        for (index in tabs.indices) {
            val chip = TextView(this)
            chip.text = tabs[index]
            chip.textSize = 13f
            chip.gravity = Gravity.CENTER
            chip.setPadding(dp(10), dp(7), dp(10), dp(7))
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.setMargins(dp(2), dp(8), dp(2), dp(4))
            bar.addView(chip, params)
            chip.setOnClickListener {
                tabIndex = index
                stamp = ""
                paintTabs(bar)
                refresh()
            }
        }
        paintTabs(bar)

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        pageBody.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        host = box

        switchRow(
            "允许电脑端调试",
            "开启后可在电脑 Chrome 打开 chrome://inspect 连接本机，手机端功能不受影响",
            BrowserStore.allowDebug,
        ) { enabled ->
            BrowserStore.allowDebug = enabled
            android.webkit.WebView.setWebContentsDebuggingEnabled(enabled)
            toast(if (enabled) "已允许电脑端调试" else "已关闭电脑端调试")
        }

        switchRow(
            "记录页面控制台",
            "关闭后网页的 console 输出不再写入列表，元素与网络功能不受影响",
            BrowserStore.consoleEnabled,
        ) { enabled ->
            BrowserStore.consoleEnabled = enabled
            toast(if (enabled) "已开启控制台记录" else "已关闭控制台记录")
        }

        hint("元素与存储需要手动抓取，控制台与网络会自动记录当前页面。")
        refresh()
    }

    private fun paintTabs(bar: LinearLayout) {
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
        val box = host ?: return
        val next = when (tabIndex) {
            0 -> "dom:" + DevtoolsStore.domStamp + ":" + DevtoolsStore.dom().size
            1 -> "log:" + BrowserConsole.list().size
            2 -> "net:" + DevtoolsStore.nets().size
            else -> "store:" + DevtoolsStore.store().size
        }
        if (next == stamp) return
        stamp = next
        box.removeAllViews()
        when (tabIndex) {
            0 -> renderDom(box)
            1 -> renderConsole(box)
            2 -> renderNet(box)
            else -> renderStore(box)
        }
    }

    private fun renderDom(box: LinearLayout) {
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        box.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        actions.addView(actionText("抓取元素树") {
            DevtoolsAgent.collectDom()
            toast("已发送抓取请求，稍后自动刷新")
        })
        actions.addView(actionText("复制 HTML") {
            DevtoolsAgent.evaluate("document.documentElement.outerHTML") { html ->
                copyToClipboard(html)
                toast(if (html.isBlank()) "页面还没有内容" else "已复制 HTML")
            }
        })

        val nodes = DevtoolsStore.dom()
        if (nodes.isEmpty()) {
            NbB.hint(box, "还没有抓取。点上面的「抓取元素树」，会读取当前网页的 DOM 结构。")
            return
        }
        val cardView = NbB.card(box)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(10), dp(6), dp(10), dp(10))
        cardView.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        for (node in nodes) {
            val row = TextView(this)
            val id = if (node.id.isBlank()) "" else "#" + node.id
            val cls = if (node.classes.isBlank()) "" else "." + node.classes.trim().replace(" ", ".")
            row.text = "<" + node.tag + id + cls + ">" + if (node.text.isBlank()) "" else "  " + node.text
            row.textSize = 11f
            row.typeface = Typeface.MONOSPACE
            row.maxLines = 2
            row.setTextColor(NbPalette.textPrimary(this))
            row.setPadding(dp(node.depth * 10), dp(3), 0, dp(3))
            row.setOnClickListener { showNode(node) }
            list.addView(row)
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
        )
    }

    private fun renderConsole(box: LinearLayout) {
        val input = EditText(this)
        input.hint = "输入 JavaScript，点执行"
        input.textSize = 13f
        input.typeface = Typeface.MONOSPACE
        input.maxLines = 3
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.setTextColor(NbPalette.textPrimary(this))
        input.setHintTextColor(NbPalette.textSecondary(this))
        input.setBackgroundColor(0x00000000)
        val frame = card()
        frame.setPadding(dp(12), dp(4), dp(12), dp(4))
        frame.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        consoleInput = input

        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        box.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        actions.addView(actionText("执行") { runInput() })
        actions.addView(actionText("清空") {
            BrowserConsole.clear()
            stamp = ""
            refresh()
        })
        actions.addView(actionText("复制全部") {
            val dump = BrowserConsole.dump()
            if (dump.isBlank()) {
                toast("控制台是空的")
            } else {
                copyToClipboard(dump)
                toast("已复制")
            }
        })

        val entries = BrowserConsole.list()
        if (entries.isEmpty()) {
            NbB.hint(box, "还没有日志。网页的 console 输出、脚本报错、未捕获的 Promise 异常会出现在这里。")
            return
        }
        val cardView = NbB.card(box)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(12), dp(6), dp(12), dp(10))
        cardView.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        for (item in entries.takeLast(120)) {
            val row = TextView(this)
            row.text = formatter.format(Date(item.at)) + "  [" + item.level + "]  " + item.message
            row.textSize = 11f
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
        val script = "(function(){try{var r=eval(" + JSONObject.quote(code) + ");" +
            "if(r===undefined)return 'undefined';" +
            "if(typeof r==='object')return JSON.stringify(r);" +
            "return String(r);}catch(e){return 'Error: '+e.message;}})()"
        DevtoolsAgent.evaluate(script) { result ->
            BrowserConsole.add("INFO", "> " + code, "", 0)
            BrowserConsole.add("INFO", result, "", 0)
            stamp = ""
            if (NbUi.alive(this)) refresh()
        }
    }

    private fun renderNet(box: LinearLayout) {
        val entries = DevtoolsStore.nets()
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        box.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        actions.addView(actionText("刷新") {
            stamp = ""
            refresh()
        })
        actions.addView(actionText("清空") {
            DevtoolsStore.clearNet()
            stamp = ""
            refresh()
        })

        if (entries.isEmpty()) {
            NbB.hint(box, "还没有网络记录。页面里的 fetch 与 XMLHttpRequest 请求会自动出现在这里。")
            return
        }
        val cardView = NbB.card(box)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(12), dp(6), dp(12), dp(10))
        cardView.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        for (item in entries.asReversed().take(80)) {
            val row = TextView(this)
            val status = if (item.status == 0) "失败" else item.status.toString()
            row.text = item.method + "  " + status + "  " + item.cost + "ms  " + item.size + "B\n" + item.url
            row.textSize = 11f
            row.typeface = Typeface.MONOSPACE
            row.maxLines = 3
            row.setTextColor(
                if (item.failed || item.status == 0 || item.status >= 400) {
                    NbPalette.danger(this)
                } else {
                    NbPalette.textPrimary(this)
                }
            )
            row.setPadding(0, dp(4), 0, dp(4))
            row.setOnClickListener { showNet(item) }
            list.addView(row)
        }
    }

    private fun showNet(item: NetRecord) {
        val body = StringBuilder()
        body.append("方法  ").append(item.method).append('\n')
        body.append("状态  ").append(if (item.status == 0) "失败" else item.status.toString()).append('\n')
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

    private fun renderStore(box: LinearLayout) {
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        box.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        actions.addView(actionText("抓取存储") {
            DevtoolsAgent.collectStore()
            toast("已发送抓取请求，稍后自动刷新")
        })
        actions.addView(actionText("清空 localStorage") {
            DevtoolsAgent.clearStore("localStorage")
            toast("已清空 localStorage")
        })
        actions.addView(actionText("清空 cookie") {
            DevtoolsAgent.clearStore("cookie")
            DevtoolsStore.clearStore()
            stamp = ""
            refresh()
            toast("已清空 cookie")
        })

        val items = DevtoolsStore.store()
        if (items.isEmpty()) {
            NbB.hint(box, "还没有抓取。点上面的「抓取存储」，会读取当前网页的 localStorage、sessionStorage 与 cookie。")
            return
        }
        val groups = items.groupBy { it.scope }
        for (entry in groups) {
            val cardView = NbB.card(box)
            val inner = LinearLayout(this)
            inner.orientation = LinearLayout.VERTICAL
            inner.setPadding(dp(12), dp(8), dp(12), dp(10))
            cardView.addView(inner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val title = TextView(this)
            title.text = entry.key + "  " + entry.value.size + " 项"
            title.textSize = 12.5f
            title.typeface = Typeface.DEFAULT_BOLD
            title.setTextColor(NbPalette.accent(this))
            inner.addView(title)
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
                inner.addView(row)
            }
        }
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
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        host = null
        consoleInput = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
    }
}