package io.nekohasekai.sagernet.ui

import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.lifecycle.lifecycleScope
import android.os.Build
import android.os.Bundle
import android.os.RemoteException
import androidx.activity.addCallback
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceDataStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.nobody.NobodyLog
import io.nekohasekai.sagernet.aidl.ISagerNetService
import io.nekohasekai.sagernet.aidl.SpeedDisplayData
import io.nekohasekai.sagernet.aidl.TrafficData
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.SagerConnection
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.databinding.LayoutMainNobodyBinding
import io.nekohasekai.sagernet.group.GroupInterfaceAdapter
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import kotlinx.coroutines.launch

class MainActivity : ThemedActivity(), SagerConnection.Callback,
    OnPreferenceDataStoreChangeListener {

    lateinit var binding: LayoutMainNobodyBinding

    private lateinit var pagerAdapter: NbPagerAdapter

    private val pagerIds = intArrayOf(R.id.nav_home, R.id.nav_connect, R.id.nav_servers, R.id.nav_keepalive)

    override fun onCreate(savedInstanceState: Bundle?) {
        NobodyLog.checkpoint("MainActivity.onCreate start")
        super.onCreate(savedInstanceState)
        NobodyLog.checkpoint("MainActivity.afterSuperCreate")
        io.nekohasekai.sagernet.nobody.NbPalette.apply(this)
        binding = LayoutMainNobodyBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyNavColors()
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)

        pagerAdapter = NbPagerAdapter(this)
        pagerAdapter.onServersConnected = { binding.bottomNav.selectedItemId = R.id.nav_connect }
        binding.pager.adapter = pagerAdapter
        binding.pager.offscreenPageLimit = 3
        binding.pager.isUserInputEnabled = false
        binding.bottomNav.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val height = binding.bottomNav.height
            if (height <= 0) return@addOnLayoutChangeListener
            val params = binding.pager.layoutParams as android.view.ViewGroup.MarginLayoutParams
            if (params.bottomMargin != height) {
                params.bottomMargin = height
                binding.pager.layoutParams = params
            }
        }

        binding.pager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                val id = pagerIds[position.coerceIn(0, pagerIds.size - 1)]
                if (binding.bottomNav.selectedItemId != id) {
                    binding.bottomNav.selectedItemId = id
                }
            }
        })

        binding.bottomNav.setOnItemSelectedListener { item ->
            val index = pagerIds.indexOf(item.itemId)
            if (index < 0) return@setOnItemSelectedListener false
            if (binding.pager.currentItem != index) {
                binding.pager.setCurrentItem(index, true)
            }
            true
        }

        if (savedInstanceState == null) {
            binding.pager.setCurrentItem(0, false)
            binding.bottomNav.selectedItemId = R.id.nav_home
        }

        handleShortcut(intent)

        io.nekohasekai.sagernet.nobody.core.NbAutoSync.start()
        io.nekohasekai.sagernet.nobody.core.NbTask.launchHeavy {
            io.nekohasekai.sagernet.nobody.core.NbAutoSync.tick()
        }

        showNobodyNotice()

        onBackPressedDispatcher.addCallback(this) {
            val position = binding.pager.currentItem
            if (position == 2 && (pagerAdapter.servers()?.handleBack() == true)) {
                return@addCallback
            }
            if (position != 0) {
                binding.pager.setCurrentItem(0, true)
                binding.bottomNav.selectedItemId = R.id.nav_home
            } else {
                moveTaskToBack(false)
            }
        }

        connection.connect(this, this)
        GroupManager.userInterface = GroupInterfaceAdapter(this)
        DataStore.configurationStore.registerChangeListener(this)

        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(POST_NOTIFICATIONS), 1)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcut(intent)
    }

    private fun applyNavColors() {
        val accent = io.nekohasekai.sagernet.nobody.NbPalette.accent(this)
        val idle = io.nekohasekai.sagernet.nobody.NbPalette.textSecondary(this)
        val colors = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(accent, idle)
        )
        binding.bottomNav.itemIconTintList = colors
        binding.bottomNav.itemTextColor = colors
    }

    private fun handleShortcut(intent: android.content.Intent?) {
        val action = intent?.action ?: return
        when (action) {
            "com.nobodyvpn.tyxyfree.SHORTCUT_BEST" -> {
                binding.bottomNav.selectedItemId = R.id.nav_connect
                lifecycleScope.launch {
                    val node = try {
                        io.nekohasekai.sagernet.nobody.NobodySubscriptions.connectBest()
                    } catch (e: Throwable) {
                        null
                    }
                    io.nekohasekai.sagernet.nobody.NbUi.toast(
                        this@MainActivity,
                        if (node != null) node.displayName() else getString(R.string.nobody_best_none),
                    )
                }
            }
            "com.nobodyvpn.tyxyfree.SHORTCUT_SERVERS" -> {
                binding.pager.setCurrentItem(2, false)
                binding.bottomNav.selectedItemId = R.id.nav_servers
            }
            "com.nobodyvpn.tyxyfree.SHORTCUT_SOURCES" -> {
                startActivity(android.content.Intent(this, io.nekohasekai.sagernet.nobody.SourceManagerActivity::class.java))
            }
            else -> return
        }
        intent.action = null
    }

    fun openConnect() {
        binding.pager.setCurrentItem(1, true)
        binding.bottomNav.selectedItemId = R.id.nav_connect
    }

    fun openServers() {
        binding.pager.setCurrentItem(2, true)
        binding.bottomNav.selectedItemId = R.id.nav_servers
    }

    fun openKeepAlive() {
        binding.pager.setCurrentItem(3, true)
        binding.bottomNav.selectedItemId = R.id.nav_keepalive
    }

    private fun showNobodyNotice() {
        io.nekohasekai.sagernet.nobody.NbNotice.showIfNeeded(this)
    }

    fun showFragment(fragment: androidx.fragment.app.Fragment) {
        val index = when (fragment) {
            is HomeFragment -> 0
            is ConnectFragment -> 1
            is AntiLostFragment -> 3
            else -> 2
        }
        binding.pager.setCurrentItem(index, true)
        binding.bottomNav.selectedItemId = pagerIds[index]
    }

    private fun changeState(state: BaseService.State, msg: String? = null) {
        DataStore.serviceState = state
        if (msg != null) snackbar(getString(R.string.vpn_error, msg)).show()
        pagerAdapter.connect()?.onServiceStateChanged(state)
    }

    override fun snackbarInternal(text: CharSequence): Snackbar {
        return Snackbar.make(binding.coordinator, text, Snackbar.LENGTH_LONG)
    }

    override fun stateChanged(state: BaseService.State, profileName: String?, msg: String?) {
        changeState(state, msg)
    }

    val connection = SagerConnection(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND, true)

    override fun onServiceConnected(service: ISagerNetService) = changeState(
        try {
            BaseService.State.values()[service.state]
        } catch (_: RemoteException) {
            BaseService.State.Idle
        }
    )

    override fun onServiceDisconnected() = changeState(BaseService.State.Idle)

    override fun onBinderDied() {
        connection.disconnect(this)
        connection.connect(this, this)
    }

    override fun cbSpeedUpdate(stats: SpeedDisplayData) {
        pagerAdapter.connect()?.onSpeedUpdate(stats.txRateProxy, stats.rxRateProxy)
    }

    override fun cbTrafficUpdate(data: TrafficData) {
        runOnDefaultDispatcher {
            ProfileManager.postUpdate(data)
        }
    }

    override fun cbSelectorUpdate(id: Long) {
        val old = DataStore.selectedProxy
        DataStore.selectedProxy = id
        DataStore.currentProfile = id
        runOnDefaultDispatcher {
            ProfileManager.postUpdate(old, true)
            ProfileManager.postUpdate(id, true)
        }
    }

    override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
        when (key) {
            "service_mode" -> onBinderDied()
            "nightTheme" -> {
                io.nekohasekai.sagernet.utils.Theme.applyNightTheme()
                recreate()
            }
            "proxy_apps", "bypass_mode", "individual" -> {
                if (DataStore.serviceState.canStop) {
                    snackbar(getString(R.string.need_reload)).setAction(R.string.apply) {
                        SagerNet.reloadService()
                    }.show()
                }
            }
        }
    }

    override fun onStart() {
        connection.updateConnectionId(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND)
        super.onStart()
    }

    override fun onStop() {
        connection.updateConnectionId(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_BACKGROUND)
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        GroupManager.userInterface = null
        DataStore.configurationStore.unregisterChangeListener(this)
        connection.disconnect(this)
    }

}
