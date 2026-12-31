package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import okhttp3.Request
import java.io.File

object NbLinux {

    private val lock = java.util.concurrent.locks.ReentrantLock()

    fun <T> withLock(block: () -> T): T {
        lock.lock()
        return try {
            block()
        } finally {
            lock.unlock()
        }
    }

    fun busy(): Boolean = lock.isLocked

    fun <T> withLockOrWarn(timeoutMillis: Long, onBusy: () -> Unit, block: () -> T?): T? {
        val acquired = runCatching { lock.tryLock(timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS) }
            .getOrDefault(false)
        if (!acquired) {
            onBusy()
            return null
        }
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

    private fun mirrors(): Array<String> = NbLinuxRepo.mirrors(archTag())

    data class Progress(val percent: Int, val message: String)

    fun base(context: Context): File = File(context.filesDir, "linux")

    fun rootfs(context: Context): File = File(base(context), "rootfs")

    fun archive(context: Context): File = File(File(base(context), "cache"), "alpine.tar.gz")

    fun proot(context: Context): File = File(context.applicationInfo.nativeLibraryDir, "libproot.so")

    fun loader(context: Context): File = File(context.applicationInfo.nativeLibraryDir, "libproot_loader.so")

    fun libDir(context: Context): File = NbLinuxLibs.dir(context)

    fun ensureLibs(context: Context): String = NbLinuxLibs.ensure(context)

    fun libsReady(context: Context): Boolean = NbLinuxLibs.ready(context)

    fun repairLibs(context: Context): String = NbLinuxLibs.repair(context)

    fun diagnose(context: Context): String = NbLinuxLibs.diagnose(context)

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
        return arrayOf(
            "PROOT_LOADER=" + loader(context).absolutePath,
            "PROOT_TMP_DIR=" + File(base(context), "tmp").absolutePath,
            "PROOT_NO_SECCOMP=1",
            "LD_LIBRARY_PATH=" + NbLinuxLibs.ldPath(context),
            "LD_PRELOAD=" + NbLinuxLibs.preload(context),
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
        if (!tar.exists() || !looksGzip(tar)) {
            var lastError = ""
            var done = false
            for ((index, url) in mirrors().withIndex()) {
                onProgress(Progress(8 + index * 6, "正在下载镜像源 " + (index + 1)))
                appendLog(context, "开始下载镜像 " + (index + 1) + "：" + url)
                val error = download(context, url, tar, onProgress)
                if (error.isEmpty() && looksGzip(tar)) {
                    done = true
                    break
                }
                lastError = if (error.isEmpty()) "镜像返回的内容不是压缩包" else error
                appendLog(context, "镜像 " + (index + 1) + " 不可用：" + lastError + "，已下载 " + tar.length() + " 字节")
                runCatching { tar.delete() }
            }
            if (!done) return "镜像源下载失败：" + lastError
            appendLog(context, "根文件系统包校验通过：" + tar.length() + " 字节")
        }

        appendLog(context, "开始安装：根目录 " + root.absolutePath)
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
            File(root, "etc/apk/repositories").writeText(NbLinuxRepo.PKG.joinToString("\n") + "\n")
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

    private fun looksGzip(file: File): Boolean {
        if (!file.exists() || file.length() < 1024L) return false
        return runCatching {
            file.inputStream().use { input ->
                val head = ByteArray(2)
                val read = input.read(head)
                read == 2 && (head[0].toInt() and 0xFF) == 0x1F && (head[1].toInt() and 0xFF) == 0x8B
            }
        }.getOrDefault(false)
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
        if (!tar.exists() || tar.length() < 1024L) return "根文件系统包不完整，请点「一键修复环境」重新下载"
        val cd = "cd " + NbPriv.quote(root.absolutePath) + " && "
        val archive = NbPriv.quote(tar.absolutePath)
        val attempts = arrayOf(
            arrayOf("/system/bin/tar", "-xzf", tar.absolutePath, "-C", root.absolutePath, "-o", "--no-same-owner"),
            arrayOf("/system/bin/tar", "-xzf", tar.absolutePath, "-C", root.absolutePath, "-o"),
            arrayOf("/system/bin/toybox", "tar", "-xzf", tar.absolutePath, "-C", root.absolutePath, "-o"),
            arrayOf("/system/bin/sh", "-c", cd + "tar -xzf " + archive + " -o"),
            arrayOf("/system/bin/sh", "-c", cd + "gzip -dc " + archive + " | tar -xf - -o"),
            arrayOf("/system/bin/sh", "-c", cd + "busybox tar -xzf " + archive + " -o"),
        )
        val notes = ArrayList<String>()
        appendLog(context, "解包开始：包 " + tar.length() + " 字节，目标 " + root.absolutePath)
        for ((index, argv) in attempts.withIndex()) {
            val result = runApp(context, argv, emptyArray(), 300)
            appendLog(
                context,
                "解包尝试 " + (index + 1) + " [" + argv.joinToString(" ") + "] 退出码 " + result.code +
                    " 输出 " + result.output.trim().take(300),
            )
            if (complete(root)) return ""
            if (notes.size < 3) {
                val text = result.output.trim().lineSequence().take(2).joinToString(" ").take(120)
                notes.add("尝试" + (index + 1) + " 退出码 " + result.code + (if (text.isEmpty()) " 无输出" else "：" + text))
            }
        }
        val files = runCatching { root.walkTopDown().take(400).count() }.getOrDefault(0)
        val head = runCatching {
            root.listFiles()?.take(8)?.joinToString(" ") { it.name }.orEmpty()
        }.getOrDefault("")
        appendLog(context, "解包失败：已解出约 " + files + " 个文件，目录内容 [" + head + "]")
        val tail = if (head.isEmpty()) "目录还是空的，可能是本机 tar 不可用或空间不足" else "目录里只有 " + head
        return "解包失败：" + notes.joinToString(" / ") + " · 已解出约 " + files + " 个文件 · " + tail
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

    fun execIn(context: Context, command: String, timeoutSeconds: Int = 600): NbPriv.Result {
        val acquired = runCatching { lock.tryLock(6, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(false)
        if (!acquired) {
            return NbPriv.Result(false, -1, "Linux 环境正在执行其他任务，请等它结束后再试", NbPriv.APP)
        }
        return try {
            execInLocked(context, command, timeoutSeconds)
        } finally {
            lock.unlock()
        }
    }

    private fun execInLocked(context: Context, command: String, timeoutSeconds: Int): NbPriv.Result {
        if (!installed(context)) {
            return NbPriv.Result(false, -1, "Linux 环境还没安装完成", NbPriv.APP)
        }
        ensureLibs(context)
        val base = startArgv(context)
        val argv = base.dropLast(2).toTypedArray() + arrayOf("/bin/sh", "-c", command)
        return runApp(context, argv, startEnv(context), timeoutSeconds)
    }

    fun repairSources(context: Context) = NbLinuxRepo.downgradeToHttp(context)

    fun useMirror(context: Context) = NbLinuxRepo.useMirror(context)

    fun useOfficial(context: Context) = NbLinuxRepo.useOfficial(context)

    fun sourceLabel(context: Context): String = NbLinuxRepo.label(context)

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
