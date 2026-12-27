package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import android.net.Uri

object BrowserIntentUrl {

    fun isIntentUrl(raw: String): Boolean = raw.startsWith("intent:", ignoreCase = true)

    fun parse(raw: String): Intent? {
        if (!isIntentUrl(raw)) return null
        val hash = raw.indexOf("#Intent;", ignoreCase = true)
        if (hash < 0) return null
        val head = raw.substring("intent://".length, hash)
        val tail = raw.substring(hash + "#Intent;".length).removeSuffix(";end").removeSuffix("end")
        var scheme = "http"
        var packageName = ""
        var action = ""
        val extras = ArrayList<Pair<String, String>>()
        for (part in tail.split(";")) {
            if (part.isBlank()) continue
            val key = part.substringBefore("=", "")
            val value = part.substringAfter("=", "")
            when (key) {
                "scheme" -> scheme = value
                "package" -> packageName = value
                "action" -> action = value
                "category" -> Unit
                "launchFlags" -> Unit
                "S." -> extras.add("S." to value)
                else -> extras.add(key to value)
            }
        }
        val body = if (head.startsWith("//")) head else "//" + head
        val uri = runCatching { Uri.parse(scheme + ":" + body) }.getOrNull() ?: return null
        val intent = Intent(if (action.isBlank()) Intent.ACTION_VIEW else action, uri)
        if (packageName.isNotBlank()) intent.setPackage(packageName)
        for ((key, value) in extras) {
            val name = if (key.length > 2) key.substring(2) else ""
            if (name.isBlank()) continue
            val text = Uri.decode(value)
            when {
                key.startsWith("S.") -> intent.putExtra(name, text)
                key.startsWith("B.") -> intent.putExtra(name, text.toBoolean())
                key.startsWith("b.") -> intent.putExtra(name, text.toByteOrNull() ?: 0)
                key.startsWith("c.") -> intent.putExtra(name, text.firstOrNull() ?: ' ')
                key.startsWith("d.") -> intent.putExtra(name, text.toDoubleOrNull() ?: 0.0)
                key.startsWith("f.") -> intent.putExtra(name, text.toFloatOrNull() ?: 0f)
                key.startsWith("i.") -> intent.putExtra(name, text.toIntOrNull() ?: 0)
                key.startsWith("l.") -> intent.putExtra(name, text.toLongOrNull() ?: 0L)
            }
        }
        return intent
    }

    fun fallbackUri(raw: String): Uri? {
        val hash = raw.indexOf("#Intent;", ignoreCase = true)
        if (hash < 0) return null
        val head = raw.substring("intent://".length, hash)
        val tail = raw.substring(hash + "#Intent;".length)
        val scheme = tail.split(";").firstOrNull { it.startsWith("scheme=") }
            ?.substringAfter("=") ?: "http"
        val body = if (head.startsWith("//")) head else "//" + head
        return runCatching { Uri.parse(scheme + ":" + body) }.getOrNull()
    }
}
