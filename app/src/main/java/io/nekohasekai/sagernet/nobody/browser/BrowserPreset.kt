package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class AppearancePreset(
    val id: String,
    val name: String,
    val author: String,
    val desc: String,
    val corner: Int,
    val glass: Int,
    val blur: Int,
    val aurora: Boolean,
    val motion: Boolean,
    val fontScale: Int,
    val themeId: String,
)

object BrowserPreset {

    private const val SEED = "presets_seed.json"

    private fun parse(text: String): List<AppearancePreset> {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("presets") ?: return emptyList()
        val out = ArrayList<AppearancePreset>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id")
            if (id.isBlank()) continue
            out.add(
                AppearancePreset(
                    id = id,
                    name = item.optString("name").ifBlank { id },
                    author = item.optString("author").ifBlank { "NobodyVPN" },
                    desc = item.optString("desc"),
                    corner = item.optInt("corner", 18).coerceIn(6, 30),
                    glass = item.optInt("glass", 60).coerceIn(0, 100),
                    blur = item.optInt("blur", 12).coerceIn(0, 25),
                    aurora = item.optBoolean("aurora", false),
                    motion = item.optBoolean("motion", true),
                    fontScale = item.optInt("fontScale", 100).coerceIn(70, 200),
                    themeId = item.optString("themeId"),
                )
            )
        }
        return out
    }

    fun bundled(context: Context): List<AppearancePreset> {
        val text = runCatching {
            context.assets.open(SEED).use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: return emptyList()
        return parse(text)
    }

    fun load(context: Context): Pair<List<AppearancePreset>, String> {
        val online = BrowserFeed.fetch(context, "presets.json", 7000)
        if (online != null) {
            val parsed = parse(online.first)
            if (parsed.isNotEmpty()) return parsed to online.second + " · 共 " + parsed.size + " 套"
        }
        val bundled = bundled(context)
        if (bundled.isNotEmpty()) return bundled to "内置预设 · 共 " + bundled.size + " 套"
        return emptyList<AppearancePreset>() to "预设源暂时不可用"
    }

    fun apply(context: Context, preset: AppearancePreset): String {
        BrowserStore.cardRadius = preset.corner
        BrowserStore.glassAlpha = preset.glass
        BrowserStore.glassBlur = preset.blur
        BrowserStore.auroraBg = preset.aurora
        BrowserStore.motionFx = preset.motion
        BrowserStore.a11yFontScale = preset.fontScale
        if (preset.themeId.isBlank()) {
            if (BrowserStore.homeThemeId.isNotBlank()) {
                NbHomeTheme.clear(context)
            }
        } else {
            BrowserStore.homeThemeId = preset.themeId
        }
        BrowserStore.presetId = preset.id
        return preset.name
    }

    fun current(): String = BrowserStore.presetId

    fun json(preset: AppearancePreset): JSONObject = JSONObject()
        .put("id", preset.id)
        .put("name", preset.name)
        .put("author", preset.author)
        .put("desc", preset.desc)
        .put("corner", preset.corner)
        .put("glass", preset.glass)
        .put("blur", preset.blur)
        .put("aurora", preset.aurora)
        .put("motion", preset.motion)
        .put("fontScale", preset.fontScale)
        .put("themeId", preset.themeId)

    fun arrayJson(list: List<AppearancePreset>): String {
        val array = JSONArray()
        list.forEach { array.put(json(it)) }
        return JSONObject().put("version", 1).put("presets", array).toString(2)
    }
}