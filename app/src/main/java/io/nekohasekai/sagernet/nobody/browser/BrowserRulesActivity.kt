package io.nekohasekai.sagernet.nobody.browser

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

    override val pageTitle: String = "广告拦截规则"

    private var busy = false

    override fun onPageCreate() {
        RuleEngine.ensureLoaded()
        render()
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
        section("当前状态", "规则在后台解析，不占用页面加载时间")
        row("已启用规则源", null, enabled.toString() + " / " + sources.size)
        row("已下载规则", null, withData.toString() + " 个源")
        row("生效规则行数", null, if (RuleEngine.ready) RuleEngine.total.toString() else "解析中")
        row("占用空间", null, sizeText)
        if (withData == 0) {
            hint("还没有下载任何规则。点下面的「全部更新」拉取已启用的源，之后打开任意网页就会自动拦截。")
        }

        section("操作")
        button(if (busy) "正在更新，请稍候" else "全部更新已启用的源") {
            if (busy) return@button
            updateAll()
        }
        button("编辑自定义规则") { editCustom() }
        button("添加订阅源") { addSource() }
        button("清空已下载规则", danger = true) { clearAll() }

        section("订阅源", "开关决定是否参与拦截；点标题可查看详情与单独更新")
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
        hint("规则来自各自开源项目，按需启用。规则的准确度取决于源本身，误杀时可以关掉对应源，或在自定义规则里写 @@||域名 放行。")
    }

    private fun metaOf(item: RuleSource): String {
        val builder = StringBuilder(item.desc)
        if (item.count > 0) {
            builder.append(" · ").append(item.count).append(" 行")
            if (item.at > 0) {
                val formatter = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
                builder.append(" · ").append(formatter.format(Date(item.at)))
            }
        } else if (item.enabled) {
            builder.append(" · 还没下载")
        }
        return builder.toString()
    }

    private fun updateAll() {
        val targets = RuleStore.sources().filter { it.enabled && it.url.startsWith("http") }
        if (targets.isEmpty()) {
            toast("没有启用中的订阅源")
            return
        }
        busy = true
        render()
        Thread {
            var done = 0
            for (item in targets) {
                val text = runCatching { BrowserMedia.fetchText(item.url, 25000) }.getOrNull()
                if (!text.isNullOrBlank() && RuleStore.write(item.id, text)) {
                    RuleEngine.updateMeta(item.id, text)
                }
                done++
                val current = done
                runOnUiThread {
                    if (!isFinishing) toast("已更新 " + current + " / " + targets.size)
                }
            }
            runOnUiThread {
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
        }.apply { isDaemon = true }.start()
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
}