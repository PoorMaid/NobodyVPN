package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserBackupActivity : ThemedActivity() {

    private lateinit var container: LinearLayout
    private val checks = LinkedHashMap<String, CheckBox>()
    private lateinit var overwriteSwitch: Switch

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
        title.text = "导入 / 导出"
        title.textSize = 18f
        title.setTextColor(NbPalette.textPrimary(this))
        bar.addView(title)
        root.addView(bar)

        val tip = TextView(this)
        tip.text = "导入默认是「合并添加」，不会覆盖已有数据；打开覆盖模式才会用包里的数据替换。Cookie 按域名逐条写入，无需登录态环境一致也能生效。"
        tip.textSize = 11.5f
        tip.setTextColor(NbPalette.textSecondary(this))
        tip.setPadding(dp(16), dp(4), dp(16), dp(8))
        root.addView(tip)

        container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(dp(14), 0, dp(14), dp(24))
        val scroll = ScrollView(this)
        scroll.addView(container)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        for (kind in BrowserBackup.allKinds) {
            val box = CheckBox(this)
            box.text = BrowserBackup.label(kind)
            box.setTextColor(NbPalette.textPrimary(this))
            box.isChecked = kind != BrowserBackup.DATA_CACHE
            checks[kind] = box
            container.addView(box)
        }

        overwriteSwitch = Switch(this)
        overwriteSwitch.text = "覆盖模式（用包内数据替换本地）"
        overwriteSwitch.setTextColor(NbPalette.textPrimary(this))
        val switchParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        switchParams.topMargin = dp(10)
        container.addView(overwriteSwitch, switchParams)

        val export = MaterialButton(this)
        export.text = "导出为 zip"
        export.setOnClickListener { doExport() }
        container.addView(export, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(14) })

        val importButton = MaterialButton(this)
        importButton.text = "从 zip 导入"
        importButton.setOnClickListener { doImport() }
        container.addView(importButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
    }

    private fun dp(value: Int): Int = NbB.dp(this, value)

    private fun selected(): Set<String> = checks.filter { it.value.isChecked }.keys.toSet()

    private fun doExport() {
        val kinds = selected()
        if (kinds.isEmpty()) {
            NbUi.toast(this, "请至少选一项")
            return
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "nobody-browser-" + System.currentTimeMillis() + ".zip")
        }
        runCatching { startActivityForResult(intent, REQ_EXPORT) }
            .onFailure { NbUi.toast(this, "无法打开保存对话框") }
    }

    private fun doImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching { startActivityForResult(intent, REQ_IMPORT) }
            .onFailure { NbUi.toast(this, "无法打开文件选择器") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_EXPORT -> exportTo(uri)
            REQ_IMPORT -> importFrom(uri)
        }
    }

    private fun exportTo(uri: Uri) {
        val kinds = selected()
        val temp = File(cacheDir, "export.zip")
        NbTask.io {
            val result = runCatching {
                BrowserBackup.export(this@BrowserBackupActivity, temp, kinds)
                contentResolver.openOutputStream(uri)?.use { output ->
                    temp.inputStream().use { it.copyTo(output) }
                }
                true
            }
            NbUi.post {
                if (result.isSuccess) {
                    NbUi.toast(this@BrowserBackupActivity, "导出完成")
                } else {
                    NbUi.toast(this@BrowserBackupActivity, "导出失败：" + (result.exceptionOrNull()?.message ?: ""))
                }
            }
        }
    }

    private fun importFrom(uri: Uri) {
        NbTask.io {
            val probe = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    val buf = ByteArray(8192)
                    val n = input.read(buf)
                    if (n > 0) String(buf, 0, n, Charsets.UTF_8) else ""
                }
            }.getOrNull() ?: ""
            if (BrowserBackup.looksLikeBookmarkHtml(probe)) {
                val full = runCatching {
                    contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull() ?: ""
                val added = BrowserBackup.importBookmarkHtml(full)
                NbUi.post {
                    NbUi.toast(
                        this@BrowserBackupActivity,
                        if (added > 0) "已导入书签 $added 条" else "没有可导入的书签链接",
                    )
                }
            } else {
                NbUi.post { confirmZipImport(uri) }
            }
        }
    }

    private fun confirmZipImport(uri: Uri) {
        val kinds = selected()
        val overwrite = overwriteSwitch.isChecked
        if (overwrite) {
            MaterialAlertDialogBuilder(this)
                .setTitle("覆盖模式")
                .setMessage("将用包内数据替换本地对应的数据，本地原有内容会丢失，确定继续？")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("继续") { _, _ -> runImport(uri, kinds, true) }
                .show()
        } else {
            runImport(uri, kinds, false)
        }
    }

    private fun runImport(uri: Uri, kinds: Set<String>, overwrite: Boolean) {
        val temp = File(cacheDir, "import.zip")
        NbTask.io {
            val result = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { input.copyTo(it) }
                }
                BrowserBackup.import(this@BrowserBackupActivity, temp, kinds, overwrite)
            }
            NbUi.post {
                val value = result.getOrNull()
                if (value == null) {
                    NbUi.toast(this@BrowserBackupActivity, "导入失败：" + (result.exceptionOrNull()?.message ?: ""))
                } else {
                    NbUi.toast(this@BrowserBackupActivity, "导入完成：" + BrowserBackup.describe(value))
                }
            }
        }
    }

    companion object {
        private const val REQ_EXPORT = 0x4E81
        private const val REQ_IMPORT = 0x4E82

        fun open(activity: android.app.Activity) {
            activity.startActivity(Intent(activity, BrowserBackupActivity::class.java))
        }
    }
}
