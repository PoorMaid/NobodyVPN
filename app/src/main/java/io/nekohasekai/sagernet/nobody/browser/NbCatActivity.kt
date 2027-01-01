package io.nekohasekai.sagernet.nobody.browser

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.CatBreed
import io.nekohasekai.sagernet.nobody.core.NbCat
import io.nekohasekai.sagernet.nobody.core.NbCatImages
import io.nekohasekai.sagernet.nobody.core.NbImg
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbCatActivity : BrowserPageActivity() {

    override val pageTitle: String = "猫咪图鉴"

    private var keyword = ""
    private var gallery = true
    private var listHost: LinearLayout? = null
    private var modeLabel: TextView? = null
    private val images = HashMap<String, String>()
    private val errors = HashMap<String, String>()
    private val loading = HashSet<String>()

    override fun onPageCreate() {
        loadCache()
        section("猫咪图鉴", "常见品种的图片、体重、寿命、被毛、性格与饲养要点，另有年龄换算与喂食量计算")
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
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.rightMargin = dp(8)
        NbKit.attach(row, age, params)
        NbKit.attach(row, food, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tools.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val row2 = LinearLayout(this)
        row2.orientation = LinearLayout.HORIZONTAL
        row2.setPadding(0, dp(8), 0, 0)
        val mode = NbKit.button(row2, "切换为详细列表") { toggleMode() }
        modeLabel = mode
        NbKit.attach(row2, mode, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val refresh = NbKit.button(row2, "重新取图") {
            images.clear()
            errors.clear()
            for (breed in NbCat.all) NbCatImages.forget(this, breed.name)
            rebuild()
            NbUi.toast(this, "正在重新向图库取图")
        }
        val params2 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params2.leftMargin = dp(8)
        NbKit.attach(row2, refresh, params2)
        tools.addView(row2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val cache = TextView(this)
        cache.textSize = 12f
        cache.setTextColor(NbPalette.textSecondary(this))
        cache.setPadding(dp(2), dp(10), dp(2), dp(4))
        cache.text = "本地已缓存 " + NbCatImages.count(this) + " 个品种的图片；长按品种可以换图、看大图或查看资料"
        pageBody.addView(cache, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listHost = host
        rebuild()
        hint("品种资料用于日常了解与饲养参考，具体健康问题请咨询执业兽医；图片来自公开猫咪图库，按需联网获取")
    }

    private fun loadCache() {
        images.clear()
        for (breed in NbCat.all) {
            val url = NbCatImages.known(this, breed.name)
            if (url.isNotBlank()) images[breed.name] = url
        }
    }

    private fun toggleMode() {
        gallery = !gallery
        modeLabel?.text = if (gallery) "切换为详细列表" else "切换为图片图鉴"
        rebuild()
    }

    private fun rebuild() {
        val host = listHost ?: return
        host.removeAllViews()
        val list = NbCat.find(keyword)
        if (gallery) {
            buildGallery(host, list)
        } else {
            buildList(host, list)
        }
    }

    private fun buildGallery(host: LinearLayout, list: List<CatBreed>) {
        if (list.isEmpty()) {
            NbB.empty(host, "没有匹配的品种", "换个关键词试试，例如 布偶、英短、长毛")
            return
        }
        val grid = GridLayout(this)
        grid.columnCount = 3
        val square = ((resources.displayMetrics.widthPixels - dp(74)) / 3).coerceAtLeast(dp(90))
        for (breed in list) {
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            val params = GridLayout.LayoutParams()
            params.width = square
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT
            params.setMargins(dp(3), dp(3), dp(3), dp(6))
            cell.layoutParams = params
            val frame = android.widget.FrameLayout(this)
            val cover = ImageView(this)
            cover.scaleType = ImageView.ScaleType.CENTER_CROP
            val background = GradientDrawable()
            background.cornerRadius = dp(14).toFloat()
            background.setColor(NbPalette.accentSoft(this))
            cover.background = background
            frame.addView(cover, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val tip = TextView(this)
            tip.textSize = 9.5f
            tip.gravity = Gravity.CENTER
            tip.setTextColor(Color.parseColor("#9AA3AF"))
            tip.setPadding(dp(4), 0, dp(4), 0)
            frame.addView(tip, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER })
            cell.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, square))
            val name = TextView(this)
            name.text = breed.name
            name.textSize = 11.5f
            name.maxLines = 1
            name.gravity = Gravity.CENTER
            name.setTextColor(NbPalette.textPrimary(this))
            name.setPadding(0, dp(5), 0, 0)
            cell.addView(name)
            grid.addView(cell)
            bindCover(breed, cover, tip)
            frame.setOnClickListener { openLarge(breed) }
            frame.setOnLongClickListener {
                breedMenu(breed)
                true
            }
        }
        host.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun buildList(host: LinearLayout, list: List<CatBreed>) {
        if (list.isEmpty()) {
            NbB.empty(host, "没有匹配的品种", "换个关键词试试，例如 布偶、英短、长毛")
            return
        }
        for (breed in list) {
            val card = NbKit.card(host)
            val frame = android.widget.FrameLayout(this)
            val cover = ImageView(this)
            cover.scaleType = ImageView.ScaleType.CENTER_CROP
            val background = GradientDrawable()
            background.cornerRadius = dp(14).toFloat()
            background.setColor(NbPalette.accentSoft(this))
            cover.background = background
            frame.addView(cover, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val tip = TextView(this)
            tip.textSize = 11.5f
            tip.gravity = Gravity.CENTER
            tip.setTextColor(Color.parseColor("#9AA3AF"))
            frame.addView(tip, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER })
            card.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)))
            frame.setOnClickListener { openLarge(breed) }
            val title = TextView(this)
            title.text = breed.name
            title.textSize = 17f
            title.setTextColor(NbPalette.textPrimary(this))
            title.setPadding(0, dp(8), 0, 0)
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
            val actions = LinearLayout(this)
            actions.orientation = LinearLayout.HORIZONTAL
            actions.setPadding(0, dp(8), 0, 0)
            val change = NbKit.button(actions, "换一张") {
                errors.remove(breed.name)
                images.remove(breed.name)
                NbCatImages.forget(this, breed.name)
                bindCover(breed, cover, tip)
            }
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.rightMargin = dp(8)
            NbKit.attach(actions, change, params)
            val detail = NbKit.button(actions, "完整资料") { showDetail(breed) }
            NbKit.attach(actions, detail, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            card.setOnLongClickListener {
                breedMenu(breed)
                true
            }
            bindCover(breed, cover, tip)
        }
    }

    private fun bindCover(breed: CatBreed, cover: ImageView, tip: TextView) {
        val known = images[breed.name]
        if (!known.isNullOrBlank()) {
            tip.visibility = android.view.View.GONE
            NbImg.into(this, cover, known, 14, false, NbPalette.accentSoft(this))
            return
        }
        cover.setImageDrawable(null)
        val error = errors[breed.name]
        tip.visibility = android.view.View.VISIBLE
        if (error != null && error.isNotBlank()) {
            tip.text = "没有取到图片\n" + error.take(36)
            return
        }
        fetch(breed, cover, tip)
    }

    private fun fetch(breed: CatBreed, cover: ImageView, tip: TextView) {
        if (!loading.add(breed.name)) return
        tip.visibility = android.view.View.VISIBLE
        tip.text = "图片加载中…"
        NbTask.io {
            val result = NbCatImages.fetch(breed)
            NbUi.postAlive(this) {
                loading.remove(breed.name)
                if (result.url.isBlank()) {
                    errors[breed.name] = result.reason
                    tip.visibility = android.view.View.VISIBLE
                    tip.text = "没有取到图片\n" + result.reason.take(40)
                    return@postAlive
                }
                errors.remove(breed.name)
                images[breed.name] = result.url
                NbCatImages.remember(this, breed.name, result.url)
                tip.visibility = android.view.View.GONE
                NbImg.into(this, cover, result.url, 14, false, NbPalette.accentSoft(this))
            }
        }
    }

    private fun breedMenu(breed: CatBreed) {
        NbSheet.showMenu(this, breed.name, "品种操作", listOf(
            NbSheet.Action(label = "看大图", detail = "全屏查看这一品种的图片", emphasized = true, onClick = { openLarge(breed) }),
            NbSheet.Action(label = "换一张图片", detail = "重新向图库取图并缓存", onClick = {
                errors.remove(breed.name)
                images.remove(breed.name)
                NbCatImages.forget(this, breed.name)
                rebuild()
            }),
            NbSheet.Action(label = "完整资料", detail = "体重、寿命、被毛、性格、饲养要点", onClick = { showDetail(breed) }),
            NbSheet.Action(label = "清除这一品种的图片缓存", detail = "下次进入会重新联网取图", danger = true, onClick = {
                NbCatImages.forget(this, breed.name)
                images.remove(breed.name)
                errors.remove(breed.name)
                rebuild()
                NbUi.toast(this, "已清除 " + breed.name + " 的图片缓存")
            })
        ), searchable = false)
    }

    private fun openLarge(breed: CatBreed) {
        val url = images[breed.name].orEmpty()
        if (url.isBlank()) {
            NbUi.toast(this, "这一品种还没有取到图片，可以长按品种点「换一张图片」")
            return
        }
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor("#0B0D11"))
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(14), dp(12), dp(14), dp(8))
        val title = TextView(this)
        title.text = breed.name
        title.textSize = 16f
        title.setTextColor(Color.WHITE)
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = TextView(this)
        close.text = "关闭"
        close.textSize = 14f
        close.setTextColor(Color.parseColor("#C9CFD8"))
        close.setPadding(dp(10), dp(4), dp(4), dp(4))
        close.setOnClickListener { dialog.dismiss() }
        bar.addView(close)
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val photo = ImageView(this)
        photo.scaleType = ImageView.ScaleType.FIT_CENTER
        root.addView(photo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.setPadding(dp(14), dp(8), dp(14), dp(18))
        val change = NbKit.button(actions, "换一张") {
            dialog.dismiss()
            errors.remove(breed.name)
            images.remove(breed.name)
            NbCatImages.forget(this, breed.name)
            rebuild()
        }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.rightMargin = dp(8)
        NbKit.attach(actions, change, params)
        val detail = NbKit.button(actions, "品种资料") {
            dialog.dismiss()
            showDetail(breed)
        }
        NbKit.attach(actions, detail, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        dialog.setContentView(root)
        NbImg.into(this, photo, url, 0, false, Color.parseColor("#151A21"))
        dialog.show()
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
