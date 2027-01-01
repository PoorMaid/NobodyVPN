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
import io.nekohasekai.sagernet.nobody.list.NodeMenuSpec
import io.nekohasekai.sagernet.nobody.list.NodeQuery
import io.nekohasekai.sagernet.nobody.list.NodeTexts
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
import io.nekohasekai.sagernet.nobody.core.NbErr

class ServersFragment : androidx.fragment.app.Fragment() {

    private var _binding: ActivityNobodyServerListBinding? = null

    private val binding: ActivityNobodyServerListBinding
        get() = _binding ?: throw IllegalStateException("ServersFragment view is gone")

    private val ctx: android.content.Context
        get() = requireContext()

    private val act: androidx.fragment.app.FragmentActivity
        get() = requireActivity()

    override fun onCreateView(
        inflater: android.view.LayoutInflater,
        container: android.view.ViewGroup?,
        savedInstanceState: Bundle?,
    ): android.view.View {
        _binding = ActivityNobodyServerListBinding.inflate(inflater, container, false)
        return binding.root
    }

    private var pendingExport = false

    private val createBackup = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val text = io.nekohasekai.sagernet.nobody.core.NbBackup.exportJson()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    requireContext().contentResolver.openOutputStream(uri)?.use { out ->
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
                    requireContext().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                toast(getString(R.string.nobody_backup_import_failed))
                return@launch
            }
            confirmImport(text)
        }
    }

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
    private var viewMode: Int = 0
    private var resultTier: Int = -1

    var onSwitchToConnect: (() -> Unit)? = null

    override fun onViewCreated(view: android.view.View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        io.nekohasekai.sagernet.nobody.NbGlass.apply(binding.root)
        NbInsets.apply(binding.root, top = true, bottom = false)

        viewMode = NbPrefs.nodeViewMode
        adapter = ServerListAdapter({ entity ->
            onServerClicked(entity)
        }, { entity ->
            showNodeMenu(entity)
        }, { entity ->
            toggleChecked(entity)
        }, { tier ->
            onGroupPicked(tier)
        })
        binding.recycler.layoutManager = LinearLayoutManager(ctx)
        binding.recycler.adapter = adapter

        binding.toolbar.navigationIcon = null
        binding.btnView.setOnClickListener { showViewPicker() }
        renderViewLabel()
        binding.btnTestAll.setOnClickListener { chooseTest() }
        binding.btnTestAll.setOnLongClickListener {
            if (DataStore.runningTest) {
                stopTesting()
                true
            } else {
                false
            }
        }
        binding.btnSources.setOnClickListener {
            startActivity(Intent(ctx, SourceManagerActivity::class.java))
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
        binding.toolbar.setOnMenuItemClickListener { item -> handleMenuId(item.itemId) }
        binding.btnMenu.setOnClickListener { openMenuSheet() }
        hideOverflow()

        binding.batchFav.setOnClickListener { batchFavorite() }
        binding.batchTest.setOnClickListener { batchTest() }
        binding.batchTag.setOnClickListener { batchTag() }
        binding.batchDelete.setOnClickListener { batchDelete() }

        binding.swipeRefresh.setOnRefreshListener {
            binding.swipeRefresh.isRefreshing = false
            NobodySubscriptions.fullRefresh(force = false)
            refreshList()
        }

        NobodySubscriptions.addListener(listener)

        refreshList()
    }

    override fun onDestroyView() {
        testJob?.cancel()
        refreshJob?.cancel()
        debounceJob?.cancel()
        runCatching { NobodySubscriptions.removeListener(listener) }
        _binding = null
        super.onDestroyView()
    }

    fun handleBack(): Boolean {
        if (selectionMode) {
            exitSelection()
            return true
        }
        return false
    }

    private fun ui(block: () -> Unit) {
        val root = _binding?.root ?: return
        root.post { if (_binding != null) runCatching { block() } }
    }

    private val listener = object : NobodySubscriptions.Listener {
        override fun onList() {
            ui { refreshDebounced() }
        }

        override fun onStatus(text: String) {
            ui { binding.toolbar.subtitle = text }
        }

        override fun onStats(stats: PoolStats) {
            ui { renderStats(stats) }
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
        binding.btnMenu.visibility = android.view.View.VISIBLE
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
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setMessage(getString(R.string.nobody_batch_delete_confirm, targets.size))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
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
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nobody_proto_filter)
            .setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, which ->
                protoFilter = if (which == 0) -1 else types[which - 1]
                dialog.dismiss()
                refreshList()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun protocolName(type: Int): String = NodeTexts.protocolName(type)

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

    private fun hideOverflow() {
        val menu = binding.toolbar.menu
        for (index in 0 until menu.size()) {
            menu.getItem(index).isVisible = false
        }
    }

    private fun handleMenuId(id: Int): Boolean = when (id) {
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
                    viewLifecycleOwner.lifecycleScope.launch {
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
                    NbSceneSheet.show(act) {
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
                    clearAllFilters()
                    true
                }
                R.id.menu_ping_filter -> {
                    choosePingFilter()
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
                    NbNotice.show(act)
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

    private fun openMenuSheet() {
        val menu = binding.toolbar.menu
        val actions = ArrayList<NbSheet.Action>(menu.size() + 4)
        val common = getString(R.string.nobody_menu_group_common)
        fun walk(source: android.view.Menu, section: String) {
            for (index in 0 until source.size()) {
                val item = source.getItem(index)
                val sub = item.subMenu
                if (sub != null) {
                    walk(sub, item.title?.toString() ?: section)
                } else {
                    if (item.itemId == R.id.menu_select_all ||
                        item.itemId == R.id.menu_select_invert ||
                        item.itemId == R.id.menu_select_clear
                    ) {
                        continue
                    }
                    val title = item.title?.toString() ?: continue
                    actions.add(
                        NbSheet.Action(
                            label = title,
                            icon = menuIcon(item.itemId),
                            section = section,
                            badge = menuBadge(item.itemId),
                        ) { handleMenuId(item.itemId) },
                    )
                }
            }
        }
        walk(menu, common)
        if (selectionMode) {
            actions.add(
                NbSheet.Action(
                    label = getString(R.string.nobody_select_all),
                    icon = R.drawable.ic_baseline_grid_3x3_24,
                    section = getString(R.string.nobody_multi_select),
                ) { handleMenuId(R.id.menu_select_all) },
            )
            actions.add(
                NbSheet.Action(
                    label = getString(R.string.nobody_select_invert),
                    icon = R.drawable.ic_baseline_compare_arrows_24,
                    section = getString(R.string.nobody_multi_select),
                ) { handleMenuId(R.id.menu_select_invert) },
            )
            actions.add(
                NbSheet.Action(
                    label = getString(R.string.nobody_select_clear),
                    icon = R.drawable.ic_baseline_low_priority_24,
                    section = getString(R.string.nobody_multi_select),
                ) { handleMenuId(R.id.menu_select_clear) },
            )
        }
        val all = lastAll
        val alive = all.count { it.status != NobodySubscriptions.STATUS_DEAD }
        NbSheet.showMenu(
            act,
            getString(R.string.nobody_menu_sheet_title),
            getString(R.string.nobody_menu_sheet_sub, all.size, alive),
            actions,
            searchable = true,
            headerIcon = R.drawable.ic_baseline_more_vert_24,
        )
    }

    private fun menuBadge(id: Int): String? {
        val on = getString(R.string.nobody_on)
        val off = getString(R.string.nobody_off)
        return when (id) {
            R.id.menu_auto_heal -> if (NbPrefs.autoHeal) on else off
            R.id.menu_auto_improve -> if (NbPrefs.autoImprove) on else off
            R.id.menu_auto_connect -> if (NbPrefs.autoConnect) on else off
            R.id.menu_sort_ping, R.id.menu_sort_name, R.id.menu_sort_fav, R.id.menu_sort_stable ->
                if (sortId() == id) getString(R.string.nobody_route_current_tag) else null
            R.id.menu_ping_filter -> NodeMenuSpec.pingLabel(ctx, NbPrefs.maxPingFilter)
            else -> null
        }
    }

    private fun sortId(): Int = when (NbPrefs.sortMode) {
        NbPrefs.SORT_NAME -> R.id.menu_sort_name
        NbPrefs.SORT_FAV -> R.id.menu_sort_fav
        NbPrefs.SORT_STABLE -> R.id.menu_sort_stable
        else -> R.id.menu_sort_ping
    }

    private fun menuIcon(id: Int): Int = when (id) {
        R.id.menu_auto_heal -> R.drawable.nobody_ic_sync
        R.id.menu_auto_improve -> R.drawable.ic_baseline_timelapse_24
        R.id.menu_auto_connect -> R.drawable.nobody_ic_power
        R.id.menu_sort_ping -> R.drawable.ic_baseline_speed_24
        R.id.menu_sort_name -> R.drawable.ic_baseline_format_align_left_24
        R.id.menu_sort_fav -> R.drawable.ic_nobody_star
        R.id.menu_sort_stable -> R.drawable.ic_baseline_multiline_chart_24
        R.id.menu_multi_select -> R.drawable.ic_baseline_layers_24
        R.id.menu_scene_config -> R.drawable.ic_baseline_rule_folder_24
        R.id.menu_proto_filter -> R.drawable.ic_baseline_http_24
        R.id.menu_region_filter -> R.drawable.ic_baseline_location_on_24
        R.id.menu_source_filter -> R.drawable.ic_baseline_stream_24
        R.id.menu_backfill_owner -> R.drawable.ic_baseline_import_contacts_24
        R.id.menu_tag_filter -> R.drawable.ic_nobody_label
        R.id.menu_ping_filter -> R.drawable.ic_baseline_shutter_speed_24
        R.id.menu_filter_clear -> R.drawable.ic_baseline_sanitizer_24
        R.id.menu_clean_egress -> R.drawable.ic_baseline_center_focus_weak_24
        R.id.menu_clean_dead -> R.drawable.ic_nobody_delete
        R.id.menu_copy_fav -> R.drawable.ic_nobody_copy
        R.id.menu_probe_settings -> R.drawable.ic_baseline_speed_24
        R.id.menu_egress_settings -> R.drawable.ic_baseline_nat_24
        R.id.menu_dns_settings -> R.drawable.ic_baseline_domain_24
        R.id.menu_backup -> R.drawable.ic_baseline_save_24
        R.id.menu_checkup -> R.drawable.ic_nobody_verified
        R.id.menu_diag -> R.drawable.ic_baseline_multiline_chart_24
        R.id.menu_events -> R.drawable.ic_baseline_view_list_24
        R.id.menu_notice -> R.drawable.ic_nobody_notice
        R.id.menu_export_diag -> R.drawable.ic_baseline_download_24
        else -> R.drawable.ic_baseline_more_vert_24
    }

    private fun showBackupDialog() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nobody_backup_import)
            .setMessage(preview.ifBlank { getString(R.string.nobody_backup_invalid) })
            .setPositiveButton(R.string.nobody_backup_confirm) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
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
        val container = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val density = resources.displayMetrics.density
        fun row(label: String, value: () -> String, onClick: () -> Unit): android.widget.LinearLayout {
            return android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding((density * 20).toInt(), (density * 16).toInt(), (density * 20).toInt(), (density * 16).toInt())
                setBackgroundResource(android.R.drawable.list_selector_background)
                addView(android.widget.TextView(ctx).apply {
                    text = label
                    textSize = 16f
                })
                addView(android.widget.TextView(ctx).apply {
                    text = value()
                    textSize = 13f
                    gravity = android.view.Gravity.END
                    layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                setOnClickListener { onClick() }
            }
        }
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nobody_probe_settings)
            .setView(android.widget.ScrollView(ctx).apply { addView(container) })
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        container.addView(row(
            getString(R.string.nobody_probe_timeout),
            { getString(R.string.nobody_probe_timeout_value, NbPrefs.probeTimeoutMs / 1000) },
        ) {
            val options = intArrayOf(3000, 5000, 8000, 12000, 20000)
            val labels = options.map { getString(R.string.nobody_probe_timeout_value, it / 1000) }.toTypedArray()
            val index = options.indexOf(NbPrefs.probeTimeoutMs).coerceAtLeast(0)
            com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
            com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
            com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
        EgressSheet.show(act)
    }

    private fun showDnsSettings() {
        val container = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val density = resources.displayMetrics.density
        fun row(label: String, value: () -> String, onClick: () -> Unit): android.widget.LinearLayout {
            return android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding((density * 20).toInt(), (density * 12).toInt(), (density * 20).toInt(), (density * 12).toInt())
                setBackgroundResource(android.R.drawable.list_selector_background)
                addView(android.widget.TextView(ctx).apply {
                    text = label
                    textSize = 15f
                })
                addView(android.widget.TextView(ctx).apply {
                    text = value()
                    textSize = 12f
                    setTextColor(NbPalette.accentSoft(ctx))
                })
                setOnClickListener { onClick() }
            }
        }
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nobody_dns_settings)
            .setView(android.widget.ScrollView(ctx).apply { addView(container) })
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
        container.addView(android.widget.TextView(ctx).apply {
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
        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(if (remote) R.string.nobody_dns_remote else R.string.nobody_dns_direct)
            .setSingleChoiceItems(presets, index) { d, which ->
                d.dismiss()
                if (remote) DataStore.remoteDns = presets[which] else DataStore.directDns = presets[which]
                parent.dismiss()
                showDnsSettings()
            }
            .setNegativeButton(android.R.string.cancel, null)
        builder.setNeutralButton(R.string.nobody_dns_custom) { _, _ ->
                val input = android.widget.EditText(ctx).apply {
                    setText(current)
                    setSingleLine(true)
                }
            com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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

    private fun canShowDialog(): Boolean = NbUi.alive(act)

    private fun showSafe(builder: com.google.android.material.dialog.MaterialAlertDialogBuilder): android.app.Dialog? =
        NbUi.show(act, builder)

    private fun showCheckup() {
        viewLifecycleOwner.lifecycleScope.launch {
            val items = try {
                io.nekohasekai.sagernet.nobody.core.NbCheckup.run(ctx) +
                    io.nekohasekai.sagernet.nobody.core.NbCheckup.extras(ctx)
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
            val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                .setTitle(title)
                .setMessage(text)
                .setNeutralButton(R.string.nobody_copy_all) { _, _ -> copyText(text) }
                .setPositiveButton(android.R.string.ok, null)
            builder.setNegativeButton(R.string.nobody_checkup_online) { _, _ -> showOnlineCheckup() }
            showSafe(builder)
        }
    }

    private fun showOnlineCheckup() {
        viewLifecycleOwner.lifecycleScope.launch {
            val items = try {
                io.nekohasekai.sagernet.nobody.core.NbCheckup.online(ctx)
            } catch (e: Throwable) {
                emptyList()
            }
            if (items.isEmpty()) {
                toast(getString(R.string.nobody_checkup_failed))
                return@launch
            }
            val text = io.nekohasekai.sagernet.nobody.core.NbCheckup.render(items)
            val attention = io.nekohasekai.sagernet.nobody.core.NbCheckup.needsAttention(items)
            if (!canShowDialog()) return@launch
            showSafe(
                com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                    .setTitle(if (attention == 0) getString(R.string.nobody_checkup_online_ok) else getString(R.string.nobody_checkup_online_bad, attention))
                    .setMessage(text)
                    .setNeutralButton(R.string.nobody_copy_all) { _, _ -> copyText(text) }
                    .setPositiveButton(android.R.string.ok, null)
            )
        }
    }

    private fun syncAllNow() {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            runCatching { NobodySubscriptions.fullRefresh(force = true) }
            withContext(Dispatchers.Main) {
                toast(getString(R.string.nobody_checkup_sync_started))
                refreshList()
            }
        }
    }

    private fun showDiagnostics() {
        viewLifecycleOwner.lifecycleScope.launch {
            val report = try {
                NbDiag.report()
            } catch (e: Throwable) {
                getString(R.string.nobody_diag_failed)
            }
            if (!canShowDialog()) return@launch
            showSafe(
                com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                    .setTitle(R.string.nobody_diag)
                    .setMessage(report)
                    .setNeutralButton(R.string.nobody_copy_all) { _, _ -> copyText(report) }
                    .setPositiveButton(android.R.string.ok, null)
            )
        }
    }

    private fun exportDiagnostics() {
        viewLifecycleOwner.lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    buildString {
                        append(NbDiag.report())
                        append("\n\n【事件记录】\n")
                        val events = io.nekohasekai.sagernet.nobody.core.NbEventLog.recent(40)
                        append(if (events.isEmpty()) "无" else events.joinToString("\n"))
                        append("\n\n【最近崩溃】\n")
                        val crash = try {
                            val dir = ctx.applicationContext.getExternalFilesDir(null) ?: ctx.cacheDir
                            val file = java.io.File(dir, "nobody_crash.log")
                            if (file.exists()) file.readText().takeLast(4000) else "无"
                        } catch (e: Throwable) {
                            "读取失败：" + NbErr.text(e)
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
        showSafe(
            com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.nobody_events)
                .setMessage(text)
                .setNeutralButton(R.string.nobody_events_clear) { _, _ ->
                    io.nekohasekai.sagernet.nobody.core.NbEventLog.clear()
                    toast(getString(R.string.nobody_events_cleared))
                }
                .setPositiveButton(android.R.string.ok, null)
        )
    }

    private fun copyFavorites() {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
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
            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("nobody", text))
        } catch (e: Throwable) {
            toast(NbErr.text(e))
        }
    }

    private fun toast(message: String) {
        NbUi.toast(ctx, message)
    }

    private fun cleanDead() {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val removed = NbPool.dropDead()
            NobodySubscriptions.dedupAll()
            withContext(Dispatchers.Main) {
                val message = if (removed > 0) {
                    getString(R.string.nobody_clean_dead_done, removed)
                } else {
                    getString(R.string.nobody_clean_dead_none)
                }
                toast(message)
                refreshList()
            }
        }
    }

    private fun refreshDebounced() {
        debounceJob?.cancel()
        debounceJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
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
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
            parts.add(NodeTexts.sourceLabel(ctx, NbPrefs.sourceFilter))
        }
        if (NbPrefs.tagFilter.isNotBlank()) {
            parts.add("#" + NbPrefs.tagFilter)
        }
        if (protoFilter >= 0) {
            parts.add(io.nekohasekai.sagernet.fmt.TypeMap.reversed[protoFilter] ?: "协议")
        }
        if (NbPrefs.maxPingFilter > 0) {
            parts.add(NodeMenuSpec.pingLabel(ctx, NbPrefs.maxPingFilter))
        }
        if (NbPrefs.lockedId != 0L) {
            val name = lastAll.firstOrNull { it.id == NbPrefs.lockedId }?.displayName()
            if (name != null) parts.add("🔒 " + name)
        }
        binding.toolbar.subtitle = if (parts.isEmpty()) "" else parts.joinToString(" · ")
    }

    private fun refreshList() {
        refreshJob?.cancel()
        refreshJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val all = NobodySubscriptions.allServersSorted()
            lastAll = all
            val criteria = currentFilter()
            val filtered = NodeQuery.apply(all, criteria)
            val sorted = NodeQuery.sort(filtered, NbPrefs.sortMode)
            val tiered = if (viewMode == ServerListAdapter.MODE_RESULT && resultTier >= 0) {
                sorted.filter { tierOfNode(it) == resultTier }
            } else {
                sorted
            }
            val reason = NodeQuery.emptyReason(all.size, tiered.size, criteria)
            val selected = DataStore.selectedProxy
            val stats = NobodySubscriptions.stats()
            lastFiltered = tiered
            withContext(Dispatchers.Main) {
                if (!isActive) return@withContext
                adapter.submit(tiered, selected, viewMode)
                showEmpty(reason)
                renderStats(stats)
            }
        }
    }

    private fun tierOfNode(entity: ProxyEntity): Int {
        if (entity.status == NobodySubscriptions.STATUS_DEAD) return ServerListAdapter.TIER_DEAD
        if (entity.status != NobodySubscriptions.STATUS_AVAILABLE || entity.ping <= 0) return ServerListAdapter.TIER_UNTESTED
        return when {
            entity.ping <= 100 -> ServerListAdapter.TIER_INSTANT
            entity.ping <= 300 -> ServerListAdapter.TIER_FAST
            entity.ping <= 800 -> ServerListAdapter.TIER_OK
            else -> ServerListAdapter.TIER_SLOW
        }
    }

    private fun renderViewLabel() {
        runCatching {
            binding.btnView.setText(
                when (viewMode) {
                    ServerListAdapter.MODE_COMPACT -> R.string.nobody_view_compact
                    ServerListAdapter.MODE_RESULT -> R.string.nobody_view_result
                    else -> R.string.nobody_view_card
                }
            )
        }
    }

    private fun showViewPicker() {
        val actions = listOf(
            NbSheet.Action(
                getString(R.string.nobody_view_card),
                icon = R.drawable.ic_baseline_grid_3x3_24,
                detail = getString(R.string.nobody_view_card_detail),
                checked = viewMode == ServerListAdapter.MODE_CARD,
            ) { applyViewMode(ServerListAdapter.MODE_CARD) },
            NbSheet.Action(
                getString(R.string.nobody_view_compact),
                icon = R.drawable.ic_baseline_view_list_24,
                detail = getString(R.string.nobody_view_compact_detail),
                checked = viewMode == ServerListAdapter.MODE_COMPACT,
            ) { applyViewMode(ServerListAdapter.MODE_COMPACT) },
            NbSheet.Action(
                getString(R.string.nobody_view_result),
                icon = R.drawable.ic_baseline_shutter_speed_24,
                detail = getString(R.string.nobody_view_result_detail),
                checked = viewMode == ServerListAdapter.MODE_RESULT,
            ) { applyViewMode(ServerListAdapter.MODE_RESULT) },
        )
        NbSheet.showMenu(
            act,
            getString(R.string.nobody_view_title),
            getString(R.string.nobody_view_sub),
            actions,
            headerIcon = R.drawable.ic_baseline_view_list_24,
        )
    }

    private fun applyViewMode(mode: Int) {
        if (viewMode == mode && resultTier < 0) return
        viewMode = mode
        resultTier = -1
        NbPrefs.nodeViewMode = mode
        renderViewLabel()
        refreshList()
        if (mode == ServerListAdapter.MODE_RESULT) toast("按延迟分档，点分档标题可以只看这一档")
    }

    private fun onGroupPicked(tier: Int) {
        if (viewMode != ServerListAdapter.MODE_RESULT) {
            viewMode = ServerListAdapter.MODE_RESULT
            NbPrefs.nodeViewMode = viewMode
            renderViewLabel()
        }
        resultTier = if (resultTier == tier) -1 else tier
        refreshList()
        toast(if (resultTier >= 0) "只看这一档，再点一次取消" else "已显示全部分档")
    }

    private fun currentFilter(): NodeQuery.Filter = NodeQuery.Filter(
        proto = protoFilter,
        region = NbPrefs.regionFilter,
        source = NbPrefs.sourceFilter,
        tag = NbPrefs.tagFilter,
        query = query,
        mode = filter,
        maxPing = NbPrefs.maxPingFilter,
    )

    private fun showEmpty(reason: NodeQuery.EmptyReason) {
        val view = binding.emptyView
        if (reason == NodeQuery.EmptyReason.NONE) {
            view.visibility = android.view.View.GONE
            return
        }
        view.visibility = android.view.View.VISIBLE
        if (reason == NodeQuery.EmptyReason.NO_NODES) {
            view.text = getString(R.string.nobody_empty_no_nodes) + "\n\n" + getString(R.string.nobody_empty_action_sources)
            view.setOnClickListener {
                startActivity(Intent(ctx, SourceManagerActivity::class.java))
            }
        } else {
            view.text = getString(R.string.nobody_empty_no_match) + "\n\n" + getString(R.string.nobody_empty_action_clear)
            view.setOnClickListener { clearAllFilters() }
        }
    }

    private fun clearAllFilters() {
        NbPrefs.regionFilter = ""
        NbPrefs.sourceFilter = ""
        NbPrefs.tagFilter = ""
        NbPrefs.maxPingFilter = 0
        protoFilter = -1
        query = ""
        filter = NbPrefs.FILTER_ALL
        NbPrefs.listFilter = NbPrefs.FILTER_ALL
        binding.searchBox.setText("")
        binding.filterGroup.check(R.id.chip_all)
        updateHint()
        refreshList()
        toast(getString(R.string.nobody_filter_cleared))
    }

    private fun choosePingFilter() {
        val options = NodeMenuSpec.pingOptions()
        val labels = options.map { NodeMenuSpec.pingLabel(ctx, it) }.toTypedArray()
        val index = options.indexOf(NbPrefs.maxPingFilter).coerceAtLeast(0)
        showSafe(
            com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.nobody_ping_filter)
                .setSingleChoiceItems(labels, index) { dialog, which ->
                    dialog.dismiss()
                    NbPrefs.maxPingFilter = options[which]
                    updateHint()
                    refreshList()
                }
                .setNegativeButton(android.R.string.cancel, null)
        )
    }

    private fun chooseSourceFilter() {
        val source = lastAll
        if (source.isEmpty()) {
            toast(getString(R.string.nobody_region_empty))
            return
        }
        val counts = HashMap<String, Int>()
        for (entity in source) {
            val id = NodeQuery.sourceOf(entity)
            if (id.isEmpty()) continue
            counts[id] = (counts[id] ?: 0) + 1
        }
        val ids = counts.keys.sortedByDescending { counts[it] }
        val labels = ArrayList<String>()
        labels.add(getString(R.string.nobody_filter_source_all))
        for (id in ids) {
            labels.add(NodeTexts.sourceLabel(ctx, id) + "  (" + (counts[id] ?: 0) + ")")
        }
        val currentIndex = if (NbPrefs.sourceFilter.isBlank()) 0 else ids.indexOf(NbPrefs.sourceFilter) + 1
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
        val items = NodeMenuSpec.build(ctx, entity, NbFavs.isFavorite(entity))
        NbSheet.showMenu(
            act,
            entity.displayName(),
            NodeTexts.menuSubtitle(ctx, entity),
            items.map { item ->
                NbSheet.Action(item.label, item.icon, item.danger) { performNodeCmd(item.cmd, entity) }
            },
        )
    }

    private fun performNodeCmd(cmd: NodeMenuSpec.Cmd, entity: ProxyEntity) {
        when (cmd) {
            NodeMenuSpec.Cmd.DETAIL -> showNodeDetail(entity)
            NodeMenuSpec.Cmd.PROBE -> probeNode(entity)
            NodeMenuSpec.Cmd.CONNECT -> onServerClicked(entity)
            NodeMenuSpec.Cmd.VERIFY -> connectAndVerify(entity)
            NodeMenuSpec.Cmd.TAG -> showTagPicker(entity)
            NodeMenuSpec.Cmd.FAVORITE -> toggleFavorite(entity)
            NodeMenuSpec.Cmd.LOCK -> toggleLock(entity)
            NodeMenuSpec.Cmd.COPY -> {
                copyText(entity.displayAddress())
                toast(getString(R.string.nobody_node_copied))
            }
            NodeMenuSpec.Cmd.DELETE -> deleteNode(entity)
        }
    }

    private fun probeNode(entity: ProxyEntity) {
        val modes = listOf(
            Triple(
                io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.TCPING,
                R.string.nobody_test_way_tcping,
                R.string.nobody_test_way_tcping_detail,
            ),
            Triple(
                io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.URL,
                R.string.nobody_test_way_url,
                R.string.nobody_test_way_url_detail,
            ),
            Triple(
                io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.GOOGLE,
                R.string.nobody_test_way_google,
                R.string.nobody_test_way_google_detail,
            ),
        )
        val actions = modes.map { item ->
            NbSheet.Action(
                getString(item.second),
                icon = when (item.first) {
                    io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.TCPING -> R.drawable.ic_baseline_multiple_stop_24
                    io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.GOOGLE -> R.drawable.ic_baseline_domain_24
                    else -> R.drawable.ic_baseline_speed_24
                },
                detail = getString(item.third),
            ) { probeSingle(entity, item.first) }
        }
        NbSheet.showMenu(
            act,
            entity.displayName(),
            "只测这一个节点，选一种方式就行，不会再让你挑范围",
            actions,
            headerIcon = R.drawable.ic_baseline_speed_24,
        )
    }

    private fun probeSingle(entity: ProxyEntity, mode: io.nekohasekai.sagernet.nobody.core.NbProbe.Mode) {
        if (DataStore.runningTest) {
            toast("正在测速，等这一轮结束再单独测")
            return
        }
        DataStore.runningTest = true
        binding.btnTestAll.isEnabled = false
        binding.btnTestAll.text = getString(R.string.nobody_testing)
        testAnim?.start()
        toast(getString(R.string.nobody_probe_single_start, entity.displayName(), mode.label))
        testJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        io.nekohasekai.sagernet.nobody.core.NbParser.key(entity.requireBean())
                    }.getOrNull()?.let { io.nekohasekai.sagernet.nobody.core.NbHealthStore.clearDead(it) }
                    NobodySubscriptions.testUrlBatch(listOf(entity), mode)
                }
                val fresh = withContext(Dispatchers.IO) {
                    runCatching { io.nekohasekai.sagernet.nobody.core.NbPool.nodeById(entity.id) }.getOrNull()
                } ?: entity
                val state = when (fresh.status) {
                    NobodySubscriptions.STATUS_AVAILABLE ->
                        if (fresh.ping > 0) fresh.ping.toString() + " ms" else getString(R.string.nobody_ping_idle)
                    NobodySubscriptions.STATUS_DEAD -> getString(R.string.nobody_result_dead)
                    else -> getString(R.string.nobody_ping_idle)
                }
                toast(getString(R.string.nobody_probe_single_done, fresh.displayName(), mode.label + " · " + state))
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

    private fun toggleLock(entity: ProxyEntity) {
        if (NbPrefs.lockedId == entity.id) {
            NbPrefs.lockedId = 0L
            toast(getString(R.string.nobody_node_unlocked_toast))
        } else {
            NbPrefs.lockedId = entity.id
            toast(getString(R.string.nobody_node_locked_toast))
        }
        updateHint()
        refreshList()
    }

    private fun showNodeDetail(entity: ProxyEntity) {
        val text = NodeTexts.detailTitle(ctx, entity)
        val subtitle = NodeTexts.listSubtitle(ctx, entity)
        NbSheet.showDetail(
            act,
            entity.displayName(),
            subtitle,
            text.split("\n"),
            onCopy = {
                copyText(entity.displayName() + "\n" + text)
                toast(getString(R.string.nobody_node_copied))
            },
            onConnect = { onServerClicked(entity) },
        )
    }

    private fun keyOf(entity: ProxyEntity): String? = NodeQuery.keyOf(entity)

    private fun cleanEgressBad() {
        viewLifecycleOwner.lifecycleScope.launch {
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
            showSafe(
                com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                    .setTitle(R.string.nobody_clean_egress)
                    .setMessage(getString(R.string.nobody_clean_egress_confirm, targets.size))
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        viewLifecycleOwner.lifecycleScope.launch {
                            val removed = withContext(Dispatchers.IO) { NbPool.deleteAll(targets) }
                            toast(getString(R.string.nobody_clean_egress_done, removed))
                            refreshList()
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
            )
        }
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
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
            act,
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
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nobody_tag_manage)
            .setItems(labels) { _, which ->
                val tag = all[which]
                val affected = core.countOf(tag)
                com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
                            com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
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

    private fun connectAndVerify(entity: ProxyEntity) {
        stopTesting()
        io.nekohasekai.sagernet.nobody.core.NbPrefs.lockedId = entity.id
        adapter.setSelected(entity.id)
        binding.toolbar.subtitle = entity.displayName()
        toast(getString(R.string.nobody_verify_started, entity.displayName()))
        viewLifecycleOwner.lifecycleScope.launch {
            NobodySubscriptions.switchAndConnect(entity)
            val connected = awaitConnected(12_000L)
            if (!canShowDialog()) return@launch
            val core = io.nekohasekai.sagernet.nobody.core.NbEgress
            val result = runCatching { core.check() }.getOrElse {
                io.nekohasekai.sagernet.nobody.core.NbEgress.Result(false, 0L, "", it.javaClass.simpleName)
            }
            val text = core.describe(result)
            io.nekohasekai.sagernet.nobody.core.NbEventLog.record(entity.displayName() + " · " + text)
            if (!canShowDialog()) return@launch
            showSafe(
                com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                    .setTitle(R.string.nobody_verify_title)
                    .setMessage(
                        entity.displayName() + "\n\n" +
                            (if (connected) "" else getString(R.string.nobody_verify_not_connected) + "\n\n") + text
                    )
                    .setPositiveButton(R.string.nobody_verify_done, null)
                    .setNeutralButton(R.string.nobody_verify_retest) { _, _ -> retestEgress() }
                    .setNegativeButton(android.R.string.cancel, null)
            )
        }
    }

    private suspend fun awaitConnected(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (DataStore.serviceState.connected) return true
            if (!canShowDialog()) return false
            delay(300L)
        }
        return DataStore.serviceState.connected
    }

    private fun retestEgress() {
        viewLifecycleOwner.lifecycleScope.launch {
            val core = io.nekohasekai.sagernet.nobody.core.NbEgress
            val result = runCatching { core.check() }.getOrElse {
                io.nekohasekai.sagernet.nobody.core.NbEgress.Result(false, 0L, "", it.javaClass.simpleName)
            }
            val text = core.describe(result)
            io.nekohasekai.sagernet.nobody.core.NbEventLog.record(text)
            if (!canShowDialog()) return@launch
            showSafe(
                com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                    .setTitle(R.string.nobody_verify_retest)
                    .setMessage(text)
                    .setPositiveButton(android.R.string.ok, null)
            )
        }
    }

    private fun deleteNode(entity: ProxyEntity) {
        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setMessage(getString(R.string.nobody_node_delete_confirm, entity.displayName()))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) { NbPool.delete(entity) }
                    if (NbPrefs.lockedId == entity.id) NbPrefs.lockedId = 0L
                    if (ok) {
                        if (NbFavs.isFavorite(entity)) NbFavs.toggle(entity)
                        toast(getString(R.string.nobody_node_delete_done, entity.displayName()))
                        updateHint()
                        refreshList()
                    } else {
                        toast(getString(R.string.nobody_node_delete_failed))
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
        showSafe(builder)
    }

    private fun renderStats(stats: PoolStats) {
        val text = NobodySubscriptions.statsLine(stats)
        binding.toolbar.subtitle = if (stats.currentName != null && stats.currentPing > 0) {
            text + " · " + stats.currentPing + "ms"
        } else {
            text
        }
    }

    private enum class TestScope { DEAD, HEAD, ALL, ALIVE }

    private fun chooseTest() {
        val modes = listOf(
            Triple(
                io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.TCPING,
                R.string.nobody_test_way_tcping,
                R.string.nobody_test_way_tcping_detail,
            ),
            Triple(
                io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.URL,
                R.string.nobody_test_way_url,
                R.string.nobody_test_way_url_detail,
            ),
            Triple(
                io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.GOOGLE,
                R.string.nobody_test_way_google,
                R.string.nobody_test_way_google_detail,
            ),
        )
        val badges = arrayOf(
            R.string.nobody_test_way_badge_tcping,
            R.string.nobody_test_way_badge_url,
            R.string.nobody_test_way_badge_google,
        )
        val actions = modes.mapIndexed { index, item ->
            NbSheet.Action(
                label = getString(item.second),
                icon = when (item.first) {
                    io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.TCPING -> R.drawable.ic_baseline_multiple_stop_24
                    io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.GOOGLE -> R.drawable.ic_baseline_domain_24
                    else -> R.drawable.ic_baseline_speed_24
                },
                detail = getString(item.third),
                badge = getString(badges[index]),
            ) { chooseScope(item.first) }
        }
        NbSheet.showMenu(
            act,
            getString(R.string.nobody_test_way_title),
            getString(R.string.nobody_test_way_sub),
            actions,
            headerIcon = R.drawable.ic_baseline_speed_24,
        )
    }

    private fun chooseScope(mode: io.nekohasekai.sagernet.nobody.core.NbProbe.Mode) {
        viewLifecycleOwner.lifecycleScope.launch {
            val all = withContext(Dispatchers.IO) { NobodySubscriptions.allServersSorted() }
            val dead = all.count { it.status == NobodySubscriptions.STATUS_DEAD }
            val alive = all.size - dead
            val head = minOf(NbConfig.QUICK_PLAN, all.size)
            val sub = getString(R.string.nobody_test_scope_sub, mode.label, all.size) +
                if (mode == io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.GOOGLE) {
                    "\n" + getString(R.string.nobody_test_google_hint)
                } else {
                    ""
                }
            val actions = listOf(
                NbSheet.Action(
                    label = getString(R.string.nobody_test_scope_dead),
                    icon = R.drawable.ic_baseline_warning_24,
                    detail = if (dead > 0) null else getString(R.string.nobody_dead_test_none),
                    badge = getString(R.string.nobody_test_scope_count, dead),
                ) { runProbe(mode, TestScope.DEAD) },
                NbSheet.Action(
                    label = getString(R.string.nobody_test_scope_head),
                    icon = R.drawable.ic_baseline_fast_forward_24,
                    badge = getString(R.string.nobody_test_scope_count, head),
                ) { runProbe(mode, TestScope.HEAD) },
                NbSheet.Action(
                    label = getString(R.string.nobody_test_scope_all),
                    icon = R.drawable.ic_baseline_view_list_24,
                    badge = getString(R.string.nobody_test_scope_count, all.size),
                ) { runProbe(mode, TestScope.ALL) },
                NbSheet.Action(
                    label = getString(R.string.nobody_test_scope_alive),
                    icon = R.drawable.ic_nobody_verified,
                    badge = getString(R.string.nobody_test_scope_count, alive),
                ) { runProbe(mode, TestScope.ALIVE) },
            )
            if (!isAdded) return@launch
            NbSheet.showMenu(
                act,
                getString(R.string.nobody_test_scope_title),
                sub,
                actions,
                headerIcon = R.drawable.ic_baseline_grid_3x3_24,
            )
        }
    }

    private fun runProbe(mode: io.nekohasekai.sagernet.nobody.core.NbProbe.Mode, scope: TestScope) {
        if (DataStore.runningTest) return
        DataStore.runningTest = true
        binding.btnTestAll.isEnabled = false
        binding.btnTestAll.text = getString(R.string.nobody_testing)
        testAnim?.start()
        testJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val all = withContext(Dispatchers.IO) { NobodySubscriptions.allServersSorted() }
                val list = when (scope) {
                    TestScope.DEAD -> all.filter { it.status == NobodySubscriptions.STATUS_DEAD }
                    TestScope.ALIVE -> all.filter { it.status != NobodySubscriptions.STATUS_DEAD }
                    TestScope.HEAD -> all.take(NbConfig.QUICK_PLAN)
                    TestScope.ALL -> all
                }
                if (list.isEmpty()) {
                    toast(getString(R.string.nobody_test_scope_empty))
                    return@launch
                }
                if (scope == TestScope.DEAD) {
                    list.forEach { entity ->
                        runCatching {
                            io.nekohasekai.sagernet.nobody.core.NbParser.key(entity.requireBean())
                        }.getOrNull()?.let {
                            io.nekohasekai.sagernet.nobody.core.NbHealthStore.clearDead(it)
                        }
                    }
                }
                toast(getString(R.string.nobody_test_started, mode.label, list.size.toString() + " 个节点"))
                withContext(Dispatchers.IO) { NobodySubscriptions.testUrlBatch(list, mode) }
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

    private fun toggleFavorite(entity: ProxyEntity) {
        val added = NbFavs.toggle(entity)
        val message = if (added) {
            getString(R.string.nobody_fav_added, entity.displayName())
        } else {
            getString(R.string.nobody_fav_removed)
        }
        toast(message)
        refreshList()
    }

    private fun onServerClicked(entity: ProxyEntity) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastConnectTapAt < 500L) return
        lastConnectTapAt = now
        stopTesting()
        adapter.setSelected(entity.id)
        binding.toolbar.subtitle = getString(R.string.nobody_connect_started, entity.displayName())
        toast(getString(R.string.nobody_connect_started, entity.displayName()))
        onSwitchToConnect?.invoke()
        io.nekohasekai.sagernet.nobody.core.NbPrefs.lockedId = entity.id
        viewLifecycleOwner.lifecycleScope.launch {
            val error = runCatching { NobodySubscriptions.switchAndConnect(entity) }.exceptionOrNull()
            if (error != null) {
                toast(getString(R.string.nobody_action_failed, error.message ?: error.javaClass.simpleName))
            }
        }
    }

    private var lastConnectTapAt = 0L

    private fun stopTesting() {
        val wasTesting = DataStore.runningTest
        testJob?.cancel()
        testJob = null
        DataStore.runningTest = false
        runCatching {
            testAnim?.cancel()
            testAnim?.end()
            binding.btnTestAll.alpha = 1f
            binding.btnTestAll.text = getString(R.string.nobody_test_speed)
            binding.btnTestAll.isEnabled = true
        }
        if (wasTesting) {
            toast(getString(R.string.nobody_test_interrupted))
        }
    }

    private fun runPingTest(
        deep: Boolean,
        targets: List<ProxyEntity>? = null,
        onlyDead: Boolean = false,
        mode: io.nekohasekai.sagernet.nobody.core.NbProbe.Mode = io.nekohasekai.sagernet.nobody.core.NbProbe.Mode.URL,
    ) {
        if (DataStore.runningTest) return
        DataStore.runningTest = true
        binding.btnTestAll.isEnabled = false
        binding.btnTestAll.text = getString(R.string.nobody_testing)
        testAnim?.start()
        testJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val all = withContext(Dispatchers.IO) { NobodySubscriptions.allServersSorted() }
                val list = when {
                    targets != null -> targets
                    onlyDead -> {
                        val dead = all.filter { it.status == NobodySubscriptions.STATUS_DEAD }
                        if (dead.isEmpty()) {
                            toast(getString(R.string.nobody_dead_test_none))
                            return@launch
                        }
                        dead.forEach { entity ->
                            runCatching {
                                io.nekohasekai.sagernet.nobody.core.NbParser.key(entity.requireBean())
                            }.getOrNull()?.let {
                                io.nekohasekai.sagernet.nobody.core.NbHealthStore.clearDead(it)
                            }
                        }
                        dead
                    }
                    deep -> all
                    else -> all.take(NbConfig.QUICK_PLAN)
                }
                withContext(Dispatchers.IO) {
                    NobodySubscriptions.testUrlBatch(list, mode)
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
