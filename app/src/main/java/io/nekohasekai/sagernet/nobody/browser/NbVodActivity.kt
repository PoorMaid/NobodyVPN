package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.nobody.vod.NbVod
import io.nekohasekai.sagernet.nobody.vod.NbVodOnline
import io.nekohasekai.sagernet.nobody.ui.NbKit

class NbVodActivity : BrowserPageActivity() {

    override val pageTitle: String = "免费影视"

    private var resultHost: LinearLayout? = null
    private var keywordInput: EditText? = null
    private var statusText: TextView? = null
    private var sourceChip: TextView? = null
    private val disabled = HashSet<String>()

    override fun onBarExtra(bar: LinearLayout) {
        val more = TextView(this)
        more.text = "说明"
        more.textSize = 13f
        more.setTextColor(NbPalette.textSecondary(this))
        more.setPadding(dp(8), dp(2), dp(4), dp(2))
        more.setOnClickListener {
            NbSheet.showDetail(
                this,
                "免费影视",
                "公开采集源索引 · 直连播放",
                listOf(
                    "内置的源都是公开的苹果 CMS 采集接口，只提供片名、简介与播放地址索引，不转存任何文件。",
                    "播放地址多为 m3u8 直链，播放器按流实时取，不下载完整文件，不占本地存储。",
                    "搜索会同时在所有启用的源里查，某个源连不上会跳过并在结果里写明，不会静默。",
                    "如果某个源只给了网页分享页而没有直链，页面会明确提示「这个源没有可直连地址」，换源即可。",
                    "可以自己添加源：菜单里填接口地址（形如 https://xxx/api.php/provide/vod/），自定义源保存在本机。",
                    "所有源都来自第三方，可用性会随时间变化，失效的源可以在「源管理」里关掉。",
                ),
            )
        }
        bar.addView(more)
        val manage = TextView(this)
        manage.text = "源管理"
        manage.textSize = 13f
        manage.setTextColor(NbPalette.textSecondary(this))
        manage.setPadding(dp(8), dp(2), dp(4), dp(2))
        manage.setOnClickListener { manageSources() }
        bar.addView(manage)
    }

