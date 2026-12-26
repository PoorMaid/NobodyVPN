package io.nekohasekai.sagernet.nobody.browser

import android.content.Context
import android.util.AttributeSet
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.webkit.WebView

class NbWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : WebView(context, attrs) {

    var onSelectionAction: ((String, String) -> Unit)? = null

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
        if (callback == null) return super.startActionMode(null, type)
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) {
            return super.startActionMode(callback, type)
        }
        val wrapped = object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                val created = callback.onCreateActionMode(mode, menu)
                if (created && menu != null) {
                    runCatching {
                        menu.add(Menu.NONE, MENU_SPEAK, Menu.NONE, "朗读")
                        menu.add(Menu.NONE, MENU_TRANSLATE, Menu.NONE, "翻译")
                        menu.add(Menu.NONE, MENU_SEARCH, Menu.NONE, "搜索")
                        menu.add(Menu.NONE, MENU_COPY, Menu.NONE, "复制")
                        menu.add(Menu.NONE, MENU_SHARE, Menu.NONE, "分享")
                        menu.add(Menu.NONE, MENU_BIGGER, Menu.NONE, "放大字号")
                    }
                }
                return created
            }

            override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean =
                callback.onPrepareActionMode(mode, menu)

            override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean {
                when (item?.itemId) {
                    MENU_SPEAK, MENU_TRANSLATE, MENU_BIGGER, MENU_SEARCH, MENU_COPY, MENU_SHARE -> {
                        val action = when (item.itemId) {
                            MENU_SPEAK -> "speak"
                            MENU_TRANSLATE -> "translate"
                            MENU_SEARCH -> "search"
                            MENU_COPY -> "copy"
                            MENU_SHARE -> "share"
                            else -> "bigger"
                        }
                        evaluateJavascript(
                            "(function(){return window.getSelection().toString();})()"
                        ) { raw ->
                            val text = decode(raw)
                            if (text.isNotBlank()) {
                                onSelectionAction?.invoke(action, text)
                            }
                            mode?.finish()
                        }
                        return true
                    }
                }
                return callback.onActionItemClicked(mode, item)
            }

            override fun onDestroyActionMode(mode: ActionMode?) {
                callback.onDestroyActionMode(mode)
            }

            override fun onGetContentRect(mode: ActionMode?, view: android.view.View?, outRect: android.graphics.Rect?) {
                super.onGetContentRect(mode, view, outRect)
            }
        }
        return super.startActionMode(wrapped, type)
    }

    private fun decode(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return runCatching {
            raw.removePrefix("\"").removeSuffix("\"")
                .replace("\\u003c", "<")
                .replace("\\u003e", ">")
                .replace("\\u0026", "&")
                .replace("\\n", " ")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }.getOrElse { "" }
    }

    companion object {
        private const val MENU_SPEAK = 0x4E4201
        private const val MENU_TRANSLATE = 0x4E4202
        private const val MENU_BIGGER = 0x4E4203
        private const val MENU_SEARCH = 0x4E4204
        private const val MENU_COPY = 0x4E4205
        private const val MENU_SHARE = 0x4E4206
    }
}