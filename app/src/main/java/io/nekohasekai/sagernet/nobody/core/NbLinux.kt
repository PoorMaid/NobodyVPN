package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import okhttp3.Request
import java.io.File

object NbLinux {

    private const val ALPINE = "3.20.3"
    private const val BRANCH = "v3.20"

    private val MIRRORS = arrayOf(
        "https://mirrors.aliyun.com/alpine/" + BRANCH + "/releases/aarch64/alpine-minirootfs-" + ALPINE + "-aarch64.tar.gz",
        "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/releases/aarch64/alpine-minirootfs-" + ALPINE + "-aarch64.tar.gz",
        "https://mirrors.nju.edu.cn/alpine/" + BRANCH + "/releases/aarch64/alpine-minirootfs-" + ALPINE + "-aarch64.tar.gz"
    )

    private val APK_SOURCES = arrayOf(
        "https://mirrors.aliyun.com/alpine/" + BRANCH + "/main",
        "https://mirrors.aliyun.com/alpine/" + BRANCH + "/community",
        "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/main",
        "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/community"
    )

    data class Progress(val percent: Int, val message: String)

    fun base(context: Context): File = File(context.filesDir, "linux")

    fun rootfs(context: Context): File = File(base(context), "rootfs")

    fun archive(context: Context): File = File(File(base(context), "cache"), "alpine.tar.gz")

    fun proot(context: Context): File = File(context.applicationInfo.nativeLibraryDir, "libproot.so")

    fun loader(context: Context): File = File(context.applicationInfo.nativeLibraryDir, "libproot_loader.so")

    fun installed(context: Context): Boolean =
        proot(context).exists() && File(rootfs(context), "etc/alpine-release").exists()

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

    fun startEnv(context: Context): Array<String> = arrayOf(
        "PROOT_LOADER=" + loader(context).absolutePath,
        "PROOT_TMP_DIR=" + File(base(context), "tmp").absolutePath,
        "PROOT_NO_SECCOMP=1"
    )

    fun install(context: Context, onProgress: (Progress) -> Unit): String {
        val base = base(context)
        val cache = File(base, "cache")
        val root = rootfs(context)
        if (!base.exists() && !base.mkdirs()) return "无法创建环境目录"
        if (!cache.exists() && !cache.mkdirs()) return "无法创建缓存目录"
        File(base, "tmp").mkdirs()
        if (!proot(context).exists()) return "缺少 proot 组件，请重新安装应用"
        if (!loader(context).exists()) return "缺少 proot 加载器，请重新安装应用"

        val tar = archive(context)
        if (!tar.exists() || tar.length() < 1024L * 512L) {
            var lastError = ""
            var done = false
            for ((index, url) in MIRRORS.withIndex()) {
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
            NbPriv.execAny(context, "rm -rf " + NbPriv.quote(root.absolutePath), 120)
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
        if (!File(root, "etc/alpine-release").exists()) return "解包结果不完整，请重试"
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
        val command = "cd " + NbPriv.quote(root.absolutePath) + " && tar -xzf " + NbPriv.quote(tar.absolutePath)
        val first = NbPriv.execAny(context, command, 300)
        if (first.ok) return ""
        val second = NbPriv.execAny(context, "cd " + NbPriv.quote(root.absolutePath) + " && busybox tar -xzf " + NbPriv.quote(tar.absolutePath), 300)
        if (second.ok) return ""
        return "解包失败：" + first.output.trim().take(200)
    }

    fun installTools(context: Context, onLine: (String) -> Unit): Boolean {
        val command = "apk update && apk add --no-cache bash curl wget nano git python3 coreutils findutils grep sed tar gzip unzip openssh-client"
        val result = NbPriv.exec(context, command, NbPriv.firstReady(context), 900, rootfs(context).absolutePath)
        onLine(result.output)
        return result.ok
    }

    fun remove(context: Context): Boolean {
        val base = base(context)
        NbPriv.execAny(context, "rm -rf " + NbPriv.quote(base.absolutePath), 120)
        runCatching { base.deleteRecursively() }
        return !installed(context)
    }
}
