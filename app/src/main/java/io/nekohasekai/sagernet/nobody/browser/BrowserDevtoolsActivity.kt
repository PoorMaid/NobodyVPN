package io.nekohasekai.sagernet.nobody.browser

import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserDevtoolsActivity : BrowserPageActivity() {

    override val pageTitle: String = "开发者工具"

    private val handler = Handler(Looper.getMainLooper())
    private var logBox: LinearLayout? = null
    private var countLabel: TextView? = null
    private var renderedCount = -1

    private val refreshTask = object : Runnable {
        override fun run() {
            renderLogs()
            handler.postDelayed(this, 1500L)
        }
    }

    override fun onPageCreate() {
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        section("当前页面", title.ifBlank { if (url.isBlank()) "还没有打开网页" else url })
        if (url.isNotBlank()) hint(url)

        switchRow(
            "允许电脑端调试",
            "开启后可在电脑 Chrome 打开 chrome://inspect 连接本机，手机端功能不受影响",
            BrowserStore.allowDebug,
        ) { enabled ->
            BrowserStore.allowDebug = enabled
            android.webkit.WebView.setWebContentsDebuggingEnabled(enabled)
            toast(if (enabled) "已允许电脑端调试" else "已关闭电脑端调试")
        }

        section("控制台", "网页 console 输出与脚本错误，实时刷新")
        countLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(NbPalette.textSecondary(this@BrowserDevtoolsActivity))
            setPadding(0, dp(4), 0, dp(6))
        }
        pageBody.addView(countLabel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        pageBody.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val reset = TextView(this).apply {
            text = "清空"
            textSize = 12.5f
            setTextColor(NbPalette.accent(this@BrowserDevtoolsActivity))
            setPadding(0, dp(6), dp(20), dp(6))
            setOnClickListener {
                BrowserConsole.clear()
                renderedCount = -1
                renderLogs()
                toast("已清空控制台")
            }
        }
        actions.addView(reset)
        val copy = TextView(this).apply {
            text = "复制全部"
            textSize = 12.5f
            setTextColor(NbPalette.accent(this@BrowserDevtoolsActivity))
            setPadding(0, dp(6), dp(20), dp(6))
            setOnClickListener {
                val dump = BrowserConsole.dump()
                if (dump.isBlank()) {
                    toast("控制台是空的")
                } else {
                    val manager = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    manager.setPrimaryClip(android.content.ClipData.newPlainText("console", dump))
                    toast("已复制")
                }
            }
        }
        actions.addView(copy)
        val reload = TextView(this).apply {
            text = "刷新列表"
            textSize = 12.5f
            setTextColor(NbPalette.accent(this@BrowserDevtoolsActivity))
            setPadding(0, dp(6), 0, dp(6))
            setOnClickListener {
                renderedCount = -1
                renderLogs()
            }
        }
        actions.addView(reload)

        val card = card()
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(12), dp(6), dp(12), dp(10))
        card.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        logBox = box

        hint("提示：控制台只保存最近 ${BrowserLimits.CONSOLE} 条记录，页面重新加载后不会清空。")
        renderLogs()
    }

    private fun renderLogs() {
        val box = logBox ?: return
        val entries = BrowserConsole.list()
        if (entries.size == renderedCount) {
            countLabel?.text = "共 " + entries.size + " 条"
            return
        }
        renderedCount = entries.size
        countLabel?.text = "共 " + entries.size + " 条"
        box.removeAllViews()
        if (entries.isEmpty()) {
            val empty = TextView(this)
            empty.text = "还没有日志。打开网页后，网页的 console 输出和脚本错误会出现在这里。"
            empty.textSize = 12f
            empty.setTextColor(NbPalette.textSecondary(this))
            box.addView(empty)
            return
        }
        val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        for (item in entries.takeLast(150)) {
            val view = TextView(this)
            view.text = formatter.format(Date(item.at)) + "  [" + item.level + "]  " + item.message
            view.textSize = 11f
            view.typeface = android.graphics.Typeface.MONOSPACE
            view.setTextColor(
                when (item.level) {
                    "ERROR" -> NbPalette.danger(this)
                    "WARNING" -> 0xFFE0A030.toInt()
                    else -> NbPalette.textPrimary(this)
                }
            )
            view.setPadding(0, dp(3), 0, dp(3))
            box.addView(view)
        }
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshTask)
        handler.postDelayed(refreshTask, 800L)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshTask)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        logBox = null
        countLabel = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
    }
}