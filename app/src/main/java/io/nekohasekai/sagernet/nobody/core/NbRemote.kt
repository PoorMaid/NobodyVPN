package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object NbRemote {

    const val FTP = "ftp"
    const val FTPS = "ftps"
    const val SFTP = "sftp"
    const val DAV = "webdav"
    const val SMB = "smb"

    private const val PREF = "nb_remote"
    private const val KEY_SERVERS = "servers"
    private const val KEY_FAVS = "favs"

    data class Config(
        val id: String,
        val label: String,
        val kind: String,
        val host: String,
        val port: Int,
        val user: String,
        val pass: String,
        val path: String,
        val domain: String = "",
        val share: String = "",
    ) {
        fun kindLabel(): String = labelOf(kind)

        fun endpoint(): String {
            val portText = if (port > 0 && port != defaultPort(kind)) ":" + port else ""
            return when (kind) {
                SMB -> host + "/" + share.ifBlank { "共享名" }
                else -> host + portText + path.ifBlank { "/" }
            }
        }
    }

    data class Entry(
        val name: String,
        val path: String,
        val folder: Boolean,
        val size: Long,
        val time: Long,
    )

    interface Client {
        val home: String
        fun list(path: String): List<Entry>
        fun download(path: String, target: File, onProgress: (Long, Long) -> Unit)
        fun upload(file: File, path: String, onProgress: (Long, Long) -> Unit)
        fun mkdir(path: String)
        fun delete(path: String, folder: Boolean)
        fun rename(from: String, to: String)
        fun close()
    }

    data class Fav(val id: String, val configId: String, val label: String, val path: String)

    class Error(message: String) : Exception(message)

    fun labelOf(kind: String): String = when (kind) {
        FTP -> "FTP"
        FTPS -> "FTPS"
        SFTP -> "SFTP"
        DAV -> "WebDAV"
        SMB -> "SMB"
        else -> kind
    }

    fun defaultPort(kind: String): Int = when (kind) {
        FTP, FTPS -> 21
        SFTP -> 22
        DAV -> 443
        SMB -> 445
        else -> 0
    }

    fun kinds(): List<String> = listOf(FTP, FTPS, SFTP, DAV, SMB)

    fun open(config: Config): Client = when (config.kind) {
        FTP -> NbRemoteFtp(config, false)
        FTPS -> NbRemoteFtp(config, true)
        SFTP -> NbRemoteSftp(config)
        DAV -> NbRemoteDav(config)
        SMB -> NbRemoteSmb(config)
        else -> throw Error("暂不支持的协议：" + config.kind)
    }

    fun configs(context: Context): List<Config> {
        val raw = prefs(context).getString(KEY_SERVERS, "").orEmpty()
        if (raw.isEmpty()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Config>()
        for (index in 0 until array.length()) {
            val node = array.optJSONObject(index) ?: continue
            val config = decode(node)
            if (config.host.isNotBlank()) out.add(config)
        }
        return out
    }

    fun find(context: Context, id: String): Config? = configs(context).firstOrNull { it.id == id }

    fun save(context: Context, config: Config) {
        writeServers(context, configs(context).filter { it.id != config.id } + config)
    }

    fun remove(context: Context, id: String) {
        writeServers(context, configs(context).filter { it.id != id })
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_SERVERS).remove(KEY_FAVS).apply()
    }

    private fun writeServers(context: Context, list: List<Config>) {
        val array = JSONArray()
        for (item in list) array.put(encode(item))
        prefs(context).edit().putString(KEY_SERVERS, array.toString()).apply()
    }

    private fun serverKey(config: Config): String =
        config.kind + "|" + config.host.lowercase() + "|" + config.port + "|" +
            config.share.lowercase() + "|" + normalize(config.path)

    fun exportState(context: Context): JSONObject {
        val root = JSONObject()
        val servers = JSONArray()
        for (item in configs(context)) servers.put(encode(item))
        root.put("servers", servers)
        val favs = JSONArray()
        for (item in favs(context)) {
            favs.put(
                JSONObject()
                    .put("id", item.id)
                    .put("config", item.configId)
                    .put("label", item.label)
                    .put("path", item.path),
            )
        }
        root.put("favs", favs)
        return root
    }

    fun importState(context: Context, node: JSONObject, overwrite: Boolean): Int {
        var added = 0
        node.optJSONArray("servers")?.let { array ->
            val incoming = ArrayList<Config>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val config = decode(item)
                if (config.host.isBlank()) continue
                incoming.add(config)
            }
            if (overwrite) {
                writeServers(context, incoming)
                added = incoming.size
            } else {
                val base = ArrayList(configs(context))
                val known = base.map { serverKey(it) }.toHashSet()
                for (item in incoming) {
                    val key = serverKey(item)
                    if (known.contains(key)) continue
                    base.add(item)
                    known.add(key)
                    added++
                }
                if (added > 0) writeServers(context, base)
            }
        }
        node.optJSONArray("favs")?.let { array ->
            val incoming = ArrayList<Fav>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val configId = item.optString("config", "")
                if (configId.isEmpty()) continue
                incoming.add(
                    Fav(
                        item.optString("id", "f" + index),
                        configId,
                        item.optString("label", ""),
                        normalize(item.optString("path", "/")),
                    ),
                )
            }
            if (overwrite) {
                writeFavs(context, incoming)
            } else {
                val base = ArrayList(favs(context))
                val known = base.map { it.configId + "|" + it.path }.toHashSet()
                var addedFavs = 0
                for (item in incoming) {
                    val key = item.configId + "|" + item.path
                    if (known.contains(key)) continue
                    base.add(item)
                    known.add(key)
                    addedFavs++
                }
                if (addedFavs > 0) writeFavs(context, base)
            }
        }
        return added
    }

    fun favs(context: Context): List<Fav> {
        val raw = prefs(context).getString(KEY_FAVS, "").orEmpty()
        if (raw.isEmpty()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Fav>()
        for (index in 0 until array.length()) {
            val node = array.optJSONObject(index) ?: continue
            val configId = node.optString("config", "")
            if (configId.isEmpty()) continue
            val path = normalize(node.optString("path", "/"))
            out.add(Fav(node.optString("id", "f" + index), configId, node.optString("label", path), path))
        }
        return out
    }

    fun addFav(context: Context, configId: String, label: String, path: String): Fav {
        val clean = normalize(path)
        val kept = favs(context).filterNot { it.configId == configId && it.path == clean }
        val fav = Fav("f" + System.currentTimeMillis().toString(36), configId, label.ifBlank { clean }, clean)
        writeFavs(context, kept + fav)
        return fav
    }

    fun removeFav(context: Context, id: String) {
        writeFavs(context, favs(context).filterNot { it.id == id })
    }

    fun removeFavs(context: Context, ids: Collection<String>): Int {
        if (ids.isEmpty()) return 0
        val before = favs(context)
        val kept = before.filterNot { ids.contains(it.id) }
        if (kept.size == before.size) return 0
        writeFavs(context, kept)
        return before.size - kept.size
    }

    private fun writeFavs(context: Context, list: List<Fav>) {
        val array = JSONArray()
        for (item in list) {
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("config", item.configId)
                    .put("label", item.label)
                    .put("path", item.path),
            )
        }
        prefs(context).edit().putString(KEY_FAVS, array.toString()).apply()
    }

    fun newId(): String = "r" + System.currentTimeMillis().toString(36)

    private fun prefs(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private fun encode(config: Config): JSONObject = JSONObject()
        .put("id", config.id)
        .put("label", config.label)
        .put("kind", config.kind)
        .put("host", config.host)
        .put("port", config.port)
        .put("user", config.user)
        .put("pass", config.pass)
        .put("path", config.path)
        .put("domain", config.domain)
        .put("share", config.share)

    private fun decode(node: JSONObject): Config = Config(
        id = node.optString("id", newId()),
        label = node.optString("label", ""),
        kind = node.optString("kind", FTP),
        host = node.optString("host", ""),
        port = node.optInt("port", 0),
        user = node.optString("user", ""),
        pass = node.optString("pass", ""),
        path = node.optString("path", ""),
        domain = node.optString("domain", ""),
        share = node.optString("share", ""),
    )

    fun normalize(path: String): String {
        var value = path.trim().replace('\\', '/')
        if (value.isEmpty()) return "/"
        if (!value.startsWith("/")) value = "/" + value
        val parts = value.split('/').filter { it.isNotEmpty() && it != "." }
        val stack = ArrayList<String>()
        for (part in parts) {
            if (part == "..") {
                if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
            } else {
                stack.add(part)
            }
        }
        return "/" + stack.joinToString("/")
    }

    fun join(parent: String, name: String): String {
        val base = normalize(parent)
        val clean = name.trim().trim('/')
        if (clean.isEmpty()) return base
        return if (base == "/") "/" + clean else base + "/" + clean
    }

    fun parentOf(path: String): String {
        val value = normalize(path)
        if (value == "/") return "/"
        val index = value.lastIndexOf('/')
        return if (index <= 0) "/" else value.substring(0, index)
    }

    fun nameOf(path: String): String {
        val value = normalize(path)
        if (value == "/") return ""
        return value.substringAfterLast('/')
    }

    fun sort(entries: List<Entry>): List<Entry> =
        entries.sortedWith(compareByDescending<Entry> { it.folder }.thenBy { it.name.lowercase() })
}
