package io.nekohasekai.sagernet.nobody.browser

import android.webkit.WebView
import io.nekohasekai.sagernet.ktx.app
import com.google.gson.Gson

data class UserScript(
    val id: String,
    val name: String,
    val version: String = "0.1",
    val matches: List<String> = listOf("*"),
    val runAt: String = "document-end",
    val enabled: Boolean = true,
    val code: String = "",
    val at: Long = System.currentTimeMillis(),
)

object ScriptStore {

    private val gson = Gson()

    private fun prefs() = app.getSharedPreferences("nobody_browser_scripts", android.content.Context.MODE_PRIVATE)

    fun list(): List<UserScript> {
        val raw = prefs().getString("list", null) ?: return emptyList()
        return runCatching {
            gson.fromJson(raw, Array<UserScript>::class.java)?.toList() ?: emptyList()
        }.getOrElse { emptyList() }
    }

    fun save(list: List<UserScript>) {
        prefs().edit().putString("list", gson.toJson(list)).apply()
    }

    fun upsert(script: UserScript) {
        val items = list().toMutableList()
        val index = items.indexOfFirst { it.id == script.id }
        if (index >= 0) items[index] = script else items.add(script)
        save(items)
    }

    fun remove(id: String) {
        save(list().filterNot { it.id == id })
    }

    fun metaName(code: String): String {
        val pattern = Regex("""@name\s+(.+)""")
        return pattern.find(code)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() } ?: "未命名脚本"
    }

    fun metaMatches(code: String): List<String> {
        val pattern = Regex("""@match\s+(\S+)""")
        val found = pattern.findAll(code).mapNotNull { it.groupValues.getOrNull(1) }.toList()
        return if (found.isEmpty()) listOf("*") else found
    }

    fun metaVersion(code: String): String {
        val pattern = Regex("""@version\s+(\S+)""")
        return pattern.find(code)?.groupValues?.getOrNull(1) ?: "0.1"
    }

    fun match(pattern: String, url: String): Boolean {
        if (pattern == "*" || pattern == "*://*/*") return true
        val escaped = Regex.escape(pattern)
            .replace("\\*", ".*")
        return runCatching { Regex(escaped).matches(url) }.getOrElse { false }
    }

    fun inject(web: WebView, url: String) {
        val scripts = list().filter { it.enabled && it.code.isNotBlank() && it.matches.any { m -> match(m, url) } }
        if (scripts.isEmpty()) return
        val builder = StringBuilder()
        scripts.forEach { script ->
            builder.append("try{(function(){")
            builder.append(script.code.filterNot { it == '\u0000' })
            builder.append("\n})();}catch(e){console.log('nobody script error: '+e);}\n")
        }
        web.evaluateJavascript(builder.toString(), null)
    }

    fun template(): String = """
        // ==UserScript==
        // @name        新脚本
        // @namespace   https://nobody.local
        // @version     0.1
        // @description 说明
        // @author      You
        // @run-at      document-end
        // @match       https://*/*
        // @grant       none
        // ==/UserScript==

        (function() {
            'use strict';

            console.log('hello nobody');
        })();
    """.trimIndent()
}
