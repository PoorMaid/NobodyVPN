package io.nekohasekai.sagernet.nobody

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ui.ThemedActivity
import io.nekohasekai.sagernet.databinding.ActivityNobodySourcesBinding
import io.nekohasekai.sagernet.databinding.ItemNobodySourceBinding
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.nobody.core.NbFetcher
import io.nekohasekai.sagernet.nobody.core.NbParser
import io.nekohasekai.sagernet.nobody.core.NbPool
import io.nekohasekai.sagernet.nobody.core.NbSource
import io.nekohasekai.sagernet.nobody.core.NbSources
import io.nekohasekai.sagernet.nobody.core.SourceHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SourceManagerActivity : ThemedActivity() {

    private lateinit var binding: ActivityNobodySourcesBinding
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    private var syncJob: kotlinx.coroutines.Job? = null
    private var tickJob: kotlinx.coroutines.Job? = null
    private var syncStartedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        io.nekohasekai.sagernet.nobody.NbPalette.apply(this)
        binding = ActivityNobodySourcesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        NbInsets.apply(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnAdd.setOnClickListener { showAddDialog() }
        binding.btnImport.setOnClickListener { showImportDialog() }
        binding.btnClear.setOnClickListener { clearCache() }
        binding.btnSync.setOnClickListener { syncAll() }
        binding.btnSync.setOnLongClickListener {
            io.nekohasekai.sagernet.nobody.core.NbPrefs.syncViaProxy =
                !io.nekohasekai.sagernet.nobody.core.NbPrefs.syncViaProxy
            toast(
                getString(
                    if (io.nekohasekai.sagernet.nobody.core.NbPrefs.syncViaProxy) R.string.nobody_sync_via_proxy_on
                    else R.string.nobody_sync_via_proxy_off
                )
            )
            render()
            true
        }
        binding.syncHint.setOnClickListener { showSyncInterval() }
        binding.syncHint.setOnLongClickListener {
            val on = !io.nekohasekai.sagernet.nobody.core.NbPrefs.autoSync
            io.nekohasekai.sagernet.nobody.core.NbPrefs.autoSync = on
            if (on) {
                io.nekohasekai.sagernet.nobody.core.NbAutoSync.start()
                NbUi.toast(this, getString(R.string.nobody_auto_sync_on))
            } else {
                NbUi.toast(this, getString(R.string.nobody_auto_sync_off))
            }
            render()
            true
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun showSyncInterval() {
        val options = intArrayOf(1, 3, 6, 12, 24)
        val labels = options.map { getString(R.string.nobody_sync_interval_hours, it) }.toTypedArray()
        val current = options.indexOf(io.nekohasekai.sagernet.nobody.core.NbPrefs.syncHours).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_sync_interval)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                dialog.dismiss()
                io.nekohasekai.sagernet.nobody.core.NbPrefs.syncHours = options[which]
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(
                if (io.nekohasekai.sagernet.nobody.core.NbPrefs.syncWifiOnly) {
                    getString(R.string.nobody_sync_wifi_only) + "：" + getString(R.string.nobody_on)
                } else {
                    getString(R.string.nobody_sync_wifi_only) + "：" + getString(R.string.nobody_off)
                }
            ) { _, _ ->
                io.nekohasekai.sagernet.nobody.core.NbPrefs.syncWifiOnly =
                    !io.nekohasekai.sagernet.nobody.core.NbPrefs.syncWifiOnly
                showSyncInterval()
            }
            .show()
    }

    private fun render() {
        val intervalLine = getString(
            R.string.nobody_sync_interval_line,
            io.nekohasekai.sagernet.nobody.core.NbPrefs.syncHours,
        )
        val wifi = if (io.nekohasekai.sagernet.nobody.core.NbPrefs.syncWifiOnly) {
            " · " + getString(R.string.nobody_sync_wifi_only)
        } else ""
        val proxy = if (io.nekohasekai.sagernet.nobody.core.NbPrefs.syncViaProxy) {
            " · " + getString(R.string.nobody_sync_via_proxy_short_on)
        } else {
            " · " + getString(R.string.nobody_sync_via_proxy_short_off)
        }
        val autoSync = " · " + getString(R.string.nobody_auto_sync) + "：" + getString(
            if (io.nekohasekai.sagernet.nobody.core.NbPrefs.autoSync) R.string.nobody_on
            else R.string.nobody_off
        )
        binding.syncHint.text = intervalLine + wifi + proxy + autoSync
        binding.container.removeAllViews()
        val sources = NbSources.all()
        val inflater = LayoutInflater.from(this)
        for (source in sources) {
            val row = ItemNobodySourceBinding.inflate(inflater, binding.container, false)
            row.sourceName.text = source.name
            row.sourceUrl.text = source.url
            val autoOff = NbSources.isAutoOff(source.id)
            val poolCount = io.nekohasekai.sagernet.nobody.core.NbSourceMap.countOf(source.id)
            val stateText = if (autoOff) {
                getString(R.string.nobody_sources_auto_off) + " · " + describe(NbSources.stateOf(source.id))
            } else {
                describe(NbSources.stateOf(source.id))
            }
            row.sourceState.text = stateText + " · " + getString(R.string.nobody_source_pool_count, poolCount)
            row.sourceSwitch.isChecked = NbSources.isEnabled(source.id)
            row.sourceSwitch.setOnCheckedChangeListener { _, checked ->
                NbSources.setEnabled(source.id, checked)
                if (checked) NbSources.clearAutoOff(source.id)
            }
            row.root.setOnClickListener {
                syncOne(source)
            }
            row.root.setOnLongClickListener {
                showRowMenu(source)
                true
            }
            binding.container.addView(row.root)
        }
    }

    private fun showRowMenu(source: NbSource) {
        val items = if (source.builtIn) {
            arrayOf(getString(R.string.nobody_sources_copy_link))
        } else {
            arrayOf(getString(R.string.nobody_sources_copy_link), getString(R.string.nobody_sources_delete))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(source.name)
            .setItems(items) { _, which ->
                if (which == 0) copyLink(source.url) else confirmDelete(source)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun copyLink(url: String) {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("subscription", url))
        toast(getString(R.string.nobody_sources_copied))
    }

    private fun describe(state: SourceHealth): String {
        if (state.lastOkAt <= 0L && state.lastTryAt <= 0L) return getString(R.string.nobody_sources_state_never)
        if (state.failCount > 0) {
            val time = timeFormat.format(Date(state.lastTryAt))
            return getString(
                R.string.nobody_sources_state_fail,
                time,
                state.lastError ?: "unknown",
            )
        }
        val time = timeFormat.format(Date(state.lastOkAt))
        return getString(R.string.nobody_sources_state_ok, time, state.nodeCount)
    }

    private fun showAddDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
        }
        val nameInput = EditText(this).apply {
            hint = getString(R.string.nobody_sources_add_name)
            inputType = InputType.TYPE_CLASS_TEXT
            container.addView(this)
        }
        val urlInput = EditText(this).apply {
            hint = getString(R.string.nobody_sources_add_url)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            container.addView(this)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_sources_add)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val source = NbSources.addCustom(nameInput.text.toString(), urlInput.text.toString())
                if (source == null) {
                    toast(getString(R.string.nobody_sources_add_invalid))
                } else {
                    render()
                    syncOne(source)
                }
            }
            .show()
    }

    private fun clipboardText(): String {
        return try {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        } catch (e: Throwable) {
            ""
        }
    }

    private fun showImportDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.nobody_import_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 5
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            setPadding(40, 24, 40, 24)
            setText(clipboardText())
            setSelection(text.length)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_import)
            .setMessage(R.string.nobody_import_desc)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                doImport(input.text.toString())
            }
            .show()
    }

    private fun doImport(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) {
            toast(getString(R.string.nobody_import_empty))
            return
        }
        lifecycleScope.launch {
            binding.toolbar.subtitle = getString(R.string.nobody_syncing)
            var merged = 0
            var stat = NbPool.MergeStat.EMPTY
            var asSource: String? = null
            var failure: String? = null
            withContext(Dispatchers.IO) {
                try {
                    if (text.startsWith("http://") || text.startsWith("https://")) {
                        val host = runCatching { java.net.URI(text).host }.getOrNull()
                        val source = NbSources.addCustom(host ?: "自定义订阅", text)
                        if (source != null) {
                            asSource = source.name
                            val result = NbFetcher.fetch(source, true)
                            if (result.text != null) {
                                stat = NbPool.mergeStat(NbParser.parse(result.text), source.id)
                                merged = stat.added
                            }
                        }
                    } else {
                        stat = NbPool.mergeStat(
                            NbParser.parse(text),
                            io.nekohasekai.sagernet.nobody.core.NbSourceMap.MANUAL,
                        )
                        merged = stat.added
                    }
                    NbPool.prune()
                } catch (e: Throwable) {
                    failure = e.readableMessage
                }
            }
            binding.toolbar.subtitle = null
            failure?.let { toast(it) }
            when {
                merged > 0 -> toast(getString(R.string.nobody_import_receipt, stat.receipt()))
                asSource != null && stat.duplicate + stat.blocked + stat.invalid > 0 ->
                    toast(getString(R.string.nobody_import_source_receipt, asSource!!, stat.receipt()))
                asSource != null -> toast(getString(R.string.nobody_import_added_source, asSource!!))
                stat.duplicate + stat.blocked + stat.invalid > 0 ->
                    toast(getString(R.string.nobody_import_none_new, stat.receipt()))
                else -> toast(getString(R.string.nobody_import_fail))
            }
            NobodySubscriptions.publishStats()
            render()
        }
    }

    private fun confirmDelete(source: NbSource) {
        val owned = io.nekohasekai.sagernet.nobody.core.NbSourceMap.countOf(source.id)
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val pad = (resources.displayMetrics.density * 20).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }
        container.addView(android.widget.TextView(this).apply {
            text = getString(R.string.nobody_sources_delete_confirm)
            textSize = 15f
        })
        val withNodes = android.widget.CheckBox(this).apply {
            text = getString(R.string.nobody_source_delete_with_nodes, owned)
            isChecked = false
            isEnabled = owned > 0
            setPadding(0, (resources.displayMetrics.density * 8).toInt(), 0, 0)
        }
        container.addView(withNodes)
        MaterialAlertDialogBuilder(this)
            .setTitle(source.name)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.nobody_sources_delete) { _, _ ->
                lifecycleScope.launch {
                    binding.toolbar.subtitle = getString(R.string.nobody_syncing)
                    val removed = if (withNodes.isChecked) {
                        withContext(Dispatchers.IO) { NbPool.deleteBySource(source.id) }
                    } else {
                        withContext(Dispatchers.IO) {
                            io.nekohasekai.sagernet.nobody.core.NbSourceMap.removeSource(source.id)
                        }
                        0
                    }
                    NbSources.removeCustom(source.id)
                    NbFetcher.clearCache(source.id)
                    binding.toolbar.subtitle = null
                    if (removed > 0) {
                        toast(getString(R.string.nobody_source_delete_nodes_done, removed))
                        NobodySubscriptions.notifyListChanged()
                        NobodySubscriptions.publishStats()
                    }
                    render()
                }
            }
            .show()
    }

    private fun clearCache() {
        NbFetcher.clearCache()
        toast(getString(R.string.nobody_sources_cache_cleared))
    }

    private fun syncOne(source: NbSource) {
        lifecycleScope.launch {
            binding.toolbar.subtitle = getString(R.string.nobody_syncing)
            var stat = io.nekohasekai.sagernet.nobody.core.NbPool.MergeStat.EMPTY
            var failure: String? = null
            try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val result = io.nekohasekai.sagernet.nobody.core.NbFetcher.fetch(source, true)
                        if (result.text != null) {
                            val beans = io.nekohasekai.sagernet.nobody.core.NbParser.parse(result.text)
                            stat = io.nekohasekai.sagernet.nobody.core.NbPool.mergeStat(beans, source.id)
                            io.nekohasekai.sagernet.nobody.core.NbPool.prune()
                        } else {
                            failure = result.error ?: getString(R.string.nobody_sources_sync_failed)
                        }
                    }.onFailure {
                        failure = it.message ?: it.javaClass.simpleName
                    }
                }
            } finally {
                binding.toolbar.subtitle = null
                binding.btnSync.isEnabled = true
            }
            val fail = failure
            if (fail != null) {
                toastLong(getString(R.string.nobody_source_sync_fail, source.name, fail))
                io.nekohasekai.sagernet.nobody.core.NbEventLog.record("同步失败 · " + source.name + " · " + fail)
            } else if (stat.added + stat.duplicate + stat.blocked + stat.invalid > 0) {
                toast(getString(R.string.nobody_source_sync_receipt, source.name, stat.receipt()))
            } else {
                toast(getString(R.string.nobody_source_sync_empty, source.name))
            }
            NobodySubscriptions.publishStats()
            NobodySubscriptions.notifyListChanged()
            render()
        }
    }

    private fun syncAll() {
        if (syncJob?.isActive == true) {
            syncJob?.cancel()
            return
        }
        syncStartedAt = System.currentTimeMillis()
        binding.btnSync.isEnabled = false
        binding.btnSync.text = getString(R.string.nobody_sync_cancel)
        binding.btnSync.isEnabled = true
        setSubtitle(getString(R.string.nobody_syncing))
        startTicker()
        syncJob = lifecycleScope.launch {
            val outcome = try {
                withContext(Dispatchers.IO) {
                    io.nekohasekai.sagernet.nobody.core.NbSync.syncAll(
                        onProgress = { done, total, name, added ->
                            setSubtitle(
                                getString(R.string.nobody_sync_progress, done, total, name, added) +
                                    elapsedTail()
                            )
                        },
                        onStage = { text ->
                            setSubtitle(text + elapsedTail())
                        },
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                stopTicker()
                resetSyncButton()
                setSubtitle(getString(R.string.nobody_sync_cancelled))
                toast(getString(R.string.nobody_sync_cancelled))
                render()
                return@launch
            } catch (e: Throwable) {
                io.nekohasekai.sagernet.nobody.core.NbEventLog.record("全部同步异常：" + (e.message ?: e.javaClass.simpleName))
                null
            }
            stopTicker()
            resetSyncButton()
            if (outcome == null) {
                setSubtitle(getString(R.string.nobody_sync_failed_short))
                toastLong(getString(R.string.nobody_action_failed, getString(R.string.nobody_sync_failed_short)))
                render()
                return@launch
            }
            if (outcome.failed.containsKey("busy")) {
                setSubtitle(getString(R.string.nobody_sync_busy))
                toast(getString(R.string.nobody_sync_busy))
                render()
                return@launch
            }
            setSubtitle(
                if (outcome.failed.isEmpty()) {
                    getString(R.string.nobody_sources_sync_done, outcome.added)
                } else {
                    getString(R.string.nobody_sources_sync_done_part, outcome.added, outcome.failed.size)
                }
            )
            if (outcome.proxyRetried > 0) {
                io.nekohasekai.sagernet.nobody.core.NbEventLog.record(
                    "全部同步 · 代理重试 " + outcome.proxyRetried + " 个源 · 修复 " + outcome.proxyFixed + " 个"
                )
            }
            if (outcome.failed.isEmpty()) {
                val tail = if (outcome.proxyFixed > 0) {
                    " · " + getString(R.string.nobody_sync_proxy_fixed, outcome.proxyFixed)
                } else ""
                toast(getString(R.string.nobody_sources_sync_done, outcome.added) + tail)
            } else {
                val names = outcome.failed.keys.joinToString("、")
                io.nekohasekai.sagernet.nobody.core.NbEventLog.record(
                    "全部同步 · 新增 " + outcome.added + " · 失败 " + outcome.failed.size + " 个源：" +
                        outcome.failed.entries.joinToString("; ") { it.key + "=" + it.value }
                )
                toastLong(getString(R.string.nobody_sources_sync_fail_summary, outcome.failed.size, names))
            }
            NobodySubscriptions.publishStats()
            NobodySubscriptions.notifyListChanged()
            render()
        }
    }

    private fun toast(message: String) {
        NbUi.toast(this, message)
    }

    private fun toastLong(message: String) {
        NbUi.toastLong(this, message)
    }

    private fun setSubtitle(text: String) {
        NbUi.post {
            if (NbUi.alive(this@SourceManagerActivity)) {
                binding.toolbar.subtitle = text
            }
        }
    }

    private fun elapsedTail(): String {
        if (syncStartedAt <= 0L) return ""
        val seconds = ((System.currentTimeMillis() - syncStartedAt) / 1000L).toInt()
        if (seconds < 1) return ""
        return " · " + getString(R.string.nobody_sync_elapsed, seconds)
    }

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = lifecycleScope.launch {
            while (true) {
                kotlinx.coroutines.delay(1_000L)
                if (syncJob?.isActive != true) break
                binding.toolbar.subtitle.let { current ->
                    val plain = current?.toString()?.substringBefore(" · 已用") ?: ""
                    if (plain.isNotEmpty()) {
                        binding.toolbar.subtitle = plain + elapsedTail()
                    }
                }
            }
        }
    }

    private fun stopTicker() {
        tickJob?.cancel()
        tickJob = null
    }

    private fun resetSyncButton() {
        NbUi.post {
            if (NbUi.alive(this@SourceManagerActivity)) {
                binding.btnSync.text = getString(R.string.nobody_sources_sync_all)
                binding.btnSync.isEnabled = true
            }
        }
    }

    override fun onDestroy() {
        syncJob?.cancel()
        tickJob?.cancel()
        super.onDestroy()
    }
}
