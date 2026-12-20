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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNobodyServerListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = ServerListAdapter({ entity ->
            onServerClicked(entity)
        }, { entity ->
            toggleFavorite(entity)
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
                else -> false
            }
        }

        binding.swipeRefresh.setOnRefreshListener {
            binding.swipeRefresh.isRefreshing = false
            refreshList()
        }

        NobodySubscriptions.onListChanged = { runOnUiThread { refreshList() } }
        NobodySubscriptions.onStatusChanged = { status -> runOnUiThread { binding.toolbar.subtitle = status } }
        NobodySubscriptions.onStatsChanged = { stats -> runOnUiThread { renderStats(stats) } }

        refreshList()
    }

    override fun onDestroy() {
        testJob?.cancel()
        NobodySubscriptions.onListChanged = null
        NobodySubscriptions.onStatusChanged = null
        NobodySubscriptions.onStatsChanged = null
        super.onDestroy()
    }

    private fun syncMenu() {
        binding.toolbar.menu.findItem(R.id.menu_auto_heal)?.isChecked = NbPrefs.autoHeal
        binding.toolbar.menu.findItem(R.id.menu_auto_improve)?.isChecked = NbPrefs.autoImprove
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
        lifecycleScope.launch(Dispatchers.IO) {
            val all = NobodySubscriptions.allServersSorted()
            val list = all.filter { entity ->
                when (filter) {
                    NbPrefs.FILTER_FAV -> NbFavs.isFavorite(entity)
                    NbPrefs.FILTER_ALIVE -> entity.status == NobodySubscriptions.STATUS_AVAILABLE
                    NbPrefs.FILTER_DEAD -> entity.status == NobodySubscriptions.STATUS_DEAD
                    else -> true
                }
            }
            val selected = DataStore.selectedProxy
            val stats = NobodySubscriptions.stats()
            withContext(Dispatchers.Main) {
                adapter.submit(list, selected)
                binding.emptyView.visibility = if (list.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
                renderStats(stats)
            }
        }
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
            val all = withContext(Dispatchers.IO) { NobodySubscriptions.allServersSorted() }
            val list = if (deep) all else all.take(NbConfig.QUICK_PLAN)
            withContext(Dispatchers.IO) {
                NobodySubscriptions.testUrlBatch(list)
            }
            withContext(Dispatchers.Main) {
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
