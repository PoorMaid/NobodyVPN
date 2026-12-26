package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserAccountActivity : ThemedActivity() {

    private lateinit var container: LinearLayout
    private lateinit var tokenInput: EditText
    private lateinit var repoInput: EditText
    private lateinit var status: TextView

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
        title.text = "个人账号与同步"
        title.textSize = 18f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title)
        root.addView(bar)

        container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(dp(16), dp(6), dp(16), dp(28))
        val scroll = ScrollView(this)
        scroll.addView(container)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        hint("用 GitHub 私人仓库保存浏览器数据。填一次令牌即可：首次会自动创建私有仓库，换设备填同样的令牌和仓库名就能拉取。")
        tokenInput = EditText(this)
        tokenInput.hint = "GitHub 令牌（repo 权限）"
        tokenInput.setText(BrowserStore.githubToken)
        tokenInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        tokenInput.setTextColor(NbPalette.textPrimary(this))
        container.addView(tokenInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        repoInput = EditText(this)
        repoInput.hint = "仓库名"
        repoInput.setText(BrowserStore.githubRepo)
        repoInput.setTextColor(NbPalette.textPrimary(this))
        container.addView(repoInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

        status = TextView(this)
        status.textSize = 12f
        status.setTextColor(NbPalette.textSecondary(this))
        status.setPadding(0, dp(10), 0, dp(4))
        status.text = syncText()
        container.addView(status)

        button("登录并创建 / 校验仓库") { login() }
        button("上传（补充到云端）") { upload(false) }
        button("上传（覆盖云端）") { upload(true) }
        button("拉取（补充到本地）") { pull(false) }
        button("拉取（覆盖本地）") { pull(true) }
        button("本地导出 zip") { startActivity(Intent(this, BrowserBackupActivity::class.java)) }
        hint("补充模式：云端已有的数据不会丢，双方独有的数据会合并到一起。覆盖模式：直接用一端的数据替换另一端。")

        tokenInput.setText(BrowserStore.githubToken)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun hint(text: String) {
        val view = TextView(this)
        view.text = text
        view.textSize = 11.5f
        view.setTextColor(NbPalette.textSecondary(this))
        view.setPadding(0, dp(6), 0, dp(6))
        container.addView(view)
    }

    private fun button(text: String, action: () -> Unit) {
        val view = MaterialButton(this)
        view.text = text
        view.textSize = 13f
        view.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        view.setOnClickListener { action() }
        container.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
    }

    private fun syncText(): String {
        val at = BrowserStore.syncAt
        if (at <= 0L) return "尚未同步"
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        return "上次同步：" + format.format(Date(at))
    }

    private fun saveInputs(): Boolean {
        val token = tokenInput.text.toString().trim()
        val repo = repoInput.text.toString().trim()
        if (token.isBlank()) {
            NbUi.toast(this, "请先填写令牌")
            return false
        }
        if (repo.isBlank()) {
            NbUi.toast(this, "请填写仓库名")
            return false
        }
        BrowserStore.githubToken = token
        BrowserStore.githubRepo = repo
        return true
    }

    private fun login() {
        if (!saveInputs()) return
        val token = BrowserStore.githubToken
        val repo = BrowserStore.githubRepo
        NbUi.toast(this, "正在校验")
        NbTask.io {
            val result = runCatching { BrowserSync.ensureRepo(token, repo) }
            NbUi.post {
                if (result.isSuccess) {
                    NbUi.toast(this, "已登录：" + result.getOrNull() + " / " + repo)
                } else {
                    NbUi.toast(this, "失败：" + (result.exceptionOrNull()?.message ?: ""))
                }
            }
        }
    }

    private fun upload(overwrite: Boolean) {
        if (!saveInputs()) return
        val run = {
            val token = BrowserStore.githubToken
            val repo = BrowserStore.githubRepo
            val file = File(cacheDir, "sync-upload.zip")
            NbUi.toast(this, "开始上传")
            NbTask.io {
                val result = runCatching {
                    val kinds = BrowserBackup.allKinds.toSet()
                    BrowserBackup.export(this@BrowserAccountActivity, file, kinds)
                    BrowserSync.upload(token, repo, file)
                }
                NbUi.post {
                    if (result.isSuccess) {
                        BrowserStore.syncAt = System.currentTimeMillis()
                        status.text = syncText()
                        NbUi.toast(this, "上传完成")
                    } else {
                        NbUi.toast(this, "上传失败：" + (result.exceptionOrNull()?.message ?: ""))
                    }
                }
            }
        }
        if (overwrite) {
            MaterialAlertDialogBuilder(this)
                .setTitle("覆盖云端")
                .setMessage("会用本机数据替换云端备份，确定？")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("覆盖") { _, _ -> run() }
                .show()
        } else {
            run()
        }
    }

    private fun pull(overwrite: Boolean) {
        if (!saveInputs()) return
        val run = {
            val token = BrowserStore.githubToken
            val repo = BrowserStore.githubRepo
            val file = File(cacheDir, "sync-download.zip")
            NbUi.toast(this, "开始拉取")
            NbTask.io {
                val result = runCatching {
                    BrowserSync.download(token, repo, file)
                    BrowserBackup.import(this@BrowserAccountActivity, file, BrowserBackup.allKinds.toSet(), overwrite)
                }
                NbUi.post {
                    val value = result.getOrNull()
                    if (value == null) {
                        NbUi.toast(this, "拉取失败：" + (result.exceptionOrNull()?.message ?: ""))
                    } else {
                        BrowserStore.syncAt = System.currentTimeMillis()
                        status.text = syncText()
                        NbUi.toast(this, "拉取完成：" + BrowserBackup.describe(value))
                    }
                }
            }
        }
        if (overwrite) {
            MaterialAlertDialogBuilder(this)
                .setTitle("覆盖本地")
                .setMessage("会用云端数据替换本机数据，确定？")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("覆盖") { _, _ -> run() }
                .show()
        } else {
            run()
        }
    }
}
