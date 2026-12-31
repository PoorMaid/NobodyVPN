package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import okhttp3.Request
import java.io.File

object NbLinux {

    private const val ALPINE = "3.20.3"
    private const val BRANCH = "v3.20"

    private val APK_SOURCES = arrayOf(
        "https://mirrors.aliyun.com/alpine/" + BRANCH + "/main",
        "https://mirrors.aliyun.com/alpine/" + BRANCH + "/community",
        "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/main",
        "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/community"
    )

    private val lock = java.util.concurrent.locks.ReentrantLock()

    fun <T> withLock(block: () -> T): T {
        lock.lock()
        return try {
            block()
        } finally {
            lock.unlock()
        }
    }

    private fun archTag(): String {
        val abis = android.os.Build.SUPPORTED_ABIS ?: return ""
        return if (abis.any { it.equals("arm64-v8a", true) }) "aarch64" else ""
    }

    private fun mirrors(): Array<String> {
        val tag = archTag()
        val name = "alpine-minirootfs-" + ALPINE + "-" + tag + ".tar.gz"
        return arrayOf(
            "https://mirrors.aliyun.com/alpine/" + BRANCH + "/releases/" + tag + "/" + name,
            "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/releases/" + tag + "/" + name,
            "https://mirrors.nju.edu.cn/alpine/" + BRANCH + "/releases/" + tag + "/" + name
        )
    }

    data class Progress(val percent: Int, val message: String)

    fun base(context: Context): File = File(context.filesDir, "linux")

    fun rootfs(context: Context): File = File(base(context), "rootfs")

    fun archive(context: Context): File = File(File(base(context), "cache"), "alpine.tar.gz")

    fun proot(context: Context): File = File(context.applicationInfo.nativeLibraryDir, "libproot.so")

    fun loader(context: Context): File = File(context.applicationInfo.nativeLibraryDir, "libproot_loader.so")

    fun libDir(context: Context): File = File(base(context), "lib")

    private const val LIB_TALLOC = "libtalloc.so.2"
    private const val LIB_SHMEM = "libandroid-shmem.so"

    fun ensureLibs(context: Context): String {
        val dir = libDir(context)
        val report = StringBuilder()
        runCatching { if (!dir.exists()) dir.mkdirs() }
        val srcDir = File(context.applicationInfo.nativeLibraryDir)
        for (name in arrayOf(LIB_TALLOC, LIB_SHMEM)) {
            val dst = File(dir, name)
            if (dst.exists() && dst.length() > 0L) {
                dst.setReadable(true, false)
                report.append(name).append(":已就绪 ")
                continue
            }
            val fromAssets = copyFromAssets(context, "linuxlib/arm64/" + name, dst)
            if (fromAssets) {
                report.append(name).append(":解包 ")
                continue
            }
            val alias = if (name == LIB_TALLOC) "libtalloc.so" else name
            val copied = copyLib(srcDir, alias, dst)
            if (copied) {
                report.append(name).append(":解包 ")
            } else {
                report.append(name).append(":缺失 ")
            }
        }
        val talloc = File(dir, LIB_TALLOC)
        val tallocAlias = File(dir, "libtalloc.so")
        if (talloc.length() > 0L && tallocAlias.length() != talloc.length()) {
            runCatching {
                talloc.inputStream().use { input -> tallocAlias.outputStream().use { output -> input.copyTo(output) } }
                tallocAlias.setReadable(true, false)
            }
        }
        return report.toString().trim()
    }

    private fun copyFromAssets(context: Context, path: String, dst: File): Boolean = runCatching {
        val stream = context.assets.open(path)
        stream.use { input -> dst.outputStream().use { output -> input.copyTo(output) } }
        dst.setReadable(true, false)
        dst.length() > 0L
    }.getOrDefault(false)

    private fun copyLib(srcDir: File, srcName: String, dst: File): Boolean = runCatching {
        val src = File(srcDir, srcName)
        if (!src.exists() || src.length() <= 0L) return false
        src.inputStream().use { input -> dst.outputStream().use { output -> input.copyTo(output) } }
        dst.setReadable(true, false)
        true
    }.getOrDefault(false)

