package io.nekohasekai.sagernet.nobody.browser

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.util.UUID

class BrowserScriptsActivity : ThemedActivity() {

    private lateinit var root: LinearLayout
    private lateinit var container: LinearLayout
    private lateinit var empty: android.view.View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(background())
        setContentView(root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(root, top = true, bottom = true)
        buildBar()
        container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(dp(14), dp(10), dp(14), dp(24))
        empty = io.nekohasekai.sagernet.nobody.ui.NbKit.empty(
            container,
            "还没有脚本",
            "点右上角「新建」写一个，或点「脚本大全」装现成的。",
        )
        val scroll = ScrollView(this)
        scroll.addView(container)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    override fun onResume() {
        super.onResume()
        if (::container.isInitialized) refresh()
    }

    private fun background(): Int = if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt()

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun buildBar() {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(8), dp(8), dp(8), dp(8))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(NbPalette.textPrimary(this))
        back.setPadding(dp(8), dp(4), dp(14), dp(4))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = "脚本"
        title.textSize = 19f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val lib = MaterialButton(this)
        lib.text = "脚本大全"
        lib.textSize = 13f
        lib.setOnClickListener {
            runCatching { startActivity(android.content.Intent(this, BrowserScriptLibActivity::class.java)) }
        }
        bar.addView(lib)
        val add = MaterialButton(this)
        add.text = "新建"
        add.textSize = 13f
        add.setOnClickListener { showAddMenu() }
        bar.addView(add)
        root.addView(bar)
    }

    private fun showAddMenu() {
        val items = arrayOf("新建脚本", "从链接下载", "导入脚本文件")
        MaterialAlertDialogBuilder(this)
            .setTitle("脚本")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> editScript(null)
                    1 -> downloadScript()
                    2 -> importScript()
                }
            }
            .show()
    }

    private fun downloadScript() {
        val input = EditText(this)
        input.hint = "脚本地址（http/https）"
        input.inputType = InputType.TYPE_TEXT_VARIATION_URI
        MaterialAlertDialogBuilder(this)
            .setTitle("下载脚本")
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("下载") { _, _ ->
                val url = input.text.toString().trim()
                if (url.isEmpty()) return@setPositiveButton
                NbUi.toast(this, "开始下载")
                io.nekohasekai.sagernet.nobody.core.NbTask.io {
                    val text = runCatching {
                        java.net.URL(url).openConnection().run {
                            connectTimeout = 15000
                            readTimeout = 15000
                            (getInputStream()).bufferedReader().use { it.readText() }
                        }
                    }.getOrNull()
                    NbUi.post {
                        if (text.isNullOrBlank()) {
                            NbUi.toast(this@BrowserScriptsActivity, "下载失败")
                        } else {
                            saveNew(text)
                        }
                    }
                }
            }
            .show()
    }

    private fun importScript() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching { startActivityForResult(intent, REQ_IMPORT) }.onFailure {
            NbUi.toast(this, "无法打开文件选择器")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val text = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (text.isNullOrBlank()) {
            NbUi.toast(this, "读取失败")
        } else {
            saveNew(text)
        }
    }

    private fun saveNew(code: String) {
        val script = UserScript(
            id = UUID.randomUUID().toString(),
            name = ScriptStore.metaName(code),
            version = ScriptStore.metaVersion(code),
            matches = ScriptStore.metaMatches(code),
            code = code,
        )
        ScriptStore.upsert(script)
        refresh()
        NbUi.toast(this, "已保存：" + script.name)
    }

    private fun refresh() {
        container.removeAllViews()
        val list = ScriptStore.list()
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        if (list.isEmpty()) container.addView(empty)
        list.forEach { script -> container.addView(row(script)) }
    }

    private fun row(script: UserScript): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16), dp(14), dp(16), dp(14))
        card.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(10)
        card.layoutParams = params
        val name = TextView(this)
        name.text = script.name + "  v" + script.version
        name.textSize = 15f
        name.setTextColor(NbPalette.textPrimary(this))
        card.addView(name)
        val meta = TextView(this)
        meta.text = script.matches.joinToString(" ") + (if (script.enabled) "  · 已启用" else "  · 已停用")
        meta.textSize = 11f
        meta.setTextColor(NbPalette.textSecondary(this))
        meta.setPadding(0, dp(3), 0, 0)
        card.addView(meta)
        card.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(script.name)
                .setItems(arrayOf("编辑", if (script.enabled) "停用" else "启用", "删除")) { _, which ->
                    when (which) {
                        0 -> editScript(script)
                        1 -> {
                            ScriptStore.upsert(script.copy(enabled = !script.enabled))
                            refresh()
                        }
                        else -> {
                            ScriptStore.remove(script.id)
                            refresh()
                        }
                    }
                }
                .show()
        }
        return card
    }

    private fun editScript(script: UserScript?) {
        val editor = EditText(this)
        editor.setText(script?.code ?: ScriptStore.template())
        editor.setTextColor(NbPalette.textPrimary(this))
        editor.textSize = 12f
        editor.typeface = android.graphics.Typeface.MONOSPACE
        editor.gravity = Gravity.TOP or Gravity.START
        editor.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        editor.setPadding(dp(12), dp(12), dp(12), dp(12))
        editor.minLines = 14
        val wrapper = ScrollView(this)
        wrapper.addView(editor)
        MaterialAlertDialogBuilder(this)
            .setTitle(if (script == null) "新建脚本" else "编辑脚本")
            .setView(wrapper)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                val code = editor.text.toString()
                if (code.isBlank()) return@setPositiveButton
                val base = script ?: UserScript(id = UUID.randomUUID().toString(), name = ScriptStore.metaName(code), code = code)
                ScriptStore.upsert(
                    base.copy(
                        name = ScriptStore.metaName(code),
                        version = ScriptStore.metaVersion(code),
                        matches = ScriptStore.metaMatches(code),
                        code = code,
                        at = System.currentTimeMillis(),
                    )
                )
                refresh()
                NbUi.toast(this, "已保存")
            }
            .show()
    }

    companion object {
        private const val REQ_IMPORT = 0x4E71
    }
}
