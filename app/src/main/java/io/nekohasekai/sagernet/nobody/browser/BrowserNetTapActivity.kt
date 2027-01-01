package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.ui.NbKit
import io.nekohasekai.sagernet.ui.ThemedActivity
import org.json.JSONObject

class BrowserNetTapActivity : ThemedActivity() {

    private lateinit var root: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var emptyView: View

    private val exportCode = 4101
    private val importCode = 4102

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(background())
        setContentView(root)
        NbInsets.apply(root, top = true, bottom = true)
        buildBar()
        val scroll = ScrollView(this)
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(12), dp(8), dp(12), dp(20))
        emptyView = NbKit.empty(
            list,
            "还没有记录",
            "打开记录后刷新网页，本页会列出每一个请求；点条目可看详情、重放与改包。",
        )
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        buildTools()
        refresh()
    }

    private fun background(): Int = if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt()

    private fun card(): Int = if (NbPalette.isNight(this)) 0xFF1A1C21.toInt() else 0xFFFFFFFF.toInt()

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun buildBar() {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(8), dp(8), dp(8), dp(8))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(NbPalette.textPrimary(this))
        back.setPadding(dp(8), dp(4), dp(14), dp(4))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = "抓包与改包"
        title.textSize = 19f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        status = TextView(this)
        status.textSize = 12f
        status.setTextColor(NbPalette.textSecondary(this))
        status.setPadding(0, 0, dp(10), 0)
        bar.addView(status)
        val more = TextView(this)
        more.text = "⋮"
        more.textSize = 22f
        more.setTextColor(NbPalette.textPrimary(this))
        more.setPadding(dp(10), 0, dp(10), 0)
        more.setOnClickListener { showMore() }
        bar.addView(more)
        root.addView(bar)
    }

    private fun buildTools() {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(dp(10), dp(8), dp(10), dp(10))
        bar.gravity = Gravity.CENTER_VERTICAL
        val toggle = MaterialButton(this)
        toggle.text = if (BrowserStore.tapEnabled) "停止记录" else "开始记录"
        toggle.textSize = 13f
        toggle.setOnClickListener {
            BrowserStore.tapEnabled = !BrowserStore.tapEnabled
            toggle.text = if (BrowserStore.tapEnabled) "停止记录" else "开始记录"
            NbUi.toast(this, if (BrowserStore.tapEnabled) "已开始记录，刷新网页后出现条目" else "已停止记录")
            refresh()
        }
        bar.addView(toggle)
        val rules = MaterialButton(this)
        rules.text = "改包规则"
        rules.textSize = 13f
        rules.setOnClickListener { showRules() }
        bar.addView(rules, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val block = MaterialButton(this)
        block.text = "拦截规则"
        block.textSize = 13f
        block.setOnClickListener { showBlocks() }
        bar.addView(block, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bar)
    }

    private fun showMore() {
        val items = arrayListOf<NbSheet.BoardItem>()
        items.add(NbSheet.BoardItem("导出 HAR", "把当前记录导出成标准 HAR 文件，可在电脑浏览器里打开", io.nekohasekai.sagernet.R.drawable.ic_baseline_save_24, "记录") {
            exportHar()
        })
        items.add(NbSheet.BoardItem("导入 HAR", "读入外部 HAR 记录并查看，用来对照抓包结果", io.nekohasekai.sagernet.R.drawable.ic_baseline_folder_24, "记录") {
            importHar()
        })
        items.add(NbSheet.BoardItem("清空记录", "删除本页全部抓包条目", io.nekohasekai.sagernet.R.drawable.ic_action_delete, "记录") {
            BrowserNetTap.clear()
            refresh()
            NbUi.toast(this, "记录已清空")
        })
        items.add(
            NbSheet.BoardItem(
                if (BrowserStore.tapBlockAll) "恢复全部发包" else "停止全部发包",
                if (BrowserStore.tapBlockAll) "当前所有子资源都被拦下，页面可能不完整" else "拦下除主页面以外的一切请求，用于观察页面依赖",
                io.nekohasekai.sagernet.R.drawable.ic_baseline_security_24,
                "拦截",
                if (BrowserStore.tapBlockAll) "已停止" else null,
                active = BrowserStore.tapBlockAll,
            ) {
                BrowserStore.tapBlockAll = !BrowserStore.tapBlockAll
                NbUi.toast(this, if (BrowserStore.tapBlockAll) "已停止全部发包，刷新页面生效" else "已恢复发包")
                refresh()
            },
        )
        items.add(NbSheet.BoardItem("导入的记录", "查看最近一次导入 HAR 的条目", io.nekohasekai.sagernet.R.drawable.ic_baseline_view_list_24, "记录") {
            showImported()
        })
        items.add(NbSheet.BoardItem("使用说明", "抓包、改包与拦截的工作方式", io.nekohasekai.sagernet.R.drawable.ic_action_description, "帮助") {
            NbSheet.showDetail(
                this,
                "抓包与改包",
                "全部在浏览器内完成，不需要外部代理",
                listOf(
                    "记录：打开记录后刷新网页，主框架与子资源逐个入库，最多保留 1500 条。",
                    "详情：点条目可看方法、地址、请求头、耗时与标记，并可复制地址或 cURL。",
                    "重放：由浏览器自己重新发起该请求，拿到真实状态码、响应头与响应正文。",
                    "改包：规则命中后由浏览器代发请求，可改方法、请求头、请求体，再对回包做查找替换。",
                    "规则写法：example.com/api/* | h=Token: abc | b={\"a\":1} | f=旧值 | r=新值 | s=200",
                    "拦截：命中拦截规则的请求直接空响应，等于停止发包；也可一键停止全部子资源。",
                    "导出：HAR 为标准格式，导入后进入「导入的记录」，与实时记录分开保存，互不覆盖。",
                ),
            )
        })
        NbSheet.showBoard(this, "抓包与改包", "记录、重放、改包与导出都在这一个页面完成", items)
    }

    private fun showImported() {
        val items = BrowserNetTap.imported()
        if (items.isEmpty()) {
            NbUi.toast(this, "还没有导入记录，先点「导入 HAR」")
            return
        }
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action("清空导入记录", io.nekohasekai.sagernet.R.drawable.ic_action_delete, danger = true) {
            BrowserNetTap.clearImported()
            NbUi.toast(this, "已清空导入记录")
        })
        NbSheet.showMenu(this, "导入的记录（" + items.size + "）", "来自 HAR 文件", actions)
    }

    private fun showRules() {
        val current = BrowserStore.tapRules
        NbSheet.showInput(
            this,
            "改包规则",
            "一行一条，命中后由浏览器代发并改写回包",
            current,
            "example.com/api/* | h=Token: abc | b={\"a\":1} | f=旧值 | r=新值 | s=200",
            multiline = true,
            confirm = "保存",
        ) { text ->
            BrowserStore.tapRules = text
            BrowserStore.tapEnabled = true
            NbUi.toast(this, "已保存 " + BrowserNetTap.lines(text).size + " 条改包规则")
            refresh()
        }
    }

    private fun showBlocks() {
        NbSheet.showInput(
            this,
            "拦截规则",
            "命中即空响应，等于不发这个包；支持 * 通配，一行一条",
            BrowserStore.tapBlock,
            "example.com/ads/*",
            multiline = true,
            confirm = "保存",
        ) { text ->
            BrowserStore.tapBlock = text
            BrowserStore.tapEnabled = true
            NbUi.toast(this, "已保存 " + BrowserNetTap.lines(text).size + " 条拦截规则")
            refresh()
        }
    }

    private fun exportHar() {
        if (BrowserNetTap.list().isEmpty()) {
            NbUi.toast(this, "还没有记录可导出")
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            intent.type = "application/json"
            intent.putExtra(Intent.EXTRA_TITLE, "nobody-" + System.currentTimeMillis() + ".har")
            startActivityForResult(intent, exportCode)
        }.onFailure { NbUi.toast(this, "无法打开保存面板") }
    }

    private fun importHar() {
        runCatching {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            intent.type = "*/*"
            startActivityForResult(intent, importCode)
        }.onFailure { NbUi.toast(this, "无法打开文件选择器") }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (requestCode == exportCode) {
            val text = BrowserNetTap.toHar()
            io.nekohasekai.sagernet.nobody.NbTask.io {
                val ok = runCatching {
                    contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(text.toByteArray(Charsets.UTF_8))
                    }
                    true
                }.getOrDefault(false)
                NbUi.post { NbUi.toast(this, if (ok) "已导出 " + BrowserNetTap.list().size + " 条记录" else "导出失败") }
            }
            return
        }
        if (requestCode == importCode) {
            io.nekohasekai.sagernet.nobody.NbTask.io {
                val text = runCatching {
                    contentResolver.openInputStream(uri)?.use { stream -> stream.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
                if (text.isNullOrBlank()) {
                    NbUi.post { NbUi.toast(this, "读取文件失败") }
                    return@io
                }
                val count = BrowserNetTap.fromHar(text)
                NbUi.post {
                    NbUi.toast(this, if (count > 0) "已导入 " + count + " 条记录" else "这个文件里没有可用的 HAR 记录")
                    if (count > 0) showImported()
                }
            }
        }
    }

    private fun refresh() {
        if (!::list.isInitialized) return
        val items = BrowserNetTap.list()
        status.text = if (BrowserStore.tapEnabled) items.size.toString() + " 条 · 记录中" else items.size.toString() + " 条 · 已停"
        list.removeAllViews()
        if (items.isEmpty()) {
            list.addView(emptyView)
            return
        }
        for (item in items.asReversed()) {
            list.addView(row(item))
        }
    }

    private fun row(item: TapItem): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(12), dp(10), dp(12), dp(10))
        val shape = GradientDrawable()
        shape.cornerRadius = dp(14).toFloat()
        shape.setColor(card())
        box.background = shape
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(8)
        box.layoutParams = params
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val method = TextView(this)
        method.text = item.method
        method.textSize = 11f
        method.setTypeface(Typeface.DEFAULT_BOLD)
        method.setTextColor(NbPalette.accent(this))
        method.setPadding(0, 0, dp(8), 0)
        head.addView(method)
        val host = TextView(this)
        host.text = BrowserIcons.host(item.url).ifBlank { item.url }
        host.textSize = 14f
        host.setTextColor(NbPalette.textPrimary(this))
        host.maxLines = 1
        head.addView(host, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val flag = TextView(this)
        flag.text = when {
            item.note == BrowserNetTap.NOTE_BLOCK -> "拦截"
            item.note == BrowserNetTap.NOTE_REWRITE -> "改包"
            item.status > 0 -> item.status.toString()
            else -> ""
        }
        flag.textSize = 12f
        flag.setTextColor(if (item.note == BrowserNetTap.NOTE_BLOCK) 0xFFE05A5A.toInt() else NbPalette.textSecondary(this))
        head.addView(flag)
        box.addView(head)
        val path = TextView(this)
        path.text = item.url
        path.textSize = 12f
        path.setTextColor(NbPalette.textSecondary(this))
        path.maxLines = 2
        path.setPadding(0, dp(4), 0, 0)
        box.addView(path)
        box.setOnClickListener { showItem(item) }
        return box
    }

    private fun showItem(item: TapItem) {
        val items = arrayListOf<NbSheet.BoardItem>()
        items.add(NbSheet.BoardItem("查看详情", "方法、地址、请求头、耗时与标记", io.nekohasekai.sagernet.R.drawable.ic_action_description, "本条") {
            NbSheet.showDetail(this, "请求详情", item.method + " " + BrowserIcons.host(item.url), BrowserNetTap.describe(item)) {
                copy(item.url)
            }
        })
        items.add(NbSheet.BoardItem("重放并查看回包", "由浏览器重新发一次，取得状态码、响应头与正文", io.nekohasekai.sagernet.R.drawable.ic_baseline_refresh_24, "本条") {
            replayOnly(item)
        })
        items.add(NbSheet.BoardItem("改包重放", "改方法、请求头、请求体，并对回包做查找替换", io.nekohasekai.sagernet.R.drawable.ic_image_edit, "本条") {
            showRewrite(item)
        })
        items.add(NbSheet.BoardItem("复制地址", "把完整 URL 复制到剪贴板", io.nekohasekai.sagernet.R.drawable.ic_baseline_link_24, "本条") { copy(item.url) })
        items.add(NbSheet.BoardItem("复制 cURL", "生成可直接在终端执行的命令", io.nekohasekai.sagernet.R.drawable.ic_baseline_code_24, "本条") {
            copy(BrowserNetTap.curl(item))
        })
        items.add(NbSheet.BoardItem("把这条加进拦截", "按该地址生成拦截规则，刷新后不再发包", io.nekohasekai.sagernet.R.drawable.ic_baseline_security_24, "规则") {
            val pattern = patternOf(item.url)
            BrowserStore.tapBlock = (BrowserStore.tapBlock.trim() + "\n" + pattern).trim()
            BrowserStore.tapEnabled = true
            NbUi.toast(this, "已加入拦截规则：" + pattern)
        })
        items.add(NbSheet.BoardItem("把这条加成改包规则", "先建空模板，再在改包规则里补内容", io.nekohasekai.sagernet.R.drawable.ic_action_settings, "规则") {
            val pattern = patternOf(item.url)
            val line = pattern + " | f=旧值 | r=新值"
            BrowserStore.tapRules = (BrowserStore.tapRules.trim() + "\n" + line).trim()
            NbUi.toast(this, "已加入改包规则，点「改包规则」编辑查找与替换")
            showRules()
        })
        NbSheet.showBoard(this, item.method + " " + BrowserIcons.host(item.url), "一次只处理这一条", items)
    }

    private fun patternOf(url: String): String {
        val query = url.substringBefore('?')
        val scheme = query.substringBefore("://")
        val rest = query.substringAfter("://", query)
        val host = rest.substringBefore('/')
        return scheme + "://" + host + "/*"
    }

    private fun replayOnly(item: TapItem) {
        NbUi.toast(this, "正在重放…")
        io.nekohasekai.sagernet.nobody.NbTask.io {
            val result = BrowserNetTap.replay(item.method, item.url, item.headers, null)
            NbUi.post { showReplay(item, result) }
        }
    }

    private fun showReplay(item: TapItem, result: TapReplay) {
        val rows = arrayListOf<String>()
        if (result.error.isNotEmpty()) {
            rows.add("错误 " + result.error)
        } else {
            rows.add("状态 " + result.status + " " + result.reason)
            rows.add("耗时 " + result.cost + " ms")
            rows.add("大小 " + result.size + " B")
            rows.add("类型 " + result.mime.ifBlank { "未知" })
            if (result.headers.isNotEmpty()) {
                rows.add("")
                rows.add("响应头")
                result.headers.split('\n').take(40).forEach { rows.add("  " + it) }
            }
            if (result.body.isNotEmpty()) {
                rows.add("")
                rows.add("响应正文（最多 128 KB）")
                result.body.take(20000).split('\n').take(300).forEach { rows.add(it) }
            }
        }
        NbSheet.showDetail(this, "重放结果", item.url, rows) { copy(result.body) }
    }

    private fun showRewrite(item: TapItem) {
        val padding = dp(16)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(padding, dp(8), padding, 0)
        val methodField = field(item.method, "请求方法，例如 GET / POST", false, 1)
        val headerField = field(item.headers, "请求头，一行一条 Name: Value", true, 4)
        val bodyField = field("", "请求体，留空表示不发送", true, 3)
        val findField = field("", "回包里要查找的文字", false, 1)
        val replaceField = field("", "替换成的文字", false, 1)
        box.addView(label("方法"))
        box.addView(methodField)
        box.addView(label("请求头"))
        box.addView(headerField)
        box.addView(label("请求体"))
        box.addView(bodyField)
        box.addView(label("回包查找"))
        box.addView(findField)
        box.addView(label("回包替换"))
        box.addView(replaceField)
        MaterialAlertDialogBuilder(this)
            .setTitle("改包重放")
            .setView(box)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("发送") { _, _ ->
                val override = JSONObject()
                    .put("url", item.url)
                    .put("method", methodField.text.toString().trim().ifBlank { item.method })
                    .put("headers", headerField.text.toString())
                    .put("body", bodyField.text.toString())
                    .put("find", findField.text.toString())
                    .put("replace", replaceField.text.toString())
                NbUi.toast(this, "正在发送…")
                io.nekohasekai.sagernet.nobody.NbTask.io {
                    val result = BrowserNetTap.replay(item.method, item.url, item.headers, null, override)
                    NbUi.post { showReplay(item, result) }
                }
            }
            .show()
    }

    private fun label(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 12f
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(0, dp(8), 0, dp(2))
        return view
    }

    private fun field(value: String, hint: String, multiline: Boolean, lines: Int): EditText {
        val view = EditText(this)
        view.setText(value)
        view.hint = hint
        view.textSize = 13f
        view.setTextColor(NbPalette.textPrimary(this))
        view.setHintTextColor(NbPalette.textSecondary(this))
        if (multiline) {
            view.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            view.minLines = lines
            view.gravity = Gravity.TOP or Gravity.START
        } else {
            view.inputType = InputType.TYPE_CLASS_TEXT
            view.maxLines = lines
        }
        return view
    }

    private fun copy(text: String) {
        val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        manager.setPrimaryClip(android.content.ClipData.newPlainText("nobody", text))
        NbUi.toast(this, "已复制")
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        refresh()
    }
}
