package io.nekohasekai.sagernet.nobody

import android.os.Bundle
import androidx.activity.addCallback
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ui.ThemedActivity
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.databinding.ActivityNobodyServerListBinding
import io.nekohasekai.sagernet.nobody.core.NbConfig
import androidx.core.widget.doOnTextChanged
import io.nekohasekai.sagernet.nobody.core.NbDiag
import io.nekohasekai.sagernet.nobody.core.NbFavs
import io.nekohasekai.sagernet.nobody.core.NbParser
import io.nekohasekai.sagernet.nobody.core.NbPool
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import io.nekohasekai.sagernet.nobody.core.PoolStats
import android.content.Intent
import io.nekohasekai.sagernet.ktx.isIpAddress
import moe.matsuri.nb4a.utils.toBytesString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

class ServerListActivity : ThemedActivity() {

    private var pendingExport = false

    private val createBackup = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val text = io.nekohasekai.sagernet.nobody.core.NbBackup.exportJson()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(text.toByteArray())
                    }
                }.isSuccess
            }
            toast(if (ok) getString(R.string.nobody_backup_export_done) else getString(R.string.nobody_backup_export_failed))
        }
    }

    private val openBackup = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                toast(getString(R.string.nobody_backup_import_failed))
                return@launch
            }
            confirmImport(text)
        }
    }

    private lateinit var binding: ActivityNobodyServerListBinding
    private lateinit var adapter: ServerListAdapter
    private var testJob: Job? = null
    private var testAnim: ObjectAnimator? = null
    private var lastFiltered: List<ProxyEntity> = emptyList()
    private var filter: Int = NbPrefs.FILTER_ALL
    private var query: String = ""
    private var refreshJob: Job? = null
    private var debounceJob: Job? = null
    private var selectionMode = false
    private val checkedItems = LinkedHashMap<Long, ProxyEntity>()
    private var protoFilter: Int = -1
    private var lastAll: List<ProxyEntity> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        io.nekohasekai.sagernet.nobody.NbPalette.apply(this)
        binding = ActivityNobodyServerListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        NbInsets.apply(binding.root)

        adapter = ServerListAdapter({ entity ->
            onServerClicked(entity)
        }, { entity ->
            showNodeMenu(entity)
        }, { entity ->
            toggleChecked(entity)
        })
        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter

        binding.toolbar.setNavigationOnClickListener {
            if (selectionMode) exitSelection() else finish()
        }
        binding.btnTestAll.setOnClickListener { chooseTest() }
        binding.btnSources.setOnClickListener {
            startActivity(Intent(this, SourceManagerActivity::class.java))
        }
        testAnim = ObjectAnimator.ofFloat(binding.btnTestAll, "alpha", 1f, 0.35f).apply {
            duration = 700
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        filter = NbPrefs.listFilter
        binding.filterGroup.check(
            when (filter) {
                NbPrefs.FILTER_FAV -> R.id.chip_fav
                NbPrefs.FILTER_ALIVE -> R.id.chip_alive
                NbPrefs.FILTER_DEAD -> R.id.chip_dead
                else -> R.id.chip_all
            }
        )
        binding.filterGroup.setOnCheckedChangeListener { _, checkedId ->
            filter = when (checkedId) {
                R.id.chip_fav -> NbPrefs.FILTER_FAV
                R.id.chip_alive -> NbPrefs.FILTER_ALIVE
                R.id.chip_dead -> NbPrefs.FILTER_DEAD
                else -> NbPrefs.FILTER_ALL
            }
            NbPrefs.listFilter = filter
            refreshList()
        }

        binding.searchBox.doOnTextChanged { text, _, _, _ ->
            query = text?.toString()?.trim()?.lowercase() ?: ""
            refreshList()
        }

        binding.toolbar.inflateMenu(R.menu.nobody_server_menu)
        syncMenu()
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_auto_heal -> {
                    NbPrefs.autoHeal = !NbPrefs.autoHeal
                    syncMenu()
                    true
                }
                R.id.menu_auto_improve -> {
                    NbPrefs.autoImprove = !NbPrefs.autoImprove
                    if (NbPrefs.autoImprove) {
                        NobodySubscriptions.startAutoImprove()
                    } else {
                        NobodySubscriptions.stopAutoImprove()
                    }
                    syncMenu()
                    true
                }
                R.id.menu_clean_dead -> {
                    cleanDead()
                    true
                }
                R.id.menu_multi_select -> {
                    enterSelection()
                    true
                }
                R.id.menu_select_all -> {
                    selectAllFiltered()
                    true
                }
                R.id.menu_select_invert -> {
                    invertSelection()
                    true
                }
                R.id.menu_select_clear -> {
                    checkedItems.clear()
                    binding.toolbar.title = getString(R.string.nobody_selected_count, 0)
                    adapter.updateChecked(emptySet())
                    true
                }
                R.id.menu_proto_filter -> {
                    chooseProtocol()
                    true
                }
                R.id.menu_backfill_owner -> {
                    toast(getString(R.string.nobody_backfill_running))
                    lifecycleScope.launch {
                        val count = withContext(Dispatchers.IO) { NbPool.backfillOwners() }
                        if (count > 0) {
                            toast(getString(R.string.nobody_backfill_done, count))
                            refreshList()
                        } else {
                            toast(getString(R.string.nobody_backfill_none))
                        }
                    }
                    true
                }
                R.id.menu_clean_egress -> {
                    cleanEgressBad()
                    true
                }
                R.id.menu_scene_config -> {
                    NbSceneSheet.show(this) {
                        updateHint()
                        refreshList()
                    }
                    true
                }
                R.id.menu_tag_filter -> {
                    chooseTagFilter()
                    true
                }
                R.id.menu_source_filter -> {
                    chooseSourceFilter()
                    true
                }
                R.id.menu_filter_clear -> {
                    NbPrefs.regionFilter = ""
                    NbPrefs.sourceFilter = ""
                    NbPrefs.tagFilter = ""
                    protoFilter = -1
                    query = ""
                    binding.searchBox.setText("")
                    updateHint()
                    refreshList()
                    toast(getString(R.string.nobody_filter_cleared))
                    true
                }
                R.id.menu_region_filter -> {
                    chooseRegion()
                    true
                }
                R.id.menu_backup -> {
                    showBackupDialog()
                    true
                }
                R.id.menu_probe_settings -> {
                    showProbeSettings()
                    true
                }
                R.id.menu_egress_settings -> {
                    showEgressSettings()
                    true
                }
                R.id.menu_dns_settings -> {
                    showDnsSettings()
                    true
                }
                R.id.menu_checkup -> {
                    showCheckup()
                    true
                }
                R.id.menu_diag -> {
                    showDiagnostics()
                    true
                }
                R.id.menu_events -> {
                    showEvents()
                    true
                }
                R.id.menu_notice -> {
                    NbNotice.show(this)
                    true
                }
                R.id.menu_export_diag -> {
                    exportDiagnostics()
                    true
                }
                R.id.menu_copy_fav -> {
                    copyFavorites()
                    true
                }
                R.id.menu_sort_ping -> {
                    NbPrefs.sortMode = NbPrefs.SORT_PING
                    syncMenu()
                    refreshList()
                    true
                }
                R.id.menu_sort_name -> {
                    NbPrefs.sortMode = NbPrefs.SORT_NAME
                    syncMenu()
                    refreshList()
                    true
                }
                R.id.menu_sort_fav -> {
                    NbPrefs.sortMode = NbPrefs.SORT_FAV
                    syncMenu()
                    refreshList()
                    true
                }
                R.id.menu_sort_stable -> {
                    NbPrefs.sortMode = NbPrefs.SORT_STABLE
                    toast(getString(R.string.nobody_sort_stable_hint))
                    syncMenu()
                    refreshList()
                    true
                }
                R.id.menu_auto_connect -> {
                    NbPrefs.autoConnect = !NbPrefs.autoConnect
                    syncMenu()
                    toast(getString(if (NbPrefs.autoConnect) R.string.nobody_on else R.string.nobody_off))
                    true
                }
                else -> false
            }
        }

        binding.batchFav.setOnClickListener { batchFavorite() }
        binding.batchTest.setOnClickListener { batchTest() }
        binding.batchTag.setOnClickListener { batchTag() }
        binding.batchDelete.setOnClickListener { batchDelete() }

        onBackPressedDispatcher.addCallback(this) {
            if (selectionMode) exitSelection() else finish()
        }

        binding.swipeRefresh.setOnRefreshListener {
            binding.swipeRefresh.isRefreshing = false
            NobodySubscriptions.fullRefresh(force = false)
            refreshList()
        }

        NobodySubscriptions.addListener(listener)

        refreshList()
    }

    override fun onDestroy() {
        testJob?.cancel()
        NobodySubscriptions.removeListener(listener)
        super.onDestroy()
    }

    private val listener = object : NobodySubscriptions.Listener {
        override fun onList() {
            runOnUiThread { refreshDebounced() }
        }

        override fun onStatus(text: String) {
            runOnUiThread { binding.toolbar.subtitle = text }
        }

        override fun onStats(stats: PoolStats) {
            runOnUiThread { renderStats(stats) }
        }
    }

    private fun enterSelection() {
        selectionMode = true
        checkedItems.clear()
        binding.toolbar.title = getString(R.string.nobody_selected_count, 0)
        binding.batchBar.visibility = android.view.View.VISIBLE
        adapter.setSelectionMode(true, emptySet())
        syncSelectionMenu()
    }

    private fun syncSelectionMenu() {
        val menu = binding.toolbar.menu
        menu.findItem(R.id.menu_select_all)?.isVisible = selectionMode
        menu.findItem(R.id.menu_select_invert)?.isVisible = selectionMode
        menu.findItem(R.id.menu_select_clear)?.isVisible = selectionMode
        menu.findItem(R.id.menu_multi_select)?.isVisible = !selectionMode
    }

    private fun selectAllFiltered() {
        if (lastFiltered.isEmpty()) {
            toast(getString(R.string.nobody_selection_empty))
            return
        }
        checkedItems.clear()
        for (entity in lastFiltered) checkedItems[entity.id] = entity
        binding.toolbar.title = getString(R.string.nobody_selected_count, checkedItems.size)
        adapter.updateChecked(checkedItems.keys.toSet())
        toast(getString(R.string.nobody_select_all_done, checkedItems.size))
    }

    private fun invertSelection() {
        if (lastFiltered.isEmpty()) return
        val next = HashMap<Long, ProxyEntity>()
        for (entity in lastFiltered) {
            if (!checkedItems.containsKey(entity.id)) next[entity.id] = entity
        }
        checkedItems.clear()
        checkedItems.putAll(next)
        binding.toolbar.title = getString(R.string.nobody_selected_count, checkedItems.size)
        adapter.updateChecked(checkedItems.keys.toSet())
    }

    private fun exitSelection() {
        selectionMode = false
        checkedItems.clear()
        binding.toolbar.title = getString(R.string.nobody_server_list)
        binding.batchBar.visibility = android.view.View.GONE
        adapter.setSelectionMode(false, emptySet())
        syncSelectionMenu()
    }

    private fun toggleChecked(entity: ProxyEntity) {
        if (checkedItems.containsKey(entity.id)) {
            checkedItems.remove(entity.id)
        } else {
            checkedItems[entity.id] = entity
        }
        binding.toolbar.title = getString(R.string.nobody_selected_count, checkedItems.size)
        adapter.updateChecked(checkedItems.keys.toSet())
    }

    private fun batchFavorite() {
        if (checkedItems.isEmpty()) {
            toast(getString(R.string.nobody_selection_empty))
            return
        }
        var count = 0
        checkedItems.values.forEach { entity ->
            if (NbFavs.add(entity)) count++
        }
        toast(getString(R.string.nobody_batch_fav_done, count))
        refreshList()
    }

    private fun batchTest() {
        if (checkedItems.isEmpty()) {
            toast(getString(R.string.nobody_selection_empty))
            return
        }
        runPingTest(false, checkedItems.values.toList())
    }

    private fun batchDelete() {
        if (checkedItems.isEmpty()) {
            toast(getString(R.string.nobody_selection_empty))
            return
        }
        val targets = checkedItems.values.toList()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setMessage(getString(R.string.nobody_batch_delete_confirm, targets.size))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    val removed = withContext(Dispatchers.IO) { NbPool.deleteAll(targets) }
                    withContext(Dispatchers.Main) {
                        targets.forEach { NbFavs.remove(it) }
                        toast(getString(R.string.nobody_batch_delete_done, removed))
                        exitSelection()
                        refreshList()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun chooseProtocol() {
        val source = lastAll
        if (source.isEmpty()) {
            toast(getString(R.string.nobody_selection_empty))
            return
        }
        val types = source.map { it.type }.distinct().sorted()
        val labels = ArrayList<String>()
        labels.add(getString(R.string.nobody_proto_all))
        for (type in types) labels.add(protocolName(type))
        val checked = if (protoFilter < 0) 0 else types.indexOf(protoFilter) + 1
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.nobody_proto_filter)
            .setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, which ->
                protoFilter = if (which == 0) -1 else types[which - 1]
                dialog.dismiss()
                refreshList()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun protocolName(type: Int): String =
        io.nekohasekai.sagernet.fmt.TypeMap.reversed[type] ?: type.toString()

    private fun syncMenu() {
        binding.toolbar.menu.findItem(R.id.menu_auto_heal)?.isChecked = NbPrefs.autoHeal
        binding.toolbar.menu.findItem(R.id.menu_auto_improve)?.isChecked = NbPrefs.autoImprove
        binding.toolbar.menu.findItem(R.id.menu_auto_connect)?.isChecked = NbPrefs.autoConnect
        val sortItem = when (NbPrefs.sortMode) {
            NbPrefs.SORT_NAME -> R.id.menu_sort_name
            NbPrefs.SORT_FAV -> R.id.menu_sort_fav
            NbPrefs.SORT_STABLE -> R.id.menu_sort_stable
            else -> R.id.menu_sort_ping
        }
        binding.toolbar.menu.findItem(sortItem)?.isChecked = true
    }

    private fun showBackupDialog() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_backup)
            .setItems(
                arrayOf(getString(R.string.nobody_backup_export), getString(R.string.nobody_backup_import))
            ) { _, which ->
                if (which == 0) {
                    pendingExport = true
                    createBackup.launch("nobodyvpn-backup-" + System.currentTimeMillis() + ".json")
                } else {
                    openBackup.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmImport(text: String) {
        var preview = ""
        runCatching {
            val root = org.json.JSONObject(text)
            val sources = root.optJSONObject("sources")
            val favs = root.optJSONArray("favs")
            preview = getString(
                R.string.nobody_backup_preview,
                sources?.optJSONArray("custom")?.length() ?: 0,
                favs?.length() ?: 0,
            )
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_backup_import)
            .setMessage(preview.ifBlank { getString(R.string.nobody_backup_invalid) })
            .setPositiveButton(R.string.nobody_backup_confirm) { _, _ ->
                lifecycleScope.launch {
                    val result = io.nekohasekai.sagernet.nobody.core.NbBackup.importJson(text)
                    if (result.ok) {
                        toast(getString(R.string.nobody_backup_import_done, result.message))
                        refreshList()
                        if (DataStore.serviceState.canStop) {
                            runCatching { SagerNet.reloadService() }
                        }
                    } else {
                        toast(result.message)
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showProbeSettings() {
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val density = resources.displayMetrics.density
        fun row(label: String, value: () -> String, onClick: () -> Unit): android.widget.LinearLayout {
            return android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding((density * 20).toInt(), (density * 16).toInt(), (density * 20).toInt(), (density * 16).toInt())
                setBackgroundResource(android.R.drawable.list_selector_background)
                addView(android.widget.TextView(this@ServerListActivity).apply {
                    text = label
                    textSize = 16f
                })
                addView(android.widget.TextView(this@ServerListActivity).apply {
                    text = value()
                    textSize = 13f
                    gravity = android.view.Gravity.END
                    layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                setOnClickListener { onClick() }
            }
        }
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_probe_settings)
            .setView(android.widget.ScrollView(this).apply { addView(container) })
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        container.addView(row(
            getString(R.string.nobody_probe_timeout),
            { getString(R.string.nobody_probe_timeout_value, NbPrefs.probeTimeoutMs / 1000) },
        ) {
            val options = intArrayOf(3000, 5000, 8000, 12000, 20000)
            val labels = options.map { getString(R.string.nobody_probe_timeout_value, it / 1000) }.toTypedArray()
            val index = options.indexOf(NbPrefs.probeTimeoutMs).coerceAtLeast(0)
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.nobody_probe_timeout)
                .setSingleChoiceItems(labels, index) { d, which ->
                    d.dismiss()
                    NbPrefs.probeTimeoutMs = options[which]
                    dialog.dismiss()
                    showProbeSettings()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        })
        container.addView(row(
            getString(R.string.nobody_probe_concurrency),
            { getString(R.string.nobody_probe_concurrency_value, NbPrefs.probeConcurrency) },
        ) {
            val options = intArrayOf(2, 5, 8, 12, 20)
            val labels = options.map { getString(R.string.nobody_probe_concurrency_value, it) }.toTypedArray()
            val index = options.indexOf(NbPrefs.probeConcurrency).coerceAtLeast(0)
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.nobody_probe_concurrency)
                .setSingleChoiceItems(labels, index) { d, which ->
                    d.dismiss()
                    NbPrefs.probeConcurrency = options[which]
                    dialog.dismiss()
                    showProbeSettings()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        })
        container.addView(row(
            getString(R.string.nobody_probe_url),
            { probeUrlLabel() },
        ) {
            val urls = arrayOf(
                "http://cp.cloudflare.com/",
                "http://www.gstatic.com/generate_204",
                "http://connectivitycheck.platform.hicloud.com/generate_204",
                "https://www.baidu.com",
            )
            val current = urls.indexOf(NbPrefs.probeUrl).let { if (it < 0) urls.indexOf(DataStore.connectionTestURL) else it }
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.nobody_probe_url)
                .setSingleChoiceItems(urls, current) { d, which ->
                    d.dismiss()
                    NbPrefs.probeUrl = urls[which]
                    DataStore.connectionTestURL = urls[which]
                    dialog.dismiss()
                    showProbeSettings()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.nobody_probe_url_reset) { _, _ ->
                    NbPrefs.probeUrl = ""
                    DataStore.connectionTestURL = "http://cp.cloudflare.com/"
                    dialog.dismiss()
                    showProbeSettings()
                }
                .show()
        })
        dialog.show()
    }

    private fun probeUrlLabel(): String {
        val current = if (NbPrefs.probeUrl.isNotBlank()) NbPrefs.probeUrl else DataStore.connectionTestURL
        return current.ifBlank { getString(R.string.nobody_none_selected) }
    }

    private fun showEgressSettings() {
        EgressSheet.show(this)
    }

    private fun showDnsSettings() {
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val density = resources.displayMetrics.density
        fun row(label: String, value: () -> String, onClick: () -> Unit): android.widget.LinearLayout {
            return android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding((density * 20).toInt(), (density * 12).toInt(), (density * 20).toInt(), (density * 12).toInt())
                setBackgroundResource(android.R.drawable.list_selector_background)
                addView(android.widget.TextView(this@ServerListActivity).apply {
                    text = label
                    textSize = 15f
                })
                addView(android.widget.TextView(this@ServerListActivity).apply {
                    text = value()
                    textSize = 12f
                    setTextColor(NbPalette.accentSoft(this@ServerListActivity))
                })
                setOnClickListener { onClick() }
            }
        }
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_dns_settings)
            .setView(android.widget.ScrollView(this).apply { addView(container) })
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        container.addView(row(
            getString(R.string.nobody_dns_remote),
            { DataStore.remoteDns },
        ) {
            chooseDns(true, dialog)
        })
        container.addView(row(
            getString(R.string.nobody_dns_direct),
            { DataStore.directDns },
        ) {
            chooseDns(false, dialog)
        })
        container.addView(android.widget.TextView(this).apply {
            text = getString(R.string.nobody_dns_hint)
            textSize = 12f
            setPadding((density * 20).toInt(), (density * 12).toInt(), (density * 20).toInt(), (density * 8).toInt())
        })
        dialog.show()
    }

    private fun chooseDns(remote: Boolean, parent: android.app.Dialog) {
        val presets = if (remote) {
            arrayOf(
                "https://dns.google/dns-query",
                "https://1.1.1.1/dns-query",
                "https://dns.alidns.com/dns-query",
                "https://doh.pub/dns-query",
                "tls://8.8.8.8",
            )
        } else {
            arrayOf(
                "https://223.5.5.5/dns-query",
                "https://1.12.12.12/dns-query",
                "https://120.53.53.53/dns-query",
                "local",
            )
        }
        val current = if (remote) DataStore.remoteDns else DataStore.directDns
        val index = presets.indexOf(current)
        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(if (remote) R.string.nobody_dns_remote else R.string.nobody_dns_direct)
            .setSingleChoiceItems(presets, index) { d, which ->
                d.dismiss()
                if (remote) DataStore.remoteDns = presets[which] else DataStore.directDns = presets[which]
                parent.dismiss()
                showDnsSettings()
            }
            .setNegativeButton(android.R.string.cancel, null)
        builder.setNeutralButton(R.string.nobody_dns_custom) { _, _ ->
                val input = android.widget.EditText(this).apply {
                    setText(current)
                    setSingleLine(true)
                }
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(if (remote) R.string.nobody_dns_remote else R.string.nobody_dns_direct)
                .setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val text = input.text.toString().trim()
                    if (text.isNotEmpty()) {
                        if (remote) DataStore.remoteDns = text else DataStore.directDns = text
                        parent.dismiss()
                        showDnsSettings()
                    }
                }
                .show()
        }
        builder.show()
    }

    private fun canShowDialog(): Boolean = NbUi.alive(this)

    private fun showSafe(builder: com.google.android.material.dialog.MaterialAlertDialogBuilder): android.app.Dialog? =
        NbUi.show(this, builder)

    private fun showCheckup() {
        lifecycleScope.launch {
            val items = try {
                io.nekohasekai.sagernet.nobody.core.NbCheckup.run(this@ServerListActivity)
            } catch (e: Throwable) {
                emptyList()
            }
            if (items.isEmpty()) {
                toast(getString(R.string.nobody_checkup_failed))
                return@launch
            }
            val text = io.nekohasekai.sagernet.nobody.core.NbCheckup.render(items)
            val attention = io.nekohasekai.sagernet.nobody.core.NbCheckup.needsAttention(items)
            val title = if (attention == 0) {
                getString(R.string.nobody_checkup_all_ok)
            } else {
                getString(R.string.nobody_checkup_attention, attention)
            }
            if (!canShowDialog()) return@launch
            val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(this@ServerListActivity)
                .setTitle(title)
                .setMessage(text)
                .setNeutralButton(R.string.nobody_copy_all) { _, _ -> copyText(text) }
                .setPositiveButton(android.R.string.ok, null)
            if (!io.nekohasekai.sagernet.nobody.core.NbCheckup.isWifi(this@ServerListActivity)) {
                builder.setNegativeButton(R.string.nobody_checkup_sync_now) { _, _ -> syncAllNow() }
            }
            showSafe(builder)
        }
    }

    private fun syncAllNow() {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { NobodySubscriptions.fullRefresh(force = true) }
            withContext(Dispatchers.Main) {
                toast(getString(R.string.nobody_checkup_sync_started))
                refreshList()
            }
        }
    }

    private fun showDiagnostics() {
        lifecycleScope.launch {
            val report = try {
                NbDiag.report()
            } catch (e: Throwable) {
                getString(R.string.nobody_diag_failed)
            }
            if (!canShowDialog()) return@launch
            showSafe(
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this@ServerListActivity)
                    .setTitle(R.string.nobody_diag)
                    .setMessage(report)
                    .setNeutralButton(R.string.nobody_copy_all) { _, _ -> copyText(report) }
                    .setPositiveButton(android.R.string.ok, null)
            )
        }
    }

    private fun exportDiagnostics() {
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    buildString {
                        append(NbDiag.report())
                        append("\n\n【事件记录】\n")
                        val events = io.nekohasekai.sagernet.nobody.core.NbEventLog.recent(40)
                        append(if (events.isEmpty()) "无" else events.joinToString("\n"))
                        append("\n\n【最近崩溃】\n")
                        val crash = try {
                            val dir = applicationContext.getExternalFilesDir(null) ?: cacheDir
                            val file = java.io.File(dir, "nobody_crash.log")
                            if (file.exists()) file.readText().takeLast(4000) else "无"
                        } catch (e: Throwable) {
                            "读取失败：" + (e.message ?: "")
                        }
                        append(crash)
                    }
                } catch (e: Throwable) {
                    null
                }
            }
            if (text == null) {
                toast(getString(R.string.nobody_export_diag_failed))
                return@launch
            }
            copyText(text)
            toast(getString(R.string.nobody_export_diag_done))
        }
    }

    private fun showEvents() {
        val lines = io.nekohasekai.sagernet.nobody.core.NbEventLog.recent(40)
        val text = if (lines.isEmpty()) getString(R.string.nobody_events_empty) else lines.joinToString("\n")
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this@ServerListActivity)
            .setTitle(R.string.nobody_events)
            .setMessage(text)
            .setNeutralButton(R.string.nobody_events_clear) { _, _ ->
                io.nekohasekai.sagernet.nobody.core.NbEventLog.clear()
                toast(getString(R.string.nobody_events_cleared))
            }
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun copyFavorites() {
        lifecycleScope.launch(Dispatchers.IO) {
            val list = NobodySubscriptions.allServersSorted().filter { NbFavs.isFavorite(it) }
            withContext(Dispatchers.Main) {
                if (list.isEmpty()) {
                    toast(getString(R.string.nobody_copy_fav_none))
                    return@withContext
                }
                val text = buildString {
                    for (entity in list) {
                        append("★ ").append(entity.displayName())
                        if (entity.ping > 0) append("  ").append(entity.ping).append("ms")
                        append("\n")
                    }
                }
                copyText(text.trimEnd())
                toast(getString(R.string.nobody_copy_fav_done))
            }
        }
    }

    private fun copyText(text: String) {
        try {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("nobody", text))
        } catch (e: Throwable) {
            toast(e.message ?: "")
        }
    }

    private fun toast(message: String) {
        NbUi.toast(this, message)
    }

    private fun cleanDead() {
        lifecycleScope.launch(Dispatchers.IO) {
            val removed = NbPool.dropDead()
            NobodySubscriptions.dedupAll()
            withContext(Dispatchers.Main) {
                val message = if (removed > 0) {
                    getString(R.string.nobody_clean_dead_done, removed)
                } else {
                    getString(R.string.nobody_clean_dead_none)
                }
                android.widget.Toast.makeText(this@ServerListActivity, message, android.widget.Toast.LENGTH_SHORT).show()
                refreshList()
            }
        }
    }

    private fun refreshDebounced() {
        debounceJob?.cancel()
        debounceJob = lifecycleScope.launch(Dispatchers.Main) {
            kotlinx.coroutines.delay(250)
            refreshList()
        }
    }

    private fun chooseRegion() {
        val source = lastAll
        if (source.isEmpty()) {
            toast(getString(R.string.nobody_region_empty))
            return
        }
        val counts = HashMap<String, Int>()
        for (entity in source) {
            val code = io.nekohasekai.sagernet.nobody.core.NbRegion.codeOf(entity.displayName())
            counts[code] = (counts[code] ?: 0) + 1
        }
        val codes = counts.keys.sortedWith(
            compareBy({ io.nekohasekai.sagernet.nobody.core.NbRegion.order(it) }, { it })
        )
        val labels = ArrayList<String>()
        labels.add(getString(R.string.nobody_region_all))
        for (code in codes) {
            labels.add(io.nekohasekai.sagernet.nobody.core.NbRegion.label(code) + "  (" + (counts[code] ?: 0) + ")")
        }
        val currentIndex = if (NbPrefs.regionFilter.isBlank()) 0 else codes.indexOf(NbPrefs.regionFilter) + 1
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_region_filter)
            .setSingleChoiceItems(labels.toTypedArray(), currentIndex.coerceAtLeast(0)) { dialog, which ->
                dialog.dismiss()
                NbPrefs.regionFilter = if (which == 0) "" else codes[which - 1]
                updateHint()
                refreshList()
            }
            .setNeutralButton(
                if (NbPrefs.preferRegion.isBlank()) {
                    getString(R.string.nobody_region_set_prefer)
                } else {
                    getString(R.string.nobody_region_prefer_now, io.nekohasekai.sagernet.nobody.core.NbRegion.label(NbPrefs.preferRegion))
                }
            ) { _, _ ->
                if (NbPrefs.preferRegion.isNotBlank()) {
                    NbPrefs.preferRegion = ""
                    toast(getString(R.string.nobody_region_prefer_cleared))
                    updateHint()
                } else if (NbPrefs.regionFilter.isNotBlank()) {
                    NbPrefs.preferRegion = NbPrefs.regionFilter
                    toast(getString(R.string.nobody_region_prefer_done, io.nekohasekai.sagernet.nobody.core.NbRegion.label(NbPrefs.preferRegion)))
                    updateHint()
                } else {
                    toast(getString(R.string.nobody_region_pick_first))
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun updateHint() {
        val parts = ArrayList<String>()
        if (NbPrefs.regionFilter.isNotBlank()) {
            parts.add(io.nekohasekai.sagernet.nobody.core.NbRegion.label(NbPrefs.regionFilter))
        }
        if (NbPrefs.preferRegion.isNotBlank()) {
            parts.add("优先 " + io.nekohasekai.sagernet.nobody.core.NbRegion.label(NbPrefs.preferRegion))
        }
        if (NbPrefs.sourceFilter.isNotBlank()) {
            parts.add(sourceLabel(NbPrefs.sourceFilter))
        }
        if (NbPrefs.tagFilter.isNotBlank()) {
            parts.add("#" + NbPrefs.tagFilter)
        }
        if (protoFilter >= 0) {
            parts.add(io.nekohasekai.sagernet.fmt.TypeMap.reversed[protoFilter] ?: "协议")
        }
        binding.toolbar.subtitle = if (parts.isEmpty()) "" else parts.joinToString(" · ")
    }

    private fun refreshList() {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch(Dispatchers.IO) {
            val all = NobodySubscriptions.allServersSorted()
            lastAll = all
            val list = all.filter { entity ->
                if (protoFilter >= 0 && entity.type != protoFilter) return@filter false
                if (NbPrefs.regionFilter.isNotBlank() &&
                    io.nekohasekai.sagernet.nobody.core.NbRegion.codeOf(entity.displayName()) != NbPrefs.regionFilter
                ) return@filter false
                if (NbPrefs.sourceFilter.isNotBlank() && sourceOf(entity) != NbPrefs.sourceFilter) return@filter false
                if (NbPrefs.tagFilter.isNotBlank()) {
                    val key = sourceKeyOf(entity) ?: return@filter false
                    if (!io.nekohasekai.sagernet.nobody.core.NbTags.tagsOf(key).contains(NbPrefs.tagFilter)) {
                        return@filter false
                    }
                }
                val matchQuery = query.isEmpty() ||
                    entity.displayName().lowercase().contains(query)
                if (!matchQuery) return@filter false
                when (filter) {
                    NbPrefs.FILTER_FAV -> NbFavs.isFavorite(entity)
                    NbPrefs.FILTER_ALIVE -> entity.status == NobodySubscriptions.STATUS_AVAILABLE
                    NbPrefs.FILTER_DEAD -> entity.status == NobodySubscriptions.STATUS_DEAD
                    else -> true
                }
            }
            val selected = DataStore.selectedProxy
            val stats = NobodySubscriptions.stats()
            val sorted = sortList(list)
            lastFiltered = sorted
            withContext(Dispatchers.Main) {
                if (!isActive) return@withContext
                adapter.submit(sorted, selected)
                binding.emptyView.visibility = if (sorted.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
                renderStats(stats)
            }
        }
    }

    private fun sortList(list: List<ProxyEntity>): List<ProxyEntity> = when (NbPrefs.sortMode) {
        NbPrefs.SORT_NAME -> list.sortedBy { it.displayName().lowercase() }
        NbPrefs.SORT_FAV -> list.sortedWith(
            compareByDescending<ProxyEntity> { NbFavs.isFavorite(it) }
                .thenBy { it.status == NobodySubscriptions.STATUS_DEAD }
                .thenBy { if (it.ping > 0) it.ping else Int.MAX_VALUE }
        )
        NbPrefs.SORT_STABLE -> list.sortedWith(
            compareBy<ProxyEntity> { it.status == NobodySubscriptions.STATUS_DEAD }
                .thenByDescending { io.nekohasekai.sagernet.nobody.core.NbElector.stability(it) }
                .thenBy { if (it.ping > 0) it.ping else Int.MAX_VALUE }
        )
        else -> list.sortedWith(
            compareBy<ProxyEntity> { NbFavs.isFavorite(it).not() }
                .thenBy { it.status == NobodySubscriptions.STATUS_DEAD }
                .thenBy { if (it.ping > 0) it.ping else Int.MAX_VALUE }
        )
    }

    private fun sourceKeyOf(entity: ProxyEntity): String? {
        return try {
            NbParser.key(entity.requireBean())
        } catch (t: Throwable) {
            null
        }
    }

    private fun sourceOf(entity: ProxyEntity): String {
        val key = sourceKeyOf(entity) ?: return ""
        return io.nekohasekai.sagernet.nobody.core.NbSourceMap.sourceOf(key) ?: ""
    }

    private fun sourceLabel(id: String): String {
        if (id.isEmpty()) return getString(R.string.nobody_filter_source_gone)
        if (id == io.nekohasekai.sagernet.nobody.core.NbSourceMap.MANUAL) {
            return getString(R.string.nobody_filter_source_manual)
        }
        val source = io.nekohasekai.sagernet.nobody.core.NbSources.all().firstOrNull { it.id == id }
        return source?.name ?: getString(R.string.nobody_filter_source_gone)
    }

    private fun chooseSourceFilter() {
        val source = lastAll
        if (source.isEmpty()) {
            toast(getString(R.string.nobody_region_empty))
            return
        }
        val counts = HashMap<String, Int>()
        for (entity in source) {
            val id = sourceOf(entity)
            if (id.isEmpty()) continue
            counts[id] = (counts[id] ?: 0) + 1
        }
        val ids = counts.keys.sortedByDescending { counts[it] }
        val labels = ArrayList<String>()
        labels.add(getString(R.string.nobody_filter_source_all))
        for (id in ids) {
            labels.add(sourceLabel(id) + "  (" + (counts[id] ?: 0) + ")")
        }
        val currentIndex = if (NbPrefs.sourceFilter.isBlank()) 0 else ids.indexOf(NbPrefs.sourceFilter) + 1
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_source_filter)
            .setSingleChoiceItems(labels.toTypedArray(), currentIndex.coerceAtLeast(0)) { dialog, which ->
                dialog.dismiss()
                NbPrefs.sourceFilter = if (which == 0) "" else ids[which - 1]
                updateHint()
                refreshList()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showNodeMenu(entity: ProxyEntity) {
        val fav = NbFavs.isFavorite(entity)
        val subtitle = buildString {
            append(protocolName(entity.type))
            append(" · ")
            append(
                when (entity.status) {
                    NobodySubscriptions.STATUS_AVAILABLE -> getString(R.string.nobody_filter_alive)
                    NobodySubscriptions.STATUS_DEAD -> getString(R.string.nobody_dead)
                    else -> getString(R.string.nobody_status_unknown)
                }
            )
            if (entity.ping > 0) append(" · ").append(entity.ping).append("ms")
        }
        NbSheet.showMenu(
            this,
            entity.displayName(),
            subtitle,
            listOf(
                NbSheet.Action(getString(R.string.nobody_node_detail), R.drawable.ic_baseline_info_24) {
                    showNodeDetail(entity)
                },
                NbSheet.Action(getString(R.string.nobody_node_connect), R.drawable.nobody_ic_power) {
                    onServerClicked(entity)
                },
                NbSheet.Action(getString(R.string.nobody_node_verify), R.drawable.ic_nobody_verified) {
                    connectAndVerify(entity)
                },
                NbSheet.Action(getString(R.string.nobody_tag_pick), R.drawable.ic_nobody_label) {
                    showTagPicker(entity)
                },
                NbSheet.Action(
                    getString(if (fav) R.string.nobody_node_unfav else R.string.nobody_node_fav_do),
                    R.drawable.ic_nobody_star,
                ) {
                    toggleFavorite(entity)
                },
                NbSheet.Action(getString(R.string.nobody_node_copy), R.drawable.ic_nobody_copy) {
                    copyText(entity.displayAddress())
                    toast(getString(R.string.nobody_node_copied))
                },
                NbSheet.Action(getString(R.string.nobody_node_delete), R.drawable.ic_nobody_delete, true) {
                    deleteNode(entity)
                },
            ),
        )
    }

    private fun showNodeDetail(entity: ProxyEntity) {
        val bean = try {
            entity.requireBean()
        } catch (e: Throwable) {
            null
        }
        val status = when (entity.status) {
            NobodySubscriptions.STATUS_AVAILABLE -> getString(R.string.nobody_filter_alive)
            NobodySubscriptions.STATUS_DEAD -> getString(R.string.nobody_dead)
            else -> getString(R.string.nobody_status_unknown)
        }
        val body = getString(
            R.string.nobody_node_detail_body,
            protocolName(entity.type),
            bean?.displayAddress() ?: entity.displayAddress(),
            status,
            if (entity.ping > 0) entity.ping.toString() + "ms" else "--",
            entity.tx.toBytesString(),
            entity.rx.toBytesString(),
        )
        val lines = ArrayList<String>()
        lines.addAll(body.split("\n"))
        lines.add(healthLine(entity))
        lines.add(egressLine(entity))
        lines.add(tagLine(entity))
        lines.add(getString(R.string.nobody_node_source, sourceLabel(sourceOf(entity))))
        val subtitle = buildString {
            append(protocolName(entity.type))
            if (entity.ping > 0) append(" · ").append(entity.ping).append("ms")
        }
        NbSheet.showDetail(
            this,
            entity.displayName(),
            subtitle,
            lines,
            onCopy = {
                copyText(entity.displayName() + "\n" + lines.joinToString("\n"))
                toast(getString(R.string.nobody_node_copied))
            },
            onConnect = { onServerClicked(entity) },
        )
    }

    private fun keyOf(entity: ProxyEntity): String? {
        return try {
            NbParser.key(entity.requireBean())
        } catch (t: Throwable) {
            null
        }
    }

    private fun egressLine(entity: ProxyEntity): String {
        val key = keyOf(entity) ?: return getString(R.string.nobody_egress_never)
        val h = io.nekohasekai.sagernet.nobody.core.NbHealthStore.health(key)
        if (h.egressBad) {
            val time = android.text.format.DateFormat.format("HH:mm", h.egressFailAt).toString()
            return getString(R.string.nobody_egress_fail_line, time, h.egressFail)
        }
        if (h.egressOkAt > 0L) {
            val time = android.text.format.DateFormat.format("HH:mm", h.egressOkAt).toString()
            return getString(R.string.nobody_egress_ok_line, time)
        }
        return getString(R.string.nobody_egress_never)
    }

    private fun cleanEgressBad() {
        lifecycleScope.launch {
            val all = withContext(Dispatchers.IO) { NbPool.nodes() }
            val targets = ArrayList<ProxyEntity>()
            for (entity in all) {
                val key = keyOf(entity) ?: continue
                if (io.nekohasekai.sagernet.nobody.core.NbHealthStore.health(key).egressBad) {
                    targets.add(entity)
                }
            }
            if (targets.isEmpty()) {
                toast(getString(R.string.nobody_clean_egress_none))
                return@launch
            }
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this@ServerListActivity)
                .setTitle(R.string.nobody_clean_egress)
                .setMessage(getString(R.string.nobody_clean_egress_confirm, targets.size))
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    lifecycleScope.launch {
                        val removed = withContext(Dispatchers.IO) { NbPool.deleteAll(targets) }
                        toast(getString(R.string.nobody_clean_egress_done, removed))
                        refreshList()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun tagLine(entity: ProxyEntity): String {
        val key = keyOf(entity) ?: return getString(R.string.nobody_tag_empty_line)
        val tags = io.nekohasekai.sagernet.nobody.core.NbTags.tagsOf(key)
        if (tags.isEmpty()) return getString(R.string.nobody_tag_empty_line)
        return getString(
            R.string.nobody_tag_line,
            io.nekohasekai.sagernet.nobody.core.NbTags.label(tags),
        )
    }

    private fun showTagPicker(entity: ProxyEntity) {
        val key = keyOf(entity)
        if (key == null) {
            toast(getString(R.string.nobody_tag_none))
            return
        }
        val core = io.nekohasekai.sagernet.nobody.core.NbTags
        val all = core.all()
        val current = core.tagsOf(key).toSet()
        if (all.isEmpty()) {
            inputNewTag { tag ->
                if (tag == null) return@inputNewTag
                if (core.add(key, tag)) {
                    afterTagChanged()
                    toast(getString(R.string.nobody_tag_added, tag))
                } else {
                    toast(getString(R.string.nobody_tag_too_many))
                }
            }
            return
        }
        val labels = all.map { tag -> if (current.contains(tag)) "✓ " + tag else tag }.toTypedArray()
        val checked = BooleanArray(all.size) { current.contains(all[it]) }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_tag_pick)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val tag = all[which]
                if (isChecked) {
                    if (!core.add(key, tag)) {
                        toast(getString(R.string.nobody_tag_full, core.MAX_TAGS_PER_NODE))
                    }
                } else {
                    core.remove(key, tag)
                }
                afterTagChanged()
            }
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.nobody_tag_new) { _, _ ->
                inputNewTag { tag ->
                    if (tag == null) return@inputNewTag
                    if (core.add(key, tag)) {
                        afterTagChanged()
                        toast(getString(R.string.nobody_tag_added, tag))
                    } else {
                        toast(getString(R.string.nobody_tag_too_many))
                    }
                }
            }
            .setNegativeButton(R.string.nobody_tag_manage) { _, _ -> showTagManage() }
            .show()
    }

    private fun inputNewTag(onDone: (String?) -> Unit) {
        val core = io.nekohasekai.sagernet.nobody.core.NbTags
        NbDialogs.input(
            this,
            getString(R.string.nobody_tag_new),
            getString(R.string.nobody_tag_new_hint, core.MAX_TAG_LENGTH),
            core.MAX_TAG_LENGTH,
            "",
        ) { raw ->
            onDone(if (raw == null) null else core.sanitize(raw))
        }
    }

    private fun showTagManage() {
        val core = io.nekohasekai.sagernet.nobody.core.NbTags
        val all = core.all()
        if (all.isEmpty()) {
            toast(getString(R.string.nobody_tag_none))
            return
        }
        val labels = all.map { it + "  (" + core.countOf(it) + ")" }.toTypedArray()
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_tag_manage)
            .setItems(labels) { _, which ->
                val tag = all[which]
                val affected = core.countOf(tag)
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(tag)
                    .setItems(
                        arrayOf(
                            getString(R.string.nobody_tag_rename),
                            getString(R.string.nobody_tag_delete_action),
                        )
                    ) { _, action ->
                        if (action == 0) {
                            inputNewTag { next ->
                                if (next == null) return@inputNewTag
                                val touched = core.renameTag(tag, next)
                                if (NbPrefs.tagFilter == tag) NbPrefs.tagFilter = next
                                afterTagChanged()
                                toast(getString(R.string.nobody_tag_renamed, tag, next, touched))
                            }
                        } else {
                            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                                .setTitle(tag)
                                .setMessage(getString(R.string.nobody_tag_delete_confirm, tag, affected))
                                .setPositiveButton(R.string.nobody_tag_delete_action) { _, _ ->
                                    val touched = core.deleteTag(tag)
                                    if (NbPrefs.tagFilter == tag) NbPrefs.tagFilter = ""
                                    afterTagChanged()
                                    toast(getString(R.string.nobody_tag_deleted, touched))
                                }
                                .setNegativeButton(android.R.string.cancel, null)
                                .show()
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun afterTagChanged() {
        adapter.notifyTagsChanged()
        updateHint()
    }

    private fun chooseTagFilter() {
        val core = io.nekohasekai.sagernet.nobody.core.NbTags
        val all = core.all()
        if (all.isEmpty()) {
            toast(getString(R.string.nobody_tag_none))
            return
        }
        val labels = ArrayList<String>(all.size + 1)
        labels.add(getString(R.string.nobody_tag_all))
        labels.addAll(all.map { it + "  (" + core.countOf(it) + ")" })
        val currentIndex = if (NbPrefs.tagFilter.isBlank()) 0 else all.indexOf(NbPrefs.tagFilter) + 1
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_tag_filter)
            .setSingleChoiceItems(labels.toTypedArray(), currentIndex.coerceAtLeast(0)) { dialog, which ->
                dialog.dismiss()
                NbPrefs.tagFilter = if (which == 0) "" else all[which - 1]
                updateHint()
                refreshList()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun batchTag() {
        if (checkedItems.isEmpty()) {
            toast(getString(R.string.nobody_selection_empty))
            return
        }
        val targets = checkedItems.values.toList()
        val core = io.nekohasekai.sagernet.nobody.core.NbTags
        val all = core.all()
        if (all.isEmpty()) {
            inputNewTag { tag ->
                if (tag == null) return@inputNewTag
                var count = 0
                for (entity in targets) {
                    val key = keyOf(entity) ?: continue
                    if (core.add(key, tag)) count++
                }
                afterTagChanged()
                toast(getString(R.string.nobody_tag_batch_done, count, tag))
            }
            return
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.nobody_batch_tag)
            .setItems(all.toTypedArray()) { _, which ->
                val tag = all[which]
                var count = 0
                for (entity in targets) {
                    val key = keyOf(entity) ?: continue
                    if (core.add(key, tag)) count++
                }
                afterTagChanged()
                toast(getString(R.string.nobody_tag_batch_done, count, tag))
            }
            .setNeutralButton(R.string.nobody_tag_new) { _, _ ->
                inputNewTag { tag ->
                    if (tag == null) return@inputNewTag
                    var count = 0
                    for (entity in targets) {
                        val key = keyOf(entity) ?: continue
                        if (core.add(key, tag)) count++
                    }
                    afterTagChanged()
                    toast(getString(R.string.nobody_tag_batch_done, count, tag))
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun healthLine(entity: ProxyEntity): String {
        val key = try {
            NbParser.key(entity.requireBean())
        } catch (t: Throwable) {
            null
        } ?: return getString(R.string.nobody_health_none)
        val h = io.nekohasekai.sagernet.nobody.core.NbHealthStore.health(key)
        val total = h.ok + h.fail
        if (total <= 0) return getString(R.string.nobody_health_none)
        val ratio = h.ok * 100 / total
        return getString(R.string.nobody_health_line, ratio, h.ok, h.fail)
    }

    private fun connectAndVerify(entity: ProxyEntity) {
        adapter.setSelected(entity.id)
        binding.toolbar.subtitle = entity.displayName()
        toast(getString(R.string.nobody_verify_started, entity.displayName()))
        lifecycleScope.launch {
            NobodySubscriptions.switchAndConnect(entity)
            delay(8_000L)
            val core = io.nekohasekai.sagernet.nobody.core.NbEgress
            val result = runCatching { core.check() }.getOrElse {
                io.nekohasekai.sagernet.nobody.core.NbEgress.Result(false, 0L, "", it.javaClass.simpleName)
            }
            val text = core.describe(result)
            io.nekohasekai.sagernet.nobody.core.NbEventLog.record(entity.displayName() + " · " + text)
            if (!canShowDialog()) return@launch
            showSafe(
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this@ServerListActivity)
                    .setTitle(R.string.nobody_verify_title)
                    .setMessage(entity.displayName() + "\n\n" + text)
                    .setPositiveButton(R.string.nobody_verify_done, null)
                    .setNeutralButton(R.string.nobody_verify_retest) { _, _ -> retestEgress() }
                    .setNegativeButton(android.R.string.cancel, null)
            )
        }
    }

    private fun retestEgress() {
        lifecycleScope.launch {
            val core = io.nekohasekai.sagernet.nobody.core.NbEgress
            val result = runCatching { core.check() }.getOrElse {
                io.nekohasekai.sagernet.nobody.core.NbEgress.Result(false, 0L, "", it.javaClass.simpleName)
            }
            val text = core.describe(result)
            io.nekohasekai.sagernet.nobody.core.NbEventLog.record(text)
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this@ServerListActivity)
                .setTitle(R.string.nobody_verify_retest)
                .setMessage(text)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    private fun deleteNode(entity: ProxyEntity) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setMessage(getString(R.string.nobody_node_delete_confirm, entity.displayName()))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) { NbPool.delete(entity) }
                    if (ok) {
                        if (NbFavs.isFavorite(entity)) NbFavs.toggle(entity)
                        toast(getString(R.string.nobody_node_delete_done, entity.displayName()))
                        refreshList()
                    } else {
                        toast(getString(R.string.nobody_node_delete_failed))
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun renderStats(stats: PoolStats) {
        val text = NobodySubscriptions.statsLine(stats)
        binding.toolbar.subtitle = if (stats.currentName != null && stats.currentPing > 0) {
            text + " · " + stats.currentPing + "ms"
        } else {
            text
        }
    }

    private fun chooseTest() {
        val options = arrayOf(
            getString(R.string.nobody_quick_test),
            getString(R.string.nobody_deep_test),
        )
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.nobody_test_choose)
            .setItems(options) { _, which -> runPingTest(which == 1) }
            .show()
    }

    private fun toggleFavorite(entity: ProxyEntity) {
        val added = NbFavs.toggle(entity)
        val message = if (added) {
            getString(R.string.nobody_fav_added, entity.displayName())
        } else {
            getString(R.string.nobody_fav_removed)
        }
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
        refreshList()
    }

    private fun onServerClicked(entity: ProxyEntity) {
        adapter.setSelected(entity.id)
        binding.toolbar.subtitle = entity.displayName()
        lifecycleScope.launch {
            NobodySubscriptions.switchAndConnect(entity)
            finish()
        }
    }

    private fun runPingTest(deep: Boolean, targets: List<ProxyEntity>? = null) {
        if (DataStore.runningTest) return
        DataStore.runningTest = true
        binding.btnTestAll.isEnabled = false
        binding.btnTestAll.text = getString(R.string.nobody_testing)
        testAnim?.start()
        testJob = lifecycleScope.launch {
            try {
                val all = withContext(Dispatchers.IO) { NobodySubscriptions.allServersSorted() }
                val list = when {
                    targets != null -> targets
                    deep -> all
                    else -> all.take(NbConfig.QUICK_PLAN)
                }
                withContext(Dispatchers.IO) {
                    NobodySubscriptions.testUrlBatch(list)
                }
            } catch (e: Throwable) {
                toast(getString(R.string.nobody_action_failed, e.message ?: e.javaClass.simpleName))
            } finally {
                testAnim?.cancel()
                binding.btnTestAll.alpha = 1f
                binding.btnTestAll.text = getString(R.string.nobody_test_speed)
                binding.btnTestAll.isEnabled = true
                DataStore.runningTest = false
                refreshList()
            }
        }
    }
}
