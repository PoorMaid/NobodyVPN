package io.nekohasekai.sagernet.nobody.browser

import android.content.Intent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BrowserReadLaterActivity : BrowserPageActivity() {

    override val pageTitle: String = "稍后读"

    private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

    override fun onPageCreate() {
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        pageBody.removeAllViews()
        val items = BrowserReadLater.list()
        section("未读", "在这里的页面不会自动消失，看到哪算哪")
        if (items.isEmpty()) {
            row("还没有存过页面", "在网页上打开快捷板，点「存稍后读」就会出现这里", "空")
        } else {
            for (item in items) {
                val view = row(
                    item.title.ifBlank { item.url },
                    item.url,
                    timeFormat.format(Date(item.at)),
                ) {
                    startActivity(
                        Intent(this, BrowserActivity::class.java)
                            .putExtra(BrowserActivity.EXTRA_URL, item.url),
                    )
                }
                view.setOnLongClickListener {
                    confirmRemove(item)
                    true
                }
            }
        }
        if (items.isNotEmpty()) {
            button("全部清空", danger = true) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("清空稍后读")
                    .setMessage("会删掉全部 " + items.size + " 条记录，网页本身不受影响")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("清空") { _, _ ->
                        BrowserReadLater.clear()
                        render()
                        toast("已清空")
                    }
                    .show()
            }
        }
        hint("长按任意一条可以单独删除。这里的记录只存标题和网址，不占多少空间。")
    }

    private fun confirmRemove(item: BrowserReadLater.Item) {
        MaterialAlertDialogBuilder(this)
            .setTitle("移出稍后读")
            .setMessage(item.title.ifBlank { item.url })
            .setNegativeButton("取消", null)
            .setPositiveButton("移除") { _, _ ->
                BrowserReadLater.remove(item.url)
                render()
                toast("已移除")
            }
            .show()
    }
}