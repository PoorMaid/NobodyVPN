package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbHttp
import io.nekohasekai.sagernet.nobody.core.NbTask
import okhttp3.Request

class BrowserTranslateLocalActivity : BrowserPageActivity() {

    override val pageTitle: String = "本地离线翻译"

    private var status: TextView? = null

    private val sources = listOf(
        "https://raw.githubusercontent.com/PoorMaid/NobodyVPN/main/doc/offline_dict.tsv",
        "https://cdn.jsdelivr.net/gh/PoorMaid/NobodyVPN@main/doc/offline_dict.tsv",
        "https://ghproxy.net/https://raw.githubusercontent.com/PoorMaid/NobodyVPN/main/doc/offline_dict.tsv",
        "https://raw.gitmirror.com/PoorMaid/NobodyVPN/main/doc/offline_dict.tsv",
    )

    override fun onPageCreate() {
        section("能力说明", "本地词库完全在设备上运行，不联网、不上传任何文字，适合没网或不想把内容发给第三方时使用")
        section("准确度边界", "本地模式按词与短语逐条替换，单词与固定搭配准确，长句的语法与语序不会改变；需要通顺整句请用智能模式或微软、谷歌通道")
        val label = TextView(this)
        label.textSize = 12.5f
        label.setTextColor(NbPalette.textPrimary(this))
        label.setPadding(dp(4), dp(6), dp(4), dp(6))
        label.setLineSpacing(dp(3).toFloat(), 1f)
        label.text = stateLine()
        pageBody.addView(
            label,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        status = label

        section("离线模式", "联网通道全部失败时会回落到本地词库；仅本地模式下完全不发送网络请求")
        row("当前模式", "轻触切换", modeLabel()) { pickMode() }

        section("扩展词库", "内置词库覆盖常用词与短句；下载扩展词表可以覆盖更多内容，文件很小")
        row("扩展词库", "保存在应用私有目录，不占系统空间", "扩展 " + BrowserLocalTranslate.extraCount() + " 条") {
            NbSheet.showMenu(
                this,
                "扩展词库",
                "已加载 " + BrowserLocalTranslate.extraCount() + " 条",
                listOf(
                    NbSheet.Action("下载或更新扩展词库", R.drawable.ic_baseline_download_24, emphasized = true, detail = "多源自动尝试：直连、加速镜像") {
                        download()
                    },
                    NbSheet.Action("清空扩展词库", R.drawable.ic_action_delete, danger = true, detail = "只删除扩展部分，内置词库保留") {
                        val removed = BrowserLocalTranslate.clearExtra()
                        NbUi.toast(this, if (removed) "已清空扩展词库" else "没有可清空的扩展词库")
                        refresh()
                    },
                    NbSheet.Action("查看词库位置", R.drawable.ic_baseline_info_24) {
                        NbUi.toast(this, BrowserLocalTranslate.extraFile().absolutePath)
                    },
                ),
            )
        }
        button("本地自检") {
            val started = System.currentTimeMillis()
            val sample = listOf("hello", "settings", "download")
            val out = BrowserLocalTranslate.translate(sample, "zh-Hans")
            val cost = System.currentTimeMillis() - started
            setStatus(
                if (out == null) {
                    "本地自检失败：" + BrowserLocalTranslate.note()
                } else {
                    "本地自检通过，" + cost + " 毫秒：hello → " + out[0] + "，settings → " + out[1] + "，download → " + out[2]
                },
            )
        }

        hint("本地词库适合单词与短句的离线翻译；整段长文仍由联网通道负责。若要离线翻译整段长文，需要体积上百兆的神经机器翻译模型，可在应用商店里安装离线翻译内核后启用。")
    }

    private fun refresh() {
        val view = status ?: return
        if (!NbUi.alive(this)) return
        view.text = stateLine()
    }

    private fun setStatus(text: String) {
        NbUi.postAlive(this) {
            val view = status ?: return@postAlive
            if (!NbUi.alive(this)) return@postAlive
            view.text = text + "\n" + stateLine()
        }
    }

    private fun stateLine(): String {
        val mode = BrowserLocalTranslate.mode()
        val count = BrowserLocalTranslate.count()
        val extra = BrowserLocalTranslate.extraCount()
        val ready = if (count > 0) "可用" else "不可用"
        return "词库状态：" + ready + "\n内置与扩展合计：" + count + " 条（扩展 " + extra + " 条）\n离线模式：" + modeLabel() +
            "\n引擎设置：" + BrowserTranslateCore.modeLabel(BrowserStore.translateEngine) +
            "\n词库位置：" + BrowserLocalTranslate.extraFile().parent
    }

    private fun modeLabel(): String = when (BrowserLocalTranslate.mode()) {
        "only" -> "仅本地（不联网）"
        "prefer" -> "本地优先（失败再联网）"
        else -> "关闭（仅作兜底）"
    }

    private fun pickMode() {
        val codes = listOf("off", "prefer", "only")
        val labels = arrayOf("关闭：仅作兜底", "本地优先：先查本地再联网", "仅本地：完全不联网")
        val current = codes.indexOf(BrowserLocalTranslate.mode()).coerceAtLeast(0)
        NbUi.show(
            this,
            MaterialAlertDialogBuilder(this)
                .setTitle("离线模式")
                .setSingleChoiceItems(labels, current) { dialog, which ->
                    BrowserStore.translateLocalMode = codes[which]
                    dialog.dismiss()
                    refresh()
                    toast("已切换为" + labels[which].substringBefore('：'))
                }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private fun download() {
        setStatus("正在下载扩展词库…")
        NbTask.launchHeavy {
            var saved = 0
            var lastError = ""
            var used = ""
            for (url in sources) {
                val text = runCatching {
                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", "NobodyVPN")
                        .build()
                    NbHttp.text.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) null else response.body?.string()
                    }
                }.getOrNull()
                if (text.isNullOrBlank() || !text.contains('\t')) {
                    lastError = url.substringAfter("//").substringBefore('/') + " 无有效内容"
                    continue
                }
                saved = BrowserLocalTranslate.saveExtra(text)
                used = url.substringAfter("//").substringBefore('/')
                if (saved > 0) break
            }
            NbUi.postAlive(this@BrowserTranslateLocalActivity) {
                if (!NbUi.alive(this@BrowserTranslateLocalActivity)) return@postAlive
                if (saved > 0) {
                    setStatus("扩展词库已更新：" + saved + " 条，来源 " + used)
                    toast("扩展词库已更新，共 " + saved + " 条")
                } else {
                    setStatus("下载失败：" + lastError.ifBlank { "所有镜像都无响应" })
                    toast("扩展词库下载失败")
                }
            }
        }
    }
}