    fun libsReady(context: Context): Boolean {
        val dir = libDir(context)
        return File(dir, LIB_TALLOC).length() > 0L && File(dir, LIB_SHMEM).length() > 0L
    }

    fun repairLibs(context: Context): String {
        runCatching {
            val dir = libDir(context)
            File(dir, LIB_TALLOC).delete()
            File(dir, LIB_SHMEM).delete()
        }
        return ensureLibs(context)
    }

    fun diagnose(context: Context): String {
        ensureLibs(context)
        val dir = libDir(context)
        val bin = context.applicationInfo.nativeLibraryDir
        val lines = ArrayList<String>()
        lines.add("proot " + (if (proot(context).exists()) "在" else "缺") + " · loader " + (if (loader(context).exists()) "在" else "缺"))
        lines.add("依赖库 " + (dir.list()?.sorted()?.joinToString(" ") ?: "无"))
        lines.add("库路径 " + dir.absolutePath)
        val probe = runCatching {
            val p = ProcessBuilder("/system/bin/sh", "-c", "ls -l " + NbPriv.quote(dir.absolutePath)).redirectErrorStream(true).start()
            p.inputStream.bufferedReader().use { it.readText() }.trim()
        }.getOrDefault("")
        if (probe.isNotEmpty()) lines.add(probe)
        lines.add("原生目录 " + bin)
        return lines.joinToString("\n")
    }

    fun abiSupported(): Boolean = archTag().isNotEmpty()

    fun freeSpace(context: Context): Long {
        val dir = if (base(context).exists()) base(context) else context.filesDir
        return runCatching { dir.usableSpace }.getOrDefault(0L)
    }

    fun spaceEnough(context: Context): Boolean = freeSpace(context) > 320L * 1024 * 1024

    @Volatile
    private var sizeCache = 0L
    @Volatile
    private var sizeCacheAt = 0L

    fun invalidateSize() {
        sizeCacheAt = 0L
    }

    fun cachedSize(context: Context): Long {
        val now = System.currentTimeMillis()
        if (now - sizeCacheAt < 60_000L) return sizeCache
        sizeCache = dirSize(rootfs(context))
        sizeCacheAt = now
        return sizeCache
    }

    fun logFile(context: Context): File = File(base(context), "linux.log")

    fun installed(context: Context): Boolean =
        proot(context).exists() && complete(rootfs(context))

    fun complete(root: File): Boolean {
        if (!File(root, "etc/alpine-release").exists()) return false
        if (!File(root, "bin/busybox").exists()) return false
        if (!File(root, "usr/bin/env").exists()) return false
        return count(root) > 400
    }

    private fun count(root: File, depth: Int = 0): Int {
        if (depth > 6) return 0
        val list = runCatching { root.listFiles() }.getOrNull() ?: return 0
        var total = list.size
        for (item in list) {
            if (total > 500) return total
            if (item.isDirectory) total += count(item, depth + 1)
        }
        return total
    }

    private fun dirSize(file: File, depth: Int = 0): Long {
        if (depth > 5) return 0L
        val list = runCatching { file.listFiles() }.getOrNull() ?: return 0L
        var total = 0L
        for (item in list) {
            total += if (item.isDirectory) dirSize(item, depth + 1) else item.length()
            if (total > 4L * 1024 * 1024) return total
        }
        return total
    }

    fun version(context: Context): String =
        runCatching { File(rootfs(context), "etc/alpine-release").readText().trim() }.getOrDefault("")

    fun startArgv(context: Context): Array<String> {
        val root = rootfs(context).absolutePath
        return arrayOf(
            proot(context).absolutePath,
            "--link2symlink",
            "-0",
            "-r", root,
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            "-b", "/storage",
            "-b", "/sdcard",
            "-w", "/root",
            "/usr/bin/env", "-i",
            "HOME=/root",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            "/bin/sh", "-l"
        )
    }

