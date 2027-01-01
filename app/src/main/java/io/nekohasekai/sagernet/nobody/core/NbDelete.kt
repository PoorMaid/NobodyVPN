package io.nekohasekai.sagernet.nobody.core

import android.app.Activity
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbSheet
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.browser.BrowserFs
import io.nekohasekai.sagernet.nobody.browser.BrowserStore
import java.io.File

object NbDelete {

    const val TRASH = 0
    const val ERASE = 1

    fun ask(
        activity: Activity,
        files: List<File>,
        title: String = "删除确认",
        onDone: ((ok: Int, failed: Int, mode: Int) -> Unit)? = null,
    ) {
        if (files.isEmpty()) {
            NbUi.toast(activity, "没有选中任何文件")
            return
        }
        val bytes = files.sumOf { if (runCatching { it.isDirectory }.getOrDefault(false)) NbStorage.folderSize(it) else runCatching { it.length() }.getOrDefault(0L) }
        val subtitle = "共 " + files.size + " 项 · " + NbFmt.size(bytes)
        val actions = arrayListOf<NbSheet.Action>()
        actions.add(
            NbSheet.Action(
                "移入回收站",
                R.drawable.ic_action_delete,
                section = "可恢复",
                detail = if (BrowserFs.trashEnabled()) "当前默认方式 · 可在回收站还原" else "复制到回收站后删除原文件，可从回收站还原",
            ) { run(activity, files, TRASH, onDone) },
        )
        actions.add(
            NbSheet.Action(
                "永久删除",
                R.drawable.ic_action_delete,
                danger = true,
                section = "不可恢复",
                detail = "直接清除，不保留副本，无法还原",
            ) { run(activity, files, ERASE, onDone) },
        )
        NbSheet.showMenu(activity, title, subtitle, actions)
    }

    fun run(
        activity: Activity,
        files: List<File>,
        mode: Int,
        onDone: ((ok: Int, failed: Int, mode: Int) -> Unit)? = null,
    ) {
        NbUi.toast(activity, if (mode == TRASH) "正在移入回收站…" else "正在删除…")
        NbTask.io {
            var ok = 0
            var failed = 0
            for (file in files) {
                val done = if (mode == TRASH) BrowserFs.moveToTrash(file) else BrowserFs.deleteDirect(file)
                if (done) ok++ else failed++
            }
            NbUi.postAlive(activity) {
                val text = if (mode == TRASH) {
                    "已移入回收站 " + ok + " 项" + (if (failed > 0) " · 失败 " + failed + " 项" else "")
                } else {
                    "已永久删除 " + ok + " 项" + (if (failed > 0) " · 失败 " + failed + " 项" else "")
                }
                NbUi.toast(activity, text)
                onDone?.invoke(ok, failed, mode)
            }
        }
    }

    fun eraseAll(activity: Activity, files: List<File>, onDone: ((Int) -> Unit)? = null) {
        if (files.isEmpty()) return
        NbTask.io {
            var ok = 0
            for (file in files) if (BrowserFs.deleteDirect(file)) ok++
            NbUi.postAlive(activity) { onDone?.invoke(ok) }
        }
    }
}
