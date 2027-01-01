package io.nekohasekai.sagernet.nobody.browser

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.GuaLine
import io.nekohasekai.sagernet.nobody.core.GuaResult
import io.nekohasekai.sagernet.nobody.core.NbGua
import io.nekohasekai.sagernet.nobody.ui.NbKit
import io.nekohasekai.sagernet.nobody.NbSheet

class NbGuaActivity : BrowserPageActivity() {

    override val pageTitle: String = "六爻排盘"

    private var host: LinearLayout? = null
    private var current: GuaResult? = null

    override fun onPageCreate() {
        section("六爻排盘", "三枚铜钱起卦，一爻一掷，六爻成卦；老阳老阴为动爻，动则生变卦")
        val card = NbKit.card(pageBody)
        val cast = NbKit.solidButton(card, "摇卦（一次起六爻）") { doCast() }
        cast.gravity = Gravity.CENTER
        val manual = NbKit.button(card, "手动录入一爻（模拟逐爻起卦）") { manualLine() }
        manual.gravity = Gravity.CENTER
        val clear = NbKit.button(card, "清空当前卦象") {
            current = null
            render()
        }
        clear.gravity = Gravity.CENTER
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        pageBody.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        host = body
        render()
        section("八卦基础", "先天八卦的符号与象征")
        val table = NbKit.card(pageBody)
        for (item in NbGua.trigrams()) {
            NbB.row(table, item.first, item.second)
        }
        hint("摇卦结果仅作传统文化参考，不作任何决策依据；排盘为简版，含本卦、动爻与变卦")
    }

    private fun doCast() {
        current = NbGua.cast()
        render()
    }

    private fun manualLine() {
        NbSheet.showMenu(this, "录入一爻", "按三枚铜钱的正反结果选择", listOf(
            NbSheet.Action(label = "老阴", detail = "三背，记为动爻，变阳", onClick = { addLine(6) }),
            NbSheet.Action(label = "少阳", detail = "一正两背，静爻", onClick = { addLine(7) }),
            NbSheet.Action(label = "少阴", detail = "两正一背，静爻", onClick = { addLine(8) }),
            NbSheet.Action(label = "老阳", detail = "三正，记为动爻，变阴", onClick = { addLine(9) })
        ), searchable = false)
    }

    private fun addLine(value: Int) {
        val base = current?.lines ?: pending
        if (base.size >= 6) {
            NbUi.toast(this, "六爻已满，请先清空再重新起卦")
            return
        }
        val lines = base + GuaLine(value)
        if (lines.size == 6) {
            current = NbGua.build(lines)
            pending = emptyList()
        } else {
            current = null
            pending = lines
        }
        render()
    }

    private var pending: List<GuaLine> = emptyList()

    private fun render() {
        val body = host ?: return
        body.removeAllViews()
        val result = current
        if (result == null) {
            val lines = pending
            if (lines.isEmpty()) {
                val empty = NbKit.card(body)
                val view = TextView(this)
                view.text = "还没有起卦。点上方摇卦按钮，或者逐爻手动录入。"
                view.textSize = 14f
                view.setTextColor(NbPalette.textSecondary(this))
                empty.addView(view)
                return
            }
            val card = NbKit.card(body)
            val title = TextView(this)
            title.text = "已录入 " + lines.size + " 爻，还差 " + (6 - lines.size) + " 爻"
            title.textSize = 15f
            title.setTextColor(NbPalette.textPrimary(this))
            card.addView(title)
            for (index in lines.indices.reversed()) {
                val line = TextView(this)
                line.text = "第 " + (index + 1) + " 爻  " + lines[index].mark + "  " + lines[index].label
                line.textSize = 15f
                line.setPadding(0, dp(6), 0, 0)
                line.setTextColor(NbPalette.textSecondary(this))
                card.addView(line)
            }
            return
        }
        val card = NbKit.card(body)
        val name = TextView(this)
        name.text = result.name
        name.textSize = 22f
        name.gravity = Gravity.CENTER
        name.setTextColor(NbPalette.accent(this))
        card.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val sub = TextView(this)
        sub.text = "上卦 " + result.upper + " · 下卦 " + result.lower + " · 动爻 " + result.movingCount + " 个"
        sub.textSize = 13f
        sub.gravity = Gravity.CENTER
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, dp(8))
        card.addView(sub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        for (index in result.lines.indices.reversed()) {
            val line = result.lines[index]
            val view = TextView(this)
            view.text = "第 " + (index + 1) + " 爻  " + line.mark + "  " + line.label + (if (line.moving) "  动" else "")
            view.textSize = 16f
            view.gravity = Gravity.CENTER
            view.setPadding(0, dp(5), 0, dp(5))
            view.setTextColor(if (line.moving) NbPalette.danger(this) else NbPalette.textPrimary(this))
            card.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        if (result.changedName != null) {
            val changed = NbKit.card(body)
            val label = TextView(this)
            label.text = "变卦  " + result.changedName
            label.textSize = 18f
            label.gravity = Gravity.CENTER
            label.setTextColor(NbPalette.accent(this))
            changed.addView(label)
            val desc = TextView(this)
            desc.text = "上卦 " + (result.changedUpper ?: "") + " · 下卦 " + (result.changedLower ?: "") + "\n动爻阴阳互转后形成的卦，用来观察事情转向"
            desc.textSize = 13f
            desc.gravity = Gravity.CENTER
            desc.setTextColor(NbPalette.textSecondary(this))
            changed.addView(desc)
        }
        val actions = NbKit.card(body)
        NbB.row(actions, "查看完整卦象文本", "含每一爻的阴阳与动爻标记", null) {
            val detail = current ?: return@row
            NbSheet.showDetail(this, detail.name, "六爻排盘结果", detail.report(), onCopy = {
                val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                manager.setPrimaryClip(android.content.ClipData.newPlainText("六爻排盘", detail.report().joinToString("\n")))
                NbUi.toast(this, "已复制排盘结果")
            })
        }
        NbB.row(actions, "重新摇卦", null, null) { doCast() }
    }
}
