package io.nekohasekai.sagernet.nobody.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import java.io.File
import java.lang.reflect.Proxy

object NbPriv {

    const val APP = 0
    const val ROOT = 1
    const val SHIZUKU = 2
    const val DHIZUKU = 3

    const val PKG_SHIZUKU = "moe.shizuku.privileged.api"
    const val PKG_DHIZUKU = "com.rosan.dhizuku"
    const val PKG_SHEVERY = "com.hamondev.shevery"

    private const val CLS_SHIZUKU = "rikka.shizuku.Shizuku"
    private const val CLS_DHIZUKU = "com.rosan.dhizuku.api.Dhizuku"

    private val handler = NbMain.handler()

    private val ENV = arrayOf(
        "PATH=/sbin:/system/sbin:/system/bin:/system/xbin:/vendor/bin:/data/adb/magisk:/data/adb/ksu/bin:/data/adb/ap/bin",
        "HOME=/",
        "TMPDIR=/data/local/tmp",
        "ANDROID_DATA=/data",
        "ANDROID_ROOT=/system",
        "ANDROID_STORAGE=/storage",
        "LANG=en_US.UTF-8"
    )

    private var szMethod: java.lang.reflect.Method? = null
    private var dzMethod: java.lang.reflect.Method? = null

    data class Result(val ok: Boolean, val code: Int, val output: String, val channel: Int)

    data class Status(
        val root: Boolean,
        val shizukuInstalled: Boolean,
        val shizukuAlive: Boolean,
        val shizukuGranted: Boolean,
        val dhizukuInstalled: Boolean,
        val dhizukuReady: Boolean,
        val dhizukuGranted: Boolean,
        val shizukuRoute: String = "",
        val dhizukuRoute: String = "",
    ) {
        val best: Int
            get() = when {
                root -> ROOT
                shizukuAlive && shizukuGranted -> SHIZUKU
                dhizukuReady && dhizukuGranted -> DHIZUKU
                else -> APP
            }

        val escalated: Boolean
            get() = best != APP
    }

    fun label(channel: Int): String = when (channel) {
        NbShell.LINUX -> "Alpine Linux"
        ROOT -> "Root"
        SHIZUKU -> "Shizuku"
        DHIZUKU -> "Dhizuku"
        else -> "应用权限"
    }

    fun shellName(channel: Int): String = when (channel) {
        ROOT -> "root"
        SHIZUKU -> "shell"
        DHIZUKU -> "dhizuku"
        else -> "app"
    }

    private fun cls(name: String): Class<*>? = runCatching { Class.forName(name) }.getOrNull()

    fun isInstalled(context: Context, pkg: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    }.getOrDefault(false)

    private fun shizukuPing(): Boolean {
        val c = cls(CLS_SHIZUKU) ?: return false
        return runCatching { c.getMethod("pingBinder").invoke(null) as Boolean }.getOrDefault(false)
    }

