package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask

class BrowserPresetActivity : BrowserPageActivity() {

    override val pageTitle = "云端预设"

    private var items: List<AppearancePreset> = emptyList()
    private var note = ""

    override fun onBarExtra(bar: LinearLayout) {
        val refresh = TextView(this)
        refresh.text = "刷新"
        refresh.textSize = 14f
        refresh.setTextColor(NbPalette.accent(this))
        refresh.setPadding(dp(10), dp(4), dp(6), dp(4))
        refresh.setOnClickListener { load(true) }
        bar.addView(refresh)
    }

    override fun onPageCreate() {
        render()
        load(false)
    }

    private fun load(force: Boolean) {
        if (force) toast("正在拉取预设")
        NbTask.io {
            val result = BrowserPreset.load(this)
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                items = result.first
                note = result.second
                render()
            }
        }
    }

    private fun render() {
        pageBody.removeAllViews()
        section("个性化预设", "一次应用圆角、玻璃、模糊、动效与字号")
        hint(if (note.isBlank()) "正在读取预设" else note)
        if (items.isEmpty()) {
            hint("预设源暂时不可用，可稍后重试，已应用的外观不会改变")
            return
        }
        val current = BrowserPreset.current()
        for (item in items) {
            val card = card()
            NbB.row(
                card,
                item.name,
                item.desc,
                if (item.id == current) "使用中" else item.author,
            ) { applyPreset(item) }
            NbB.row(
                card,
                "细节",
                "圆角 " + item.corner + "dp · 玻璃 " + item.glass + "% · 模糊 " + item.blur +
                    " · 字号 " + item.fontScale + "% · 动效" + (if (item.motion) "开" else "关") +
                    " · 极光" + (if (item.aurora) "开" else "关"),
                "",
            ) { NbSheet.showDetail(this, item.name, item.desc, describe(item)) }
        }
        section("导出与导入")
        row("导出当前外观为预设文本", "可保存到便签或分享给其他设备", "") { exportCurrent() }
        row("从剪贴板导入预设", "粘贴预设 JSON，离线也能用", "") { importClipboard() }
        hint("预设只调整外观参数，不改动书签、历史与账号数据。")
    }

    private fun describe(item: AppearancePreset): List<String> = listOf(
        "标识：" + item.id,
        "作者：" + item.author,
        "圆角：" + item.corner + "dp",
        "玻璃浓度：" + item.glass + "%",
        "模糊半径：" + item.blur,
        "极光背景：" + (if (item.aurora) "开" else "关"),
        "界面动效：" + (if (item.motion) "开" else "关"),
        "字号比例：" + item.fontScale + "%",
        "浏览器主页：" + if (item.themeId.isBlank()) "原生主页" else item.themeId,
    )

    private fun applyPreset(item: AppearancePreset) {
        val name = BrowserPreset.apply(this, item)
        toast("已应用：" + name)
        render()
    }

    private fun exportCurrent() {
        val current = AppearancePreset(
            id = "custom-" + System.currentTimeMillis(),
            name = "当前外观",
            author = BrowserStore.profileName.ifBlank { "本机" },
            desc = "导出于本机当前外观设置",
            corner = BrowserStore.cardRadius,
            glass = BrowserStore.glassAlpha,
            blur = BrowserStore.glassBlur,
            aurora = BrowserStore.auroraBg,
            motion = BrowserStore.motionFx,
            fontScale = BrowserStore.a11yFontScale,
            themeId = BrowserStore.homeThemeId,
        )
        val text = BrowserPreset.arrayJson(listOf(current))
        copy(text, "预设已复制到剪贴板")
    }

    private fun importClipboard() {
        val text = readClip()
        if (text.isBlank()) {
            toast("剪贴板没有内容")
            return
        }
        NbSheet.showConfirm(this, "导入预设", "将应用剪贴板中的第一套预设外观，确定继续？", "应用", "取消") {
            val applied = runCatching {
                val root = org.json.JSONObject(text)
                val array = root.optJSONArray("presets")
                    ?: throw IllegalArgumentException("缺少 presets 字段")
                if (array.length() <= 0) throw IllegalArgumentException("预设为空")
                val first = array.optJSONObject(0) ?: throw IllegalArgumentException("预设格式不正确")
                val preset = AppearancePreset(
                    id = first.optString("id", "imported"),
                    name = first.optString("name", "导入预设"),
                    author = first.optString("author", "本机"),
                    desc = first.optString("desc"),
                    corner = first.optInt("corner", BrowserStore.cardRadius).coerceIn(6, 30),
                    glass = first.optInt("glass", BrowserStore.glassAlpha).coerceIn(0, 100),
                    blur = first.optInt("blur", BrowserStore.glassBlur).coerceIn(0, 25),
                    aurora = first.optBoolean("aurora", BrowserStore.auroraBg),
                    motion = first.optBoolean("motion", BrowserStore.motionFx),
                    fontScale = first.optInt("fontScale", BrowserStore.a11yFontScale).coerceIn(70, 200),
                    themeId = first.optString("themeId"),
                )
                BrowserPreset.apply(this, preset)
                preset.name
            }
            if (applied.isSuccess) {
                toast("已应用：" + applied.getOrNull())
                render()
            } else {
                toast("导入失败：" + (applied.exceptionOrNull()?.message ?: ""))
            }
        }
    }

    private fun clipboard(): android.content.ClipboardManager? {
        val service = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
        return service as? android.content.ClipboardManager
    }

    private fun copy(text: String, message: String) {
        val manager = clipboard()
        if (manager == null) {
            toast("剪贴板不可用")
            return
        }
        runCatching {
            manager.setPrimaryClip(android.content.ClipData.newPlainText("preset", text))
            toast(message)
        }.onFailure { toast("复制失败") }
    }

    private fun readClip(): String = runCatching {
        val manager = clipboard() ?: return ""
        val clip = manager.primaryClip ?: return ""
        clip.getItemAt(0).coerceToText(this).toString()
    }.getOrDefault("")

    companion object {
        fun start(context: android.content.Context) {
            runCatching {
                context.startActivity(android.content.Intent(context, BrowserPresetActivity::class.java))
            }
        }
    }
}