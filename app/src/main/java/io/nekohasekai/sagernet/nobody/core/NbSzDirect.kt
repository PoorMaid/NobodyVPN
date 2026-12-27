package io.nekohasekai.sagernet.nobody.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream

object NbSzDirect {

    private val PKGS = arrayOf("com.hamondev.shevery", "moe.shizuku.privileged.api")

    private val ACTIONS = arrayOf(
        "moe.shizuku.privileged.api.SERVER",
        "com.hamondev.shevery.SERVER",
        "moe.shizuku.privileged.api.intent.action.SERVER"
    )

    private const val STUB = "moe.shizuku.server.IShizukuService\$Stub"

    private val ENV = arrayOf(
        "PATH=/sbin:/system/sbin:/system/bin:/system/xbin:/vendor/bin:/data/adb/magisk:/data/adb/ksu/bin:/data/adb/ap/bin",
        "HOME=/",
        "TMPDIR=/data/local/tmp",
        "ANDROID_DATA=/data",
        "ANDROID_ROOT=/system",
        "ANDROID_STORAGE=/storage",
        "LANG=en_US.UTF-8"
    )

    @Volatile
    private var svc: Any? = null

    @Volatile
    private var via = ""

    @Volatile
    private var lastError = ""

    @Volatile
    private var failAt = 0L

    @Volatile
    private var aliveAt = 0L

    @Volatile
    private var aliveOk = false

    fun route(): String = via

    fun error(): String = lastError

    fun describe(): String = if (svc == null) "未连接" + if (lastError.isBlank()) "" else "（" + lastError + "）" else via

    fun connected(): Boolean = svc != null && alive()

    fun alive(): Boolean {
        val now = System.currentTimeMillis()
        if (now - aliveAt < 800L) return aliveOk
        aliveOk = NbReflect.ping(svc)
        aliveAt = now
        return aliveOk
    }

    fun drop() {
        svc = null
        via = ""
        failAt = 0L
        aliveAt = 0L
        aliveOk = false
    }

    fun version(): Int = svc?.let { NbReflect.int(it, "getVersion") } ?: -1

    fun uid(): Int = svc?.let { NbReflect.int(it, "getUid") } ?: -1

    fun granted(): Boolean {
        val t = svc ?: return false
        return NbReflect.bool(t, "checkSelfPermission")
    }

    fun ask(code: Int): Boolean {
        val t = svc ?: return false
        return NbReflect.invoke(t, "requestPermission", code) != null
    }

    fun process(argv: Array<String>, dir: String, extraEnv: Array<String>): Process? {
        val t = svc ?: return null
        val env = if (extraEnv.isEmpty()) ENV else ENV + extraEnv
        val rp = NbReflect.invoke(t, "newProcess", argv, env, dir) ?: return null
        return NbRemoteProcess(rp)
    }

