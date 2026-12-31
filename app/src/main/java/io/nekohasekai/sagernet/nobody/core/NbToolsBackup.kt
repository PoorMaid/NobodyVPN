package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object NbToolsBackup {

    const val VERSION = 1

    data class Result(
        val ok: Boolean,
        val message: String,
        val remote: Int = 0,
        val store: Int = 0,
        val guard: Int = 0,
        val secrets: Boolean = false,
    )

    fun exportJson(context: Context): String {
        val root = JSONObject()
        root.put("version", VERSION)
        root.put("at", System.currentTimeMillis())
        root.put("remote", NbRemote.exportState(context))
        root.put("store", NbAppStore.exportState(context))
        val guard = JSONArray()
        for (item in NbMemStats.whitelist(context)) guard.put(item)
        root.put("guard", guard)
        root.put("secrets", hasSecrets(context))
        return root.toString()
    }

    fun importJson(context: Context, text: String, overwrite: Boolean): Result {
        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: return Result(false, "本机工具台配置不是有效的备份内容")
        val remote = root.optJSONObject("remote")?.let { NbRemote.importState(context, it, overwrite) } ?: 0
        val store = root.optJSONObject("store")?.let { NbAppStore.importState(context, it, overwrite) } ?: 0
        var guard = 0
        root.optJSONArray("guard")?.let { array ->
            val incoming = LinkedHashSet<String>()
            for (index in 0 until array.length()) {
                val name = array.optString(index, "").trim()
                if (name.isNotEmpty()) incoming.add(name)
            }
            val target = if (overwrite) incoming else LinkedHashSet(NbMemStats.whitelist(context) + incoming)
            guard = NbMemStats.restoreWhitelist(context, target)
        }
        val secrets = root.optBoolean("secrets", false)
        val parts = ArrayList<String>()
        if (remote > 0) parts.add("远程存储 " + remote + " 台")
        if (store > 0) parts.add("商店源 " + store + " 个")
        if (guard > 0) parts.add("内存白名单 " + guard + " 个")
        val message = if (parts.isEmpty()) "本机工具台配置没有需要新增的内容" else parts.joinToString("、")
        return Result(true, message, remote, store, guard, secrets)
    }

    fun summarize(context: Context): String {
        val remote = NbRemote.configs(context).size
        val favs = NbRemote.favs(context).size
        val sources = NbAppStore.customSources(context).size
        val guard = NbMemStats.whitelist(context).size
        return "远程存储 " + remote + " 台 · 收藏 " + favs + " 条 · 商店自定义源 " + sources +
            " 个 · 内存白名单 " + guard + " 个"
    }

    fun hasSecrets(context: Context): Boolean = NbRemote.configs(context).any { it.pass.isNotEmpty() }

    fun clear(context: Context): String {
        val before = summarize(context)
        NbRemote.clear(context)
        NbAppStore.clear(context)
        NbMemStats.restoreWhitelist(context, emptySet())
        return before
    }
}