    override fun onPageCreate() {
        section("免费影视", "片名一搜就出，选集直连播放；内置多个公开源，可自行增删")
        val card = NbKit.card(pageBody)
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        val input = NbKit.input(this, "片名、演员或关键词", "")
        input.isSingleLine = true
        keywordInput = input
        row.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val go = NbKit.solidButton(row, "搜索") { search() }
        row.addView(go, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
        card.addView(row)
        val chipsScroll = HorizontalScrollView(this)
        chipsScroll.isHorizontalScrollBarEnabled = false
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        chipsScroll.addView(chips)
        val chip = TextView(this)
        chip.textSize = 12.5f
        chip.setPadding(dp(12), dp(7), dp(12), dp(7))
        chip.gravity = Gravity.CENTER
        chip.setTextColor(NbPalette.textPrimary(this))
        chip.background = NbKit.tintedBackground(this, NbPalette.accentSoft(this), 12)
        chip.setOnClickListener { manageSources() }
        sourceChip = chip
        chips.addView(chip)
        card.addView(chipsScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        val status = TextView(this)
        status.textSize = 12f
        status.setTextColor(NbPalette.textSecondary(this))
        status.setPadding(0, dp(8), 0, 0)
        status.visibility = View.GONE
        statusText = status
        card.addView(status)
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        resultHost = host
        pageBody.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint("点结果进详情，选线路和集数直接播放；播放失败会写明具体原因")
        paintChip()
        showTips()
    }

    private fun paintChip() {
        val total = NbVod.sources(this).size
        val active = total - disabled.count { api -> NbVod.sources(this).any { it.api == api } }
        sourceChip?.text = "源：已启用 " + active.coerceAtLeast(0) + " / 共 " + total + " · 点这里管理"
    }

    private fun showTips() {
        val host = resultHost ?: return
        host.removeAllViews()
        NbKit.empty(host, "还没有搜索", "上面输入片名，例如「庆余年」「流浪地球」，回车或点搜索")
    }

    private fun search() {
        val keyword = keywordInput?.text?.toString()?.trim().orEmpty()
        if (keyword.isEmpty()) {
            NbUi.toast(this, "先输入片名或关键词")
            return
        }
        val host = resultHost ?: return
        host.removeAllViews()
        NbKit.loading(host, "正在同时搜索已启用的源…")
        statusText?.visibility = View.GONE
        val all = NbVod.sources(this)
        val active = all.filter { !disabled.contains(it.api) }
        if (active.isEmpty()) {
            host.removeAllViews()
            NbKit.empty(host, "所有源都被关掉了", "点上面的「源」恢复几个再搜")
            return
        }
        NbTask.io {
            val started = System.currentTimeMillis()
            val items = runCatching { NbVod.search(keyword, active) }
            NbUi.post {
                val cost = (System.currentTimeMillis() - started) / 1000.0
                val list = items.getOrNull()
                host.removeAllViews()
                if (list == null) {
                    NbKit.empty(host, "搜索失败", items.exceptionOrNull()?.message ?: "网络不可用")
                    statusText?.visibility = View.GONE
                    return@post
                }
                if (list.isEmpty()) {
                    NbKit.empty(host, "没搜到「" + keyword + "」", "换个关键词，或者在「源管理」里多开几个源")
                    statusText?.apply {
                        text = "共搜了 " + active.size + " 个源，用时 " + String.format("%.1f", cost) + " 秒，没有匹配结果"
                        visibility = View.VISIBLE
                    }
                    return@post
                }
                statusText?.apply {
                    text = "找到 " + list.size + " 条，来自 " + list.map { it.sourceName }.distinct().size + " 个源，用时 " + String.format("%.1f", cost) + " 秒"
                    visibility = View.VISIBLE
                }
                for (item in list) host.addView(buildRow(item))
            }
        }
    }

    private fun buildRow(item: NbVod.Item): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        card.background = NbKit.cardBackground(this)
        card.isClickable = true
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(8)
        card.layoutParams = params
        val title = TextView(this)
        title.text = item.name
        title.textSize = 14.5f
        title.setTextColor(NbPalette.textPrimary(this))
        card.addView(title)
        val meta = ArrayList<String>()
        if (item.remarks.isNotBlank()) meta.add(item.remarks)
        if (item.year.isNotBlank()) meta.add(item.year)
        if (item.area.isNotBlank()) meta.add(item.area)
        if (item.typeName.isNotBlank()) meta.add(item.typeName)
        meta.add("源：" + item.sourceName)
        val sub = TextView(this)
        sub.text = meta.joinToString(" · ")
        sub.textSize = 11.5f
        sub.setTextColor(NbPalette.textSecondary(this))
        sub.setPadding(0, dp(4), 0, 0)
        card.addView(sub)
        card.setOnClickListener { NbVodDetailActivity.open(this, item) }
        return card
    }

    private fun manageSources() {
        val actions = ArrayList<NbSheet.Action>()
        for (source in NbVod.sources(this)) {
            val on = !disabled.contains(source.api)
            actions.add(
                NbSheet.Action(
                    label = source.name,
                    detail = source.api,
                    checked = on,
                    onToggle = { state ->
                        if (state) disabled.remove(source.api) else disabled.add(source.api)
                        paintChip()
                    },
                ) { },
            )
        }
        actions.add(
            NbSheet.Action(label = "离线缓存", detail = "看已缓存与正在缓存的影片，断网也能看") {
                NbVodCacheActivity.open(this)
            },
        )
        actions.add(
            NbSheet.Action(
                label = "更新在线源清单",
                detail = "上次更新：" + NbVodOnline.stamp(this) + " · 在线 " + NbVodOnline.online(this).size + " 个",
            ) { refreshOnline() },
        )
        actions.add(
            NbSheet.Action(label = "检测源可用性", detail = "逐个请求接口，写出延迟与失败原因，不猜") {
                healthCheck()
            },
        )
        if (NbVodOnline.online(this).isNotEmpty()) {
            actions.add(
                NbSheet.Action(label = "清空在线源", detail = "回到内置清单，下次更新可重新拉取") {
                    NbVodOnline.clear(this)
                    paintChip()
                    NbUi.toast(this, "已清空在线源，现在只用内置清单")
                },
            )
        }
        actions.add(
            NbSheet.Action(label = "添加自定义源", detail = "填苹果 CMS 接口地址，形如 https://xxx/api.php/provide/vod/") {
                NbSheet.showInput(this, "添加源", "接口地址", "", "https://xxx/api.php/provide/vod/") { value ->
                    val api = value.trim()
                    if (!api.startsWith("http")) {
                        NbUi.toast(this, "地址要以 http 或 https 开头")
                    } else if (NbVod.addCustom(this, "", api)) {
                        NbUi.toast(this, "已添加，会自动参与搜索")
                        paintChip()
                    } else {
                        NbUi.toast(this, "这个地址已经在列表里了")
                    }
                }
            },
        )
        actions.add(
            NbSheet.Action(label = "删除自定义源", detail = "只能删自己加的，内置源用开关关闭", danger = true) {
                val mine = NbVod.custom(this)
                if (mine.isEmpty()) {
                    NbUi.toast(this, "还没有自定义源")
                } else {
                    val del = ArrayList<NbSheet.Action>()
                    for (source in mine) {
                        del.add(NbSheet.Action(label = source.name, detail = source.api, danger = true) {
                            NbVod.removeCustom(this, source.api)
                            NbUi.toast(this, "已删除 " + source.name)
                            paintChip()
                        })
                    }
                    NbSheet.showMenu(this, "删除自定义源", "只删自己加的源", del)
                }
            },
        )
        NbSheet.showMenu(this, "源管理", "开关源、添加或删除自定义源", actions)
    }

    private fun refreshOnline() {
        NbUi.toast(this, "正在拉取在线清单…")
        NbTask.io {
            val result = NbVodOnline.refresh(this)
            NbUi.postAlive(this) {
                paintChip()
                NbSheet.showDetail(
                    this,
                    "在线源清单",
                    if (result.ok) "更新成功" else "更新失败",
                    listOf(
                        result.message,
                        "清单地址：" + NbVodOnline.REMOTE,
                        "内置源：" + NbVod.bundled(this).size + " 个",
                        "在线源：" + NbVodOnline.online(this).size + " 个",
                        "自定义源：" + NbVod.custom(this).size + " 个",
                        "上次更新：" + NbVodOnline.stamp(this),
                        "清单只提供源的接口地址，影片索引与播放地址仍然实时从源站取，不转存任何内容。",
                    ),
                )
            }
        }
    }

    private fun healthCheck() {
        val sources = NbVod.sources(this)
        if (sources.isEmpty()) {
            NbUi.toast(this, "当前没有启用的源")
            return
        }
        NbUi.toast(this, "正在检测 " + sources.size + " 个源，请稍等…")
        NbTask.io {
            val healths = NbVodOnline.probeAll(sources)
            NbUi.postAlive(this) {
                var ok = 0
                val lines = ArrayList<String>()
                for (health in healths) {
                    if (health.ok) ok++
                    lines.add(
                        (if (health.ok) "可用 · " else "失败 · ") + health.name +
                            " · " + health.latency + "ms · " + health.message,
                    )
                }
                NbSheet.showDetail(
                    this,
                    "源可用性",
                    "可用 " + ok + " / 共 " + healths.size + " · 逐个请求接口的真实结果",
                    lines,
                )
            }
        }
    }

    companion object {
        fun open(context: Context) {
            runCatching { context.startActivity(Intent(context, NbVodActivity::class.java)) }
                .onFailure { NbUi.toast(context, "无法打开免费影视") }
        }
    }
}
