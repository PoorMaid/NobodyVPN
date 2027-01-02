package io.nekohasekai.sagernet

import android.annotation.SuppressLint
import android.app.*
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.PowerManager
import android.os.StrictMode
import android.os.UserManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import go.Seq
import io.nekohasekai.sagernet.bg.SagerConnection
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.isOss
import io.nekohasekai.sagernet.ktx.isPreview
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import io.nekohasekai.sagernet.nobody.NobodyLog
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.utils.*
import kotlinx.coroutines.DEBUG_PROPERTY_NAME
import kotlinx.coroutines.DEBUG_PROPERTY_VALUE_ON
import libcore.Libcore
import moe.matsuri.nb4a.NativeInterface
import moe.matsuri.nb4a.net.LocalResolverImpl
import moe.matsuri.nb4a.utils.JavaUtil
import moe.matsuri.nb4a.utils.cleanWebview
import java.io.File
import androidx.work.Configuration as WorkConfiguration

class SagerNet : Application(),
    WorkConfiguration.Provider {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)

        application = this
    }

    private val nativeInterface = NativeInterface()

    val externalAssets: File by lazy { getExternalFilesDir(null) ?: filesDir }
    val process: String = JavaUtil.getProcessName()
    private val isMainProcess = process == BuildConfig.APPLICATION_ID
    val isBgProcess = process.endsWith(":bg")

    override fun onCreate() {
        try {
            onCreateInner()
        } catch (e: Throwable) {
            try {
                NobodyLog.checkpoint("SagerNet.onCreate FAILED " + e.javaClass.name + ": " + e.message)
                NobodyLog.checkpoint(android.util.Log.getStackTraceString(e))
            } catch (_: Throwable) {}
        }
    }

    private fun onCreateInner() {
        try {
            NobodyLog.checkpoint("SagerNet.onCreate start")
        } catch (_: Throwable) {}
        super.onCreate()

        Thread.setDefaultUncaughtExceptionHandler(CrashHandler)

        runCatching { io.nekohasekai.sagernet.nobody.NbLocale.applyNow() }

        if (isMainProcess) {
            runCatching { io.nekohasekai.sagernet.nobody.browser.NbDownloader.restore(this) }
            runCatching { io.nekohasekai.sagernet.nobody.browser.BrowserSearchIndex.install() }
        }

        runCatching {
            registerComponentCallbacks(object : android.content.ComponentCallbacks2 {
                override fun onTrimMemory(level: Int) {
                    runCatching { io.nekohasekai.sagernet.nobody.core.NbMem.trim(level) }
                    if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                        runCatching { io.nekohasekai.sagernet.nobody.browser.NbDownloader.flush() }
                    }
                }

                override fun onLowMemory() {
                    runCatching { io.nekohasekai.sagernet.nobody.core.NbMem.trim(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE) }
                    runCatching { io.nekohasekai.sagernet.nobody.core.NbMem.gc() }
                }

                override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
                }
            })
        }

        if (isMainProcess || isBgProcess) {
            externalAssets.mkdirs()
            Seq.setContext(this)
            try {
                Libcore.initCore(
                    process,
                    cacheDir.absolutePath + "/",
                    filesDir.absolutePath + "/",
                    externalAssets.absolutePath + "/",
                    DataStore.logBufSize,
                    DataStore.logLevel > 0,
                    nativeInterface, nativeInterface, LocalResolverImpl
                )
                NobodyLog.checkpoint("SagerNet.libcore.initCore done")
            } catch (e: Throwable) {
                NobodyLog.checkpoint("SagerNet.libcore.initCore ERROR ${e.javaClass.simpleName}: ${e.message}")
            }

            // fix multi process issue in Android 9+
            try {
                JavaUtil.handleWebviewDir(this)
            } catch (e: Throwable) {
                NobodyLog.checkpoint("SagerNet.handleWebviewDir ERROR ${e.javaClass.simpleName}: ${e.message}")
            }

            runOnDefaultDispatcher {
                try {
                    PackageCache.register()
                } catch (e: Throwable) {
                    NobodyLog.checkpoint("SagerNet.PackageCache ERROR ${e.javaClass.simpleName}: ${e.message}")
                }
                try {
                    cleanWebview()
                } catch (e: Throwable) {
                    NobodyLog.checkpoint("SagerNet.cleanWebview ERROR ${e.javaClass.simpleName}: ${e.message}")
                }
            }
        }

        if (isMainProcess) {
            try {
                Theme.apply(this)
                Theme.applyNightTheme(2)
            } catch (e: Throwable) {
                NobodyLog.checkpoint("SagerNet.Theme ERROR ${e.javaClass.simpleName}: ${e.message}")
            }
            try {
                io.nekohasekai.sagernet.nobody.core.NbAutoSync.start()
            } catch (_: Throwable) {
            }
            runOnDefaultDispatcher {
                try {
                    DefaultNetworkListener.start(this) {
                        underlyingNetwork = it
                    }
                } catch (e: Throwable) {
                    NobodyLog.checkpoint("SagerNet.DefaultNetworkListener ERROR ${e.javaClass.simpleName}: ${e.message}")
                }
                try {
                    updateNotificationChannels()
                } catch (e: Throwable) {
                    NobodyLog.checkpoint("SagerNet.updateNotificationChannels ERROR ${e.javaClass.simpleName}: ${e.message}")
                }
            }
        }

        if (BuildConfig.DEBUG) {
            System.setProperty(DEBUG_PROPERTY_NAME, DEBUG_PROPERTY_VALUE_ON)
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedSqlLiteObjects()
                    .detectLeakedClosableObjects()
                    .detectLeakedRegistrationObjects()
                    .penaltyLog()
                    .build()
            )
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        try {
            super.onConfigurationChanged(newConfig)
        } catch (_: Throwable) {}
        try {
            updateNotificationChannels()
        } catch (e: Throwable) {
            NobodyLog.checkpoint("SagerNet.configChanged.channels ERROR ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    override fun getWorkManagerConfiguration(): WorkConfiguration {
        return WorkConfiguration.Builder()
            .setDefaultProcessName("${BuildConfig.APPLICATION_ID}:bg")
            .build()
    }

    override fun onTrimMemory(level: Int) {
        try {
            super.onTrimMemory(level)
        } catch (_: Throwable) {}
        try {
            Libcore.forceGc()
        } catch (e: Throwable) {
            NobodyLog.checkpoint("SagerNet.trimMemory ERROR ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    @SuppressLint("InlinedApi")
    companion object {

        lateinit var application: SagerNet

        val isTv by lazy {
            uiMode.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        }

        val configureIntent: (Context) -> PendingIntent by lazy {
            {
                PendingIntent.getActivity(
                    it,
                    0,
                    Intent(
                        application, MainActivity::class.java
                    ).setFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
                )
            }
        }
        val activity by lazy { application.getSystemService<ActivityManager>()!! }
        val clipboard by lazy { application.getSystemService<ClipboardManager>()!! }
        val connectivity by lazy { application.getSystemService<ConnectivityManager>()!! }
        val notification by lazy { application.getSystemService<NotificationManager>()!! }
        val user by lazy { application.getSystemService<UserManager>()!! }
        val uiMode by lazy { application.getSystemService<UiModeManager>()!! }
        val power by lazy { application.getSystemService<PowerManager>()!! }

        fun getClipboardText(): String {
            return clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.text?.toString() ?: ""
        }

        fun trySetPrimaryClip(clip: String) = try {
            clipboard.setPrimaryClip(ClipData.newPlainText(null, clip))
            true
        } catch (e: RuntimeException) {
            Logs.w(e)
            false
        }

        fun updateNotificationChannels() {
            if (Build.VERSION.SDK_INT >= 26) @RequiresApi(26) {
                notification.createNotificationChannels(
                    listOf(
                        NotificationChannel(
                            "service-vpn-v2",
                            application.getText(R.string.service_vpn),
                            NotificationManager.IMPORTANCE_LOW,
                        ).apply {
                            description = "连接状态、当前节点与实时流量"
                            setShowBadge(false)
                        },
                        NotificationChannel(
                            "service-proxy-v2",
                            application.getText(R.string.service_proxy),
                            NotificationManager.IMPORTANCE_LOW,
                        ).apply {
                            description = "代理状态与实时流量"
                            setShowBadge(false)
                        }, NotificationChannel(
                            "service-subscription",
                            application.getText(R.string.service_subscription),
                            NotificationManager.IMPORTANCE_DEFAULT
                        ), NotificationChannel(
                            "connection-test",
                            application.getText(R.string.connection_test),
                            NotificationManager.IMPORTANCE_DEFAULT
                        )
                    )
                )
            }
        }

        fun startService() = ContextCompat.startForegroundService(
            application, Intent(application, SagerConnection.serviceClass)
        )

        fun reloadService() =
            application.sendBroadcast(Intent(Action.RELOAD).setPackage(application.packageName))

        fun reloadRoute() =
            application.sendBroadcast(Intent(Action.RELOAD_ROUTE).setPackage(application.packageName))

        fun stopService() =
            application.sendBroadcast(Intent(Action.CLOSE).setPackage(application.packageName))

        var underlyingNetwork: Network? = null

        var appVersionNameForDisplay = {
            var n = BuildConfig.VERSION_NAME
            if (isPreview) {
                n += " " + BuildConfig.PRE_VERSION_NAME
            } else if (!isOss) {
                n += " ${BuildConfig.FLAVOR}"
            }
            if (BuildConfig.DEBUG) {
                n += " DEBUG"
            }
            n
        }()
    }

}