    fun startEnv(context: Context): Array<String> {
        ensureLibs(context)
        val dir = libDir(context)
        val preload = File(dir, LIB_TALLOC).absolutePath + ":" + File(dir, LIB_SHMEM).absolutePath
        return arrayOf(
            "PROOT_LOADER=" + loader(context).absolutePath,
            "PROOT_TMP_DIR=" + File(base(context), "tmp").absolutePath,
            "PROOT_NO_SECCOMP=1",
            "LD_LIBRARY_PATH=" + dir.absolutePath + ":" + context.applicationInfo.nativeLibraryDir,
            "LD_PRELOAD=" + preload,
        )
    }

    fun install(context: Context, onProgress: (Progress) -> Unit): String =
        withLock { installLocked(context, onProgress) }

    private fun installLocked(context: Context, onProgress: (Progress) -> Unit): String {
        val base = base(context)
        val cache = File(base, "cache")
        val root = rootfs(context)
        if (!base.exists() && !base.mkdirs()) return "无法创建环境目录"
        if (!cache.exists() && !cache.mkdirs()) return "无法创建缓存目录"
        File(base, "tmp").mkdirs()
        if (!abiSupported()) return "这台设备的 CPU 是 32 位，装不了 64 位 Linux 环境"
        if (!spaceEnough(context)) return "可用空间不足，至少需要 320MB"
        if (!proot(context).exists()) return "缺少 proot 组件，请重新安装应用"
        if (!loader(context).exists()) return "缺少 proot 加载器，请重新安装应用"
        ensureLibs(context)
        if (!libsReady(context)) return "缺少 proot 依赖库，请点「诊断」重建依赖后再装"

        val tar = archive(context)
        if (!tar.exists() || tar.length() < 1024L * 512L) {
            var lastError = ""
            var done = false
            for ((index, url) in mirrors().withIndex()) {
                onProgress(Progress(8 + index * 6, "正在下载镜像源 " + (index + 1)))
                val error = download(context, url, tar, onProgress)
                if (error.isEmpty()) {
                    done = true
                    break
                }
                lastError = error
                runCatching { tar.delete() }
            }
            if (!done) return "镜像源下载失败：" + lastError
        }

        onProgress(Progress(58, "正在解包根文件系统"))
        if (root.exists()) {
            runCatching { root.deleteRecursively() }
        }
        if (!root.mkdirs()) return "无法创建根文件系统目录"
        val unpack = unpack(context, tar, root)
        if (unpack.isNotEmpty()) return unpack

        onProgress(Progress(86, "正在写入运行配置"))
        File(root, "etc").mkdirs()
        runCatching {
            File(root, "etc/resolv.conf").writeText("nameserver 223.5.5.5\nnameserver 8.8.8.8\n")
        }
        runCatching {
            File(root, "etc/apk/repositories").writeText(APK_SOURCES.joinToString("\n") + "\n")
        }
        runCatching {
            val profile = File(root, "root/.profile")
            if (!profile.exists()) profile.parentFile?.mkdirs()
            profile.writeText(
                "export PS1='\\u@\\h:\\w\\$ '\n" +
                    "alias ll='ls -l'\n" +
                    "alias ap='apk'\n"
            )
        }
        runCatching { File(root, "root").mkdirs() }
        if (!complete(root)) return "解包结果不完整，请重试"
        onProgress(Progress(92, "正在自检环境"))
        val check = execIn(context, "cat /etc/alpine-release", 60)
        if (!check.ok || check.output.isBlank()) {
            return "解包完成但环境起不来：" + check.output.trim().take(160)
        }
        onProgress(Progress(100, "环境就绪"))
        return ""
    }

    private fun download(context: Context, url: String, target: File, onProgress: (Progress) -> Unit): String {
        return runCatching {
            val request = Request.Builder().url(url).header("User-Agent", "NobodyVPN").build()
            NbHttp.api.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return "HTTP " + response.code
                val body = response.body ?: return "响应为空"
                val total = body.contentLength()
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        var lastPercent = -1
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            written += read
                            if (total > 0) {
                                val percent = (12 + written * 44 / total).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(Progress(percent, "正在下载根文件系统 " + (written / 1024 / 1024) + "MB / " + (total / 1024 / 1024) + "MB"))
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }
            ""
        }.getOrElse { it.message ?: it.javaClass.simpleName }
    }

