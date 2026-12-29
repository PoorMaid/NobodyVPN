package io.nekohasekai.sagernet.nobody.core

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder

object NbDzDirect {

    private const val STUB = "com.rosan.dhizuku.aidl.IDhizuku\$Stub"

    private val SUFFIX = arrayOf(".dhizuku_server.provider", ".server.provider", ".dhizuku.provider")

    private val FIXED = arrayOf(
        "com.hamondev.shevery.dhizuku_server.provider",
        "com.rosan.dhizuku.server.provider",
        "com.rosan.dhizuku.dhizuku_server.provider"
    )

    private val ENV = arrayOf(
        "PATH=/sbin:/system/sbin:/system/bin:/system/xbin:/vendor/bin",
        "HOME=/",
        "TMPDIR=/data/local/tmp",
        "ANDROID_DATA=/data",
        "ANDROID_ROOT=/system",
        "LANG=en_US.UTF-8"
    )

    @Volatile
    private var svc: Any? = null

    @Volatile
    private var authority = ""

    @Volatile
    private var lastError = ""

    @Volatile
    private var failAt = 0L

    fun route(): String = if (svc == null) "" else "content://" + authority

    fun error(): String = lastError

    fun connect(context: Context?): Boolean {
        val c = context ?: return false
        if (svc != null && NbReflect.ping(svc)) return true
        svc = null
        val now = System.currentTimeMillis()
        if (now - failAt < 6000L) return false
        val start = System.currentTimeMillis()
        for (auth in candidates(c)) {
            if (System.currentTimeMillis() - start > 5000L) break
            for (method in arrayOf("client", "getBinder")) {
                val binder = call(c, auth, method) ?: continue
                val s = NbReflect.asInterface(STUB, binder) ?: continue
                if (NbReflect.int(s, "getVersionCode") >= 0) {
                    svc = s
                    authority = auth + "/" + method
                    lastError = ""
                    failAt = 0L
                    return true
                }
                lastError = auth + " 拿到 binder 但调不通"
            }
        }
        failAt = System.currentTimeMillis()
        if (lastError.isBlank()) lastError = "没有可用的 Dhizuku provider"
        return false
    }

    fun available(): Boolean = svc != null && NbReflect.ping(svc)

    fun versionName(): String = svc?.let { NbReflect.invokeExact(it, "getVersionName") as? String } ?: ""

    fun versionCode(): Int = svc?.let { NbReflect.int(it, "getVersionCode") } ?: -1

    fun granted(): Boolean = svc?.let { NbReflect.bool(it, "isPermissionGranted") } ?: false

    fun ask(): Boolean {
        val t = svc ?: return false
        return NbReflect.invokeExact(t, "requestPermission", null) != null
    }

    fun process(argv: Array<String>, dir: String, extraEnv: Array<String> = emptyArray()): Process? {
        val t = svc ?: return null
        val env = if (extraEnv.isEmpty()) ENV else ENV + extraEnv
        val rp = NbReflect.invoke(t, "remoteProcess", argv, env, dir) ?: return null
        return NbRemoteProcess(rp)
    }

    private fun candidates(c: Context): List<String> {
        val out = ArrayList<String>()
        runCatching {
            val dpm = c.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            dpm?.activeAdmins?.forEach { admin ->
                SUFFIX.forEach { s ->
                    val auth = admin.packageName + s
                    if (!out.contains(auth)) out.add(auth)
                }
            }
        }
        FIXED.forEach { if (!out.contains(it)) out.add(it) }
        return out
    }

    private fun call(c: Context, auth: String, method: String): IBinder? {
        val input = Bundle()
        input.putBinder("dhizuku_binder", Binder())
        input.putInt("uid", android.os.Process.myUid())
        val holder = arrayOfNulls<Bundle>(1)
        val failed = arrayOfNulls<Throwable>(1)
        val worker = Thread {
            runCatching {
                holder[0] = c.contentResolver.call(Uri.parse("content://" + auth), method, null, input)
            }.onFailure { failed[0] = it }
        }
        worker.isDaemon = true
        worker.start()
        runCatching { worker.join(1500L) }
        if (worker.isAlive) {
            lastError = auth + "/" + method + " 1.5 秒无响应"
            return null
        }
        failed[0]?.let {
            lastError = auth + "/" + method + " " + it.javaClass.simpleName
            return null
        }
        val bundle = holder[0] ?: return null
        runCatching { bundle.classLoader = NbDzDirect::class.java.classLoader }
        runCatching { bundle.getBinder("dhizuku_binder") }.getOrNull()?.let { return it }
        for (key in bundle.keySet()) {
            runCatching { bundle.getBinder(key) }.getOrNull()?.let { return it }
        }
        return null
    }
}