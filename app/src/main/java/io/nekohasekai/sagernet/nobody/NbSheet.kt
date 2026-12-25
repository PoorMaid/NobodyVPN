package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.nekohasekai.sagernet.R

object NbSheet {

    data class Action(
        val label: CharSequence,
        val icon: Int = 0,
        val danger: Boolean = false,
        val onClick: () -> Unit,
    )

    private fun newSheet(activity: Activity): BottomSheetDialog {
        val dialog = BottomSheetDialog(activity)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            try {
                sheet?.setBackgroundResource(R.drawable.bg_nobody_sheet)
            } catch (e: Throwable) {
            }
        }
        return dialog
    }

    fun showMenu(activity: Activity, title: CharSequence, subtitle: CharSequence?, actions: List<Action>) {
        if (!NbUi.alive(activity)) return
        val dialog = newSheet(activity)
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_nobody_menu, null)
        root.findViewById<TextView>(R.id.sheet_title).text = title
        val sub = root.findViewById<TextView>(R.id.sheet_subtitle)
        if (subtitle.isNullOrBlank()) {
            sub.visibility = View.GONE
        } else {
            sub.text = subtitle
        }
        val list = root.findViewById<LinearLayout>(R.id.sheet_items)
        val inflater = LayoutInflater.from(activity)
        for (action in actions) {
            val row = inflater.inflate(R.layout.item_sheet_action, list, false)
            val icon = row.findViewById<ImageView>(R.id.action_icon)
            val text = row.findViewById<TextView>(R.id.action_text)
            if (action.icon == 0) {
                icon.visibility = View.GONE
            } else {
                icon.setImageResource(action.icon)
            }
            text.text = action.label
            if (action.danger) text.setTextColor(NbPalette.danger(activity))
            row.setOnClickListener {
                dialog.dismiss()
                try {
                    action.onClick()
                } catch (e: Throwable) {
                }
            }
            list.addView(row)
        }
        dialog.setContentView(root)
        try {
            dialog.show()
        } catch (e: Throwable) {
        }
    }

    fun showDetail(
        activity: Activity,
        title: CharSequence,
        subtitle: CharSequence?,
        lines: List<String>,
        onCopy: (() -> Unit)?,
        onConnect: (() -> Unit)?,
    ) {
        if (!NbUi.alive(activity)) return
        val dialog = newSheet(activity)
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_nobody_detail, null)
        root.findViewById<TextView>(R.id.detail_title).text = title
        val sub = root.findViewById<TextView>(R.id.detail_subtitle)
        if (subtitle.isNullOrBlank()) {
            sub.visibility = View.GONE
        } else {
            sub.text = subtitle
        }
        val rows = root.findViewById<LinearLayout>(R.id.detail_rows)
        val density = activity.resources.displayMetrics.density
        for (line in lines) {
            if (line.isBlank()) continue
            val index = line.indexOf('：')
            val label = if (index > 0) line.substring(0, index) else ""
            val value = if (index > 0) line.substring(index + 1) else line
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, (density * 7).toInt(), 0, (density * 7).toInt())
            }
            if (label.isNotEmpty()) {
                box.addView(TextView(activity).apply {
                    text = label
                    textSize = 11f
                    setTextColor(NbPalette.textSecondary(activity))
                })
            }
            box.addView(TextView(activity).apply {
                text = value
                textSize = 14f
                setLineSpacing(density * 3f, 1f)
            })
            rows.addView(box)
        }
        val copy = root.findViewById<com.google.android.material.button.MaterialButton>(R.id.detail_copy)
        if (onCopy == null) {
            copy.visibility = View.GONE
        } else {
            copy.setOnClickListener {
                dialog.dismiss()
                try {
                    onCopy()
                } catch (e: Throwable) {
                }
            }
        }
        val connect = root.findViewById<com.google.android.material.button.MaterialButton>(R.id.detail_connect)
        if (onConnect == null) {
            connect.visibility = View.GONE
        } else {
            connect.setOnClickListener {
                dialog.dismiss()
                try {
                    onConnect()
                } catch (e: Throwable) {
                }
            }
        }
        dialog.setContentView(root)
        try {
            dialog.show()
        } catch (e: Throwable) {
        }
    }
}
