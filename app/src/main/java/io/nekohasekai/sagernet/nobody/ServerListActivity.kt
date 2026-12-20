package io.nekohasekai.sagernet.nobody

import android.os.Bundle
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
import io.nekohasekai.sagernet.nobody.core.NbPool
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import io.nekohasekai.sagernet.nobody.core.PoolStats
import android.content.Intent
import io.nekohasekai.sagernet.ktx.isIpAddress
import kotlinx.coroutines.Dispatchers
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

    private lateinit var binding: ActivityNobodyServerListBinding
    private lateinit var adapter: ServerListAdapter
    private var testJob: Job? = null
    private var testAnim: ObjectAnimator? = null
    private var filter: Int = NbPrefs.FILTER_ALL
    private var query: String = ""
    private var refreshJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNobodyServerListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        NbInsets.apply(binding.root)

        adapter = ServerListAdapter({ entity ->
            onServerClicked(entity)
        }, { entity ->
            showNodeMenu(entity)
        })
        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter

        binding.toolbar.setNavigationOnClickListener { finish() }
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
                R.id.menu_diag -> {
                    showDiagnostics()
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
                R.id.menu_auto_connect -> {
                    NbPrefs.autoConnect = !NbPrefs.autoConnect
                    syncMenu()
                    toast(getString(if (NbPrefs.autoConnect) R.string.nobody_on else R.string.nobody_off))
                    true
                }
                else -> false
            }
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
            runOnUiThread { refreshList() }
        }

        override fun onStatus(text: String) {
            runOnUiThread { binding.toolbar.subtitle = text }
        }

        override fun onStats(stats: PoolStats) {
            runOnUiThread { renderStats(stats) }
        }
    }

    private fun syncMenu() {
        binding.toolbar.menu.findItem(R.id.menu_auto_heal)?.isChecked = NbPrefs.autoHeal
        binding.toolbar.menu.findItem(R.id.menu_auto_improve)?.isChecked = NbPrefs.autoImprove
        binding.toolbar.menu.findItem(R.id.menu_auto_connect)?.isChecked = NbPrefs.autoConnect
        val sortItem = when (NbPrefs.sortMode) {
            NbPrefs.SORT_NAME -> R.id.menu_sort_name
            NbPrefs.SORT_FAV -> R.id.menu_sort_fav
            else -> R.id.menu_sort_ping
        }
        binding.toolbar.menu.findItem(sortItem)?.isChecked = true
    }

    private fun showDiagnostics() {
        lifecycleScope.launch {
            val report = try {
                NbDiag.report()
            } catch (e: Throwable) {
                getString(R.string.nobody_diag_failed)
            }
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this@ServerListActivity)
                .setTitle(R.string.nobody_diag)
                .setMessage(report)
                .setNeutralButton(R.string.nobody_copy_all) { _, _ -> copyText(report) }
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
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
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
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

    private fun refreshList() {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch(Dispatchers.IO) {
            val all = NobodySubscriptions.allServersSorted()
            val list = all.filter { entity ->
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
        else -> list.sortedWith(
            compareBy<ProxyEntity> { NbFavs.isFavorite(it).not() }
                .thenBy { it.status == NobodySubscriptions.STATUS_DEAD }
                .thenBy { if (it.ping > 0) it.ping else Int.MAX_VALUE }
        )
    }

    private fun showNodeMenu(entity: ProxyEntity) {
        val fav = NbFavs.isFavorite(entity)
        val items = arrayOf(
            getString(R.string.nobody_node_connect),
            getString(if (fav) R.string.nobody_fav_removed else R.string.nobody_node_fav),
            getString(R.string.nobody_node_copy),
            getString(R.string.nobody_node_delete),
        )
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(entity.displayName())
            .setItems(items) { _, which ->
                when (which) {
                    0 -> onServerClicked(entity)
                    1 -> toggleFavorite(entity)
                    2 -> {
                        copyText(entity.displayAddress())
                        toast(getString(R.string.nobody_node_copied))
                    }
                    else -> deleteNode(entity)
                }
            }
            .show()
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

    private fun runPingTest(deep: Boolean) {
        if (DataStore.runningTest) return
        DataStore.runningTest = true
        binding.btnTestAll.isEnabled = false
        binding.btnTestAll.text = getString(R.string.nobody_testing)
        testAnim?.start()
        testJob = lifecycleScope.launch {
            try {
                val all = withContext(Dispatchers.IO) { NobodySubscriptions.allServersSorted() }
                val list = if (deep) all else all.take(NbConfig.QUICK_PLAN)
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
