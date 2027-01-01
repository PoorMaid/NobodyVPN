package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi

class BrowserPrivacyModeActivity : BrowserPageActivity() {

    override val pageTitle: String = "隐私浏览设置"

    override fun onPageCreate() {
        section("默认行为", "控制每次打开浏览器时的初始状态")
        switchRow(
            "默认开启隐私浏览",
            "开启后，每次启动浏览器都直接进入隐私模式",
            BrowserStore.privacyDefaultOn,
        ) { value ->
            BrowserStore.privacyDefaultOn = value
        }

        section("数据存储", "隐私模式下的本地留痕策略")
        switchRow(
            "不保存 Cookie 与本地数据",
            if (BrowserStore.privacyNoStore) {
                "隐私模式下不写入 Cookie、历史记录与网页缓存；关闭后仅屏蔽 Cookie，历史记录照常保存"
            } else {
                "当前仅屏蔽 Cookie，历史记录仍会保存；开启后三项全部不写入"
            },
            BrowserStore.privacyNoStore,
        ) { value ->
            BrowserStore.privacyNoStore = value
            recreate()
        }

        section("退出与重启", "隐私标签页与数据的保留策略")
        row(
            "当前策略",
            NbPrivacy.exitModeDetail(BrowserStore.privacyExitMode),
            NbPrivacy.exitModeLabel(BrowserStore.privacyExitMode),
        ) { pickExitMode() }
        hint("隐私标签页与普通标签页分开保存。策略为「输入密码后继续」时，退出或重新打开浏览器需要验证密码，标签页与数据才保留。")

        section("访问密码", "保护隐私标签页不被他人打开")
        if (NbPrivacy.hasPin()) {
            row("修改密码", "需先验证当前密码", "已验证") { changePin() }
            row("关闭密码", "关闭后不再提供密码保护", "") { removePin() }
        } else {
            row("设置密码", "用于「输入密码后继续」策略，设置时需要输入两次", "未设置") { createPin() }
        }
        hint("密码仅保存在本机，用于校验隐私模式的访问权限，不上传、不可找回；忘记密码时只能清除隐私数据后重新设置。")

        section("数据清理", "立即清除隐私标签页与本地留痕")
        button("清除全部隐私数据", danger = true) { confirmClear() }
        hint("清除后将关闭隐私标签页，并删除 Cookie、网页缓存与表单数据，操作不可恢复；下载记录不受影响。")
    }

    private fun confirmClear() {
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("清除全部隐私数据")
            .setMessage("将删除隐私标签页、Cookie、网页缓存与表单数据，且不可恢复。")
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("清除") { _, _ ->
                BrowserStore.savePrivacyTabs(emptyList())
                BrowserStore.privacyActiveTab = 0
                BrowserStore.privacyLastActive = false
                NbPrivacy.markActive(false)
                NbPrivacy.clearData(null)
                NbUi.toast(this, "隐私数据已清除")
                recreate()
            }
        NbUi.show(this, builder)
    }

    private fun pickExitMode() {
        val modes = intArrayOf(0, 1, 2)
        val labels = arrayOf(
            NbPrivacy.exitModeLabel(0),
            NbPrivacy.exitModeLabel(1),
            NbPrivacy.exitModeLabel(2),
        )
        val current = modes.indexOf(BrowserStore.privacyExitMode).coerceAtLeast(0)
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("退出与重启策略")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                dialog.dismiss()
                applyExitMode(modes[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
        NbUi.show(this, builder)
    }

    private fun applyExitMode(mode: Int) {
        if (mode == BrowserStore.privacyExitMode) return
        if (mode == 0 && !NbPrivacy.hasPin()) {
            NbUi.toast(this, "请先设置访问密码")
            createPin()
            return
        }
        if (BrowserStore.privacyExitMode == 0 && NbPrivacy.hasPin()) {
            askPin("验证当前密码", "切换到其他策略前需要验证密码") {
                BrowserStore.privacyExitMode = mode
                recreate()
            }
            return
        }
        BrowserStore.privacyExitMode = mode
        recreate()
    }

    private fun createPin() {
        askNewPin("设置访问密码") {
            NbPrivacy.setPin(it)
            if (BrowserStore.privacyExitMode != 0) BrowserStore.privacyExitMode = 0
            NbUi.toast(this, "密码已设置")
            recreate()
        }
    }

    private fun changePin() {
        askPin("验证当前密码", "修改密码前需要验证") {
            askNewPin("设置新密码") { pin ->
                NbPrivacy.setPin(pin)
                NbUi.toast(this, "密码已更新")
                recreate()
            }
        }
    }

    private fun removePin() {
        askPin("验证当前密码", "关闭密码前需要验证") {
            if (BrowserStore.privacyExitMode == 0) BrowserStore.privacyExitMode = 1
            NbPrivacy.clearPin()
            NbUi.toast(this, "密码已关闭")
            recreate()
        }
    }

    private fun askPin(title: String, subtitle: String, onOk: () -> Unit) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(6), dp(20), 0)
        val input = EditText(this)
        input.hint = "输入密码"
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        input.setTextColor(NbPalette.textPrimary(this))
        input.setHintTextColor(NbPalette.subOn(this))
        box.addView(input)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(subtitle)
            .setView(box)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("确定", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pin = input.text.toString()
                if (pin.isEmpty()) {
                    NbUi.toast(this, "请输入密码")
                    return@setOnClickListener
                }
                if (!NbPrivacy.verifyPin(pin)) {
                    NbUi.toast(this, "密码不正确")
                    return@setOnClickListener
                }
                dialog.dismiss()
                onOk()
            }
        }
        runCatching { dialog.show() }
    }

    private fun askNewPin(title: String, onOk: (String) -> Unit) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(6), dp(20), 0)
        val first = EditText(this)
        first.hint = "设置密码（至少 4 位）"
        first.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        first.setTextColor(NbPalette.textPrimary(this))
        first.setHintTextColor(NbPalette.subOn(this))
        box.addView(first)
        val second = EditText(this)
        second.hint = "再次输入密码"
        second.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        second.setTextColor(NbPalette.textPrimary(this))
        second.setHintTextColor(NbPalette.subOn(this))
        box.addView(second)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(box)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("保存", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val a = first.text.toString()
                val b = second.text.toString()
                if (a.length < 4) {
                    NbUi.toast(this, "密码至少 4 位")
                    return@setOnClickListener
                }
                if (a != b) {
                    NbUi.toast(this, "两次输入不一致")
                    return@setOnClickListener
                }
                dialog.dismiss()
                onOk(a)
            }
        }
        runCatching { dialog.show() }
    }
}