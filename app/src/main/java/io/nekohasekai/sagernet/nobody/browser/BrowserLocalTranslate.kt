package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import io.nekohasekai.sagernet.SagerNet
import java.io.File

object BrowserLocalTranslate {

    private const val ASSET = "nobody_offline_dict.tsv"

    private const val DIR = "translate"

    private const val EXTRA = "extra.tsv"

    @Volatile private var enToZh: Map<String, String> = emptyMap()

    @Volatile private var zhToEn: Map<String, String> = emptyMap()

    @Volatile private var loaded = false

    @Volatile private var extraLines = 0

    @Volatile private var lastNote = ""

    fun mode(): String = BrowserStore.translateLocalMode

    fun enabled(): Boolean = mode() != "off"

    fun note(): String = lastNote.ifBlank {
        if (count() == 0) "本地词库为空，请重新安装应用或下载扩展词库" else "本地词库可用"
    }

    fun count(): Int = ensure() ?: 0

    fun extraCount(): Int {
        ensure()
        return extraLines
    }

    private fun dir(): File = File(SagerNet.application.filesDir, DIR)

    fun extraFile(): File = File(dir(), EXTRA)

    private fun ensure(): Int? {
        if (loaded) return enToZh.size
        synchronized(this) {
            if (loaded) return enToZh.size
            val en = HashMap<String, String>(1024)
            val zh = HashMap<String, String>(1024)
            runCatching {
                SagerNet.application.assets.open(ASSET).bufferedReader().useLines { lines ->
                    for (line in lines) addLine(line, en, zh)
                }
            }
            extraLines = 0
            runCatching {
                val file = extraFile()
                if (file.isFile) {
                    file.bufferedReader().useLines { lines ->
                        for (line in lines) if (addLine(line, en, zh)) extraLines++
                    }
                }
            }
            enToZh = en
            zhToEn = zh
            loaded = true
            lastNote = "内置 " + (en.size - extraLines) + " 条，扩展 " + extraLines + " 条"
            return en.size
        }
    }

    private fun addLine(line: String, en: MutableMap<String, String>, zh: MutableMap<String, String>): Boolean {
        val text = line.trim()
        if (text.isEmpty() || text.startsWith("#")) return false
        val parts = text.split('\t')
        if (parts.size < 2) return false
        val source = parts[0].trim()
        val target = parts[1].trim()
        if (source.isEmpty() || target.isEmpty()) return false
        en[source.lowercase()] = target
        if (!zh.containsKey(target)) zh[target] = source
        return true
    }

    fun saveExtra(text: String): Int {
        val lines = text.lines().count { it.contains('\t') }
        runCatching {
            val folder = dir()
            if (!folder.isDirectory) folder.mkdirs()
            extraFile().writeText(text, Charsets.UTF_8)
        }.onFailure {
            lastNote = "写入失败：" + it.message
            return 0
        }
        loaded = false
        ensure()
        return lines
    }

    fun clearExtra(): Boolean {
        loaded = false
        return runCatching { extraFile().delete() }.getOrDefault(false)
    }

    fun translate(texts: List<String>, to: String): List<String>? {
        if (texts.isEmpty()) return emptyList()
        ensure()
        val target = when (to) {
            "zh-Hans", "zh-Hant" -> "zh"
            "en" -> "en"
            else -> {
                lastNote = "本地词库只覆盖中英互译"
                return null
            }
        }
        val out = ArrayList<String>(texts.size)
        for (text in texts) {
            val value = one(text, target)
            if (value == null) {
                lastNote = "本地词库未覆盖：" + text.take(22)
                return null
            }
            out.add(value)
        }
        return out
    }

    private fun one(text: String, target: String): String? {
        val raw = text.trim()
        if (raw.isEmpty()) return text
        if (target == "en") {
            val hit = zhToEn[raw]
            if (hit != null) return keepCase(text, hit)
            if (raw.length <= 12) return null
            return null
        }
        val direct = enToZh[raw.lowercase()]
        if (direct != null) return direct
        val stripped = raw.trimEnd('.', ',', '!', '?', ';', ':', '"', '\'')
        val direct2 = enToZh[stripped.lowercase()]
        if (direct2 != null) return direct2 + suffixOf(raw, stripped)
        if (raw.length > 240) return null
        if (!raw.any { it.code in 0x41..0x7A || it.code in 0xC0..0x24F }) return null
        val words = Regex("[A-Za-z][A-Za-z'\\-]*").findAll(raw).toList()
        if (words.size > 48) return null
        val builder = StringBuilder()
        var cursor = 0
        var hits = 0
        for (match in words) {
            builder.append(raw, cursor, match.range.first)
            cursor = match.range.last + 1
            val word = match.value
            val zh = enToZh[word.lowercase()]
            if (zh != null) {
                builder.append(zh)
                hits++
            } else {
                builder.append(word)
            }
        }
        builder.append(raw, cursor, raw.length)
        if (words.isEmpty()) return null
        if (hits * 10 < words.size * 6) return null
        return builder.toString()
    }

    private fun keepCase(origin: String, value: String): String {
        if (origin.isBlank()) return value
        if (origin.first().isUpperCase()) return value.replaceFirstChar { it.uppercase() }
        return value
    }

    private fun suffixOf(raw: String, stripped: String): String =
        if (raw.length > stripped.length) raw.substring(stripped.length) else ""
}
