package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton

object NbBar {

    private val MARKERS = listOf(
        "back", "more", "menu", "search", "refresh", "close", "home", "setting",
        "share", "reload", "forward", "overflow", "sort", "filter", "add", "edit",
        "delete", "copy", "save", "expand", "collapse", "exit", "tabs", "fullscreen",
        "download", "upload", "history", "bookmark", "star", "pin", "lock", "eye",
    )

    private val CONTAINER = listOf("bar", "toolbar", "header", "head", "title_row", "nav")

    fun polish(activity: Activity) {
        val decor = activity.window?.decorView ?: return
        decor.post {
            runCatching {
                val color = NbPalette.textPrimary(activity)
                walk(activity, decor, color, false)
            }
        }
    }

    private fun walk(activity: Activity, view: View, color: Int, inBar: Boolean) {
        val name = nameOf(view)
        val nextInBar = inBar || CONTAINER.any { name.contains(it, true) }
        if (view is ImageButton) {
            if (inBar || MARKERS.any { name.contains(it, true) }) {
                runCatching { apply(view, color) }
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                walk(activity, view.getChildAt(index), color, nextInBar)
            }
        }
    }

    private fun apply(button: ImageButton, color: Int) {
        if (button.tag == KEEP) return
        val drawable = button.drawable ?: return
        val kind = drawable.javaClass.simpleName
        if (!kind.contains("Vector")) return
        button.imageTintList = ColorStateList.valueOf(color)
        if (button.contentDescription.isNullOrBlank()) {
            val name = nameOf(button)
            val readable = name.replace("btn_", "").replace("_", " ").trim()
            if (readable.isNotBlank()) button.contentDescription = readable
        }
    }

    const val KEEP = "nobody-tint-keep"

    fun polishAll(activity: Activity) {
        val decor = activity.window?.decorView ?: return
        decor.post {
            runCatching {
                val color = NbPalette.textPrimary(activity)
                val root = decor as? ViewGroup ?: return@post
                tintButtons(root, color)
            }
        }
    }

    private fun tintButtons(group: ViewGroup, color: Int) {
        for (index in 0 until group.childCount) {
            val child = group.getChildAt(index)
            if (child is ImageButton) runCatching { apply(child, color) }
            if (child is ViewGroup) tintButtons(child, color)
        }
    }

    fun keep(view: View?) {
        view?.tag = KEEP
    }

    fun nameOf(view: View): String {
        val id = view.id
        if (id == View.NO_ID || id == 0) return ""
        return runCatching { view.resources.getResourceEntryName(id) }.getOrDefault("")
    }

    fun tintIcon(view: View?, color: Int) {
        if (view == null) return
        if (view.tag == KEEP) return
        runCatching {
            if (view is ImageButton) {
                apply(view, color)
                return
            }
            val image = view as? android.widget.ImageView ?: return
            val drawable = image.drawable ?: return
            if (!drawable.javaClass.simpleName.contains("Vector")) return
            image.imageTintList = ColorStateList.valueOf(color)
        }
    }

    fun tintAll(root: View, color: Int) {
        runCatching {
            if (root is ImageButton) {
                apply(root, color)
            }
            if (root is ViewGroup) {
                for (index in 0 until root.childCount) tintAll(root.getChildAt(index), color)
            }
        }
    }
}
