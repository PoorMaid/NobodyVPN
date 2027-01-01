package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbPalette
import io.nekohasekai.sagernet.nobody.NbUi

object BrowserDownloadSheet {

    data class Option(val kind: Int, val title: String, val desc: String, val icon: Int)

    fun options(): List<Option> = listOf(
        Option(
            BrowserStore.DOWNLOAD_BUILTIN,
            "内建下载器",
            "多线程分片、支持断点式续传进度、站内速度更快，文件存到应用下载目录",
            R.drawable.ic_baseline_download_24,
        ),
        Option(
            BrowserStore.DOWNLOAD_SYSTEM,
            "系统下载器",
            "交给 Android 系统下载，通知栏显示进度，可在文件管理里直接找到",
            R.drawable.ic_baseline_save_24,
        ),
        Option(
            BrowserStore.DOWNLOAD_EXTERNAL,
            "外部下载器",
            "用其他 App 接管，例如 ADM、IDM、迅雷等已安装的下载工具",
            R.drawable.ic_file_cloud_queue,
        ),
    )

    fun show(activity: Activity, name: String, mime: String, onPick: (Int, Int, Boolean, String) -> Unit) {
        val items = options()
        var selected = BrowserStore.downloaderKind.coerceIn(0, 2)
        var threads = BrowserStore.downloadThreads
        val dp = { value: Int -> NbB.dp(activity, value) }

        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18), dp(6), dp(18), dp(2))

        val head = TextView(activity)
        head.text = name + (if (mime.isNotBlank()) "  ·  " + mime.substringBefore(';') else "")
        head.textSize = 12f
        head.setTextColor(NbPalette.textSecondary(activity))
        head.maxLines = 2
        head.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        root.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        val nameLabel = TextView(activity)
        nameLabel.text = "保存文件名"
        nameLabel.textSize = 12f
        nameLabel.setTextColor(NbPalette.textSecondary(activity))
        root.addView(nameLabel)
        val nameInput = android.widget.EditText(activity)
        nameInput.inputType = android.text.InputType.TYPE_CLASS_TEXT
        nameInput.setText(name)
        nameInput.textSize = 14f
        nameInput.setTextColor(NbPalette.textPrimary(activity))
        nameInput.setHintTextColor(NbPalette.textSecondary(activity))
        nameInput.setPadding(dp(12), dp(9), dp(12), dp(9))
        nameInput.background = activity.getDrawable(R.drawable.bg_nobody_field)
        root.addView(
            nameInput,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            },
        )

        val cards = ArrayList<LinearLayout>()
        val radios = ArrayList<RadioButton>()
        var threadsRow: LinearLayout? = null
        for (item in items) {
            val card = LinearLayout(activity)
            card.orientation = LinearLayout.HORIZONTAL
            card.gravity = Gravity.CENTER_VERTICAL
            card.setPadding(dp(12), dp(11), dp(10), dp(11))
            val shape = GradientDrawable()
            shape.cornerRadius = dp(16).toFloat()
            shape.setColor(NbPalette.accent(activity) and 0x00FFFFFF or (0x14 shl 24))
            shape.setStroke(dp(1), NbPalette.accent(activity) and 0x00FFFFFF or (0x33 shl 24))
            card.background = shape

            val iconWrap = LinearLayout(activity)
            iconWrap.gravity = Gravity.CENTER
            val iconBg = GradientDrawable()
            iconBg.shape = GradientDrawable.OVAL
            iconBg.setColor(NbPalette.accent(activity) and 0x00FFFFFF or (0x22 shl 24))
            iconWrap.background = iconBg
            val icon = ImageView(activity)
            icon.setImageResource(item.icon)
            icon.imageTintList = android.content.res.ColorStateList.valueOf(NbPalette.accent(activity))
            iconWrap.addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)))
            card.addView(iconWrap, LinearLayout.LayoutParams(dp(38), dp(38)))

            val text = LinearLayout(activity)
            text.orientation = LinearLayout.VERTICAL
            val title = TextView(activity)
            title.text = item.title
            title.textSize = 15f
            title.setTextColor(NbPalette.textPrimary(activity))
            val desc = TextView(activity)
            desc.text = item.desc
            desc.textSize = 11.5f
            desc.setTextColor(NbPalette.textSecondary(activity))
            desc.maxLines = 2
            text.addView(title)
            text.addView(desc)
            card.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
                marginEnd = dp(6)
            })

            val radio = RadioButton(activity)
            radio.isClickable = false
            radio.isFocusable = false
            card.addView(radio, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.bottomMargin = dp(8)
            root.addView(card, params)
            cards.add(card)
            radios.add(radio)

            card.setOnClickListener {
                selected = item.kind
                paint(cards, radios, items, selected)
                threadsRow?.visibility = if (selected == BrowserStore.DOWNLOAD_BUILTIN) LinearLayout.VISIBLE else LinearLayout.GONE
            }
        }

        val row = LinearLayout(activity)
        threadsRow = row
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12), dp(8), dp(12), dp(8))
        val threadShape = GradientDrawable()
        threadShape.cornerRadius = dp(14).toFloat()
        threadShape.setColor(NbPalette.accent(activity) and 0x00FFFFFF or (0x10 shl 24))
        row.background = threadShape
        val threadLabel = TextView(activity)
        threadLabel.text = "分片线程数"
        threadLabel.textSize = 13f
        threadLabel.setTextColor(NbPalette.textPrimary(activity))
        row.addView(threadLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val threadInput = android.widget.EditText(activity)
        threadInput.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        threadInput.setText(threads.toString())
        threadInput.textSize = 13f
        threadInput.gravity = Gravity.CENTER
        threadInput.setTextColor(NbPalette.accent(activity))
        threadInput.setBackgroundColor(0x00000000)
        row.addView(threadInput, LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT))
        val threadUnit = TextView(activity)
        threadUnit.text = "线程"
        threadUnit.textSize = 12.5f
        threadUnit.setTextColor(NbPalette.textSecondary(activity))
        row.addView(threadUnit)
        root.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })

        val remember = CheckBox(activity)
        remember.text = "记住我的选择，下次不再询问"
        remember.textSize = 12.5f
        remember.setTextColor(NbPalette.textSecondary(activity))
        remember.isChecked = !BrowserStore.downloadAskEach
        root.addView(remember, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        paint(cards, radios, items, selected)
        row.visibility = if (selected == BrowserStore.DOWNLOAD_BUILTIN) LinearLayout.VISIBLE else LinearLayout.GONE

        MaterialAlertDialogBuilder(activity)
            .setTitle("选择下载方式")
            .setView(root)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("开始下载") { _, _ ->
                val kind = selected
                val count = threadInput.text.toString().toIntOrNull()?.coerceIn(1, 32) ?: threads
                val keep = remember.isChecked
                val safeName = nameInput.text.toString()
                    .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    .trim()
                    .ifBlank { name }
                BrowserStore.downloaderKind = kind
                BrowserStore.downloadThreads = count
                BrowserStore.downloadAskEach = !keep
                onPick(kind, count, keep, safeName)
            }
            .show()
    }

    private fun paint(
        cards: List<LinearLayout>,
        radios: List<RadioButton>,
        items: List<Option>,
        selected: Int,
    ) {
        for (index in items.indices) {
            val active = items[index].kind == selected
            radios[index].isChecked = active
            cards[index].alpha = if (active) 1f else 0.72f
        }
    }
}