    private fun shizukuGranted(): Boolean {
        val c = cls(CLS_SHIZUKU) ?: return false
        return runCatching {
            (c.getMethod("checkSelfPermission").invoke(null) as Int) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    private fun dhizukuInit(context: Context): Boolean {
        val c = cls(CLS_DHIZUKU) ?: return false
        return runCatching { c.getMethod("init", Context::class.java).invoke(null, context) as Boolean }
            .getOrDefault(false)
    }

    private fun dhizukuGranted(c: Class<*>): Boolean = runCatching {
        c.getMethod("isPermissionGranted").invoke(null) as Boolean
    }.getOrDefault(false)

    fun status(context: Context): Status {
        val root = rootAvailable()
        val szInstalled = isInstalled(context, PKG_SHIZUKU) || isInstalled(context, PKG_SHEVERY)
        val official = shizukuPing()
        val direct = NbSzDirect.connected()
        val szAlive = official || direct
        val szGranted = (official && shizukuGranted()) || (direct && NbSzDirect.granted())
        val dzDirect = NbDzDirect.available()
        val dzOfficial = dhizukuInit(context)
        val dzInstalled = isInstalled(context, PKG_DHIZUKU) || dzDirect
        val dzReady = dzOfficial || dzDirect
        val dzGranted = (dzOfficial && cls(CLS_DHIZUKU)?.let { dhizukuGranted(it) } == true) ||
            (dzDirect && NbDzDirect.granted())
        val szRoute = when {
            official && direct -> "官方 binder + 直连"
            official -> "官方 binder"
            direct -> "直连 " + NbSzDirect.route()
            else -> ""
        }
        val dzRoute = when {
            dzOfficial && dzDirect -> "官方 + 直连"
            dzOfficial -> "官方"
            dzDirect -> "直连 " + NbDzDirect.route()
            else -> ""
        }
        return Status(
            root, szInstalled, szAlive, szGranted, dzInstalled, dzReady, dzGranted, szRoute, dzRoute
        )
    }

    fun warmUp(context: Context) {
        if (!NbSzDirect.connected()) runCatching { NbSzDirect.connect(context) }
        runCatching { refreshShizuku(context) }
        if (!NbDzDirect.available()) runCatching { NbDzDirect.connect(context) }
    }

    @Volatile
    private var rootCacheAt = 0L
    @Volatile
    private var rootCache = false

    fun rootAvailable(): Boolean {
        val now = System.currentTimeMillis()
        if (now - rootCacheAt < 30_000L) return rootCache
        val result = runCatching {
            val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val text = p.inputStream.bufferedReader().use { it.readText() }
            val finished = waitExit(p, 4)
            if (!finished) runCatching { p.destroy() }
            finished && text.contains("uid=0")
        }.getOrDefault(false)
        rootCache = result
        rootCacheAt = now
        return result
    }

    fun best(context: Context): Int = status(context).best

    fun escalated(context: Context): Boolean = best(context) != APP

    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun szNewProcess(): java.lang.reflect.Method? {
        szMethod?.let { return it }
        val c = cls(CLS_SHIZUKU) ?: return null
        return runCatching {
            val m = c.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            m.isAccessible = true
            szMethod = m
            m
        }.getOrNull()
    }

    private fun dzNewProcess(): java.lang.reflect.Method? {
        dzMethod?.let { return it }
        val c = cls(CLS_DHIZUKU) ?: return null
        return runCatching {
            val m = c.getMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                File::class.java
            )
            dzMethod = m
            m
        }.getOrNull()
    }

    fun process(
        context: Context,
        argv: Array<String>,
        channel: Int,
        workDir: String? = null,
        env: Array<String> = emptyArray(),
    ): Process? {
        val dir = workDir ?: "/"
        return when (channel) {
            ROOT -> runCatching {
                val joined = StringBuilder()
                if (dir != "/") joined.append("cd ").append(quote(dir)).append(" && ")
                (ENV + env).forEach { joined.append("export ").append(it).append("; ") }
                joined.append("exec")
                argv.forEach { joined.append(' ').append(quote(it)) }
                ProcessBuilder("su", "-c", joined.toString()).redirectErrorStream(true).start()
            }.getOrNull()

            SHIZUKU -> runCatching {
                val m = szNewProcess()
                if (m != null) {
                    val p = m.invoke(null, argv, ENV + env, dir) as? Process
                    if (p != null) return p
                }
                NbSzDirect.process(argv, dir, env)
            }.getOrNull() ?: NbRish.process(context, argv, dir, env)

            DHIZUKU -> runCatching {
                val m = dzNewProcess()
                if (m != null) {
                    val p = m.invoke(null, argv, ENV + env, File(dir)) as? Process
                    if (p != null) return p
                }
                NbDzDirect.process(argv, dir, env)
            }.getOrNull()

            else -> runCatching {
                val builder = ProcessBuilder(*argv).directory(File(dir)).redirectErrorStream(true)
                for (item in env) {
                    val at = item.indexOf('=')
                    if (at > 0) builder.environment()[item.substring(0, at)] = item.substring(at + 1)
                }
                builder.start()
            }.getOrNull()
        }
    }

    private fun waitExit(p: Process, timeoutSeconds: Int): Boolean {
        val waiter = Thread { runCatching { p.waitFor() } }
        waiter.isDaemon = true
        waiter.start()
        runCatching { waiter.join(timeoutSeconds * 1000L) }
        return !waiter.isAlive
    }

    fun drain(p: Process, timeoutSeconds: Int): Result {
        val sb = StringBuilder()
        val reader = Thread {
            runCatching {
                p.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(4096)
                    while (true) {
                        val n = r.read(buf)
                        if (n <= 0) break
                        synchronized(sb) {
                            if (sb.length < 400000) sb.append(buf, 0, n)
                        }
                    }
                }
            }
        }
        reader.isDaemon = true
        reader.start()
        val errors = Thread {
            runCatching {
                p.errorStream.bufferedReader().use { r ->
                    val buf = CharArray(2048)
                    while (true) {
                        val n = r.read(buf)
                        if (n <= 0) break
                        synchronized(sb) {
                            if (sb.length < 400000) sb.append(buf, 0, n)
                        }
                    }
                }
            }
        }
        errors.isDaemon = true
        errors.start()
        val done = waitExit(p, timeoutSeconds)
        if (!done) runCatching { p.destroy() }
        runCatching { reader.join(1500) }
        runCatching { errors.join(600) }
        val code = runCatching { p.exitValue() }.getOrDefault(if (done) -1 else 124)
        val text = synchronized(sb) { sb.toString() }
        return Result(done && code == 0, code, text, APP)
    }