    private fun unpack(context: Context, tar: File, root: File): String {
        val attempts = arrayOf(
            arrayOf("/system/bin/tar", "-xzf", tar.absolutePath, "-C", root.absolutePath, "-o", "--no-same-owner"),
            arrayOf("/system/bin/tar", "-xzf", tar.absolutePath, "-C", root.absolutePath, "-o"),
            arrayOf("/system/bin/toybox", "tar", "-xzf", tar.absolutePath, "-C", root.absolutePath, "-o"),
            arrayOf("/system/bin/sh", "-c", "cd " + NbPriv.quote(root.absolutePath) + " && tar -xzf " + NbPriv.quote(tar.absolutePath) + " -o")
        )
        var last = ""
        for (argv in attempts) {
            val result = runApp(context, argv, emptyArray(), 300)
            last = result.output
            if (complete(root)) return ""
        }
        return "解包失败：" + last.trim().lineSequence().take(4).joinToString(" ").take(240)
    }

    fun runApp(
        context: Context,
        argv: Array<String>,
        env: Array<String> = emptyArray(),
        timeoutSeconds: Int = 300,
    ): NbPriv.Result {
        val process = NbPriv.process(context, argv, NbPriv.APP, "/", env)
            ?: return NbPriv.Result(false, -1, "无法启动本机进程", NbPriv.APP)
        val result = NbPriv.drain(process, timeoutSeconds)
        return NbPriv.Result(result.ok, result.code, result.output, NbPriv.APP)
    }

    fun execIn(context: Context, command: String, timeoutSeconds: Int = 600): NbPriv.Result =
        withLock { execInLocked(context, command, timeoutSeconds) }

    private fun execInLocked(context: Context, command: String, timeoutSeconds: Int): NbPriv.Result {
        if (!installed(context)) {
            return NbPriv.Result(false, -1, "Linux 环境还没安装完成", NbPriv.APP)
        }
        ensureLibs(context)
        val base = startArgv(context)
        val argv = base.dropLast(2).toTypedArray() + arrayOf("/bin/sh", "-c", command)
        return runApp(context, argv, startEnv(context), timeoutSeconds)
    }

    fun repairSources(context: Context) {
        runCatching {
            val repo = File(rootfs(context), "etc/apk/repositories")
            if (!repo.exists()) return@runCatching
            val text = repo.readText()
            if (text.contains("https://")) repo.writeText(text.replace("https://", "http://"))
        }
    }

    fun useMirror(context: Context) {
        runCatching {
            val repo = File(rootfs(context), "etc/apk/repositories")
            repo.parentFile?.mkdirs()
            repo.writeText(
                "https://mirrors.aliyun.com/alpine/" + BRANCH + "/main\n" +
                    "https://mirrors.aliyun.com/alpine/" + BRANCH + "/community\n"
            )
        }
    }

    fun useOfficial(context: Context) {
        runCatching {
            val repo = File(rootfs(context), "etc/apk/repositories")
            repo.parentFile?.mkdirs()
            repo.writeText(
                "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/main\n" +
                    "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/community\n"
            )
        }
    }

    fun sourceLabel(context: Context): String {
        val text = runCatching { File(rootfs(context), "etc/apk/repositories").readText() }.getOrDefault("")
        return when {
            text.isBlank() -> "未写入"
            text.contains("aliyun") -> "国内镜像"
            text.contains("nju") -> "国内镜像"
            text.contains("dl-cdn") -> "官方源"
            else -> "自定义"
        }
    }

    fun remove(context: Context): Boolean = withLock {
        val base = base(context)
        runCatching { base.deleteRecursively() }
        invalidateSize()
        !installed(context)
    }

    fun appendLog(context: Context, line: String) {
        runCatching {
            val file = logFile(context)
            file.parentFile?.mkdirs()
            if (file.exists() && file.length() > 64 * 1024) file.delete()
            file.appendText(line.trimEnd() + "\n")
        }
    }

    fun readLog(context: Context): String =
        runCatching { logFile(context).readText() }.getOrDefault("")
}
