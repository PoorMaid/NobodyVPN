package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserPaths

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.ActivityNobodyBrowserEditorBinding
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.core.NbTask
import io.nekohasekai.sagernet.ui.ThemedActivity
import java.io.File

class BrowserEditorActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodyBrowserEditorBinding
    private var file: File? = null
    private var docUri: String? = null
    private var title = "文本编辑"
    private var original = ""
    private var readOnly = false
    private var wordWrap = true
    private var dirty = false
    private var loading = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NbPalette.apply(this)
        binding = ActivityNobodyBrowserEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        io.nekohasekai.sagernet.nobody.NbInsets.apply(binding.root, top = true, bottom = true)
        val path = intent?.getStringExtra(EXTRA_PATH).orEmpty()
        docUri = intent?.getStringExtra(EXTRA_URI)
        if (path.isNotBlank()) file = File(path)
        title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank {
            file?.name ?: "文本编辑"
        }
        binding.editorTitle.text = title
        binding.editorScroll.visibility = View.GONE
        binding.btnEditorClose.setOnClickListener { closeEditor() }
        binding.btnEditorSave.setOnClickListener { save(false) }
        binding.btnEditorMore.setOnClickListener { showMore() }
        binding.editorInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (loading) return
                dirty = (s?.toString().orEmpty() != original)
                updateStatus()
            }
        })
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                closeEditor()
            }
        })
        load()
    }

    private fun load() {
        loading = true
        binding.editorLoading.visibility = View.VISIBLE
        NbTask.io {
            val text = when {
                docUri != null -> BrowserSaf.readText(this, docUri!!)
                else -> file?.let { runCatching { it.readText() }.getOrNull() }
            }
            NbUi.post {
                loading = false
                binding.editorLoading.visibility = View.GONE
                binding.editorScroll.visibility = View.VISIBLE
                if (text == null) {
                    NbUi.toast(this, "无法读取该文件，可能缺少权限或文件已损坏")
                    return@post
                }
                original = text
                binding.editorInput.setText(text)
                binding.editorInput.setSelection(0)
                val tooBig = text.length > 600_000
                if (tooBig) {
                    readOnly = true
                    binding.editorInput.isEnabled = false
                    NbUi.toast(this, "文件较大，已按只读模式打开")
                }
                updateStatus()
            }
        }
    }

    private fun updateStatus() {
        val text = binding.editorInput.text?.toString().orEmpty()
        val lines = if (text.isEmpty()) 1 else text.count { it == '\n' } + 1
        val cursor = binding.editorInput.selectionStart.coerceAtLeast(0)
        val row = text.take(cursor).count { it == '\n' } + 1
        val column = cursor - text.take(cursor).lastIndexOf('\n')
        binding.editorStatus.text = "行 " + row + " · 列 " + column + " · 共 " + lines + " 行 " + text.length + " 字符" +
            if (dirty) " · 未保存" else " · 已保存"
        binding.btnEditorSave.alpha = if (dirty) 1f else 0.45f
    }

    private fun save(asCopy: Boolean) {
        if (readOnly) {
            NbUi.toast(this, "只读模式无法保存")
            return
        }
        val text = binding.editorInput.text?.toString().orEmpty()
        val targetDoc = docUri
        val targetFile = file
        if (asCopy || (targetDoc == null && targetFile == null)) {
            val dir = targetFile?.parentFile ?: BrowserPaths.downloadRoot(this)
            NbSheet.showInput(this, "另存为", "保存到 " + dir.absolutePath, title, "文件名") { name ->
                val clean = name.trim()
                if (clean.isEmpty()) {
                    NbUi.toast(this, "文件名不能为空")
                    return@showInput
                }
                writeFile(File(dir, clean), text, true)
            }
            return
        }
        NbTask.io {
            val ok = if (targetDoc != null) {
                BrowserSaf.writeText(this, targetDoc, text)
            } else {
                runCatching {
                    targetFile!!.writeText(text)
                    true
                }.getOrDefault(false)
            }
            NbUi.post {
                if (ok) {
                    original = text
                    dirty = false
                    updateStatus()
                    NbUi.toast(this, "已保存")
                } else {
                    NbUi.toast(this, "保存失败，请检查存储权限")
                }
            }
        }
    }

    private fun writeFile(out: File, text: String, toast: Boolean) {
        NbTask.io {
            val ok = runCatching {
                out.parentFile?.mkdirs()
                out.writeText(text)
                true
            }.getOrDefault(false)
            NbUi.post {
                if (!ok) {
                    NbUi.toast(this, "写入失败，请检查存储权限")
                    return@post
                }
                file = out
                docUri = null
                title = out.name
                binding.editorTitle.text = title
                original = text
                dirty = false
                updateStatus()
                if (toast) NbUi.toast(this, "已保存到 " + out.absolutePath)
            }
        }
    }

    private fun closeEditor() {
        if (!dirty) {
            finish()
            return
        }
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("保存并关闭", R.drawable.ic_baseline_save_24, emphasized = true) {
            save(false)
            binding.root.postDelayed({ if (!dirty) finish() }, 350)
        })
        actions.add(NbSheet.Action("放弃修改", R.drawable.ic_nobody_delete, danger = true) { finish() })
        actions.add(NbSheet.Action("继续编辑", R.drawable.ic_nobody_edit_24) {})
        NbSheet.showMenu(this, "有未保存的修改", title, actions)
    }

    private fun showMore() {
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(NbSheet.Action("保存", R.drawable.ic_baseline_save_24) { save(false) })
        actions.add(NbSheet.Action("另存为", R.drawable.ic_baseline_save_24) { save(true) })
        actions.add(NbSheet.Action("查找替换", R.drawable.ic_baseline_manage_search_24) { showFind() })
        actions.add(NbSheet.Action(
            "自动换行",
            R.drawable.ic_baseline_view_list_24,
            checked = wordWrap,
            onToggle = { on ->
                wordWrap = on
                applyWrap()
            },
        ) {})
        actions.add(NbSheet.Action("跳转到行", R.drawable.ic_baseline_view_list_24) { jumpToLine() })
        actions.add(NbSheet.Action("全选", R.drawable.nobody_ic_check) {
            binding.editorInput.selectAll()
        })
        if (file != null) {
            actions.add(NbSheet.Action("复制全文", R.drawable.ic_nobody_copy) {
                BrowserClip.copy(this, binding.editorInput.text?.toString().orEmpty(), "全文")
            })
        }
        actions.add(NbSheet.Action(if (readOnly) "关闭只读模式" else "只读模式", R.drawable.ic_action_lock) {
            readOnly = !readOnly
            binding.editorInput.isEnabled = !readOnly
            NbUi.toast(this, if (readOnly) "已切换为只读" else "已可编辑")
        })
        NbSheet.showMenu(this, title, "文本编辑器", actions)
    }

    private fun applyWrap() {
        binding.editorInput.setHorizontallyScrolling(!wordWrap)
        binding.editorInput.setSingleLine(false)
        binding.editorInput.isHorizontalScrollBarEnabled = !wordWrap
    }

    private fun jumpToLine() {
        val field = EditText(this)
        field.inputType = InputType.TYPE_CLASS_NUMBER
        field.hint = "行号"
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(NbB.dp(this, 20), NbB.dp(this, 12), NbB.dp(this, 20), 0)
        wrap.addView(field)
        MaterialAlertDialogBuilder(this)
            .setTitle("跳转到行")
            .setView(wrap)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("跳转") { _, _ ->
                val target = field.text?.toString()?.toIntOrNull() ?: return@setPositiveButton
                val text = binding.editorInput.text?.toString().orEmpty()
                var index = 0
                var line = 1
                while (index < text.length && line < target) {
                    if (text[index] == '\n') line++
                    index++
                }
                binding.editorInput.setSelection(index.coerceIn(0, text.length))
            }
            .show()
    }

    private fun showFind() {
        val find = EditText(this)
        find.hint = "查找内容"
        find.setSingleLine(true)
        val replace = EditText(this)
        replace.hint = "替换为"
        replace.setSingleLine(true)
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(NbB.dp(this, 20), NbB.dp(this, 12), NbB.dp(this, 20), 0)
        wrap.addView(find)
        val gap = View(this)
        gap.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, NbB.dp(this, 10))
        wrap.addView(gap)
        wrap.addView(replace)
        MaterialAlertDialogBuilder(this)
            .setTitle("查找替换")
            .setView(wrap)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton("查找下一个") { _, _ ->
                findNext(find.text?.toString().orEmpty())
            }
            .setPositiveButton("全部替换") { _, _ ->
                val keyword = find.text?.toString().orEmpty()
                if (keyword.isEmpty()) return@setPositiveButton
                val text = binding.editorInput.text?.toString().orEmpty()
                val updated = text.replace(keyword, replace.text?.toString().orEmpty())
                binding.editorInput.setText(updated)
                NbUi.toast(this, "已替换")
            }
            .show()
    }

    private fun findNext(keyword: String) {
        if (keyword.isEmpty()) return
        val text = binding.editorInput.text?.toString().orEmpty()
        val from = binding.editorInput.selectionEnd.coerceAtLeast(0)
        var index = text.indexOf(keyword, from)
        if (index < 0) index = text.indexOf(keyword)
        if (index < 0) {
            NbUi.toast(this, "没有找到")
            return
        }
        binding.editorInput.setSelection(index, index + keyword.length)
    }

    companion object {
        const val EXTRA_PATH = "nobody_editor_path"
        const val EXTRA_URI = "nobody_editor_uri"
        const val EXTRA_TITLE = "nobody_editor_title"
    }
}
