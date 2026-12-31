package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserCrashBinding
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbCrashReport
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserCrashActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserCrashBinding
    private var report: String = ""

    private val createDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = report
        NbTask.io {
            val ok = runCatching {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(text.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                true
            }.getOrDefault(false)
            NbUi.post {
                if (isFinishing || isDestroyed) return@post
                if (ok) NbUi.toast(this, "已保存到你选择的目录") else NbUi.toast(this, "保存失败，换个目录再试")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserCrashBinding.inflate(layoutInflater)
        setContentView(binding.root)
        NbInsets.apply(binding.root, top = true, bottom = true)
        report = NbCrashReport.last(this).orEmpty()
        val hasReport = report.isNotBlank()
        binding.crashText.text = if (hasReport) report else "没有崩溃记录，最近一次启动是正常退出的。"
        binding.crashMeta.text = if (hasReport) {
            "全文 " + report.length + " 字 · 可复制、分享或保存到你选择的目录"
        } else {
            "出现异常退出时会自动记录在这里"
        }
        binding.btnCrashBack.setOnClickListener { finish() }
        binding.btnCrashCopy.setOnClickListener { copyReport() }
        binding.btnCrashShare.setOnClickListener { shareReport() }
        binding.btnCrashSave.setOnClickListener { saveReport() }
        binding.btnCrashExport.setOnClickListener { saveReport() }
        binding.btnCrashClear.setOnClickListener { confirmClear() }
    }

    private fun copyReport() {
        if (report.isBlank()) {
            NbUi.toast(this, "没有可复制的内容")
            return
        }
        val ok = runCatching { SagerNet.trySetPrimaryClip(report) }.isSuccess
        NbUi.toast(this, if (ok) "已复制全文" else "复制失败")
    }

    private fun shareReport() {
        if (report.isBlank()) {
            NbUi.toast(this, "没有可分享的内容")
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "NobodyVPN 异常退出记录")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        runCatching { startActivity(Intent.createChooser(intent, "分享异常记录")) }
            .onFailure { NbUi.toast(this, "没有可用的分享目标") }
    }

    private fun saveReport() {
        if (report.isBlank()) {
            NbUi.toast(this, "没有可保存的内容")
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        runCatching { createDoc.launch("nobody-crash-" + stamp + ".txt") }
            .onFailure { NbUi.toast(this, "打不开保存对话框") }
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setTitle("清除崩溃记录")
            .setMessage("清除后这份记录不可恢复，建议先保存或分享。")
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("清除") { _, _ ->
                NbCrashReport.clear(this)
                report = ""
                binding.crashText.text = "没有崩溃记录，最近一次启动是正常退出的。"
                binding.crashMeta.text = "出现异常退出时会自动记录在这里"
                NbUi.toast(this, "已清除")
            }
            .show()
    }
}