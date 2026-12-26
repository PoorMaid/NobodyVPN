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

class BrowserPasswordActivity : ThemedActivity() {

    private lateinit var container: LinearLayout
    private lateinit var empty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
        setContentView(root)
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(root)

        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12), dp(10), dp(12), dp(6))
        val back = TextView(this)
        back.text = "←"
        back.textSize = 22f
        back.setTextColor(NbPalette.textPrimary(this))
        back.setPadding(dp(4), dp(2), dp(14), dp(2))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = TextView(this)
        title.text = "密码管理"
        title.textSize = 18f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val add = MaterialButton(this)
        add.text = "新增"
        add.textSize = 13f
        add.setOnClickListener { edit(null) }
        bar.addView(add)
        root.addView(bar)

        val tip = TextView(this)
        tip.text = "账号密码用 AES-GCM 加密后保存在本机，只在本机浏览器里自动填充，不上传云端。"
        tip.textSize = 11.5f
        tip.setTextColor(NbPalette.textSecondary(this))
        tip.setPadding(dp(16), 0, dp(16), dp(8))
        root.addView(tip)

        container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(dp(14), 0, dp(14), dp(28))
        empty = TextView(this)
        empty.text = "还没有保存的账号"
        empty.gravity = Gravity.CENTER
        empty.setTextColor(NbPalette.textSecondary(this))
        empty.setPadding(0, dp(50), 0, 0)
        val scroll = ScrollView(this)
        scroll.addView(container)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        refresh()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun refresh() {
        container.removeAllViews()
        val items = PasswordStore.list()
        if (items.isEmpty()) container.addView(empty)
        for (item in items) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(16), dp(14), dp(16), dp(14))
            card.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.bottomMargin = dp(8)
            val host = TextView(this)
            host.text = item.host
            host.textSize = 14.5f
            host.setTextColor(NbPalette.textPrimary(this))
            card.addView(host)
            val user = TextView(this)
            user.text = item.username + "　" + "•".repeat(6)
            user.textSize = 11.5f
            user.setTextColor(NbPalette.textSecondary(this))
            user.setPadding(0, dp(3), 0, 0)
            card.addView(user)
            card.setOnClickListener {
                MaterialAlertDialogBuilder(this)
                    .setTitle(item.host)
                    .setItems(arrayOf("编辑", "复制密码", "删除")) { _, which ->
                        when (which) {
                            0 -> edit(item)
                            1 -> {
                                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("password", item.password))
                                NbUi.toast(this, "已复制")
                            }
                            else -> {
                                PasswordStore.remove(item.id)
                                refresh()
                            }
                        }
                    }
                    .show()
            }
            container.addView(card, params)
        }
    }

    private fun edit(existing: Credential?) {
        val wrapper = LinearLayout(this)
        wrapper.orientation = LinearLayout.VERTICAL
        wrapper.setPadding(dp(20), dp(8), dp(20), 0)
        val host = EditText(this)
        host.hint = "网站域名（例如 github.com）"
        host.inputType = InputType.TYPE_TEXT_VARIATION_URI
        host.setText(existing?.host ?: "")
        wrapper.addView(host)
        val user = EditText(this)
        user.hint = "账号"
        user.setText(existing?.username ?: "")
        wrapper.addView(user)
        val pass = EditText(this)
        pass.hint = "密码"
        pass.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        pass.setText(existing?.password ?: "")
        wrapper.addView(pass)
        MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) "新增账号" else "编辑账号")
            .setView(wrapper)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                val h = host.text.toString().trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
                val u = user.text.toString().trim()
                val p = pass.text.toString()
                if (h.isBlank() || u.isBlank() || p.isBlank()) {
                    NbUi.toast(this, "三项都要填")
                    return@setPositiveButton
                }
                PasswordStore.upsert(
                    Credential(existing?.id ?: UUID.randomUUID().toString(), h, u, p)
                )
                refresh()
                NbUi.toast(this, "已保存")
            }
            .show()
    }
}
