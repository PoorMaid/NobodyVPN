package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserRulesActivity : BrowserPageActivity() {

    override val pageTitle: String = "规则订阅"

    private var busy = false

    override fun onPageCreate() {
        RuleEngine.ensureLoaded()
        render()
        if (intent.getIntExtra(EXTRA_TAB, 0) == 2) NbUi.post { editCustom() }
    }

    override fun onBarExtra(bar: LinearLayout) {
        val plus = TextView(this)
        plus.text = "＋"
        plus.textSize = 20f
        plus.gravity = Gravity.CENTER
        plus.setTextColor(NbPalette.textPrimary(this))
        plus.setPadding(dp(12), dp(4), dp(12), dp(4))
        plus.setOnClickListener { showMore() }
        bar.addView(plus)
        val update = TextView(this)
        update.text = "更新"
        update.textSize = 14f
        update.gravity = Gravity.CENTER
        update.setTextColor(NbPalette.accent(this))
        update.setPadding(dp(8), dp(4), dp(12), dp(4))
        update.setOnClickListener {
            if (busy) {
                toast("正在更新，请稍候")
                return@setOnClickListener
            }
            updateAll()
        }
        bar.addView(update)
    }

    private fun render() {
        pageBody.removeAllViews()
        val sources = RuleStore.sources()
        val enabled = sources.count { it.enabled }
        val withData = sources.count { it.enabled && it.count > 0 }
        val sizeText = when {
            RuleStore.totalSize() > 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f MB", RuleStore.totalSize() / 1048576.0)
            else -> (RuleStore.totalSize() / 1024).toString() + " KB"
        }
        if (busy) {
            row("正在更新规则", "请保持网络畅通，更新完会自动生效", null) { }
        }
        row("已启用", "共 " + sources.size + " 个源，已下载 " + withData + " 个，占用 " + sizeText, null) { }
        row(
            "自动更新",
            autoLabel(),
        ) { pickAuto() }
        section("规则订阅", "开关决定这个源参不参与拦截，点标题看详情")
        for (item in sources) {
            NbB.toggleRow(
                pageBody,
                item.name,
                metaOf(item),
                item.enabled,
                { showSource(item) },
            ) { checked ->
                RuleStore.toggle(item.id, checked)
                RuleEngine.reload()
                render()
            }
        }
        if (enabled == 0) hint("一个源都没开，广告拦截不会生效。至少打开 EasyList 与 EasyList China。")
        hint("规则行的数字是本地规则文件的行数。第一次使用请点右上「更新」把规则拉下来。误杀时可以在自定义规则里写 @@||域名^ 放行，或直接关掉某个源。")
        button("编辑自定义规则") { editCustom() }
    }

    private fun autoLabel(): String = when (BrowserStore.ruleAutoDays) {
        1 -> "每天"
        3 -> "每 3 天"
        7 -> "每周"
        else -> "关闭"
    }

    private fun pickAuto() {
        val labels = arrayOf("关闭", "每天", "每 3 天", "每周")
        val values = intArrayOf(0, 1, 3, 7)
        val current = values.indexOf(BrowserStore.ruleAutoDays).coerceAtLeast(0)
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("自动更新")
                .setSingleChoiceItems(labels, current) { dialog, which ->
                    BrowserStore.ruleAutoDays = values[which]
                    dialog.dismiss()
                    render()
                    toast("自动更新：" + labels[which])
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun showMore() {
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("规则管理")
                .setItems(arrayOf("添加订阅源", "编辑自定义规则", "清空已下载规则", "重新解析规则")) { _, which ->
                    when (which) {
                        0 -> addSource()
                        1 -> editCustom()
                        2 -> clearAll()
                        3 -> {
                            RuleEngine.reload { count -> toast("已重新解析，共 " + count + " 行") }
                            toast("正在解析")
                        }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun metaOf(item: RuleSource): String {
        val count = if (item.count > 0) item.count else 0
        val head = count.toString() + " 条规则"
        if (item.at <= 0L) return head + "，从未更新"
        return head + "，" + agoText(item.at) + "更新"
    }

    private fun agoText(at: Long): String {
        val gap = System.currentTimeMillis() - at
        if (gap < 60_000L) return "刚刚"
        val minutes = gap / 60_000L
        if (minutes < 60) return minutes.toString() + " 分钟前"
        val hours = minutes / 60
        if (hours < 24) return hours.toString() + " 小时前"
        val days = hours / 24
        if (days < 30) return days.toString() + " 天前"
        return SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(at)) + " "
    }

    private fun updateAll() {
        val targets = RuleStore.sources().filter { it.enabled && it.url.startsWith("http") }
        if (targets.isEmpty()) {
            toast("没有启用中的订阅源")
            return
        }
        busy = true
        render()
        io.nekohasekai.sagernet.nobody.core.NbTask.launchRules {
            var done = 0
            for (item in targets) {
                val text = runCatching { BrowserMedia.fetchText(item.url, 25000) }.getOrNull()
                if (!text.isNullOrBlank() && RuleStore.write(item.id, text)) {
                    RuleEngine.updateMeta(item.id, text)
                }
                done++
                val current = done
                NbUi.postAlive(this@BrowserRulesActivity) {
                    if (!isFinishing) toast("已更新 " + current + " / " + targets.size)
                }
            }
            NbUi.postAlive(this@BrowserRulesActivity) {
                busy = false
                if (!isFinishing) {
                    RuleEngine.reload { count ->
                        if (!isFinishing) {
                            toast("规则生效，共 " + count + " 行")
                            render()
                        }
                    }
                    render()
                }
            }
        }
    }

    private fun showSource(item: RuleSource) {
        val body = StringBuilder()
        body.append(item.desc).append("\n\n")
        body.append("规则行数：").append(if (item.count > 0) item.count.toString() else "0").append("\n")
        if (item.url.isNotBlank()) body.append("来源：").append(item.url).append("\n")
        body.append("状态：").append(if (item.enabled) "参与拦截" else "已关闭").append("\n\n")
        val sample = RuleStore.read(item.id).lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("!") && !it.startsWith("[") }
            .take(12)
            .joinToString("\n")
        body.append(if (sample.isBlank()) "本地还没有规则文件" else "前几条规则：\n" + sample)
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(item.name)
            .setMessage(body.toString())
            .setPositiveButton("更新") { _, _ -> singleUpdate(item) }
            .setNegativeButton("关闭", null)
        if (item.custom) {
            builder.setNeutralButton("删除") { _, _ ->
                RuleStore.remove(item.id)
                RuleEngine.reload()
                render()
                toast("已删除")
            }
        }
        NbUi.show(this, builder)
    }

    private fun singleUpdate(item: RuleSource) {
        if (item.url.isBlank()) {
            toast("这个源没有地址")
            return
        }
        toast("正在更新 " + item.name)
        RuleEngine.download(item.id) { ok, message ->
            if (!isFinishing) {
                toast(item.name + "：" + message)
                render()
            }
        }
    }

    private fun editCustom() {
        val editor = EditText(this)
        editor.setText(RuleStore.custom())
        editor.hint = "每行一条，例如：\n||example.com^\n*/banner/*\n@@||trusted.com^\nexample.com##.ad-box"
        editor.textSize = 12.5f
        editor.typeface = android.graphics.Typeface.MONOSPACE
        editor.setTextColor(NbPalette.textPrimary(this))
        editor.setHintTextColor(NbPalette.textSecondary(this))
        editor.minLines = 8
        editor.maxLines = 16
        editor.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        editor.setPadding(dp(12), dp(10), dp(12), dp(10))
        val wrap = LinearLayout(this)
        wrap.setPadding(dp(8), dp(4), dp(8), dp(4))
        wrap.addView(editor, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("自定义规则")
                .setMessage("支持 AdGuard 与 EasyList 常见写法：||域名^ 拦域名，* 通配，@@ 开头放行，# 后写元素选择器隐藏。")
                .setView(wrap)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("保存") { _, _ ->
                    RuleStore.setCustom(editor.text.toString())
                    RuleEngine.reload()
                    render()
                    toast("已保存，重新加载网页生效")
                }
        )
    }

    private fun addSource() {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(16), dp(4), dp(16), dp(4))
        val nameInput = EditText(this)
        nameInput.hint = "名称，例如：我的规则"
        nameInput.setTextColor(NbPalette.textPrimary(this))
        nameInput.setHintTextColor(NbPalette.textSecondary(this))
        val urlInput = EditText(this)
        urlInput.hint = "规则文件地址，需以 http 开头"
        urlInput.setTextColor(NbPalette.textPrimary(this))
        urlInput.setHintTextColor(NbPalette.textSecondary(this))
        urlInput.inputType = InputType.TYPE_TEXT_VARIATION_URI
        wrap.addView(nameInput)
        wrap.addView(urlInput)
        val tip = TextView(this)
        tip.text = "地址要指向纯文本规则文件，一行一条规则。添加后会自动下载并解析。"
        tip.textSize = 11.5f
        tip.setTextColor(NbPalette.textSecondary(this))
        tip.setPadding(0, dp(6), 0, 0)
        wrap.addView(tip)
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("添加订阅源")
                .setView(wrap)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("添加") { _, _ ->
                    val url = urlInput.text.toString().trim()
                    if (!url.startsWith("http")) {
                        toast("地址要以 http 开头")
                        return@setPositiveButton
                    }
                    RuleStore.add(nameInput.text.toString().trim(), url)
                    render()
                    val added = RuleStore.sources().lastOrNull { it.custom }
                    if (added != null) singleUpdate(added)
                }
        )
    }

    private fun clearAll() {
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("清空已下载规则")
                .setMessage("只删除本地规则文件，订阅源列表与开关保持不变。之后可以重新更新。")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("清空") { _, _ ->
                    for (item in RuleStore.sources()) {
                        runCatching { RuleStore.fileOf(item.id).delete() }
                    }
                    RuleStore.saveSources(RuleStore.sources().map { it.copy(count = 0, at = 0L) })
                    RuleEngine.reload()
                    render()
                    toast("已清空")
                }
        )
    }

    companion object {
        const val EXTRA_TAB = "rules_tab"
    }
}
