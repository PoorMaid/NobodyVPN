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
    private lateinit var avatar: android.widget.ImageView
    private lateinit var nameText: TextView
    private lateinit var emailText: TextView

    private val avatarPicker = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val dir = java.io.File(filesDir, "profile")
            if (!dir.exists()) dir.mkdirs()
            val file = java.io.File(dir, "avatar.img")
            contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            BrowserStore.profileAvatar = file.absolutePath
            loadAvatar()
        }.onFailure { NbUi.toast(this, "头像读取失败") }
    }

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

        buildProfile()
        loadAvatar()

        hint("通过 GitHub 私有仓库保存浏览器数据。配置一次访问令牌即可：首次将自动创建私有仓库，更换设备后使用相同令牌与仓库名即可同步。")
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
        button("同步内容") { pickSyncKinds() }
        button("修改密码 / 密码管理") { startActivity(Intent(this, BrowserPasswordActivity::class.java)) }
        button("帮助与反馈") { startActivity(Intent(this, BrowserAboutActivity::class.java)) }
        button("退出登录") { logout() }
        button("账号注销") { deleteAccount() }
        button("本地导出 zip") { startActivity(Intent(this, BrowserBackupActivity::class.java)) }
        hint("补充模式：云端已有的数据不会丢，双方独有的数据会合并到一起。覆盖模式：直接用一端的数据替换另一端。")

        tokenInput.setText(BrowserStore.githubToken)
    }

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun buildProfile() {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.setPadding(dp(16), dp(16), dp(16), dp(16))
        card.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        avatar = android.widget.ImageView(this)
        avatar.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        avatar.setImageResource(io.nekohasekai.sagernet.R.drawable.ic_nobody_browser_logo)
        avatar.clipToOutline = true
        avatar.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: android.view.View, outline: android.graphics.Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        avatar.setOnClickListener { runCatching { avatarPicker.launch("image/*") } }
        card.addView(avatar, LinearLayout.LayoutParams(dp(64), dp(64)))
        val text = LinearLayout(this)
        text.orientation = LinearLayout.VERTICAL
        text.setPadding(dp(14), 0, 0, 0)
        nameText = TextView(this)
        nameText.text = BrowserStore.profileName.ifBlank { "未设置昵称" }
        nameText.textSize = 17f
        nameText.setTextColor(NbPalette.textPrimary(this))
        text.addView(nameText)
        emailText = TextView(this)
        emailText.text = BrowserStore.profileEmail.ifBlank { "轻触设置邮箱" }
        emailText.textSize = 12f
        emailText.setTextColor(NbPalette.textSecondary(this))
        emailText.setPadding(0, dp(4), 0, 0)
        text.addView(emailText)
        card.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.setOnClickListener { editProfile() }
        container.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val syncRow = LinearLayout(this)
        syncRow.gravity = Gravity.CENTER_VERTICAL
        syncRow.setPadding(dp(16), dp(12), dp(16), dp(12))
        syncRow.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        val syncLabel = TextView(this)
        syncLabel.text = "云同步"
        syncLabel.textSize = 14.5f
        syncLabel.setTextColor(NbPalette.textPrimary(this))
        syncRow.addView(syncLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val syncSwitch = com.google.android.material.switchmaterial.SwitchMaterial(this)
        syncSwitch.isChecked = BrowserStore.autoSync
        syncSwitch.setOnCheckedChangeListener { _, checked -> BrowserStore.autoSync = checked }
        syncRow.addView(syncSwitch)
        container.addView(syncRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
    }

    private fun loadAvatar() {
        val path = BrowserStore.profileAvatar
        if (path.isBlank()) return
        val bitmap = runCatching { android.graphics.BitmapFactory.decodeFile(path) }.getOrNull() ?: return
        avatar.setImageBitmap(bitmap)
    }

    private fun editProfile() {
        val wrapper = LinearLayout(this)
        wrapper.orientation = LinearLayout.VERTICAL
        wrapper.setPadding(dp(20), dp(8), dp(20), 0)
        val name = EditText(this)
        name.hint = "昵称"
        name.setText(BrowserStore.profileName)
        wrapper.addView(name)
        val email = EditText(this)
        email.hint = "邮箱"
        email.inputType = InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        email.setText(BrowserStore.profileEmail)
        wrapper.addView(email)
        MaterialAlertDialogBuilder(this)
            .setTitle("个人资料")
            .setView(wrapper)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                BrowserStore.profileName = name.text.toString().trim()
                BrowserStore.profileEmail = email.text.toString().trim()
                nameText.text = BrowserStore.profileName.ifBlank { "未设置昵称" }
                emailText.text = BrowserStore.profileEmail.ifBlank { "轻触设置邮箱" }
            }
            .show()
    }

    private fun pickSyncKinds() {
        val kinds = BrowserBackup.allKinds
        val current = BrowserStore.syncKinds.split(",").filter { it.isNotBlank() }.toMutableSet()
        val labels = kinds.map { BrowserBackup.label(it) }.toTypedArray()
        val checked = BooleanArray(kinds.size) { current.contains(kinds[it]) }
        MaterialAlertDialogBuilder(this)
            .setTitle("同步内容")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                val picked = kinds.filterIndexed { index, _ -> checked[index] }
                BrowserStore.syncKinds = picked.joinToString(",")
                NbUi.toast(this, "已保存")
            }
            .show()
    }

    private fun logout() {
        MaterialAlertDialogBuilder(this)
            .setTitle("退出登录")
            .setMessage("会清掉本机保存的令牌，已上传的云端数据不受影响。")
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("退出") { _, _ ->
                BrowserStore.githubToken = ""
                tokenInput.setText("")
                NbUi.toast(this, "已退出")
            }
            .show()
    }

    private fun deleteAccount() {
        MaterialAlertDialogBuilder(this)
            .setTitle("账号注销")
            .setMessage("会清空本机令牌、仓库名与个人资料，不会删除 GitHub 上的仓库。确定继续？")
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("注销") { _, _ ->
                BrowserStore.githubToken = ""
                BrowserStore.githubRepo = "nobody-browser-backup"
                BrowserStore.profileName = ""
                BrowserStore.profileEmail = ""
                BrowserStore.profileAvatar = ""
                BrowserStore.syncAt = 0L
                finish()
            }
            .show()
    }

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

    private fun syncKinds(): Set<String> {
        val picked = BrowserStore.syncKinds.split(",").filter { it.isNotBlank() }.toSet()
        return if (picked.isEmpty()) BrowserBackup.allKinds.toSet() else picked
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
                    BrowserBackup.export(this@BrowserAccountActivity, file, syncKinds())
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
                    BrowserBackup.import(this@BrowserAccountActivity, file, syncKinds(), overwrite)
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
