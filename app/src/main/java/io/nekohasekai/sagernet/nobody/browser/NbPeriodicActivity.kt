package io.nekohasekai.sagernet.nobody.browser

import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.Element
import io.nekohasekai.sagernet.nobody.core.NbElements
import io.nekohasekai.sagernet.nobody.ui.NbKit
import io.nekohasekai.sagernet.nobody.ui.NbSheet

class NbPeriodicActivity : BrowserPageActivity() {

    override val pageTitle: String = "元素周期表"

    private var category = "全部"
    private var keyword = ""
    private var chipRow: LinearLayout? = null
    private var gridHost: LinearLayout? = null
    private var countView: TextView? = null

    override fun onPageCreate() {
        section("元素周期表", "118 种元素的原子序数、相对原子质量、周期与族位置，点击查看详情")
        val input = NbKit.input(this, "搜索元素：名称、符号或原子序数", "例如 铁 / Fe / 26")
        pageBody.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                val text = s?.toString()?.trim() ?: ""
                if (text == keyword) return
                keyword = text
                rebuildGrid()
            }
        })
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        scroll.addView(row)
        chipRow = row
        for (item in NbElements.categories) {
            val chip = TextView(this)
            chip.text = item
            chip.textSize = 13f
            chip.setPadding(dp(12), dp(7), dp(12), dp(7))
            chip.gravity = Gravity.CENTER
            chip.tag = item
            chip.setOnClickListener {
                category = item
                paintChips()
                rebuildGrid()
            }
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.rightMargin = dp(8)
            row.addView(chip, params)
        }
        pageBody.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val count = TextView(this)
        count.textSize = 13f
        count.setTextColor(NbPalette.textSecondary(this))
        count.setPadding(dp(2), dp(10), dp(2), dp(6))
        pageBody.addView(count, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        countView = count
        val grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        pageBody.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        gridHost = grid
        paintChips()
        rebuildGrid()
    }

    private fun paintChips() {
        val row = chipRow ?: return
        for (index in 0 until row.childCount) {
            val chip = row.getChildAt(index) as? TextView ?: continue
            val label = chip.tag as? String ?: continue
            val active = label == category
            chip.setTextColor(if (active) NbPalette.onAccent(this) else NbPalette.textPrimary(this))
            chip.background = if (active) {
                NbKit.tintedBackground(this, NbPalette.accent(this), 12)
            } else {
                NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
            }
        }
    }

    private fun rebuildGrid() {
        val host = gridHost ?: return
        host.removeAllViews()
        val source = if (keyword.isNotEmpty()) NbElements.find(keyword) else NbElements.ofCategory(category)
        val list = if (keyword.isNotEmpty()) source.filter { category == "全部" || it.category == category } else source
        countView?.text = "共 " + list.size + " 种元素" + (if (keyword.isNotEmpty()) " · 关键词 " + keyword else " · " + category)
        if (list.isEmpty()) {
            val empty = TextView(this)
            empty.text = "没有符合条件的元素，换个关键词或分类试试"
            empty.textSize = 14f
            empty.setTextColor(NbPalette.textSecondary(this))
            empty.setPadding(dp(4), dp(16), dp(4), dp(16))
            host.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return
        }
        var rowView: LinearLayout? = null
        var index = 0
        for (element in list) {
            if (index % 3 == 0) {
                rowView = LinearLayout(this)
                rowView.orientation = LinearLayout.HORIZONTAL
                host.addView(rowView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            val cell = NbKit.card(rowView ?: host)
            (cell.layoutParams as LinearLayout.LayoutParams).apply {
                width = 0
                weight = 1f
                rightMargin = dp(8)
                bottomMargin = dp(8)
            }
            val top = TextView(this)
            top.text = element.number.toString()
            top.textSize = 11f
            top.setTextColor(NbPalette.textSecondary(this))
            cell.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val symbol = TextView(this)
            symbol.text = element.symbol
            symbol.textSize = 22f
            symbol.setTextColor(NbPalette.accent(this))
            cell.addView(symbol, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val name = TextView(this)
            name.text = element.name
            name.textSize = 13f
            name.setTextColor(NbPalette.textPrimary(this))
            cell.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val mass = TextView(this)
            mass.text = element.massText
            mass.textSize = 11f
            mass.setTextColor(NbPalette.textSecondary(this))
            cell.addView(mass, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            cell.setOnClickListener { showDetail(element) }
            index += 1
        }
        val rest = index % 3
        if (rowView != null && rest != 0) {
            for (i in 0 until (3 - rest)) {
                val spacer = LinearLayout(this)
                val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                params.rightMargin = dp(8)
                rowView.addView(spacer, params)
            }
        }
        hint("相对原子质量为 IUPAC 标准原子量，括号外数值代表最常见的稳定同位素质量数")
    }

    private fun showDetail(element: Element) {
        val lines = NbElements.detail(element).toMutableList()
        lines.add("特点 " + NbElements.companion(element))
        NbSheet.showDetail(
            this,
            element.name + "（" + element.symbol + "）",
            "第 " + element.period + " 周期 · 第 " + element.group + " 族",
            lines,
            onCopy = {
                val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                manager.setPrimaryClip(android.content.ClipData.newPlainText("元素信息", lines.joinToString("\n")))
                NbUi.toast(this, "已复制元素信息")
            }
        )
    }
}
