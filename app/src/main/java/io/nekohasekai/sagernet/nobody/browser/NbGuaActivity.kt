package io.nekohasekai.sagernet.nobody.browser

import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.GuaResult
import io.nekohasekai.sagernet.nobody.core.NbGua
import io.nekohasekai.sagernet.nobody.core.NbGuaSession
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbGuaActivity : BrowserPageActivity() {

    override val pageTitle: String = "六爻排盘"

    private var host: LinearLayout? = null
    private var statusView: TextView? = null

    override fun onPageCreate() {
        section("六爻排盘", "三枚铜钱起卦，一爻一掷；老阳老阴为动爻，动则生变卦")
        val tools = NbKit.card(pageBody)
        val cast = NbKit.solidButton(tools, "摇卦（自动起六爻）") { randomCast() }
        cast.gravity = Gravity.CENTER
        NbKit.attach(tools, cast, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val manual = NbKit.button(tools, "手动录入一爻（按铜钱正背）") { manualLine() }
        manual.gravity = Gravity.CENTER
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(8), 0, 0)
        val undo = NbKit.button(row, "撤销上一爻") { undoLine() }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.rightMargin = dp(8)
        NbKit.attach(row, undo, params)
        val clear = NbKit.button(row, "清空重来", danger = true) { clearAll() }
        NbKit.attach(row, clear, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tools.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val status = TextView(this)
        status.textSize = 12.5f
        status.setTextColor(NbPalette.textSecondary(this))
        status.setPadding(dp(2), dp(10), dp(2), dp(4))
        pageBody.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        statusView = status
        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        pageBody.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        host = container
        render()
        section("八卦基础", "先天八卦的符号与象征")
        val table = NbKit.card(pageBody)
        for (item in NbGua.trigrams()) {
            NbB.row(table, item.first, item.second)
        }
        hint("摇卦结果仅作传统文化参考，不作任何决策依据；本页给出本卦、动爻、变卦与爻位说明")
    }

    private fun randomCast() {
        val error = NbGuaSession.random()
        if (error.isNotEmpty()) {
            NbUi.toast(this, "起卦失败：" + error)
        }
        render()
    }

    private fun manualLine() {
        if (NbGuaSession.full()) {
            NbUi.toast(this, "六爻已经录满，点「清空重来」再重新起卦")
            return
        }
        val next = NbGuaSession.count()
        val subtitle = "当前第 " + (next + 1) + " 爻（共 6 爻）· " + NbGuaSession.positionName(next)
        NbSheet.showMenu(this, "录入第 " + (next + 1) + " 爻", subtitle, listOf(
            NbSheet.Action(label = "老阴", detail = "三背 · 记 6，是动爻，变阳", onClick = { addLine(6) }),
            NbSheet.Action(label = "少阳", detail = "一正两背 · 记 7，静爻", onClick = { addLine(7) }),
            NbSheet.Action(label = "少阴", detail = "两正一背 · 记 8，静爻", onClick = { addLine(8) }),
            NbSheet.Action(label = "老阳", detail = "三正 · 记 9，是动爻，变阴", onClick = { addLine(9) })
        ), searchable = false)
    }

    private fun addLine(value: Int) {
        val error = NbGuaSession.add(value)
        if (error.isNotEmpty()) {
            NbUi.toast(this, "没有录入：" + error)
            return
        }
        render()
        val count = NbGuaSession.count()
        if (count < 6) {
            NbUi.toast(this, "已录 " + count + " 爻，还差 " + (6 - count) + " 爻")
        } else {
            NbUi.toast(this, "六爻已成卦")
        }
    }

    private fun undoLine() {
        val error = NbGuaSession.undo()
        if (error.isNotEmpty()) {
            NbUi.toast(this, error)
            return
        }
        render()
    }

    private fun clearAll() {
        NbSheet.showConfirm(this, "清空当前卦象", "会清掉已录入的每一爻，操作不可撤销", confirm = "清空", danger = true, onConfirm = {
            NbGuaSession.clear()
            render()
        })
    }

    private fun render() {
        val body = host
        if (body == null) {
            setStatus("页面没有初始化完成，返回上一页重新进入")
            return
        }
        body.removeAllViews()
        val count = NbGuaSession.count()
        val result = NbGuaSession.result()
        val failure = NbGuaSession.failure()
        setStatus(
            when {
                failure.isNotEmpty() -> "成卦计算出错：" + failure
                count == 0 -> "还没有录入。点「手动录入一爻」逐爻起卦，或直接「摇卦」一次起六爻"
                count < 6 -> "已录入 " + count + " 爻，还差 " + (6 - count) + " 爻"
                else -> "六爻已成卦，下面是本卦与变卦"
            }
        )
        val list = NbKit.card(body)
        val title = TextView(this)
        title.text = if (count == 0) "卦象" else "已录入 " + count + " / 6 爻"
        title.textSize = 15f
        title.setTypeface(Typeface.DEFAULT_BOLD)
        title.setTextColor(NbPalette.textPrimary(this))
        list.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val values = NbGuaSession.snapshot()
        if (values.isEmpty()) {
            val empty = TextView(this)
            empty.text = "每一爻会按录入顺序自上而下显示，最上面是上爻，最下面是初爻"
            empty.textSize = 12.5f
            empty.setTextColor(NbPalette.textSecondary(this))
            empty.setPadding(0, dp(6), 0, 0)
            list.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            for (index in values.indices.reversed()) {
                val value = values[index]
                val cell = LinearLayout(this)
                cell.orientation = LinearLayout.HORIZONTAL
                cell.gravity = Gravity.CENTER_VERTICAL
                cell.setPadding(0, dp(6), 0, 0)
                val mark = TextView(this)
                mark.text = markOf(value)
                mark.textSize = 15f
                mark.setTextColor(if (value == 6 || value == 9) NbPalette.danger(this) else NbPalette.textPrimary(this))
                cell.addView(mark, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val name = TextView(this)
                name.text = NbGuaSession.positionName(index) + " " + NbGuaSession.lineName(value, index) + " · " + NbGuaSession.valueLabel(value)
                name.textSize = 12f
                name.setTextColor(NbPalette.textSecondary(this))
                cell.addView(name)
                list.addView(cell, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                cell.setOnClickListener { editLine(index) }
            }
            val tip = TextView(this)
            tip.text = "点任意一爻可以改录或删除这一爻"
            tip.textSize = 11.5f
            tip.setTextColor(NbPalette.textSecondary(this))
            tip.setPadding(0, dp(8), 0, 0)
            list.addView(tip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        if (result != null) {
            showResult(body, result)
        }
        if (failure.isNotEmpty()) {
            val card = NbKit.card(body)
            NbB.row(card, "成卦计算异常", failure, null) {
                NbSheet.showDetail(this, "成卦计算异常", "这一步应该不会失败，如果持续出现请把下面的信息反馈", listOf(failure))
            }
        }
    }

    private fun showResult(body: LinearLayout, result: GuaResult) {
        val card = NbKit.card(body)
        val name = TextView(this)
        name.text = result.name
        name.textSize = 20f
        name.gravity = Gravity.CENTER
        name.setTypeface(Typeface.DEFAULT_BOLD)
        name.setTextColor(NbPalette.accent(this))
        card.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val sub = TextView(this)
        sub.text = "上卦 " + result.upper + " · 下卦 " + result.lower + " · 动爻 " + result.movingCount + " 个"
        sub.textSize = 12.5f
        sub.gravity = Gravity.CENTER
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, dp(8))
        card.addView(sub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        for (index in result.lines.indices.reversed()) {
            val line = result.lines[index]
            val view = TextView(this)
            view.text = NbGuaSession.positionName(index) + "　" + line.mark + "　" + NbGuaSession.valueLabel(line.value)
            view.textSize = 14f
            view.gravity = Gravity.CENTER
            view.setPadding(0, dp(5), 0, dp(5))
            view.setTextColor(if (line.moving) NbPalette.danger(this) else NbPalette.textPrimary(this))
            card.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        if (result.changedName != null) {
            val changed = NbKit.card(body)
            val label = TextView(this)
            label.text = "变卦　" + result.changedName
            label.textSize = 17f
            label.gravity = Gravity.CENTER
            label.setTypeface(Typeface.DEFAULT_BOLD)
            label.setTextColor(NbPalette.accent(this))
            changed.addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val desc = TextView(this)
            desc.text = "上卦 " + (result.changedUpper ?: "") + " · 下卦 " + (result.changedLower ?: "") + "\n动爻阴阳互转后形成的卦，用来看事情的转向"
            desc.textSize = 12.5f
            desc.gravity = Gravity.CENTER
            desc.setTextColor(NbPalette.textSecondary(this))
            desc.setPadding(0, dp(4), 0, 0)
            changed.addView(desc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val actions = NbKit.card(body)
        NbB.row(actions, "查看完整卦象文本", "含每一爻的阴阳、动爻与爻位说明") {
            NbSheet.showDetail(this, result.name, "六爻排盘结果", NbGuaSession.advice(result), onCopy = {
                copyText(NbGuaSession.advice(result).joinToString("\n"))
            })
        }
        NbB.row(actions, "复制排盘结果", null, null) {
            copyText(NbGuaSession.advice(result).joinToString("\n"))
            NbUi.toast(this, "已复制排盘结果")
        }
        NbB.row(actions, "重新摇卦", "会覆盖本次六爻", null) { randomCast() }
    }

    private fun editLine(index: Int) {
        val values = NbGuaSession.snapshot()
        val current = values.getOrNull(index) ?: return
        val actions = listOf(
            NbSheet.Action(label = "改录为老阴", detail = NbGuaSession.valueDetail(6), checked = current == 6, onClick = { setLine(index, 6) }),
            NbSheet.Action(label = "改录为少阳", detail = NbGuaSession.valueDetail(7), checked = current == 7, onClick = { setLine(index, 7) }),
            NbSheet.Action(label = "改录为少阴", detail = NbGuaSession.valueDetail(8), checked = current == 8, onClick = { setLine(index, 8) }),
            NbSheet.Action(label = "改录为老阳", detail = NbGuaSession.valueDetail(9), checked = current == 9, onClick = { setLine(index, 9) })
        )
        NbSheet.showMenu(
            this,
            NbGuaSession.positionName(index),
            "当前 " + NbGuaSession.lineName(current, index) + " · " + NbGuaSession.valueLabel(current),
            actions,
            searchable = false,
        )
    }

    private fun setLine(index: Int, value: Int) {
        val error = NbGuaSession.set(index, value)
        if (error.isNotEmpty()) {
            NbUi.toast(this, error)
            return
        }
        render()
    }

    private fun markOf(value: Int): String {
        return when (value) {
            6 -> "━━━　━━━　×"
            7 -> "━━━━━━━━"
            8 -> "━━━　━━━"
            else -> "━━━━━━━━　○"
        }
    }

    private fun setStatus(text: String) {
        statusView?.text = text
    }

    private fun copyText(text: String) {
        val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        manager.setPrimaryClip(android.content.ClipData.newPlainText("六爻排盘", text))
    }

    override fun onResume() {
        super.onResume()
        render()
    }
}
