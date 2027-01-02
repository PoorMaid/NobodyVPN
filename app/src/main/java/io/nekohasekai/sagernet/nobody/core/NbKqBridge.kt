package io.nekohasekai.sagernet.nobody.core

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Vibrator
import android.util.Base64
import android.webkit.JavascriptInterface
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.nobody.NbUi
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class NbKqBridge(
    private val activity: Activity,
    private val item: NbKqStore.App,
    private val onOpenProgram: (String, String) -> Unit,
    private val onProblem: (String) -> Unit = {},
) {

    private val kv = NbKqStore.kvPrefs(item.pkg)

    @JavascriptInterface
    fun call(name: String, params: String): String {
        val input = runCatching { JSONObject(params.ifBlank { "{}" }) }.getOrElse { JSONObject() }
        return try {
            ok(handle(name, input))
        } catch (e: Throwable) {
            err(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun gate(key: String) {
        val reason = NbKqStore.gate(item.pkg, key) ?: return
        throw IllegalStateException(reason)
    }

    private fun gateFile(input: JSONObject) {
        val scope = input.optString("scope", "app")
        if (scope == "app") {
            gate("cap.file_app")
            return
        }
        val declared = NbKqStore.declaredPermissions(item.pkg)
        if (declared.isNotEmpty()) {
            if (NbKqStore.deniedPermissions(item.pkg).contains("cap.file_shared")) {
                throw IllegalStateException("你在本机关掉了这个程序的共享存储权限，到快程序菜单里可以重新打开")
            }
            val allowed = declared.contains("cap.file_shared") ||
                declared.contains("sys.storage") ||
                declared.contains("cap.file_app") ||
                !NbKqStore.strictPermissions()
            if (!allowed) {
                throw IllegalStateException(
                    "这个程序只申请了应用内文件权限（cap.file_app / sys.storage 都没有），不能读手机共享存储；可在快程序菜单里把权限模式改成宽松"
                )
            }
        }
        if (scope == "shared" || scope == "device") {
            val root = NbKqStore.sharedRoot()
            if (root.dir == null) {
                throw IllegalStateException(root.reason + "；到快程序页顶部点「去开启」给本应用「所有文件访问」权限后重试")
            }
        }
    }

    private fun handle(name: String, input: JSONObject): Any? = when (name) {
        "app.info" -> appInfo()
        "app.arg" -> item.pkg
        "file.list" -> gateFile(input).let { fileList(input) }
        "file.read" -> gateFile(input).let { fileRead(input) }
        "file.write" -> gateFile(input).let { fileWrite(input) }
        "file.exists" -> gateFile(input).let { JSONObject().put("exists", resolve(input, true)?.exists() == true) }
        "file.mkdir" -> {
            gateFile(input)
            val target = resolve(input, true)
            JSONObject().put("ok", target?.let { it.exists() || it.mkdirs() } == true)
        }
        "file.delete" -> {
            gateFile(input)
            val target = resolve(input, true)
            JSONObject().put("ok", target != null && (!target.exists() || target.deleteRecursively()))
        }
        "file.stat" -> gateFile(input).let { fileStat(input) }
        "file.probe" -> JSONObject()
            .put("lines", JSONArray(NbKqStore.storageProbe()))
            .put("accessible", NbKqStore.sharedAccessible())
            .put("root", NbKqStore.sharedRoot().path)
        "kv.get" -> JSONObject().put("value", kv.getString(key(input), "") ?: "")
        "kv.set" -> {
            kv.edit().putString(key(input), input.optString("value", "")).apply()
            JSONObject().put("ok", true)
        }
        "kv.del" -> {
            kv.edit().remove(key(input)).apply()
            JSONObject().put("ok", true)
        }
        "kv.keys" -> {
            val array = JSONArray()
            for (k in kv.all.keys) array.put(k)
            JSONObject().put("keys", array)
        }
        "kv.all" -> {
            val data = JSONObject()
            for ((k, value) in kv.all) if (value is String) data.put(k, value)
            JSONObject().put("data", data)
        }
        "kv.size" -> JSONObject().put("bytes", kv.all.keys.sumOf { (kv.all[it] as? String)?.length ?: 0 })
        "ui.toast" -> {
            gate("cap.ui")
            val text = input.optString("text")
            ui { io.nekohasekai.sagernet.nobody.NbUi.toast(activity, text) }
            JSONObject().put("ok", true)
        }
        "ui.vibrate" -> {
            gate("cap.ui")
            gate("cap.vibrate")
            val ms = input.optLong("ms", 18L).coerceIn(1L, 2000L)
            runCatching {
                val vibrator = activity.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= 26) {
                    vibrator.vibrate(android.os.VibrationEffect.createOneShot(ms, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(ms)
                }
            }
            JSONObject().put("ok", true)
        }
        "ui.clip.get" -> {
            gate("cap.clip_read")
            JSONObject().put("text", clipGet())
        }
        "ui.clip.set" -> {
            gate("cap.clip_write")
            val text = input.optString("text")
            ui { clipSet(text) }
            JSONObject().put("ok", true)
        }
        "ui.notify" -> {
            gate("cap.ui")
            val title = input.optString("title", item.name)
            val text = input.optString("text")
            val event = JSONObject()
                .put("type", "notify")
                .put("title", title)
                .put("text", text)
                .put("at", System.currentTimeMillis())
            NbKqStore.putPendingNotify(item.pkg, event.toString())
            val shown = NbKqNotify.notify(activity, title, text, event.toString(), item.pkg)
            if (!shown) ui { io.nekohasekai.sagernet.nobody.NbUi.toast(activity, if (title.isBlank()) text else title + " · " + text) }
            JSONObject().put("ok", true).put("system", shown)
        }
        "ui.notify.pending" -> {
            val pending = NbKqStore.takePendingNotify(item.pkg)
            if (pending.isNullOrBlank()) JSONObject().put("event", JSONObject.NULL)
            else JSONObject().put("event", runCatching { JSONObject(pending) }.getOrElse { JSONObject.NULL })
        }
        "sys.info" -> sysInfo()
        "sys.storage" -> storageInfo()
        "sys.open" -> {
            gate("sys.open")
            val target = input.optString("target")
            JSONObject().put("ok", openSetting(target))
        }
        "store.usage" -> {
            gate("sys.storage")
            storeUsage()
        }
        "dev.screen" -> screen()
        "dev.net_state" -> netState()
        "dev.settings" -> {
            kv.edit().putString("setting_" + input.optString("key"), input.optString("value")).apply()
            JSONObject().put("ok", true)
        }
        "dev.settings_get" -> JSONObject().put("value", kv.getString("setting_" + input.optString("key"), "") ?: "")
        "app.list" -> {
            gate("cap.app_list")
            appList(input.optString("filter"))
        }
        "program.list" -> {
            gate("cap.program")
            programList()
        }
        "program.open" -> {
            gate("cap.program")
            val id = input.optString("id")
            val arg = input.optString("arg")
            ui { onOpenProgram(id, arg) }
            JSONObject().put("ok", true)
        }
        "program.link" -> {
            gate("cap.program")
            val target = input.optString("target")
            val arg = input.optString("arg")
            ui { onOpenProgram(target, arg) }
            JSONObject().put("ok", true)
        }
        "hash.sha256" -> JSONObject().put("hex", sha256(input.optString("text")))
        "net.http" -> {
            gate("cap.http")
            http(input)
        }
        "app.stop" -> {
            gate("cap.app_stop")
            stopApp(input.optString("pkg"))
        }
        "app.uninstall" -> {
            gate("cap.app_uninstall")
            uninstallApp(input.optString("pkg"))
        }
        "dev.awake" -> {
            gate("cap.keepawake")
            keepAwake(input.optLong("ms", 600000L))
        }
        "dev.wallpaper" -> {
            gate("sys.wallpaper")
            setWallpaper(input)
        }
        "shell.exec" -> shellExec(input)
        "log.write" -> {
            logWrite(input.optString("level", "info"), input.optString("text", ""))
            JSONObject().put("ok", true)
        }
        "app.exit" -> {
            ui { activity.finish() }
            JSONObject().put("ok", true)
        }
        else -> throw IllegalArgumentException("不支持的框架调用：" + name)
    }

    private fun ok(data: Any?): String {
        val root = JSONObject()
        root.put("data", data ?: JSONObject())
        return root.toString()
    }

    private fun err(message: String): String {
        val root = JSONObject()
        root.put("err", message)
        return root.toString()
    }

    private fun ui(block: () -> Unit) {
        activity.runOnUiThread { runCatching { block() } }
    }


    private fun stopApp(pkg: String): JSONObject {
        if (pkg.isBlank()) throw IllegalArgumentException("没有给出包名")
        if (pkg == activity.packageName) throw IllegalArgumentException("不能停止宿主本身")
        val result = NbPriv.execAny(activity, "am force-stop " + pkg, 12, "/")
        if (!result.ok) {
            throw IllegalStateException("停止失败（" + NbPriv.label(result.channel) + "）：" + result.output.take(160))
        }
        return JSONObject().put("ok", true).put("via", NbPriv.label(result.channel))
    }

    private fun uninstallApp(pkg: String): JSONObject {
        if (pkg.isBlank()) throw IllegalArgumentException("没有给出包名")
        val intent = Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:" + pkg))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ui { activity.startActivity(intent) }
        return JSONObject().put("ok", true).put("confirm", true)
    }

    private fun keepAwake(ms: Long): JSONObject {
        val window = activity.window ?: throw IllegalStateException("窗口还没准备好")
        val hold = ms.coerceIn(1000L, 6L * 3600L * 1000L)
        ui { window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        NbUi.postDelayedAlive(activity, hold) {
            runCatching { window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        return JSONObject().put("ok", true).put("ms", hold)
    }

    private fun setWallpaper(input: JSONObject): JSONObject {
        val file = resolve(input, false) ?: throw IllegalArgumentException("壁纸路径不在允许范围内")
        if (!file.exists() || file.isDirectory) throw IllegalArgumentException("找不到这个图片：" + input.optString("path"))
        val manager = android.app.WallpaperManager.getInstance(activity)
        val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
            ?: throw IllegalStateException("这张图解不出来：" + file.name)
        val done = CountDownLatch(1)
        var failure: String? = null
        Thread {
            runCatching { manager.setBitmap(bitmap) }
                .onFailure { failure = it.message ?: it.javaClass.simpleName }
            bitmap.recycle()
            done.countDown()
        }.start()
        done.await(8, TimeUnit.SECONDS)
        failure?.let { throw IllegalStateException("设置壁纸失败：" + it) }
        return JSONObject().put("ok", true)
    }

    private fun shellExec(input: JSONObject): JSONObject {
        val cmd = input.optString("cmd").trim()
        if (cmd.isEmpty()) throw IllegalArgumentException("命令是空的")
        if (cmd.length > 4000) throw IllegalArgumentException("命令太长")
        val via = input.optString("via", "auto").lowercase()
        val timeout = input.optInt("timeout", 20000).coerceIn(1000, 60000) / 1000
        val channel = when (via) {
            "app", "local" -> {
                gate("cap.shell_app")
                NbPriv.APP
            }
            "root", "su" -> {
                gate("cap.shell_root")
                NbPriv.ROOT
            }
            "shizuku" -> {
                gate("cap.shell_shell")
                NbPriv.SHIZUKU
            }
            "dhizuku" -> {
                gate("cap.shell_shell")
                NbPriv.DHIZUKU
            }
            else -> {
                gate("cap.shell_app")
                NbPriv.best(activity)
            }
        }
        val result = if (channel == NbPriv.APP) {
            NbPriv.exec(activity, cmd, NbPriv.APP, timeout, activity.filesDir.absolutePath)
        } else {
            NbPriv.exec(activity, cmd, channel, timeout, "/")
        }
        return JSONObject()
            .put("out", result.output)
            .put("err", "")
            .put("code", result.code)
            .put("ok", result.ok)
            .put("via", NbPriv.label(result.channel))
    }

    private fun logWrite(level: String, text: String) {
        if (text.isBlank()) return
        runCatching {
            val dir = NbKqStore.dataDir(item.pkg)
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "run.log")
            if (file.exists() && file.length() > 256L * 1024L) file.delete()
            val stamp = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            file.appendText(stamp + " [" + level + "] " + text.take(400) + "\n")
        }
    }

    private fun appInfo(): JSONObject {
        val perms = JSONObject()
        val manifest = NbKqStore.manifest(item.pkg)
        val declared = manifest?.optJSONArray("permissions")
        if (declared != null) {
            for (index in 0 until declared.length()) perms.put(declared.optString(index), true)
        }
        if (perms.length() == 0) for (p in item.perms) perms.put(p, true)
        return JSONObject()
            .put("id", item.pkg)
            .put("name", item.name)
            .put("version", item.version)
            .put("versionCode", item.vcode)
            .put("host", "NobodyVPN " + hostVersion())
            .put("arg", "")
            .put("perms", perms)
            .put("strict", NbKqStore.strictPermissions())
            .put("denied", JSONArray(NbKqStore.deniedPermissions(item.pkg).toList()))
    }

    private fun storageInfo(): JSONObject {
        val roots = JSONArray()
        roots.put(JSONObject().put("label", "内部存储").put("path", NbKqStore.storageRoot().absolutePath).put("scope", "shared"))
        roots.put(JSONObject().put("label", "程序目录").put("path", NbKqStore.sharedDir().absolutePath).put("scope", "store"))
        roots.put(JSONObject().put("label", "程序私有").put("path", NbKqStore.dataDir(item.pkg).absolutePath).put("scope", "app"))
        return JSONObject()
            .put("allowed", NbKqStore.sharedAccessible())
            .put("roots", roots)
            .put("free", NbKqStore.storageRoot().usableSpace)
            .put("total", NbKqStore.storageRoot().totalSpace)
    }

    private fun hostVersion(): String = runCatching {
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    private fun scopeRoot(input: JSONObject): File {
        val scope = input.optString("scope", "app")
        return when (scope) {
            "shared" -> NbKqStore.sharedRoot().dir ?: throw IllegalStateException(
                NbKqStore.sharedRoot().reason.ifBlank { "手机共享存储读不出来" }
            )
            "store" -> NbKqStore.sharedDir()
            "device" -> File("/")
            else -> NbKqStore.dataDir(item.pkg)
        }
    }

    private fun resolve(input: JSONObject, createParent: Boolean = false): File? {
        val root = scopeRoot(input)
        val raw = input.optString("path", "")
        val clean = raw.trimStart('/')
        val target = if (clean.isEmpty()) root else File(root, clean)
        if (createParent) target.parentFile?.mkdirs()
        val rootPath = root.canonicalPath
        val targetPath = target.canonicalPath
        if (!targetPath.startsWith(rootPath)) return null
        return target
    }

    private fun key(input: JSONObject): String = input.optString("key")

    private fun fileList(input: JSONObject): JSONObject {
        val dir = resolve(input) ?: throw IllegalArgumentException("路径不在允许范围内")
        val items = JSONArray()
        val files = dir.listFiles()
        if (files == null) {
            val reason = if (dir.exists()) "这个目录读不出来，系统拒绝了访问：" + dir.absolutePath
            else "目录不存在：" + dir.absolutePath
            notice(reason)
            return JSONObject()
                .put("path", input.optString("path", ""))
                .put("root", dir.absolutePath)
                .put("items", items)
                .put("warn", reason)
        }
        for (file in files.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))) {
            items.put(
                JSONObject()
                    .put("name", file.name)
                    .put("dir", file.isDirectory)
                    .put("size", file.length())
                    .put("time", file.lastModified())
            )
        }
        val response = JSONObject()
            .put("path", input.optString("path", ""))
            .put("root", dir.absolutePath)
            .put("items", items)
        if (items.length() == 0) {
            response.put("warn", "根目录 " + dir.absolutePath + " 里没有任何条目")
        }
        return response
    }

    private fun notice(text: String) {
        runCatching { onProblem(text) }
        runCatching { logWrite("error", "文件访问失败：" + text) }
    }

    private fun fileRead(input: JSONObject): JSONObject {
        val file = resolve(input) ?: throw IllegalArgumentException("路径不在允许范围内")
        if (!file.exists() || file.isDirectory) throw IllegalArgumentException("文件不存在：" + input.optString("path"))
        val total = file.length()
        if (input.optBoolean("meta", false)) {
            return JSONObject().put("total", total).put("cap", READ_CAP).put("big", total > READ_CAP)
        }
        val offset = input.optLong("offset", 0L).coerceAtLeast(0L)
        val length = input.optLong("length", READ_CAP.toLong()).coerceAtMost(READ_CAP.toLong())
        val bytes = file.inputStream().use { stream ->
            stream.skip(offset)
            val buffer = ByteArray(length.toInt().coerceAtLeast(0))
            var read = 0
            while (read < buffer.size) {
                val step = stream.read(buffer, read, buffer.size - read)
                if (step <= 0) break
                read += step
            }
            if (read == buffer.size) buffer else buffer.copyOf(read)
        }
        val result = JSONObject()
            .put("size", bytes.size)
            .put("total", total)
            .put("offset", offset)
            .put("cap", READ_CAP)
        if (input.optBoolean("b64", true)) {
            result.put("base64", Base64.encodeToString(bytes, Base64.NO_WRAP))
        } else {
            result.put("text", String(bytes, Charsets.UTF_8))
        }
        return result
    }

    private fun fileWrite(input: JSONObject): JSONObject {
        val file = resolve(input, true) ?: throw IllegalArgumentException("路径不在允许范围内")
        val b64 = input.optString("base64", "")
        val data = input.optString("data", "")
        if (b64.isNotBlank()) {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            FileOutputStream(file).use { it.write(bytes) }
        } else {
            file.writeText(data)
        }
        return JSONObject().put("ok", true).put("size", file.length())
    }

    private fun fileStat(input: JSONObject): JSONObject {
        val file = resolve(input) ?: throw IllegalArgumentException("路径不在允许范围内")
        return JSONObject()
            .put("exists", file.exists())
            .put("dir", file.isDirectory)
            .put("size", file.length())
            .put("time", file.lastModified())
    }

    private fun clipGet(): String {
        var result = ""
        val latch = CountDownLatch(1)
        ui {
            runCatching {
                val manager = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                result = manager.primaryClip?.getItemAt(0)?.coerceToText(activity)?.toString() ?: ""
            }
            latch.countDown()
        }
        runCatching { latch.await(400, TimeUnit.MILLISECONDS) }
        return result
    }

    private fun clipSet(text: String) {
        val manager = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(item.name, text))
    }

    private fun sysInfo(): JSONObject = JSONObject()
        .put("sdk", Build.VERSION.SDK_INT)
        .put("release", Build.VERSION.RELEASE ?: "")
        .put("brand", Build.BRAND ?: "")
        .put("model", Build.MODEL ?: "")
        .put("abis", JSONArray(Build.SUPPORTED_ABIS.toList()))
        .put("host", app.packageName)

    private fun openSetting(target: String): Boolean {
        val action = when (target) {
            "wifi" -> android.provider.Settings.ACTION_WIFI_SETTINGS
            "settings" -> android.provider.Settings.ACTION_SETTINGS
            "app" -> android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
            "display" -> android.provider.Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> android.provider.Settings.ACTION_SOUND_SETTINGS
            "storage" -> android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            else -> android.provider.Settings.ACTION_SETTINGS
        }
        return runCatching {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (target == "app") intent.data = android.net.Uri.parse("package:" + app.packageName)
            activity.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun storeUsage(): JSONObject {
        val root = File("/data")
        val total = root.totalSpace
        val free = root.usableSpace
        return JSONObject()
            .put("total", total)
            .put("free", free)
            .put("used", total - free)
            .put("app", NbKqStore.sizeOnDisk(item.pkg))
            .put("shared", NbKqStore.sharedDir().canonicalPath)
    }

    private fun screen(): JSONObject {
        val metrics = activity.resources.displayMetrics
        return JSONObject()
            .put("w", metrics.widthPixels)
            .put("h", metrics.heightPixels)
            .put("density", metrics.density)
            .put("dp", (metrics.widthPixels / metrics.density).toInt())
    }

    private fun netState(): JSONObject {
        val manager = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        var connected = false
        var wifi = false
        var type = "无网络"
        if (Build.VERSION.SDK_INT >= 23) {
            val network = manager.activeNetwork
            val caps = network?.let { manager.getNetworkCapabilities(it) }
            if (caps != null) {
                connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                type = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "移动数据"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "有线"
                    else -> "其他"
                }
            }
        }
        return JSONObject().put("connected", connected).put("wifi", wifi).put("type", type)
    }

    private fun appList(filter: String): JSONObject {
        val items = JSONArray()
        val packageManager = activity.packageManager
        val packages = runCatching { packageManager.getInstalledPackages(0) }.getOrDefault(emptyList())
        val key = filter.lowercase()
        for (info in packages) {
            val label = runCatching { info.applicationInfo?.loadLabel(packageManager)?.toString() }.getOrNull() ?: info.packageName
            if (key.isNotEmpty() && !info.packageName.lowercase().contains(key) && !label.lowercase().contains(key)) continue
            items.put(JSONObject().put("pkg", info.packageName).put("name", label))
            if (items.length() >= 400) break
        }
        return JSONObject().put("items", items)
    }

    private fun programList(): JSONObject {
        val items = JSONArray()
        for (other in NbKqStore.installedApps()) {
            items.put(JSONObject().put("id", other.pkg).put("name", other.name).put("version", other.version))
        }
        return JSONObject().put("items", items)
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { String.format("%02x", it) }
    }

    private fun http(input: JSONObject): JSONObject {
        val url = input.optString("url")
        if (url.isBlank()) throw IllegalArgumentException("缺少请求地址")
        val method = input.optString("method", "GET").uppercase()
        val headers = input.optJSONObject("headers")
        val body = input.optString("body", "")
        val builder = Request.Builder().url(url)
        if (headers != null) {
            for (key in headers.keys()) builder.header(key, headers.optString(key))
        }
        if (builder.build().header("User-Agent") == null) builder.header("User-Agent", NbWebHost.UA)
        val request = when (method) {
            "POST" -> builder.post(body.toRequestBody("application/json; charset=utf-8".toMediaType())).build()
            "PUT" -> builder.put(body.toRequestBody("application/json; charset=utf-8".toMediaType())).build()
            "DELETE" -> builder.delete().build()
            else -> builder.get().build()
        }
        NbHttp.plain.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            val headerObject = JSONObject()
            for ((name, value) in response.headers) headerObject.put(name, value)
            return JSONObject()
                .put("status", response.code)
                .put("headers", headerObject)
                .put("text", if (text.length > 2_000_000) text.substring(0, 2_000_000) else text)
                .put("size", text.length)
        }
    }

    companion object {
        const val READ_CAP = 8 * 1024 * 1024
    }
}