    fun exec(
        context: Context,
        command: String,
        channel: Int = best(context),
        timeoutSeconds: Int = 25,
        workDir: String = "/",
    ): Result {
        val p = process(context, arrayOf("/system/bin/sh", "-c", command), channel, workDir)
            ?: return Result(false, -1, "无法通过" + label(channel) + "启动进程", channel)
        val r = drain(p, timeoutSeconds)
        return Result(r.ok, r.code, r.output, channel)
    }

    fun execAny(
        context: Context,
        command: String,
        timeoutSeconds: Int = 25,
        workDir: String = "/",
    ): Result {
        val order = intArrayOf(ROOT, SHIZUKU, DHIZUKU, APP)
        var last = Result(false, -1, "没有可用的执行通道", APP)
        for (channel in order) {
            if (channel != APP && !channelReady(context, channel)) continue
            val r = exec(context, command, channel, timeoutSeconds, workDir)
            if (r.ok) return r
            last = r
        }
        return last
    }

    fun channelReady(context: Context, channel: Int): Boolean = when (channel) {
        ROOT -> rootAvailable()
        SHIZUKU -> (shizukuPing() && shizukuGranted()) || (NbSzDirect.connected() && NbSzDirect.granted())
        DHIZUKU -> (cls(CLS_DHIZUKU)?.let { dhizukuInit(context) && dhizukuGranted(it) } == true) ||
            (NbDzDirect.available() && NbDzDirect.granted())
        else -> true
    }

    fun firstReady(context: Context): Int {
        val order = intArrayOf(ROOT, SHIZUKU, DHIZUKU)
        for (channel in order) if (channelReady(context, channel)) return channel
        return APP
    }

    fun channelNote(channel: Int): String = when (channel) {
        ROOT -> "root 身份，可读写系统目录"
        SHIZUKU -> "shell 身份，可管理应用与系统设置"
        DHIZUKU -> "设备所有者 API 权限，不能创建子进程"
        else -> "应用沙箱身份，无需授权"
    }

    private val probeCache = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()

