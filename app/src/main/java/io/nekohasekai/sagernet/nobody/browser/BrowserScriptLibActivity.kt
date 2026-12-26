package io.nekohasekai.sagernet.nobody.browser

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask

class BrowserScriptLibActivity : BrowserPageActivity() {

    override val pageTitle: String = "脚本大全"

    private var loading = false

    override fun onPageCreate() {
        load()
    }

    private fun load() {
        if (loading) return
        loading = true
        pageBody.removeAllViews()
        hint("从公开脚本库拉取常用浏览器脚本，安装后会出现在「脚本」里，可随时停用或删除。")
        row("刷新列表") { load() }
        hint("正在拉取脚本库…")
        NbTask.io {
            val result = BrowserScriptLib.load()
            NbUi.post {
                if (!NbUi.alive(this)) return@post
                loading = false
                render(result.first, result.second)
            }
        }
    }

    private fun render(scripts: List<LibScript>, error: String) {
        pageBody.removeAllViews()
        hint("从公开脚本库拉取常用浏览器脚本，安装后会出现在「脚本」里，可随时停用或删除。")
        row("脚本设置") { startActivity(android.content.Intent(this, BrowserScriptsActivity::class.java)) }
        row("刷新列表") { load() }
        if (scripts.isEmpty()) {
            hint(if (error.isBlank()) "脚本库暂时没有内容" else error)
            return
        }
        val groups = scripts.groupBy { it.category }
        for ((category, items) in groups) {
            section(category, items.size.toString() + " 个")
            for (item in items) {
                row(item.name, item.description.ifBlank { "点击安装" }) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle(item.name)
                        .setMessage(item.description.ifBlank { "该脚本没有写说明。" } + "\n\n安装后会立即启用，可在脚本页随时关闭。")
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton("安装") { _, _ ->
                            toast("开始下载")
                            NbTask.io {
                                val failure = BrowserScriptLib.download(item)
                                NbUi.post {
                                    if (!NbUi.alive(this)) return@post
                                    toast(failure ?: ("已安装：" + item.name))
                                }
                            }
                        }
                        .show()
                }
            }
        }
        hint("脚本来源：" + BrowserScriptLib.sources().first())
    }
}