    fun exec(command: String, timeoutSeconds: Int = 20, dir: String = "/"): String? {
        val p = process(arrayOf("/system/bin/sh", "-c", command), dir, emptyArray()) ?: return null
        val sb = StringBuilder()
        val reader = Thread {
            runCatching {
                p.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(4096)
                    while (true) {
                        val n = r.read(buf)
                        if (n <= 0) break
                        synchronized(sb) { if (sb.length < 200000) sb.append(buf, 0, n) }
                    }
                }
            }
        }
        reader.isDaemon = true
        reader.start()
        val waiter = Thread { runCatching { p.waitFor() } }
        waiter.isDaemon = true
        waiter.start()
        runCatching { waiter.join(timeoutSeconds * 1000L) }
        if (waiter.isAlive) runCatching { p.destroy() }
        runCatching { reader.join(1200) }
        return synchronized(sb) { sb.toString() }
    }

    fun connect(context: Context?): Boolean {
        val c = context ?: return false
        if (svc != null) {
            if (alive()) return true
            svc = null
            via = ""
            lastError = "连接已断开"
        }
        val now = System.currentTimeMillis()
        if (now - failAt < 6000L) return false
        val start = System.currentTimeMillis()
        for (pkg in PKGS) {
            for (action in ACTIONS) {
                if (System.currentTimeMillis() - start > 4500L) break
                if (bindAction(c, pkg, action)) return true
            }
            if (System.currentTimeMillis() - start > 4500L) break
            if (bindServices(c, pkg)) return true
        }
        failAt = System.currentTimeMillis()
        if (lastError.isBlank()) lastError = "未找到可绑定的服务端"
        return false
    }

    private fun adopt(binder: IBinder, label: String): Boolean {
        val s = NbReflect.asInterface(STUB, binder) ?: run {
            lastError = label + " 返回的 binder 不是 IShizukuService"
            return false
        }
        val v = NbReflect.int(s, "getVersion")
        if (v < 0) {
            lastError = label + " 拿到 binder 但版本读取失败"
            return false
        }
        svc = s
        via = label
        lastError = ""
        failAt = 0L
        aliveAt = 0L
        aliveOk = true
        return true
    }

    private fun bindAction(c: Context, pkg: String, action: String): Boolean {
        val lock = Object()
        var done = false
        var ok = false
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null) ok = adopt(binder, pkg + "/" + action)
                synchronized(lock) {
                    done = true
                    lock.notifyAll()
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                svc = null
                aliveOk = false
            }
        }
        return try {
            val intent = Intent(action).setPackage(pkg)
            if (!c.bindService(intent, conn, Context.BIND_AUTO_CREATE)) {
                lastError = "bindService 拒绝：" + pkg + "/" + action
                return false
            }
            synchronized(lock) { if (!done) lock.wait(900L) }
            if (ok) true else {
                runCatching { c.unbindService(conn) }
                false
            }
        } catch (t: Throwable) {
            lastError = pkg + "/" + action + " " + t.javaClass.simpleName
            false
        }
    }

    private fun bindServices(c: Context, pkg: String): Boolean {
        val info = runCatching {
            c.packageManager.getPackageInfo(pkg, PackageManager.GET_SERVICES)
        }.getOrNull() ?: return false
        for (s in info.services ?: return false) {
            if (!s.exported) continue
            val n = (s.name ?: "").lowercase()
            if (!(n.contains("server") || n.contains("shizuku") || n.contains("service"))) continue
            if (bindComponent(c, ComponentName(pkg, s.name))) return true
        }
        return false
    }

    private fun bindComponent(c: Context, cn: ComponentName): Boolean {
        val lock = Object()
        var done = false
        var ok = false
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null) ok = adopt(binder, cn.flattenToShortString())
                synchronized(lock) {
                    done = true
                    lock.notifyAll()
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                svc = null
                aliveOk = false
            }
        }
        return try {
            if (!c.bindService(Intent().setComponent(cn), conn, Context.BIND_AUTO_CREATE)) return false
            synchronized(lock) { if (!done) lock.wait(900L) }
            if (ok) true else {
                runCatching { c.unbindService(conn) }
                false
            }
        } catch (t: Throwable) {
            lastError = cn.flattenToShortString() + " " + t.javaClass.simpleName
            false
        }
    }
}

class NbRemoteProcess(private val rp: Any) : Process() {

    private fun pipe(name: String): ParcelFileDescriptor? =
        NbReflect.invokeExact(rp, name) as? ParcelFileDescriptor

    override fun getOutputStream(): OutputStream {
        val fd = pipe("getOutputStream") ?: return object : OutputStream() {
            override fun write(b: Int) = Unit
        }
        return ParcelFileDescriptor.AutoCloseOutputStream(fd)
    }

    override fun getInputStream(): InputStream {
        val fd = pipe("getInputStream")
            ?: return ByteArrayInputStream(ByteArray(0))
        return ParcelFileDescriptor.AutoCloseInputStream(fd)
    }

    override fun getErrorStream(): InputStream {
        val fd = pipe("getErrorStream")
            ?: return ByteArrayInputStream(ByteArray(0))
        return ParcelFileDescriptor.AutoCloseInputStream(fd)
    }

    override fun waitFor(): Int {
        val direct = NbReflect.invokeExact(rp, "waitFor")
        if (direct is Number) return direct.toInt()
        NbReflect.invokeExact(rp, "waitForTimeout", 600000L, null)
        return exitValue()
    }

    override fun exitValue(): Int {
        val v = NbReflect.invokeExact(rp, "exitValue")
        if (v is Number) return v.toInt()
        throw IllegalThreadStateException("远程进程仍在运行")
    }

    override fun destroy() {
        NbReflect.invokeExact(rp, "destroy")
    }
}