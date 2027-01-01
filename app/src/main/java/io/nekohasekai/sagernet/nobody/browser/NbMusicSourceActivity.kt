package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.music.MusicSource

import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.MusicSource
import io.nekohasekai.sagernet.nobody.music.NbMusicStore
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbMusicSourceActivity : BrowserPageActivity() {

    override val pageTitle: String = "音源管理"

    private var host: LinearLayout? = null

    override fun onPageCreate() {
        section("音源管理", "启用的源会参与搜索；播放只取第一条能解析到直链音频的结果")
        val tools = NbKit.card(pageBody)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val paste = NbKit.solidButton(row, "粘贴导入") { importFromText() }
        NbKit.attach(row, paste, weight(8))
        val remote = NbKit.button(row, "网址导入") { importFromUrl() }
        NbKit.attach(row, remote, weight(8))
        val export = NbKit.button(row, "导出") { exportSources() }
        NbKit.attach(row, export, weight(0))
        tools.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val template = NbKit.button(tools, "查看导入模板") { showTemplate() }
        template.gravity = Gravity.CENTER
        NbKit.attach(tools, template)
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        this.host = host
        render()
        hint("自定义源返回的字段里只要有可以直接播放的音频地址（mp3/m4a/flac 等）就能播；接口只返回 m3u8 时也能播")
    }

    private fun weight(right: Int): LinearLayout.LayoutParams {
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.rightMargin = dp(right)
        return params
    }

    private fun render() {
        val host = host ?: return
        host.removeAllViews()
        val list = NbMusicStore.sources(this)
        val active = list.count { it.enabled }
        TextView(this).also {
            it.text = "共 " + list.size + " 个源，已启用 " + active + " 个"
            it.textSize = 12.5f
            it.setTextColor(NbPalette.textSecondary(this))
            it.setPadding(dp(4), 0, dp(4), dp(8))
            host.addView(it)
        }
        for (source in list) {
            val card = NbKit.card(host)
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val texts = LinearLayout(this)
            texts.orientation = LinearLayout.VERTICAL
            val name = TextView(this)
            name.text = source.name
            name.textSize = 15f
            name.setTextColor(NbPalette.textPrimary(this))
            texts.addView(name)
            val detail = TextView(this)
            detail.text = when {
                source.isKuwo && source.searchUrl.isNotBlank() && source.searchUrl != io.nekohasekai.sagernet.nobody.music.NbMusic.KUWO_SEARCH ->
                    "内置曲库 · 自定义接口 " + host(source.searchUrl)
                source.isKuwo -> "内置曲库 · 搜索、榜单、歌词、播放地址解析齐全"
                else -> "自定义接口 · " + host(source.searchUrl)
            }
            detail.textSize = 11.5f
            detail.setTextColor(NbPalette.textSecondary(this))
            detail.setPadding(0, dp(3), 0, 0)
            texts.addView(detail)
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val toggle = com.google.android.material.switchmaterial.SwitchMaterial(this)
            toggle.isChecked = source.enabled
            toggle.setOnCheckedChangeListener { _, value ->
                NbMusicStore.setEnabled(this, source.id, value)
                render()
            }
            row.addView(toggle)
            card.addView(row)
            card.setOnClickListener { sourceMenu(source) }
        }
        val add = NbKit.card(host)
        val button = NbKit.solidButton(add, "新增一个自定义源") { addSource() }
        button.gravity = Gravity.CENTER
        NbKit.attach(add, button)
    }

    private fun host(url: String): String = runCatching {
        java.net.URI(url).host ?: url.take(40)
    }.getOrElse { url.take(40) }

    private fun sourceMenu(source: MusicSource) {
        val actions = ArrayList<NbSheet.Action>()
        actions.add(NbSheet.Action(label = if (source.enabled) "停用这个源" else "启用这个源") {
            NbMusicStore.setEnabled(this, source.id, !source.enabled)
            render()
        })
        actions.add(NbSheet.Action(label = "查看接口地址", detail = source.searchUrl.take(80)) {
            NbSheet.showDetail(this, source.name, "接口地址", listOf(source.searchUrl.ifBlank { "没有填写" }), onCopy = {
                copy(source.searchUrl)
            })
        })
        if (!source.isKuwo) {
            actions.add(NbSheet.Action(label = "编辑接口字段", detail = "列表路径与字段名") { editSource(source) })
            actions.add(NbSheet.Action(label = "删除这个源", danger = true) {
                NbMusicStore.remove(this, source.id)
                render()
                NbUi.toast(this, "已删除 " + source.name)
            })
        }
        NbSheet.showMenu(this, source.name, if (source.enabled) "已启用" else "已停用", actions, searchable = false)
    }

    private fun editSource(source: MusicSource) {
        NbSheet.showInput(this, "列表路径", "返回 JSON 里装歌曲数组的路径，例如 data.list", source.listPath, "留空则自动找 list 或 data") { path ->
            val updated = source.copy(listPath = path.trim())
            NbMusicStore.upsert(this, updated)
            NbSheet.showInput(this, "歌名字段", "数组里每首歌的歌名键名", updated.nameKey, "例如 name 或 songname") { nameKey ->
                val second = updated.copy(nameKey = nameKey.trim().ifBlank { "name" })
                NbMusicStore.upsert(this, second)
                NbSheet.showInput(this, "播放地址字段", "数组里每首歌的音频直链键名", second.urlKey, "例如 url 或 play_url") { urlKey ->
                    val third = second.copy(urlKey = urlKey.trim().ifBlank { "url" })
                    NbMusicStore.upsert(this, third)
                    NbSheet.showInput(this, "歌手字段", "可选，留空按 artist", third.artistKey, "例如 artist 或 singer") { artistKey ->
                        NbMusicStore.upsert(this, third.copy(artistKey = artistKey.trim().ifBlank { "artist" }))
                        render()
                        NbUi.toast(this, "字段已更新")
                    }
                }
            }
        }
    }

    private fun addSource() {
        NbSheet.showInput(this, "源名称", "展示用的名字，例如 我的源", "", "例如 我的源") { name ->
            NbSheet.showInput(
                this,
                "搜索接口",
                "用 {kw} 表示关键词，{limit} 表示条数，例如 https://api.example.com/search?kw={kw}&n={limit}",
                "",
                "https://",
                multiline = true,
            ) { url ->
                val target = url.trim()
                if (!target.startsWith("http")) {
                    NbUi.toast(this, "接口地址要以 http 开头")
                    return@showInput
                }
                val id = "src_" + System.currentTimeMillis().toString(36)
                NbMusicStore.upsert(
                    this,
                    MusicSource(
                        id = id,
                        name = name.trim().ifBlank { "自定义源" },
                        kind = NbMusicStore.KIND_JSON,
                        enabled = true,
                        searchUrl = target,
                    )
                )
                render()
                NbUi.toast(this, "已添加，展开卡片可继续改字段名")
            }
        }
    }

    private fun importFromText() {
        NbSheet.showInput(this, "粘贴源配置", "支持单个对象或数组，字段见「查看导入模板」", "", "{\"sources\":[…]}", multiline = true) { text ->
            applyImport(text.trim(), "粘贴内容")
        }
    }

    private fun importFromUrl() {
        NbSheet.showInput(this, "从网址导入", "填一个返回源配置 JSON 的地址", "", "https://") { url ->
            val target = url.trim()
            if (!target.startsWith("http")) {
                NbUi.toast(this, "地址要以 http 开头")
                return@showInput
            }
            NbUi.toast(this, "正在下载源配置…")
            NbTask.io {
                val text = runCatching {
                    io.nekohasekai.sagernet.nobody.browser.BrowserMedia.fetchText(target, 15000)
                }.getOrElse {
                    NbUi.postAlive(this) { NbUi.toast(this, "下载失败：" + (it.message ?: "网络不可用")) }
                    return@io
                }
                NbUi.postAlive(this) { applyImport(text, target) }
            }
        }
    }

    private fun applyImport(text: String, origin: String) {
        val parsed = NbMusicStore.parseImport(text)
        if (parsed.first.isEmpty()) {
            NbUi.toast(this, "导入失败：" + parsed.second)
            return
        }
        for (source in parsed.first) NbMusicStore.upsert(this, source)
        render()
        NbSheet.showDetail(
            this,
            "导入完成",
            origin,
            listOf(parsed.second, "已启用：" + parsed.first.count { it.enabled } + " 个") +
                parsed.first.map { "· " + it.name + "（" + it.kind + "）" },
        )
    }

    private fun exportSources() {
        val list = NbMusicStore.sources(this)
        val text = NbMusicStore.parseImportExport(list)
        copy(text)
        NbUi.toast(this, "已复制 " + list.size + " 个源的配置，换机粘贴即可")
    }

    private fun showTemplate() {
        NbSheet.showDetail(
            this,
            "导入模板",
            "对象数组，或 {\"sources\":[…]}",
            listOf(
                "id：唯一标识，可以省略",
                "name：源名称，展示用",
                "kind：json 表示自定义接口",
                "search：搜索接口，{kw} 关键词，{limit} 条数",
                "list：返回 JSON 里歌曲数组的路径，例如 data.list",
                "nameKey / artistKey / albumKey / urlKey / durationKey / coverKey：各字段键名",
                "只要 url 字段是可以直接播放的音频地址（含 m3u8）就能播",
            ),
            onCopy = { copy(NbMusicStore.sample()) },
        )
    }

    private fun copy(text: String) {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(android.content.ClipData.newPlainText("music_source", text))
    }
}
