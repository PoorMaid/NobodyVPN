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

    private var navIndex = 0

    private class NavBar(
        val root: android.view.View,
        val icon: android.widget.ImageView,
        val label: android.widget.TextView,
    )

    private val navBars: List<NavBar>
        get() = listOf(
            NavBar(binding.navHome, binding.iconHome, binding.labelHome),
            NavBar(binding.navConnect, binding.iconConnect, binding.labelConnect),
            NavBar(binding.navServers, binding.iconServers, binding.labelServers),
            NavBar(binding.navKeepalive, binding.iconKeepalive, binding.labelKeepalive),
        )

    private lateinit var pagerAdapter: NbPagerAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        try {
            onCreateInner(savedInstanceState)
        } catch (e: Throwable) {
            showBootFailure(e)
        }
    }

    private fun onCreateInner(savedInstanceState: Bundle?) {
        NobodyLog.checkpoint("MainActivity.onCreate start")
        super.onCreate(savedInstanceState)
        NobodyLog.checkpoint("MainActivity.afterSuperCreate")
        io.nekohasekai.sagernet.nobody.NbPalette.apply(this)
        binding = LayoutMainNobodyBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyNavColors()
        io.nekohasekai.sagernet.nobody.NbInsets.applyBottom(binding.root)

        pagerAdapter = NbPagerAdapter(this)
        pagerAdapter.onServersConnected = { selectNav(1, true) }
        binding.pager.adapter = pagerAdapter
        binding.pager.offscreenPageLimit = 3
        binding.pager.isUserInputEnabled = false
        binding.navBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val height = binding.navBar.height
            if (height <= 0) return@addOnLayoutChangeListener
            val params = binding.pager.layoutParams as android.view.ViewGroup.MarginLayoutParams
            if (params.bottomMargin != height) {
                params.bottomMargin = height
                binding.pager.layoutParams = params
            }
        }

        binding.pager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                selectNav(position)
            }
        })

        binding.navHome.setOnClickListener { selectNav(0, true) }
        binding.navConnect.setOnClickListener { selectNav(1, true) }
        binding.navServers.setOnClickListener { selectNav(2, true) }
        binding.navKeepalive.setOnClickListener { selectNav(3, true) }

        if (savedInstanceState == null) {
            binding.pager.setCurrentItem(0, false)
            selectNav(0)
        }

        handleShortcut(intent)

        runCatching { io.nekohasekai.sagernet.nobody.core.NbAutoSync.start() }

        onBackPressedDispatcher.addCallback(this) {
            val position = binding.pager.currentItem
            if (position == 2 && (pagerAdapter.servers()?.handleBack() == true)) {
                return@addCallback
            }
            if (position != 0) {
                binding.pager.setCurrentItem(0, true)
                selectNav(0)
            } else {
                moveTaskToBack(false)
            }
        }

        connection.connect(this, this)
        GroupManager.userInterface = GroupInterfaceAdapter(this)
        DataStore.configurationStore.registerChangeListener(this)

        ensureNotification()
        reportLastCrash()
    }

    private fun px(value: Int): Int = (resources.displayMetrics.density * value).toInt()

    private fun showBootFailure(e: Throwable) {
        val stack = runCatching { android.util.Log.getStackTraceString(e) }.getOrDefault(e.toString())
        runCatching { NobodyLog.checkpoint("MainActivity.onCreate FAILED " + e.javaClass.name + ": " + e.message) }
        runCatching { NobodyLog.checkpoint(stack) }
        val text = "启动失败，日志已保存\n\n版本 1.83.1 · Android " +
            android.os.Build.VERSION.RELEASE + " · " + android.os.Build.MODEL + "\n\n" +
            stack.take(8000)
        runCatching {
            val base = getExternalFilesDir(null) ?: filesDir
            java.io.File(base, "boot_failure.txt").writeText(text)
        }
        val root = android.widget.LinearLayout(this)
        root.orientation = android.widget.LinearLayout.VERTICAL
        root.setPadding(px(20), px(28), px(20), px(20))
        val title = android.widget.TextView(this)
        title.text = "应用启动失败，已记录日志"
        title.textSize = 19f
        title.setTypeface(title.typeface, android.graphics.Typeface.BOLD)
        val copy = android.widget.Button(this)
        copy.text = "复制堆栈"
        copy.setOnClickListener {
            runCatching { io.nekohasekai.sagernet.SagerNet.trySetPrimaryClip(text) }
            runCatching { android.widget.Toast.makeText(this, "已复制，粘贴反馈即可", android.widget.Toast.LENGTH_SHORT).show() }
        }
        val body = android.widget.TextView(this)
        body.text = text
        body.textSize = 12f
        body.setTextIsSelectable(true)
        body.typeface = android.graphics.Typeface.MONOSPACE
        val scroll = android.widget.ScrollView(this)
        scroll.addView(body)
        root.addView(title)
        root.addView(copy, android.widget.LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(10) })
        root.addView(scroll, android.widget.LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = px(12) })
        runCatching { setContentView(root) }
    }

    private fun reportLastCrash() {
        val report = runCatching { io.nekohasekai.sagernet.nobody.core.NbCrashReport.pending(this) }.getOrNull() ?: return
        runCatching { io.nekohasekai.sagernet.nobody.core.NbCrashReport.markShown(this) }
        val lines = report.split("\n").take(36)
        io.nekohasekai.sagernet.nobody.NbSheet.showDetail(
            this,
            "上次启动异常退出",
            "已记录堆栈，可复制后反馈；若反复出现请清除数据后重试",
            lines,
            onCopy = {
                runCatching { io.nekohasekai.sagernet.SagerNet.trySetPrimaryClip(report) }
            },
        )
    }

    private fun ensureNotification() {
        if (io.nekohasekai.sagernet.nobody.core.NbPerm.notifyGranted(this)) return
        if (io.nekohasekai.sagernet.nobody.core.NbPerm.notifyPrompted(this)) return
        io.nekohasekai.sagernet.nobody.core.NbPerm.markNotifyPrompted(this)
        io.nekohasekai.sagernet.nobody.NbSheet.showConfirm(
            this,
            "开启通知权限",
            "连接状态、当前节点与实时流量需要显示在通知栏。关闭通知后系统可能限制本应用在后台保持连接。",
            "去开启",
            "稍后",
        ) {
            io.nekohasekai.sagernet.nobody.core.NbPerm.requestNotify(this)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcut(intent)
    }

    private fun applyNavColors() {
        val page = io.nekohasekai.sagernet.nobody.NbPalette.pageBackground(this)
        binding.coordinator.setBackgroundColor(page)
        binding.pager.setBackgroundColor(page)
        binding.navBar.setBackgroundColor(page)
        window.decorView.setBackgroundColor(page)
        selectNav(navIndex)
    }

    private fun selectNav(index: Int, move: Boolean = false) {
        val target = index.coerceIn(0, 3)
        navIndex = target
        if (move && binding.pager.currentItem != target) {
            binding.pager.setCurrentItem(target, true)
        }
        val accent = io.nekohasekai.sagernet.nobody.NbPalette.accent(this)
        val idle = io.nekohasekai.sagernet.nobody.NbPalette.textSecondary(this)
        navBars.forEachIndexed { position, bar ->
            val color = if (position == target) accent else idle
            bar.icon.setColorFilter(color)
            bar.label.setTextColor(color)
            bar.label.paint.isFakeBoldText = position == target
        }
    }

    private fun handleShortcut(intent: android.content.Intent?) {
        val action = intent?.action ?: return
        when (action) {
            "com.nobodyvpn.tyxyfree.SHORTCUT_BEST" -> {
                selectNav(1, true)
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
                selectNav(2)
            }
            "com.nobodyvpn.tyxyfree.SHORTCUT_SOURCES" -> {
                startActivity(android.content.Intent(this, io.nekohasekai.sagernet.nobody.SourceManagerActivity::class.java))
            }
            else -> return
        }
        intent.action = null
    }

    fun openConnect() = selectNav(1, true)

    fun openServers() = selectNav(2, true)

    fun openKeepAlive() = selectNav(3, true)

    override fun onResume() {
        super.onResume()
        showNobodyNotice()
        ensureNotification()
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
        selectNav(index)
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
