package io.nekohasekai.sagernet.nobody.browser

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.CatBreed
import io.nekohasekai.sagernet.nobody.core.NbCat
import io.nekohasekai.sagernet.nobody.ui.NbKit
import io.nekohasekai.sagernet.nobody.NbSheet

class NbCatActivity : BrowserPageActivity() {

    override val pageTitle: String = "猫咪图鉴"

    private var keyword = ""
    private var listHost: LinearLayout? = null
    private var countView: TextView? = null

    override fun onPageCreate() {
        section("猫咪图鉴", "常见品种的体重、寿命、被毛、性格与饲养要点，另有年龄换算与喂食量计算")
        val input = NbKit.input(this, "搜索品种、别名、产地或性格关键词", "例如 布偶 / 短毛 / 亲人")
        pageBody.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                val text = s?.toString()?.trim() ?: ""
                if (text == keyword) return
                keyword = text
                rebuild()
            }
        })
        val tools = NbKit.card(pageBody)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val age = NbKit.button(row, "年龄换算") { agePanel() }
        val food = NbKit.button(row, "喂食量估算") { foodPanel() }
        val p1 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        p1.rightMargin = dp(8)
        NbKit.attach(row, age, p1)
        NbKit.attach(row, food, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tools.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val count = TextView(this)
        count.textSize = 13f
        count.setTextColor(NbPalette.textSecondary(this))
        count.setPadding(dp(2), dp(10), dp(2), dp(6))
        pageBody.addView(count, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        countView = count
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listHost = host
        rebuild()
        hint("品种资料用于日常了解与饲养参考，具体健康问题请咨询执业兽医")
    }

    private fun rebuild() {
        val host = listHost ?: return
        host.removeAllViews()
        val list = NbCat.find(keyword)
        countView?.text = "共 " + list.size + " 个品种" + (if (keyword.isNotEmpty()) " · 关键词 " + keyword else "")
        if (list.isEmpty()) {
            val empty = TextView(this)
            empty.text = "没有匹配的品种，换个关键词试试，例如 布偶、英短、长毛"
            empty.textSize = 14f
            empty.setTextColor(NbPalette.textSecondary(this))
            empty.setPadding(dp(4), dp(16), dp(4), dp(16))
            host.addView(empty)
            return
        }
        for (breed in list) {
            val card = NbKit.card(host)
            val title = TextView(this)
            title.text = breed.name
            title.textSize = 17f
            title.setTextColor(NbPalette.textPrimary(this))
            card.addView(title)
            val meta = TextView(this)
            meta.text = "别名 " + breed.alias + " · 原产 " + breed.origin + " · " + breed.weight + " · 寿命 " + breed.lifespan
            meta.textSize = 12f
            meta.setTextColor(NbPalette.textSecondary(this))
            meta.setPadding(0, dp(4), 0, 0)
            card.addView(meta)
            val character = TextView(this)
            character.text = "性格 " + breed.character
            character.textSize = 13f
            character.setTextColor(NbPalette.textPrimary(this))
            character.setPadding(0, dp(6), 0, 0)
            card.addView(character)
            card.setOnClickListener { showDetail(breed) }
        }
    }

    private fun showDetail(breed: CatBreed) {
        NbSheet.showDetail(this, breed.name, "猫咪品种资料", NbCat.detail(breed), onCopy = {
            val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("猫咪品种", NbCat.detail(breed).joinToString("\n")))
            NbUi.toast(this, "已复制品种资料")
        })
    }

    private fun agePanel() {
        NbSheet.showInput(this, "猫咪年龄换算", "输入猫咪的实际年龄，单位年", "", "例如 1.5", confirm = "换算") { text ->
            val years = text.trim().toDoubleOrNull()
            if (years == null) {
                NbUi.toast(this, "请输入数字，例如 1.5")
                return@showInput
            }
            NbSheet.showDetail(this, "年龄换算结果", "猫咪 " + text.trim() + " 年", NbCat.humanAge(years).split("\n"))
        }
    }

    private fun foodPanel() {
        NbSheet.showInput(this, "每日喂食量估算", "输入体重（千克）", "", "例如 4.2", confirm = "计算") { text ->
            val weight = text.trim().toDoubleOrNull()
            if (weight == null || weight <= 0) {
                NbUi.toast(this, "请输入大于 0 的体重数字")
                return@showInput
            }
            NbSheet.showMenu(this, "喂食量参数", "体重 " + text.trim() + " 千克，请选择当前阶段", listOf(
                NbSheet.Action(label = "幼猫（未满一岁）", detail = "按生长期高热量计算", onClick = { showFood(weight, true, false) }),
                NbSheet.Action(label = "成猫未绝育", detail = "按标准代谢计算", onClick = { showFood(weight, false, false) }),
                NbSheet.Action(label = "成猫已绝育", detail = "热量按 90% 折算，防肥胖", onClick = { showFood(weight, false, true) })
            ), searchable = false)
        }
    }

    private fun showFood(weight: Double, kitten: Boolean, neutered: Boolean) {
        NbSheet.showDetail(this, "喂食量估算", "按静息能量需求计算", NbCat.food(weight, kitten, neutered).split("\n"))
    }
}
