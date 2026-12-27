package io.nekohasekai.sagernet.nobody.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

object BrowserClip {

    fun copy(context: Context, text: String, label: String = ""): Boolean {
        val content = text.trim()
        if (content.isEmpty()) return false
        return runCatching {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText(label.ifBlank { "NobodyVPN" }, content))
            true
        }.getOrElse { false }
    }

    fun read(context: Context): String {
        return runCatching {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        }.getOrElse { "" }
    }
}