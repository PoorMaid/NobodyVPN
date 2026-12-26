package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.nekohasekai.sagernet.R

object NbSheet {

    data class Action(
        val label: CharSequence,
        val icon: Int = 0,
        val danger: Boolean = false,
        val section: String? = null,
        val onClick: () -> Unit,
    )

    data class Cell(
        val label: CharSequence,
        val icon: Int = 0,
        val section: String? = null,
        val badge: String? = null,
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
            if (sheet != null) configureSheet(activity, dialog, sheet)
        }
        return dialog
    }

    private fun configureSheet(activity: Activity, dialog: BottomSheetDialog, sheet: View) {
        try {
            val behavior = BottomSheetBehavior.from(sheet)
            behavior.isHideable = true
            behavior.skipCollapsed = true
            behavior.isDraggable = false
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        } catch (e: Throwable) {
        }
        val density = activity.resources.displayMetrics.density
        val slop = ViewConfiguration.get(activity).scaledTouchSlop
        val minDistance = 96f * density

        fun threshold(): Float {
            val height = if (sheet.height > 0) sheet.height.toFloat() else activity.resources.displayMetrics.heightPixels.toFloat()
            return minOf(minDistance, height * 0.22f)
        }

        fun close() {
            sheet.animate().cancel()
            val target = sheet.height.toFloat().let { if (it > 0f) it else threshold() * 4f }
            sheet.animate().translationY(target).setDuration(180)
                .withEndAction { runCatching { if (dialog.isShowing) dialog.dismiss() } }
                .start()
        }

        fun springBack() {
            sheet.animate().cancel()
            sheet.animate().translationY(0f).setDuration(160).start()
        }

        fun settle() {
            if (sheet.translationY > threshold()) close() else springBack()
        }

        val handle = sheet.findViewById<View>(R.id.sheet_handle)
        val scroll = sheet.findViewById<NestedScrollView>(R.id.sheet_scroll)

        var downY = 0f
        var dragging = false
        var fired = false
        var skip = false

        if (handle != null) {
            handle.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downY = event.rawY
                        dragging = false
                        fired = false
                        sheet.animate().cancel()
                        sheet.translationY = 0f
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val delta = event.rawY - downY
                        sheet.translationY = if (delta > 0f) delta else 0f
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        settle()
                        true
                    }
                    else -> false
                }
            }
        }

        val root = sheet.findViewById<View>(R.id.sheet_root) ?: sheet
        root.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    skip = handle != null && event.y < handle.height + 4 * density
                    downY = event.rawY
                    dragging = false
                    fired = false
                    if (!skip) sheet.animate().cancel()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!skip) {
                        val delta = event.rawY - downY
                        val atTop = scroll == null || !scroll.canScrollVertically(-1)
                        val atBottom = scroll == null || !scroll.canScrollVertically(1)
                        if (!dragging && atTop && delta > slop) {
                            dragging = true
                            sheet.translationY = delta
                        } else if (dragging) {
                            sheet.translationY = if (delta > 0f) delta else 0f
                        } else if (!fired && atBottom && -delta > threshold() * 1.5f) {
                            fired = true
                            if (scroll != null) scroll.stopNestedScroll()
                            close()
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!skip) {
                        if (dragging) settle()
                        dragging = false
                    }
                }
            }
            false
        }

        val scrim = dialog.findViewById<View>(com.google.android.material.R.id.touch_outside)
        if (scrim != null) {
            var scrimDown = 0f
            var moved = false
            scrim.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        scrimDown = event.rawY
                        moved = false
                        sheet.animate().cancel()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val delta = event.rawY - scrimDown
                        if (!moved && kotlin.math.abs(delta) > slop) moved = true
                        if (moved) sheet.translationY = if (delta > 0f) delta else 0f
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (!moved) close() else settle()
                        true
                    }
                    else -> false
                }
            }
        }
    }

    fun showMenu(
        activity: Activity,
        title: CharSequence,
        subtitle: CharSequence?,
        actions: List<Action>,
        searchable: Boolean = false,
    ) {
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
        val rowHolder = ArrayList<Pair<View, String>>()
        val headerHolder = ArrayList<View>()
        if (searchable) {
            val density = activity.resources.displayMetrics.density
            val input = android.widget.EditText(activity)
            input.hint = "搜索功能"
            input.textSize = 14f
            input.isSingleLine = true
            input.setBackgroundResource(R.drawable.bg_nobody_row)
            input.setPadding(
                (14 * density).toInt(), (10 * density).toInt(),
                (14 * density).toInt(), (10 * density).toInt(),
            )
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            params.setMargins((18 * density).toInt(), (6 * density).toInt(), (18 * density).toInt(), (2 * density).toInt())
            list.addView(input, params)
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val key = s?.toString()?.trim().orEmpty()
                    for ((view, label) in rowHolder) {
                        view.visibility = if (key.isEmpty() || label.contains(key, true)) View.VISIBLE else View.GONE
                    }
                    for (header in headerHolder) {
                        header.visibility = if (key.isEmpty()) View.VISIBLE else View.GONE
                    }
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        var lastSection: String? = null
        for (action in actions) {
            val section = action.section
            if (!section.isNullOrBlank() && section != lastSection) {
                val header = sectionHeader(activity, section)
                headerHolder.add(header)
                list.addView(header)
                lastSection = section
            }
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
            if (searchable) rowHolder.add(row to action.label.toString())
            list.addView(row)
        }
        dialog.setContentView(root)
        try {
            dialog.show()
        } catch (e: Throwable) {
        }
    }

    fun showGrid(
        activity: Activity,
        title: CharSequence,
        subtitle: CharSequence?,
        cells: List<Cell>,
        footer: CharSequence? = null,
    ) {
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
        val density = activity.resources.displayMetrics.density
        var currentRow: LinearLayout? = null
        var columnInRow = 0
        var lastSection: String? = null
        for (cell in cells) {
            val section = cell.section
            if (!section.isNullOrBlank() && section != lastSection) {
                list.addView(sectionHeader(activity, section))
                currentRow = null
                columnInRow = 0
                lastSection = section
            }
            if (currentRow == null || columnInRow >= 4) {
                val row = LinearLayout(activity)
                row.orientation = LinearLayout.HORIZONTAL
                val params = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                params.setMargins((12 * density).toInt(), 0, (12 * density).toInt(), 0)
                list.addView(row, params)
                currentRow = row
                columnInRow = 0
            }
            currentRow.addView(cellView(activity, cell, dialog))
            columnInRow++
        }
        if (!footer.isNullOrBlank()) {
            list.addView(footerView(activity, footer))
        }
        dialog.setContentView(root)
        try {
            dialog.show()
        } catch (e: Throwable) {
        }
    }

    private fun cellView(activity: Activity, cell: Cell, dialog: BottomSheetDialog): View {
        val density = activity.resources.displayMetrics.density
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = android.view.Gravity.CENTER
        box.setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
        box.background = activity.getDrawable(R.drawable.bg_nobody_ripple_round)
        if (cell.icon != 0) {
            val icon = ImageView(activity)
            icon.setImageResource(cell.icon)
            icon.setColorFilter(NbPalette.accent(activity))
            box.addView(icon, LinearLayout.LayoutParams((25 * density).toInt(), (25 * density).toInt()))
        }
        val label = TextView(activity)
        label.text = cell.label
        label.setTextColor(NbPalette.textPrimary(activity))
        label.textSize = 11f
        label.gravity = android.view.Gravity.CENTER
        label.maxLines = 2
        val labelParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        labelParams.topMargin = (6 * density).toInt()
        box.addView(label, labelParams)
        if (!cell.badge.isNullOrBlank()) {
            val badge = TextView(activity)
            badge.text = cell.badge
            badge.setTextColor(NbPalette.textSecondary(activity))
            badge.textSize = 9f
            badge.gravity = android.view.Gravity.CENTER
            badge.maxLines = 1
            box.addView(badge)
        }
        val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        params.setMargins((2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt())
        box.layoutParams = params
        box.setOnClickListener {
            runCatching { dialog.dismiss() }
            runCatching { cell.onClick() }
        }
        return box
    }

    private fun sectionHeader(activity: Activity, text: String): View {
        val density = activity.resources.displayMetrics.density
        val view = TextView(activity)
        view.text = text
        view.textSize = 11f
        view.setTextColor(NbPalette.textSecondary(activity))
        view.setPadding((22 * density).toInt(), (12 * density).toInt(), (22 * density).toInt(), (4 * density).toInt())
        return view
    }

    private fun footerView(activity: Activity, text: CharSequence): View {
        val density = activity.resources.displayMetrics.density
        val view = TextView(activity)
        view.text = text
        view.textSize = 11f
        view.setTextColor(NbPalette.textSecondary(activity))
        view.setPadding((22 * density).toInt(), (10 * density).toInt(), (22 * density).toInt(), (6 * density).toInt())
        return view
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