    fun probeProcess(context: Context, channel: Int): Boolean {
        if (channel == APP) return true
        probeCache[channel]?.let { return it }
        if (!channelReady(context, channel)) {
            probeCache[channel] = false
            return false
        }
        val result = exec(context, "echo probe-ok", channel, 6, "/")
        val ok = result.ok && result.output.contains("probe-ok")
        probeCache[channel] = ok
        return ok
    }

    fun clearProbe() = probeCache.clear()

    fun firstProcessChannel(context: Context): Int {
        val order = intArrayOf(ROOT, SHIZUKU, DHIZUKU)
        for (channel in order) if (probeProcess(context, channel)) return channel
        return APP
    }

    fun fallbackNote(context: Context, channel: Int): String = when (channel) {
        ROOT -> "Root 不可用，改用" + label(firstProcessChannel(context))
        SHIZUKU -> "Shizuku 不可用，改用" + label(firstProcessChannel(context))
        DHIZUKU -> "Dhizuku 只给系统 API 权限，无法启动子进程，改用" + label(firstProcessChannel(context))
        else -> ""
    }

    fun refreshShizuku(context: Context) {
        runCatching {
            val provider = cls("rikka.shizuku.ShizukuProvider") ?: return@runCatching
            provider.getMethod("requestBinderForNonProviderProcess", Context::class.java)
                .invoke(null, context)
        }
        runCatching { cls(CLS_SHIZUKU)?.getMethod("pingBinder")?.invoke(null) }
    }

    fun requestShizuku(activity: Activity, onResult: (Boolean, String) -> Unit) {
        Thread {
            runCatching { if (!shizukuPing()) NbSzDirect.connect(activity) }
            handler.post { requestShizukuOnMain(activity, onResult) }
        }.apply { isDaemon = true }.start()
    }

    private fun requestShizukuOnMain(activity: Activity, onResult: (Boolean, String) -> Unit) {
        val c = cls(CLS_SHIZUKU)
        if (c == null) {
            onResult(false, "缺少 Shizuku 组件")
            return
        }
        val official = shizukuPing()
        val direct = NbSzDirect.connected()
        if (!official && !direct) {
            openApp(activity, PKG_SHEVERY, PKG_SHIZUKU)
            onResult(false, "服务未连接，已打开 Shevery/Shizuku，请先确认服务在运行")
            return
        }
        if ((official && shizukuGranted()) || (direct && NbSzDirect.granted())) {
            onResult(true, "已获得 Shizuku 授权")
            return
        }
        if (!official && direct) {
            openApp(activity, PKG_SHEVERY, PKG_SHIZUKU)
            onResult(false, "直连已通，请在其「应用管理」里给本应用打勾")
            return
        }
        val iface = cls("rikka.shizuku.Shizuku\$OnRequestPermissionResultListener")
        if (iface == null) {
            onResult(false, "Shizuku 版本不兼容，请在 Shizuku 内手动授权")
            return
        }
        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        val holder = arrayOfNulls<Any>(1)
        val listener = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { _, method, _ ->
            if (method.name == "onRequestPermissionResult") {
                handler.post {
                    if (settled.compareAndSet(false, true)) {
                        runCatching {
                            c.getMethod("removeRequestPermissionResultListener", iface)
                                .invoke(null, holder[0])
                        }
                        val ok = shizukuGranted()
                        onResult(ok, if (ok) "已获得 Shizuku 授权" else "Shizuku 授权未通过")
                    }
                }
            }
            null
        }
        holder[0] = listener
        runCatching { c.getMethod("addRequestPermissionResultListener", iface).invoke(null, listener) }
        handler.post {
            runCatching {
                c.getMethod("requestPermission", Int::class.javaPrimitiveType!!).invoke(null, 10001)
            }.onFailure {
                handler.post {
                    if (settled.compareAndSet(false, true)) {
                        onResult(false, "请求未发出，请在 Shizuku 内为本应用授权")
                    }
                }
            }
        }
        handler.postDelayed({
            if (settled.compareAndSet(false, true)) {
                runCatching {
                    c.getMethod("removeRequestPermissionResultListener", iface).invoke(null, holder[0])
                }
                val ok = shizukuGranted()
                onResult(ok, if (ok) "已获得 Shizuku 授权" else "未收到授权结果，可在 Shizuku 内手动授权")
            }
        }, 60000)
    }

