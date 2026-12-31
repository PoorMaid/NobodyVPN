package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserRemoteEditBinding
import io.nekohasekai.sagernet.nobody.NbInsets
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbRemote
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity

class BrowserRemoteEditActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserRemoteEditBinding
    private var kind = NbRemote.FTP
    private var editingId = ""
    private var testing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserRemoteEditBinding.inflate(layoutInflater)
        setContentView(binding.root)
        NbInsets.apply(binding.root, top = true, bottom = true)
        editingId = intent?.getStringExtra(EXTRA_ID).orEmpty()
        binding.btnReditBack.setOnClickListener { finish() }
        binding.btnReditSave.setOnClickListener { saveAndGo() }
        binding.btnReditTest.setOnClickListener { test() }
        binding.btnReditRemove.setOnClickListener { confirmRemove() }
        binding.rdKindFtp.setOnClickListener { pickKind(NbRemote.FTP) }
        binding.rdKindFtps.setOnClickListener { pickKind(NbRemote.FTPS) }
        binding.rdKindDav.setOnClickListener { pickKind(NbRemote.DAV) }
        binding.rdKindSftp.setOnClickListener { pickKind(NbRemote.SFTP) }
        binding.rdKindSmb.setOnClickListener { pickKind(NbRemote.SMB) }
        binding.btnReditRemove.setTextColor(NbPalette.danger(this))
        val existing = if (editingId.isBlank()) null else NbRemote.find(this, editingId)
        if (existing != null) {
            kind = existing.kind
            binding.reditTitle.text = "编辑远程存储"
            binding.reLabel.setText(existing.label)
            binding.reHost.setText(existing.host)
            binding.rePort.setText(if (existing.port > 0) existing.port.toString() else "")
            binding.reUser.setText(existing.user)
            binding.rePass.setText(existing.pass)
            binding.rePath.setText(existing.path)
            binding.reDomain.setText(existing.domain)
            binding.reShare.setText(existing.share)
            binding.btnReditRemove.visibility = View.VISIBLE
        } else {
            binding.reditTitle.text = "新建远程存储"
            binding.btnReditRemove.visibility = View.GONE
        }
        renderKind()
    }

    private fun pickKind(next: String) {
        if (kind == next) return
        kind = next
        renderKind()
    }

    private fun renderKind() {
        styleChoice(binding.rdKindFtp, kind == NbRemote.FTP)
        styleChoice(binding.rdKindFtps, kind == NbRemote.FTPS)
        styleChoice(binding.rdKindDav, kind == NbRemote.DAV)
        styleChoice(binding.rdKindSftp, kind == NbRemote.SFTP)
        styleChoice(binding.rdKindSmb, kind == NbRemote.SMB)
        val smb = kind == NbRemote.SMB
        binding.reShareLabel.visibility = if (smb) View.VISIBLE else View.GONE
        binding.reShare.visibility = if (smb) View.VISIBLE else View.GONE
        binding.reDomainLabel.visibility = if (smb) View.VISIBLE else View.GONE
        binding.reDomain.visibility = if (smb) View.VISIBLE else View.GONE
        binding.rePathLabel.text = when (kind) {
            NbRemote.DAV -> "服务器路径（不含主机，例如 /dav）"
            NbRemote.SFTP -> "远端目录（留空为登录目录）"
            NbRemote.SMB -> "共享内起始路径（可选）"
            else -> "起始路径（可选）"
        }
        binding.rePort.hint = "留空使用默认端口 " + NbRemote.defaultPort(kind)
        binding.reditHint.text = when (kind) {
            NbRemote.FTPS -> "FTPS 使用显式 TLS 加密，证书不做严格校验；密码明文保存在本机应用私有目录。"
            NbRemote.SFTP -> "SFTP 依赖 SSH 服务，首次连接会接受服务器指纹；密码明文保存在本机应用私有目录。"
            NbRemote.DAV -> "WebDAV 使用 HTTPS，需要填写服务器完整路径；密码明文保存在本机应用私有目录。"
            NbRemote.SMB -> "SMB 支持 SMB2 及以上版本，共享名必填；密码明文保存在本机应用私有目录。"
            else -> "FTP 为明文协议，仅建议在局域网使用；密码明文保存在本机应用私有目录。"
        }
    }

    private fun styleChoice(view: TextView, selected: Boolean) {
        if (selected) {
            view.setBackgroundResource(R.drawable.nobody_accent_button)
            view.setTextColor(android.graphics.Color.WHITE)
        } else {
            view.setBackgroundResource(R.drawable.bg_nobody_row)
            view.setTextColor(NbPalette.textPrimary(this))
        }
    }

    private fun build(): NbRemote.Config? {
        val host = binding.reHost.text.toString().trim()
        if (host.isEmpty()) {
            NbUi.toast(this, "请填写主机地址")
            return null
        }
        val portText = binding.rePort.text.toString().trim()
        val port = if (portText.isEmpty()) 0 else portText.toIntOrNull() ?: 0
        if (portText.isNotEmpty() && (port <= 0 || port > 65535)) {
            NbUi.toast(this, "端口需要是 1 到 65535 之间的数字")
            return null
        }
        val share = binding.reShare.text.toString().trim()
        if (kind == NbRemote.SMB && share.isEmpty()) {
            NbUi.toast(this, "SMB 需要填写共享名")
            return null
        }
        val label = binding.reLabel.text.toString().trim()
        return NbRemote.Config(
            id = editingId.ifBlank { NbRemote.newId() },
            label = label.ifBlank { host },
            kind = kind,
            host = host,
            port = port,
            user = binding.reUser.text.toString().trim(),
            pass = binding.rePass.text.toString(),
            path = binding.rePath.text.toString().trim(),
            domain = binding.reDomain.text.toString().trim(),
            share = share,
        )
    }

    private fun saveAndGo() {
        val config = build() ?: return
        NbRemote.save(this, config)
        editingId = config.id
        setResult(RESULT_OK, Intent().putExtra(EXTRA_ID, config.id))
        finish()
    }

    private fun test() {
        if (testing) return
        val config = build() ?: return
        testing = true
        binding.btnReditTest.text = "正在连接…"
        NbTask.io {
            var note: String
            try {
                val client = NbRemote.open(config)
                try {
                    val entries = client.list(config.path.ifBlank { "/" })
                    note = "连接成功，读取到 " + entries.size + " 项"
                } finally {
                    runCatching { client.close() }
                }
            } catch (e: Throwable) {
                note = "连接失败：" + (e.message ?: e.javaClass.simpleName)
            }
            NbUi.postAlive(this) {
                testing = false
                binding.btnReditTest.text = "测试连接"
                NbUi.toast(this, note)
            }
        }
    }

    private fun confirmRemove() {
        if (editingId.isBlank()) return
        NbSheet.showConfirm(
            this,
            "删除远程存储",
            "删除后配置中的密码也会一并清除，已下载的文件不受影响。",
            confirm = "删除",
            danger = true,
            onConfirm = {
                NbRemote.remove(this, editingId)
                setResult(RESULT_OK, Intent().putExtra(EXTRA_ID, ""))
                finish()
            },
        )
    }

    companion object {
        const val EXTRA_ID = "nobody_remote_id"
    }
}
