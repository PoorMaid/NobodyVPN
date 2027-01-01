package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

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
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserAccountActivity : ThemedActivity() {

    private lateinit var container: LinearLayout
    private lateinit var avatar: android.widget.ImageView
    private lateinit var nameText: TextView
    private lateinit var emailText: TextView
    private lateinit var accountValue: TextView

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
        io.nekohasekai.sagernet.nobody.NbInsets.apply(root, top = true, bottom = true)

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
        title.text = "账号与数据"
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

        hint("本机资料仅用于界面显示。数据备份、云端同步与还原统一在「数据与同步」中管理，支持 GitHub 私有仓库与本地 zip 两种方式。")
        button("数据与同步") { startActivity(Intent(this, BrowserBackupActivity::class.java)) }
        button("修改密码 / 密码管理") { startActivity(Intent(this, BrowserPasswordActivity::class.java)) }
        button("帮助与反馈") { startActivity(Intent(this, BrowserAboutActivity::class.java)) }
        button("退出登录") { logout() }
        button("清除本机资料") { clearProfile() }
        hint("退出登录只清除本机保存的访问令牌，云端备份不会被删除；需要删除云端数据请到「数据与同步」中逐条操作。")
    }

    override fun onResume() {
        super.onResume()
        if (::accountValue.isInitialized) accountValue.text = accountText()
    }

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun accountText(): String {
        if (BrowserStore.githubToken.isBlank()) return "未连接"
        val login = BrowserStore.cloudLogin
        return if (login.isBlank()) "已连接" else "@" + login
    }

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
        container.addView(
            card,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(10) },
        )

        val accountRow = LinearLayout(this)
        accountRow.gravity = Gravity.CENTER_VERTICAL
        accountRow.setPadding(dp(16), dp(12), dp(16), dp(12))
        accountRow.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        val label = TextView(this)
        label.text = "云同步账号"
        label.textSize = 14.5f
        label.setTextColor(NbPalette.textPrimary(this))
        accountRow.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        accountValue = TextView(this)
        accountValue.text = accountText()
        accountValue.textSize = 12.5f
        accountValue.setTextColor(NbPalette.textSecondary(this))
        accountRow.addView(accountValue)
        accountRow.setOnClickListener { startActivity(Intent(this, BrowserBackupActivity::class.java)) }
        container.addView(
            accountRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(10) },
        )

        val syncRow = LinearLayout(this)
        syncRow.gravity = Gravity.CENTER_VERTICAL
        syncRow.setPadding(dp(16), dp(12), dp(16), dp(12))
        syncRow.setBackgroundResource(io.nekohasekai.sagernet.R.drawable.bg_nobody_row)
        val syncLabel = TextView(this)
        syncLabel.text = "自动备份"
        syncLabel.textSize = 14.5f
        syncLabel.setTextColor(NbPalette.textPrimary(this))
        syncRow.addView(syncLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val syncSwitch = com.google.android.material.switchmaterial.SwitchMaterial(this)
        syncSwitch.isChecked = BrowserStore.autoSync
        syncSwitch.setOnCheckedChangeListener { _, checked -> BrowserStore.autoSync = checked }
        syncRow.addView(syncSwitch)
        container.addView(
            syncRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(10) },
        )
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

    private fun logout() {
        NbSheet.showConfirm(this, "退出登录", "会清除本机保存的访问令牌，云端备份不受影响。", "退出", "取消") {
            BrowserStore.githubToken = ""
            BrowserStore.cloudLogin = ""
            if (::accountValue.isInitialized) accountValue.text = accountText()
            NbUi.toast(this, "已退出登录")
        }
    }

    private fun clearProfile() {
        NbSheet.showConfirm(
            this,
            "清除本机资料",
            "将清除昵称、邮箱与头像，不影响书签、历史与云端备份。",
            "清除",
            "取消",
            danger = true,
        ) {
            BrowserStore.profileName = ""
            BrowserStore.profileEmail = ""
            BrowserStore.profileAvatar = ""
            nameText.text = "未设置昵称"
            emailText.text = "轻触设置邮箱"
            avatar.setImageResource(io.nekohasekai.sagernet.R.drawable.ic_nobody_browser_logo)
            NbUi.toast(this, "已清除")
        }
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
}