    fun requestDhizuku(activity: Activity, onResult: (Boolean, String) -> Unit) {
        Thread {
            runCatching { if (!NbDzDirect.available()) NbDzDirect.connect(activity) }
            handler.post { requestDhizukuOnMain(activity, onResult) }
        }.apply { isDaemon = true }.start()
    }

    private fun requestDhizukuOnMain(activity: Activity, onResult: (Boolean, String) -> Unit) {
        val c = cls(CLS_DHIZUKU)
        if (c == null) {
            onResult(false, "缺少 Dhizuku 组件")
            return
        }
        val official = dhizukuInit(activity)
        val direct = NbDzDirect.available()
        if (!official && !direct) {
            openApp(activity, PKG_DHIZUKU)
            onResult(false, "Dhizuku 未连接，已打开 Dhizuku")
            return
        }
        if ((official && dhizukuGranted(c)) || (direct && NbDzDirect.granted())) {
            onResult(true, "已获得 Dhizuku 授权")
            return
        }
        if (!official && direct) {
            openApp(activity, PKG_DHIZUKU)
            onResult(false, "直连已通，请在 Dhizuku 白名单中放行本应用")
            return
        }
        val sent = runCatching {
            c.getMethod("requestPermission", Activity::class.java, Int::class.javaPrimitiveType!!)
                .invoke(null, activity, 10002)
            true
        }.getOrDefault(false)
        if (!sent) {
            runCatching { c.getMethod("requestPermission", Activity::class.java).invoke(null, activity) }
            openApp(activity, PKG_DHIZUKU)
        }
        onResult(dhizukuGranted(c), "已在 Dhizuku 发起授权，确认后返回本页刷新状态")
    }

    fun openApp(context: Context, vararg packages: String) {
        for (pkg in packages) {
            val intent = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (intent != null) {
                runCatching {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
                return
            }
        }
    }

    fun diag(context: Context): List<String> {
        val s = status(context)
        val lines = ArrayList<String>()
        lines.add("Root：" + (if (s.root) "可用" else "不可用，未装 su 或未被允许"))
        lines.add("Shizuku 官方 binder：" + if (shizukuPing()) "已连接" else "未连接")
        lines.add(
            "Shizuku 直连：" + if (NbSzDirect.connected())
                NbSzDirect.route() + " v" + NbSzDirect.version() + " uid=" + NbSzDirect.uid()
            else "未连接" + if (NbSzDirect.error().isBlank()) "" else "（" + NbSzDirect.error() + "）"
        )
        lines.add("Shizuku 授权：" + if (s.shizukuGranted) "已允许本应用" else "未允许，需在其应用管理里勾选")
        lines.add(
            "Dhizuku 直连：" + if (NbDzDirect.available())
                NbDzDirect.route() + " v" + NbDzDirect.versionName()
            else "未连接" + if (NbDzDirect.error().isBlank()) "" else "（" + NbDzDirect.error() + "）"
        )
        lines.add("Dhizuku 授权：" + if (s.dhizukuGranted) "已允许本应用" else "未允许，需在其白名单里放行")
        lines.add("已装服务端：" + listOf(PKG_SHEVERY, PKG_SHIZUKU, PKG_DHIZUKU)
            .filter { isInstalled(context, it) }
            .joinToString(", ").ifBlank { "无" })
        lines.add("当前通道：" + label(s.best))
        val probe = execAny(context, "id", 8)
        lines.add("命令测试：" + label(probe.channel) + " → " + probe.output.trim().replace("\n", " ").take(120))
        return lines
    }
}
