package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserFs

import android.content.Context
import java.io.File

object BrowserFileClip {

    private var localPaths: List<String> = emptyList()
    private var safItems: List<Pair<String, String>> = emptyList()
    private var cut = false

    fun isEmpty(): Boolean = localPaths.isEmpty() && safItems.isEmpty()

    fun isCut(): Boolean = cut

    fun count(): Int = localPaths.size + safItems.size

    fun putLocal(paths: List<String>, move: Boolean) {
        localPaths = paths
        safItems = emptyList()
        cut = move
    }

    fun putSaf(items: List<Pair<String, String>>, move: Boolean) {
        safItems = items
        localPaths = emptyList()
        cut = move
    }

    fun clear() {
        localPaths = emptyList()
        safItems = emptyList()
        cut = false
    }

    fun pasteInto(context: Context, targetDir: File): Pair<Int, Int> {
        var done = 0
        var fail = 0
        for (path in localPaths) {
            val source = File(path)
            if (!source.exists()) {
                fail++
                continue
            }
            val result = if (cut) BrowserFs.moveInto(source, targetDir) else BrowserFs.copyInto(source, targetDir)
            if (result != null) done++ else fail++
        }
        for (item in safItems) {
            val target = File(targetDir, BrowserFs.uniqueName(targetDir, item.second))
            if (BrowserSaf.copyToFile(context, item.first, target)) {
                done++
                if (cut) BrowserSaf.delete(context, item.first)
            } else {
                fail++
            }
        }
        if (cut) clear()
        return done to fail
    }

    fun pasteIntoSaf(context: Context, treeUri: String, parentDocId: String): Pair<Int, Int> {
        var done = 0
        var fail = 0
        for (path in localPaths) {
            val source = File(path)
            if (!source.exists()) {
                fail++
                continue
            }
            if (BrowserSaf.copyFromFile(context, treeUri, parentDocId, source)) {
                done++
                if (cut) BrowserFs.delete(source)
            } else {
                fail++
            }
        }
        for (item in safItems) {
            val cache = BrowserSaf.cacheCopy(context, item.first, item.second)
            if (cache != null && BrowserSaf.copyFromFile(context, treeUri, parentDocId, cache)) {
                done++
                if (cut) BrowserSaf.delete(context, item.first)
            } else {
                fail++
            }
        }
        if (cut) clear()
        return done to fail
    }
}
