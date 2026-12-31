package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import java.io.File

object NbLinuxRepo {

    const val ALPINE = "3.20.3"
    const val BRANCH = "v3.20"

    val PKG: Array<String> = arrayOf(
        "https://mirrors.aliyun.com/alpine/" + BRANCH + "/main",
        "https://mirrors.aliyun.com/alpine/" + BRANCH + "/community",
        "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/main",
        "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/community"
    )

    private val MIRROR = listOf(
        "https://mirrors.aliyun.com/alpine",
        "https://dl-cdn.alpinelinux.org/alpine",
        "https://mirrors.nju.edu.cn/alpine"
    )

    fun mirrors(tag: String): Array<String> {
        val name = "alpine-minirootfs-" + ALPINE + "-" + tag + ".tar.gz"
        return MIRROR.map { it + "/" + BRANCH + "/releases/" + tag + "/" + name }.toTypedArray()
    }

    private fun file(context: Context): File = File(File(context.filesDir, "linux"), "rootfs/etc/apk/repositories")

    fun write(context: Context, lines: List<String>) {
        runCatching {
            val target = file(context)
            target.parentFile?.mkdirs()
            target.writeText(lines.joinToString("\n") + "\n")
        }
    }

    fun useMirror(context: Context) = write(
        context,
        listOf(
            "https://mirrors.aliyun.com/alpine/" + BRANCH + "/main",
            "https://mirrors.aliyun.com/alpine/" + BRANCH + "/community",
        ),
    )

    fun useOfficial(context: Context) = write(
        context,
        listOf(
            "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/main",
            "https://dl-cdn.alpinelinux.org/alpine/" + BRANCH + "/community",
        ),
    )

    fun downgradeToHttp(context: Context) {
        runCatching {
            val target = file(context)
            if (!target.exists()) return@runCatching
            val text = target.readText()
            if (text.contains("https://")) target.writeText(text.replace("https://", "http://"))
        }
    }

    fun label(context: Context): String {
        val text = runCatching { file(context).readText() }.getOrDefault("")
        return when {
            text.isBlank() -> "未写入"
            text.contains("aliyun") -> "国内镜像"
            text.contains("nju") -> "国内镜像"
            text.contains("dl-cdn") -> "官方源"
            else -> "自定义"
        }
    }

    fun current(context: Context, index: Int): String =
        runCatching { file(context).readLines().getOrNull(index)?.trim().orEmpty() }.getOrDefault("")
}
