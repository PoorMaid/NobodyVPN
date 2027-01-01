package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Intent
import android.net.Uri
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette

class BrowserExtrasActivity : BrowserPageActivity() {

    override val pageTitle: String = "增强功能"

    private val imagePicker = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        if (BrowserStartup.saveImage(this, uri)) {
            toast("启动图已保存")
            rebuild()
        } else {
            toast("读取图片失败")
        }
    }

    private val musicPicker = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        if (BrowserStartup.saveMusic(this, uri)) {
            toast("启动音乐已保存")
            rebuild()
        } else {
            toast("读取音频失败")
        }
    }

    override fun onPageCreate() {
        rebuild()
    }

    private fun rebuild() {
        pageBody.removeAllViews()
        section("启动执行")
        switchRow("启动时执行", "每次打开内置浏览器时显示启动图、播放启动音乐", BrowserStore.startupEnabled) {
            BrowserStore.startupEnabled = it
            rebuild()
        }
        row("启动图", if (BrowserStore.startupImage.isBlank()) "未设置" else "已设置") {
            if (BrowserStore.startupImage.isBlank()) imagePicker.launch("image/*") else pickImageAction()
        }
        row("展示时长", BrowserStore.startupDuration.toString() + " 秒") {
            val options = (1..10).map { it.toString() + " 秒" }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("展示时长")
                .setItems(options) { _, which ->
                    BrowserStore.startupDuration = which + 1
                    rebuild()
                }
                .show()
        }
        switchRow("图片拉伸铺满", "关闭时按比例居中显示，边缘用底色补", BrowserStore.startupStretch) {
            BrowserStore.startupStretch = it
        }
        row("图片底色", colorLabel(BrowserStore.startupBorder)) {
            val names = arrayOf("黑色", "深灰", "白色", "跟随主题")
            val colors = intArrayOf(0xFF000000.toInt(), 0xFF1B1C1F.toInt(), 0xFFFFFFFF.toInt(), if (NbPalette.isNight(this)) 0xFF101114.toInt() else 0xFFF7F8FA.toInt())
            MaterialAlertDialogBuilder(this)
                .setTitle("图片底色")
                .setItems(names) { _, which ->
                    BrowserStore.startupBorder = colors[which]
                    rebuild()
                }
                .show()
        }
        row("启动音乐", if (BrowserStore.startupMusic.isBlank()) "未设置" else "已设置") {
            if (BrowserStore.startupMusic.isBlank()) musicPicker.launch("audio/*") else pickMusicAction()
        }
        row("启动提示", when (BrowserStore.startupHintType) {
            1 -> "自定义文案"
            2 -> "一言（网络）"
            else -> "关闭"
        }) {
            MaterialAlertDialogBuilder(this)
                .setTitle("启动提示")
                .setItems(arrayOf("关闭", "自定义文案", "一言（网络）")) { _, which ->
                    if (which == 1) {
                        val input = NbB.input(this, "写一句想看的提示", BrowserStore.startupHintText)
                        MaterialAlertDialogBuilder(this)
                            .setTitle("自定义文案")
                            .setView(input)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton("保存") { _, _ ->
                                BrowserStore.startupHintText = input.text.toString()
                                BrowserStore.startupHintType = 1
                                rebuild()
                            }
                            .show()
                    } else {
                        BrowserStore.startupHintType = which
                        rebuild()
                    }
                }
                .show()
        }
        if (BrowserStore.startupHintType == 2) {
            row("一言分类", hitokotoLabel(BrowserStore.startupHitokotoType)) {
                val keys = arrayOf("a", "b", "c", "d", "e", "i", "k")
                val names = arrayOf("动画", "漫画", "游戏", "文学", "原创", "诗词", "哲学")
                MaterialAlertDialogBuilder(this)
                    .setTitle("一言分类")
                    .setItems(names) { _, which ->
                        BrowserStore.startupHitokotoType = keys[which]
                        rebuild()
                    }
                    .show()
            }
        }
        row("预览启动画面", "立即按当前设置演示一次") {
            BrowserStartup.show(this)
        }

        section("隐私与安全")
        switchRow("隐私锁", "进入浏览器时需要先输入访问密码", BrowserLock.enabled()) {
            if (it) {
                if (BrowserStore.lockHash.isBlank()) askPin() else BrowserStore.lockEnabled = true
            } else {
                BrowserLock.clear()
                toast("隐私锁已关闭")
            }
            rebuild()
        }
        if (BrowserLock.enabled()) {
            row("修改访问密码", "4-6 位数字") { askPin() }
        }
        switchRow("截屏防护", "禁止截图与录屏，系统会显示黑色画面", BrowserStore.screenProtect) {
            BrowserStore.screenProtect = it
            if (it) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }

        section("显示与标识")
        switchRow("护眼模式", "在页面之上叠一层暖色，降低夜间刺眼感", BrowserStore.eyeEnabled) {
            BrowserStore.eyeEnabled = it
            toast("重新进入页面后生效")
            rebuild()
        }
        row("护眼强度", BrowserStore.eyeStrength.toString() + "%") { askEyeStrength() }
        switchRow("随机浏览器标识", "每次启动从内置 UA 里随机挑一个，减少固定指纹", BrowserStore.randomUa) {
            BrowserStore.randomUa = it
            toast("重新打开网页后生效")
        }

        section("脚本")
        row("脚本大全", "从公开脚本库安装常用脚本") {
            startActivity(Intent(this, BrowserScriptLibActivity::class.java))
        }
        row("自定义脚本库地址", if (BrowserStore.scriptLibSource.isBlank()) "使用内置源" else "已自定义") {
            val input = NbB.input(this, "https://…/scripts.json", BrowserStore.scriptLibSource)
            MaterialAlertDialogBuilder(this)
                .setTitle("自定义脚本库地址")
                .setMessage("留空使用内置源。格式与公开脚本库一致（含 scripts 数组）。")
                .setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("保存") { _, _ ->
                    BrowserStore.scriptLibSource = input.text.toString().trim()
                    rebuild()
                }
                .show()
        }
    }

    private fun pickImageAction() {
        MaterialAlertDialogBuilder(this)
            .setTitle("启动图")
            .setItems(arrayOf("重新选择", "清除")) { _, which ->
                if (which == 0) imagePicker.launch("image/*") else {
                    BrowserStartup.clearImage()
                    rebuild()
                }
            }
            .show()
    }

    private fun pickMusicAction() {
        MaterialAlertDialogBuilder(this)
            .setTitle("启动音乐")
            .setItems(arrayOf("重新选择", "清除")) { _, which ->
                if (which == 0) musicPicker.launch("audio/*") else {
                    BrowserStartup.clearMusic()
                    rebuild()
                }
            }
            .show()
    }

    private fun askPin() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        val first = EditText(this)
        first.hint = "输入 4-6 位数字"
        first.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        box.addView(first)
        val second = EditText(this)
        second.hint = "再输入一次"
        second.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        box.addView(second)
        MaterialAlertDialogBuilder(this)
            .setTitle(if (BrowserStore.lockHash.isBlank()) "设置访问密码" else "修改访问密码")
            .setView(box)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                val pin = first.text.toString()
                if (pin.length < 4 || pin.length > 6 || pin != second.text.toString()) {
                    toast("两次输入不一致或长度不是 4-6 位")
                    return@setPositiveButton
                }
                BrowserLock.setPin(pin)
                toast("密码已保存")
                rebuild()
            }
            .show()
    }

    private fun askEyeStrength() {
        val seek = SeekBar(this)
        seek.max = 100
        seek.progress = BrowserStore.eyeStrength
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(24), dp(16), dp(24), 0)
        val label = TextView(this)
        label.text = BrowserStore.eyeStrength.toString() + "%"
        label.setTextColor(NbPalette.textSecondary(this))
        box.addView(label)
        box.addView(seek)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                label.text = progress.toString() + "%"
            }

            override fun onStartTrackingTouch(bar: SeekBar?) = Unit

            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        MaterialAlertDialogBuilder(this)
            .setTitle("护眼强度")
            .setView(box)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存") { _, _ ->
                BrowserStore.eyeStrength = seek.progress
                toast("重新进入页面后生效")
                rebuild()
            }
            .show()
    }

    private fun colorLabel(color: Int): String = when (color) {
        0xFF000000.toInt() -> "黑色"
        0xFF1B1C1F.toInt() -> "深灰"
        0xFFFFFFFF.toInt() -> "白色"
        else -> "跟随主题"
    }

    private fun hitokotoLabel(key: String): String = when (key) {
        "a" -> "动画"
        "b" -> "漫画"
        "c" -> "游戏"
        "d" -> "文学"
        "e" -> "原创"
        "i" -> "诗词"
        "k" -> "哲学"
        else -> "动画"
    }
}