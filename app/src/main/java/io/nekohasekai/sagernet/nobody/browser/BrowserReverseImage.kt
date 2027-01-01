package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.content.Context
import android.content.Intent
import android.net.Uri

object BrowserReverseImage {

    data class Source(val id: String, val name: String, val prefix: String, val enabledByDefault: Boolean)

    val sources = listOf(
        Source("google", "谷歌 Lens", "https://lens.google.com/uploadbyurl?url=", true),
        Source("bing", "必应", "https://www.bing.com/images/searchbyimage/upload?cbir=sbi&imgurl=", true),
        Source("yandex", "Yandex", "https://yandex.com/images/search?rpt=imageview&url=", true),
        Source("baidu", "百度", "https://graph.baidu.com/details?isfromtusoupc=1&tn=pc&carousel=0&image=", true),
        Source("so360", "360 搜索", "https://st.so.com/stu?a=sie&imgurl=", true),
        Source("tineye", "TinEye", "https://tineye.com/search?url=", true),
        Source("saucenao", "SauceNAO", "https://saucenao.com/search.php?url=", true),
        Source("iqdb", "IQDB", "https://iqdb.org/?url=", true),
        Source("iqdb3d", "3D IQDB", "https://3d.iqdb.org/?url=", true),
        Source("whatanime", "WhatAnime", "https://trace.moe/?auto&url=", true),
        Source("ascii2d", "Ascii2D", "https://ascii2d.net/search/url/", true),
    )

    fun activeIds(): List<String> {
        val saved = BrowserStore.reverseSources.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (saved.isEmpty()) return sources.filter { it.enabledByDefault }.map { it.id }
        return saved
    }

    fun active(): List<Source> {
        val ids = activeIds()
        return sources.filter { it.id in ids }
    }

    fun setActive(ids: List<String>) {
        BrowserStore.reverseSources = ids.joinToString(",")
    }

    fun buildUri(source: Source, imageUrl: String): String {
        val encoded = Uri.encode(imageUrl)
        return source.prefix + encoded
    }
}