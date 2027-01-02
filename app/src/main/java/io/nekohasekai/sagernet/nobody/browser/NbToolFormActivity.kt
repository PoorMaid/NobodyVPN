package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.core.NbToolkit
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbToolFormActivity : BrowserPageActivity() {

    private var toolId = ""
    private var tool: NbToolkit.Tool? = null

    private val values = LinkedHashMap<String, String>()
    private val inputs = LinkedHashMap<String, EditText>()
    private val selectors = LinkedHashMap<String, LinearLayout>()
    private var resultBox: TextView? = null
    private var busy = false

    override val pageTitle: String
        get() = tool?.title ?: "功能"

    override fun onCreate(savedInstanceState: Bundle?) {
        toolId = intent.getStringExtra(EXTRA_TOOL) ?: ""
        tool = NbToolkit.byId(toolId)
        super.onCreate(savedInstanceState)
    }

    override fun onBarExtra(bar: LinearLayout) {
        val current = tool ?: return
        NbToolkit.touch(current.id)
        val star = TextView(this)
        star.text = if (NbToolkit.favs().contains(current.id)) "★" else "☆"
        star.textSize = 20f
        star.setTextColor(NbPalette.textPrimary(this))
        star.setPadding(dp(8), dp(2), dp(4), dp(2))
        star.setOnClickListener {
            val added = NbToolkit.toggleFav(current.id)
            star.text = if (added) "★" else "☆"
            NbUi.toast(this, if (added) "已收藏到工具箱" else "已取消收藏")
        }
        bar.addView(star)
    }

    override fun onPageCreate() {
        val current = tool ?: run {
            section("未找到功能", "该功能可能已被移除")
            return
        }
        NbToolkit.touch(current.id)
        val saved = NbToolkit.lastValues(current.id)
        for (field in current.fields) {
            val value = saved[field.key] ?: field.default
            values[field.key] = value
        }
        section(current.cat, current.desc)
        for (field in current.fields) {
            buildField(field)
        }
        if (current.fields.isEmpty()) {
            hint("点击下方按钮直接获取结果")
        }
        val run = NbB.solidButton(pageBody, if (current.net) "联网获取结果" else "执行") { submit() }
        run.gravity = Gravity.CENTER
        NbKit.attach(pageBody, run, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (current.net) {
            section("网络说明", "该功能需要联网，结果来自第三方公开接口；失败时会把原因完整显示出来")
        }
        if (current.id == "units") {
            row("查看单位清单", "每个类别支持的全部单位名") {
                val group = values["cat"] ?: "长度"
                showResult("类别：" + group + "\n\n" + NbToolCalcNames.units(group).joinToString("、"))
            }
        }
        if (current.id == "random") {
            hint("用法：先选方式，再填参数一与参数二；随机整数填最小值与最大值，两个都留空就是 1 到 100。结果会出现在下方「结果」卡片里，可一键复制或分享")
        }
        if (current.id == "expr") {
            hint("三角函数按角度计算，^ 表示乘方，% 表示取余，支持 sqrt abs sin cos tan ln log log2 exp floor ceil round min max pow 与常量 pi、e")
        }
        resultBox = null
        refreshModeHints()
    }

    private fun buildField(field: NbToolkit.Field) {
        val label = TextView(this)
        label.text = field.label
        label.textSize = 13f
        label.setTextColor(NbPalette.textSecondary(this))
        label.setPadding(dp(2), dp(10), dp(2), dp(4))
        pageBody.addView(label)
        when (field.type) {
            NbToolkit.FieldType.SELECT -> {
                val scroll = HorizontalScrollView(this)
                scroll.isHorizontalScrollBarEnabled = false
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                scroll.addView(row)
                selectors[field.key] = row
                for (option in field.options) {
                    val chip = TextView(this)
                    chip.text = option
                    chip.textSize = 13f
                    chip.setPadding(dp(12), dp(7), dp(12), dp(7))
                    chip.gravity = Gravity.CENTER
                    chip.tag = option
                    chip.setOnClickListener {
                        values[field.key] = option
                        paintChips(field, row)
                        if (field.key == "mode" || field.key == "cat" || field.key == "op" || field.key == "algo") {
                            refreshHints(field)
                            refreshModeHints()
                        }
                    }
                    val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    params.rightMargin = dp(8)
                    row.addView(chip, params)
                }
                val holder = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                pageBody.addView(scroll, holder)
                paintChips(field, row)
            }
            else -> {
                val input = NbKit.input(this, field.hint.ifBlank { field.label }, values[field.key] ?: "")
                if (field.type == NbToolkit.FieldType.MULTI) {
                    input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    input.minLines = 5
                    input.gravity = Gravity.TOP or Gravity.START
                    input.setSingleLine(false)
                }
                inputs[field.key] = input
                val box = NbKit.card(pageBody)
                box.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
    }

    private fun refreshHints(field: NbToolkit.Field) {
        val current = tool ?: return
        if (current.id != "units") return
        val group = values["cat"] ?: return
        val units = NbToolCalcNames.units(group)
        if (units.isNotEmpty() && values["from"].isNullOrBlank()) {
            values["from"] = units.first()
            values["to"] = units.getOrElse(1) { units.first() }
            inputs["from"]?.setText(values["from"])
            inputs["to"]?.setText(values["to"])
        }
    }

    private fun refreshModeHints() {
        if (tool?.id != "random") return
        val mode = values["mode"] ?: return
        val a = inputs["a"] ?: return
        val b = inputs["b"] ?: return
        when (mode) {
            "随机整数" -> {
                a.hint = "最小值，留空按 1"
                b.hint = "最大值，留空按 100"
                b.isEnabled = true
            }
            "掷骰子" -> {
                a.hint = "骰子面数，默认 6"
                b.hint = "骰子个数，默认 1"
                b.isEnabled = true
            }
            "抛硬币" -> {
                a.hint = "抛几次，默认 1，最多 20"
                b.hint = "抛硬币只看参数一"
                b.isEnabled = false
            }
            "名单抽取" -> {
                a.hint = "候选项，用逗号或空格分隔"
                b.hint = "抽几个，默认 1"
                b.isEnabled = true
            }
        }
    }

    private fun paintChips(field: NbToolkit.Field, row: LinearLayout) {
        val chosen = values[field.key]
        for (index in 0 until row.childCount) {
            val chip = row.getChildAt(index) as? TextView ?: continue
            val option = chip.tag as? String ?: continue
            val active = option == chosen
            chip.setTextColor(if (active) NbPalette.onAccent(this) else NbPalette.textPrimary(this))
            chip.background = if (active) {
                NbKit.tintedBackground(this, NbPalette.accent(this), 12)
            } else {
                NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            }
            chip.alpha = if (active) 1f else 0.72f
        }
    }

    private fun valuesSnapshot(): Map<String, String> {
        for ((key, input) in inputs) {
            values[key] = input.text.toString()
        }
        for ((key, row) in selectors) {
            if (values[key].isNullOrBlank()) {
                val first = row.getChildAt(0) as? TextView
                val option = first?.tag as? String
                if (option != null) values[key] = option
            }
        }
        return LinkedHashMap(values)
    }

    private fun submit() {
        val current = tool ?: return
        if (busy) return
        val snapshot = valuesSnapshot()
        NbToolkit.saveValues(current.id, snapshot)
        busy = true
        showResult(if (current.net) "正在联网…" else "正在计算…")
        NbTask.io {
            val text = try {
                NbToolkit.run(current, snapshot, this@NbToolFormActivity)
            } catch (e: Throwable) {
                val message = e.message ?: e.javaClass.simpleName
                "执行失败：" + message
            }
            NbUi.postAlive(this@NbToolFormActivity) {
                busy = false
                showResult(text)
                scrollToBottom()
            }
        }
    }

    private fun showResult(text: String) {
        var box = resultBox
        if (box == null) {
            section("结果", null)
            val card = NbKit.card(pageBody)
            val view = TextView(this)
            view.textSize = 14f
            view.setTextIsSelectable(true)
            view.setLineSpacing(dp(3).toFloat(), 1f)
            card.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val actions = LinearLayout(this)
            actions.orientation = LinearLayout.HORIZONTAL
            val copy = TextView(this)
            copy.text = "复制结果"
            copy.textSize = 13f
            copy.gravity = Gravity.CENTER
            copy.setPadding(dp(12), dp(10), dp(12), dp(10))
            copy.setTextColor(NbPalette.accent(this))
            copy.background = NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            copy.setOnClickListener { copyToClipboard(resultBox?.text?.toString() ?: "") }
            val share = TextView(this)
            share.text = "分享结果"
            share.textSize = 13f
            share.gravity = Gravity.CENTER
            share.setPadding(dp(12), dp(10), dp(12), dp(10))
            share.setTextColor(NbPalette.accent(this))
            share.background = NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            share.setOnClickListener { shareText(resultBox?.text?.toString() ?: "") }
            val first = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            first.rightMargin = dp(10)
            actions.addView(copy, first)
            actions.addView(share, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            pageBody.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            resultBox = view
            box = view
        }
        box.text = text
        box.setTextColor(if (text.startsWith("执行失败")) NbPalette.danger(this) else NbPalette.textPrimary(this))
    }

    private fun copyToClipboard(text: String) {
        if (text.isBlank()) return
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        manager.setPrimaryClip(android.content.ClipData.newPlainText("工具箱结果", text))
        NbUi.toast(this, "已复制")
    }

    private fun shareText(text: String) {
        if (text.isBlank()) return
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = "text/plain"
        intent.putExtra(Intent.EXTRA_TEXT, text)
        try {
            startActivity(Intent.createChooser(intent, "分享结果"))
        } catch (e: Throwable) {
            NbUi.toast(this, "没有可用的分享目标")
        }
    }

    companion object {
        const val EXTRA_TOOL = "tool_id"

        fun open(context: Context, id: String) {
            val intent = Intent(context, NbToolFormActivity::class.java)
            intent.putExtra(EXTRA_TOOL, id)
            try {
                context.startActivity(intent)
            } catch (e: Throwable) {
                NbUi.toast(context, "无法打开该功能")
            }
        }
    }
}

object NbToolCalcNames {
    fun units(group: String): List<String> = io.nekohasekai.sagernet.nobody.core.NbToolCalc.unitNames(group)
}
