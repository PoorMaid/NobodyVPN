package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.nekohasekai.sagernet.R

object NbSheet {

    data class Action(
        val label: CharSequence,
        val icon: Int = 0,
        val danger: Boolean = false,
        val emphasized: Boolean = false,
        val section: String? = null,
        val detail: CharSequence? = null,
        val badge: String? = null,
        val checked: Boolean? = null,
        val onToggle: ((Boolean) -> Unit)? = null,
        val onClick: () -> Unit,
    )

    data class BoardItem(
        val label: CharSequence,
        val desc: CharSequence? = null,
        val icon: Int = 0,
        val group: String = "功能",
        val badge: String? = null,
        val active: Boolean = false,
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
            if (sheet != null) {
                val density = activity.resources.displayMetrics.density
                val params = sheet.layoutParams
                if (params is ViewGroup.MarginLayoutParams) {
                    val side = (8 * density).toInt()
                    params.leftMargin = side
                    params.rightMargin = side
                    params.bottomMargin = (6 * density).toInt()
                    sheet.layoutParams = params
                }
                configureSheet(activity, dialog, sheet)
            }
        }
        return dialog
    }

    private const val MODE_EDGE = 0
    private const val MODE_HANDLE = 1
    private const val MODE_HEADER = 2

    private fun configureSheet(activity: Activity, dialog: BottomSheetDialog, sheet: View) {
        try {
            val behavior = BottomSheetBehavior.from(sheet)
            behavior.isHideable = true
            behavior.skipCollapsed = true
            behavior.isDraggable = true
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            sheet.post { runCatching { behavior.state = BottomSheetBehavior.STATE_EXPANDED } }
        } catch (e: Throwable) {
        }
        sheet.isFocusableInTouchMode = false
        runCatching { NbBar.tintAll(sheet, NbPalette.textPrimary(activity)) }
        dialog.setOnDismissListener {
            runCatching { sheet.animate().cancel() }
            runCatching { sheet.translationY = 0f }
        }
        val slop = ViewConfiguration.get(activity).scaledTouchSlop
        val drag = SheetDrag(sheet, slop, dialog)
        sheet.findViewById<View>(R.id.sheet_handle)?.setOnTouchListener { _, event ->
            drag.onTouch(event, MODE_HANDLE)
        }
        sheet.findViewById<View>(R.id.board_handle)?.setOnTouchListener { _, event ->
            drag.onTouch(event, MODE_HANDLE)
        }
        val scroll = sheet.findViewById<View>(R.id.board_scroll)
            ?: sheet.findViewById<View>(R.id.sheet_scroll)
            ?: sheet.findViewById<View>(R.id.detail_rows)
        val header = sheet.findViewById<View>(R.id.board_root)
            ?: sheet.findViewById<View>(R.id.sheet_root)
        if (scroll != null && header != null) {
            val scrollLoc = IntArray(2)
            val headerLoc = IntArray(2)
            header.setOnTouchListener { view, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    view.getLocationInWindow(headerLoc)
                    scroll.getLocationInWindow(scrollLoc)
                }
                if (event.rawY > scrollLoc[1] && scrollLoc[1] > headerLoc[1]) {
                    false
                } else {
                    drag.onTouch(event, MODE_HEADER)
                }
            }
        }
        if (scroll != null) drag.attachScroll(scroll)
        dialog.findViewById<View>(com.google.android.material.R.id.touch_outside)?.setOnTouchListener { _, event ->
            drag.onTouch(event, MODE_EDGE)
        }
        val decor = dialog.window?.decorView
        if (decor != null && decor !== sheet) {
            decor.setOnTouchListener { _, event ->
                drag.onTouch(event, MODE_EDGE)
            }
        }
    }

    private class SheetDrag(
        private val sheet: View,
        private val slop: Int,
        private val dialog: BottomSheetDialog,
    ) {

        private var downY = 0f
        private var active = false
        private var moved = false
        private var scrollY = 0f
        private var scrollTake = false

        fun attachScroll(scroll: View) {
            scroll.setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        scrollY = event.rawY
                        scrollBase = event.rawY
                        scrollTake = false
                        scrollMode = view.overScrollMode
                        false
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (scrollTake) {
                            val offset = event.rawY - scrollBase
                            if (offset <= 0f) {
                                releaseScroll(view)
                                false
                            } else {
                                sheet.animate().cancel()
                                sheet.translationY = offset
                                true
                            }
                        } else if (event.rawY - scrollY > slop && !view.canScrollVertically(-1)) {
                            scrollTake = true
                            scrollBase = event.rawY
                            sheet.animate().cancel()
                            sheet.translationY = 0f
                            view.overScrollMode = View.OVER_SCROLL_NEVER
                            true
                        } else {
                            false
                        }
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (!scrollTake) {
                            false
                        } else {
                            val dragged = sheet.translationY
                            val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                            releaseScroll(view)
                            if (cancelled) {
                                false
                            } else {
                                if (dragged > limit()) close() else back()
                                true
                            }
                        }
                    }

                    else -> false
                }
            }
        }

        private var scrollBase = 0f
        private var scrollMode = View.OVER_SCROLL_ALWAYS

        private fun releaseScroll(view: View) {
            scrollTake = false
            scrollBase = 0f
            runCatching { view.overScrollMode = scrollMode }
            sheet.animate().cancel()
            sheet.animate().translationY(0f).setDuration(120).start()
        }

        private fun dismissNow() {
            runCatching { if (dialog.isShowing) dialog.dismiss() }
        }

        private fun close() {
            sheet.animate().cancel()
            val target = if (sheet.height > 0) sheet.height.toFloat() else 2400f
            sheet.animate().translationY(target).setDuration(180)
                .withEndAction { dismissNow() }
                .start()
        }

        private fun back() {
            sheet.animate().cancel()
            sheet.animate().translationY(0f).setDuration(160).start()
        }

        private fun limit(): Float {
            val height = if (sheet.height > 0) sheet.height.toFloat() else 2400f
            val dp = 96f * sheet.resources.displayMetrics.density
            return minOf(dp, height * 0.22f)
        }

        fun onTouch(event: MotionEvent, mode: Int): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (mode == MODE_EDGE) {
                        val location = IntArray(2)
                        sheet.getLocationOnScreen(location)
                        if (event.rawY > location[1] + 6) return false
                    }
                    downY = event.rawY
                    active = true
                    moved = false
                    sheet.animate().cancel()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!active) return false
                    val delta = event.rawY - downY
                    if (!moved && kotlin.math.abs(delta) > slop) moved = true
                    if (moved) sheet.translationY = if (delta > 0f) delta else 0f
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!active) return false
                    active = false
                    if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        sheet.translationY = 0f
                        return false
                    }
                    if (!moved) {
                        if (mode == MODE_HEADER) back() else close()
                        return true
                    }
                    if (sheet.translationY > limit()) {
                        close()
                    } else {
                        back()
                    }
                    return true
                }
            }
            return false
        }
    }

    fun showMenu(
        activity: Activity,
        title: CharSequence,
        subtitle: CharSequence?,
        actions: List<Action>,
        searchable: Boolean = false,
        headerIcon: Int = 0,
        headerAction: (() -> Unit)? = null,
    ) {
        if (!NbUi.alive(activity)) return
        val dialog = newSheet(activity)
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_nobody_menu, null)
        bindHeaderAction(dialog, root, headerIcon, headerAction)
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
            val row = inflater.inflate(R.layout.item_sheet_action, list, false) as LinearLayout
            val icon = row.findViewById<ImageView>(R.id.action_icon)
            val text = row.findViewById<TextView>(R.id.action_text)
            if (action.icon == 0) {
                icon.visibility = View.GONE
            } else {
                icon.setImageResource(action.icon)
            }
            text.text = if (action.badge.isNullOrBlank()) action.label else action.label.toString() + " · " + action.badge
            val detailView = row.findViewById<TextView>(R.id.action_detail)
            if (detailView != null) {
                if (action.detail.isNullOrBlank()) {
                    detailView.visibility = View.GONE
                } else {
                    detailView.text = action.detail
                    detailView.visibility = View.VISIBLE
                }
            }
            when {
                action.danger -> text.setTextColor(NbPalette.danger(activity))
                action.emphasized -> {
                    text.setTextColor(NbPalette.accent(activity))
                    text.setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
                }
            }
            if (action.checked != null) {
                val toggle = com.google.android.material.switchmaterial.SwitchMaterial(activity)
                toggle.isChecked = action.checked
                toggle.setPadding(0, 0, 0, 0)
                val params = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                params.setMargins((10 * activity.resources.displayMetrics.density).toInt(), 0, 0, 0)
                row.addView(toggle, params)
                val handler = action.onToggle
                toggle.setOnCheckedChangeListener { _, value ->
                    if (handler != null) {
                        runCatching { handler.invoke(value) }
                    } else {
                        runCatching { action.onClick() }
                        runCatching { dialog.dismiss() }
                    }
                }
                row.setOnClickListener {
                    toggle.isChecked = !toggle.isChecked
                }
            } else {
                row.setOnClickListener {
                    dialog.dismiss()
                    try {
                        action.onClick()
                    } catch (e: Throwable) {
                    }
                }
            }
            if (searchable) rowHolder.add(row to (action.label.toString() + " " + action.detail?.toString().orEmpty()))
            list.addView(row)
        }
        dialog.setContentView(root)
        try {
            dialog.show()
        } catch (e: Throwable) {
        }
    }

    var crossSearch: ((Activity, String) -> List<BoardItem>)? = null

    fun showBoard(
        activity: Activity,
        title: CharSequence,
        subtitle: CharSequence?,
        items: List<BoardItem>,
        headerIcon: Int = 0,
        headerAction: (() -> Unit)? = null,
        searchHint: String? = null,
    ) {
        if (!NbUi.alive(activity)) return
        val dialog = newSheet(activity)
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_nobody_board, null)
        root.findViewById<TextView>(R.id.board_title).text = title
        val sub = root.findViewById<TextView>(R.id.board_subtitle)
        if (subtitle.isNullOrBlank()) {
            sub.visibility = View.GONE
        } else {
            sub.text = subtitle
        }
        val action = root.findViewById<android.widget.ImageButton>(R.id.board_action)
        if (headerAction == null) {
            action.visibility = View.GONE
        } else {
            action.visibility = View.VISIBLE
            if (headerIcon != 0) action.setImageResource(headerIcon)
            action.setOnClickListener {
                runCatching { dialog.dismiss() }
                runCatching { headerAction() }
            }
        }
        val search = root.findViewById<android.widget.EditText>(R.id.board_search)
        if (searchHint != null) search.hint = searchHint
        val list = root.findViewById<LinearLayout>(R.id.board_list)
        val scroll = root.findViewById<View>(R.id.board_scroll)
        val groups = LinkedHashMap<String, MutableList<BoardItem>>()
        for (item in items) {
            groups.getOrPut(item.group) { ArrayList() }.add(item)
        }
        fun render(keyword: String) {
            list.removeAllViews()
            val word = keyword.trim().lowercase()
            var shown = 0
            for ((group, members) in groups) {
                val matched = if (word.isEmpty()) members else members.filter {
                    it.label.toString().lowercase().contains(word) ||
                        it.desc?.toString()?.lowercase()?.contains(word) == true ||
                        group.lowercase().contains(word)
                }
                if (matched.isEmpty()) continue
                list.addView(boardGroupHeader(activity, group, matched.size))
                list.addView(boardGrid(activity, matched, dialog))
                shown += matched.size
            }
            if (shown == 0 && word.isNotEmpty()) {
                val extra = runCatching { crossSearch?.invoke(activity, word) }.getOrNull().orEmpty()
                if (extra.isNotEmpty()) {
                    list.addView(boardGroupHeader(activity, "全站搜索", extra.size))
                    list.addView(boardGrid(activity, extra, dialog))
                    shown += extra.size
                }
            }
            if (shown == 0) {
                val empty = TextView(activity)
                empty.text = activity.getString(R.string.nobody_board_empty)
                empty.textSize = 12.5f
                empty.setTextColor(NbPalette.textSecondary(activity))
                empty.gravity = android.view.Gravity.CENTER
                empty.setPadding(0, (28 * activity.resources.displayMetrics.density).toInt(), 0, 0)
                list.addView(empty)
            }
            scroll.post { runCatching { scroll.scrollTo(0, 0) } }
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
                render(text?.toString().orEmpty())
            }
            override fun afterTextChanged(text: android.text.Editable?) = Unit
        })
        render("")
        dialog.setContentView(root)
        runCatching { dialog.show() }
    }

    fun showConfirm(
        activity: Activity,
        title: CharSequence,
        message: CharSequence?,
        confirm: CharSequence = "确定",
        cancel: CharSequence = "取消",
        danger: Boolean = false,
        onCancel: (() -> Unit)? = null,
        onConfirm: () -> Unit,
    ) {
        if (!NbUi.alive(activity)) return
        val density = activity.resources.displayMetrics.density
        fun px(value: Int) = (value * density).toInt()
        val dialog = newSheet(activity)
        var decided = false
        dialog.setOnCancelListener {
            if (!decided) {
                decided = true
                runCatching { onCancel?.invoke() }
            }
        }
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_nobody_board, null)
        root.findViewById<TextView>(R.id.board_title).text = title
        val sub = root.findViewById<TextView>(R.id.board_subtitle)
        if (message.isNullOrBlank()) {
            sub.visibility = View.GONE
        } else {
            sub.text = message
            sub.visibility = View.VISIBLE
            sub.setTextIsSelectable(true)
            sub.maxLines = 18
            sub.movementMethod = android.text.method.ScrollingMovementMethod.getInstance()
        }
        root.findViewById<View>(R.id.board_search).visibility = View.GONE
        root.findViewById<View>(R.id.board_action).visibility = View.GONE
        val list = root.findViewById<LinearLayout>(R.id.board_list)
        val bar = LinearLayout(activity)
        bar.orientation = LinearLayout.HORIZONTAL
        fun sheetButton(label: CharSequence, strong: Boolean, tone: Int, action: () -> Unit): TextView {
            val text = TextView(activity)
            text.text = label
            text.textSize = 14f
            text.gravity = android.view.Gravity.CENTER
            text.setPadding(0, px(11), 0, px(11))
            text.isClickable = true
            text.isFocusable = true
            val bg = android.graphics.drawable.GradientDrawable()
            bg.cornerRadius = 13 * density
            if (strong) {
                bg.setColor(tone)
                text.setTextColor(NbPalette.onColor(tone))
            } else {
                bg.setColor(if (NbPalette.isNight(activity)) 0x14FFFFFF else 0x0F000000)
                text.setTextColor(NbPalette.textPrimary(activity))
            }
            text.background = bg
            text.setOnClickListener { action() }
            return text
        }
        val no = sheetButton(cancel, false, 0) {
            if (!decided) {
                decided = true
                runCatching { onCancel?.invoke() }
            }
            runCatching { dialog.dismiss() }
        }
        val tone = if (danger) NbPalette.danger(activity) else NbPalette.accent(activity)
        val yes = sheetButton(confirm, true, tone) {
            if (!decided) {
                decided = true
                runCatching { dialog.dismiss() }
                runCatching { onConfirm() }
            }
        }
        val leftParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        leftParams.marginEnd = px(8)
        bar.addView(no, leftParams)
        bar.addView(yes, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        list.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        dialog.setContentView(root)
        runCatching { dialog.show() }
    }

    fun showInput(
        activity: Activity,
        title: CharSequence,
        subtitle: CharSequence?,
        value: String,
        hint: String,
        password: Boolean = false,
        multiline: Boolean = false,
        confirm: CharSequence = "保存",
        onSave: (String) -> Unit,
    ) {
        if (!NbUi.alive(activity)) return
        val density = activity.resources.displayMetrics.density
        fun px(value: Int) = (value * density).toInt()
        val dialog = newSheet(activity)
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_nobody_board, null)
        root.findViewById<TextView>(R.id.board_title).text = title
        val sub = root.findViewById<TextView>(R.id.board_subtitle)
        if (subtitle.isNullOrBlank()) {
            sub.visibility = View.GONE
        } else {
            sub.text = subtitle
        }
        root.findViewById<View>(R.id.board_search).visibility = View.GONE
        root.findViewById<View>(R.id.board_action).visibility = View.GONE
        val list = root.findViewById<LinearLayout>(R.id.board_list)
        val editor = android.widget.EditText(activity)
        editor.setText(value)
        editor.hint = hint
        editor.textSize = 14f
        editor.setTextColor(NbPalette.textPrimary(activity))
        editor.setHintTextColor(NbPalette.textSecondary(activity))
        editor.setBackgroundResource(R.drawable.bg_nobody_row)
        editor.setPadding(px(13), px(12), px(13), px(12))
        editor.inputType = if (multiline) {
            android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        } else if (password) {
            android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        } else {
            android.text.InputType.TYPE_CLASS_TEXT
        }
        editor.minLines = if (multiline) 4 else 1
        editor.maxLines = if (multiline) 10 else 1
        editor.gravity = if (multiline) android.view.Gravity.TOP or android.view.Gravity.START else android.view.Gravity.CENTER_VERTICAL
        list.addView(editor, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val bar = LinearLayout(activity)
        bar.orientation = LinearLayout.HORIZONTAL
        val barParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        barParams.topMargin = px(12)
        fun sheetButton(label: CharSequence, strong: Boolean, action: () -> Unit): TextView {
            val text = TextView(activity)
            text.text = label
            text.textSize = 14f
            text.gravity = android.view.Gravity.CENTER
            text.setPadding(0, px(11), 0, px(11))
            text.isClickable = true
            text.isFocusable = true
            val bg = android.graphics.drawable.GradientDrawable()
            bg.cornerRadius = 13 * density
            val accent = NbPalette.accent(activity)
            if (strong) {
                bg.setColor(accent)
                text.setTextColor(NbPalette.onAccent(activity))
            } else {
                bg.setColor(if (NbPalette.isNight(activity)) 0x14FFFFFF else 0x0F000000)
                text.setTextColor(NbPalette.textPrimary(activity))
            }
            text.background = bg
            text.setOnClickListener { action() }
            return text
        }
        val cancel = sheetButton("取消", false) { runCatching { dialog.dismiss() } }
        val ok = sheetButton(confirm, true) {
            val text = editor.text.toString()
            runCatching { dialog.dismiss() }
            runCatching { onSave(text) }
        }
        val leftParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        leftParams.marginEnd = px(8)
        bar.addView(cancel, leftParams)
        bar.addView(ok, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        list.addView(bar, barParams)
        dialog.setContentView(root)
        runCatching { dialog.show() }
    }

    data class Choice(val label: CharSequence, val desc: CharSequence? = null)

    fun showChoice(
        activity: Activity,
        title: CharSequence,
        subtitle: CharSequence?,
        choices: List<Choice>,
        selected: Int,
        onPick: (Int) -> Unit,
    ) {
        if (!NbUi.alive(activity)) return
        val dialog = newSheet(activity)
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_nobody_board, null)
        root.findViewById<TextView>(R.id.board_title).text = title
        val sub = root.findViewById<TextView>(R.id.board_subtitle)
        if (subtitle.isNullOrBlank()) {
            sub.visibility = View.GONE
        } else {
            sub.text = subtitle
        }
        root.findViewById<View>(R.id.board_search).visibility = View.GONE
        root.findViewById<View>(R.id.board_action).visibility = View.GONE
        val list = root.findViewById<LinearLayout>(R.id.board_list)
        choices.forEachIndexed { index, choice ->
            list.addView(choiceRow(activity, choice.label, choice.desc, index == selected) {
                runCatching { dialog.dismiss() }
                runCatching { onPick(index) }
            })
        }
        dialog.setContentView(root)
        runCatching { dialog.show() }
    }

    fun showNumber(
        activity: Activity,
        title: CharSequence,
        subtitle: CharSequence?,
        value: Int,
        min: Int,
        max: Int,
        unit: String,
        presets: List<Int>,
        onPick: (Int) -> Unit,
    ) {
        if (!NbUi.alive(activity)) return
        val density = activity.resources.displayMetrics.density
        val dialog = newSheet(activity)
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_nobody_board, null)
        root.findViewById<TextView>(R.id.board_title).text = title
        val sub = root.findViewById<TextView>(R.id.board_subtitle)
        if (subtitle.isNullOrBlank()) {
            sub.visibility = View.GONE
        } else {
            sub.text = subtitle
        }
        root.findViewById<View>(R.id.board_search).visibility = View.GONE
        root.findViewById<View>(R.id.board_action).visibility = View.GONE
        val list = root.findViewById<LinearLayout>(R.id.board_list)

        val current = TextView(activity)
        current.text = value.toString() + unit
        current.textSize = 30f
        current.setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        current.setTextColor(NbPalette.accent(activity))
        current.setPadding(0, (6 * density).toInt(), 0, (10 * density).toInt())
        list.addView(current)

        val field = EditText(activity)
        field.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        field.setText(value.toString())
        field.textSize = 15f
        field.setTextColor(NbPalette.textPrimary(activity))
        field.setHintTextColor(NbPalette.textSecondary(activity))
        field.setPadding((14 * density).toInt(), (11 * density).toInt(), (14 * density).toInt(), (11 * density).toInt())
        field.background = activity.getDrawable(R.drawable.bg_nobody_field)
        field.hint = min.toString() + " - " + max
        list.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        if (presets.isNotEmpty()) {
            val strip = android.widget.HorizontalScrollView(activity)
            strip.isHorizontalScrollBarEnabled = false
            val chips = LinearLayout(activity)
            chips.orientation = LinearLayout.HORIZONTAL
            chips.setPadding(0, (10 * density).toInt(), 0, 0)
            for (preset in presets) {
                val chip = TextView(activity)
                chip.text = preset.toString() + unit
                chip.textSize = 12.5f
                chip.setTextColor(if (preset == value) NbPalette.onAccent(activity) else NbPalette.textPrimary(activity))
                chip.setPadding((14 * density).toInt(), (7 * density).toInt(), (14 * density).toInt(), (7 * density).toInt())
                chip.background = chipBackground(activity, preset == value)
                val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                params.setMargins(0, 0, (8 * density).toInt(), 0)
                chips.addView(chip, params)
                chip.setOnClickListener {
                    field.setText(preset.toString())
                    current.text = preset.toString() + unit
                    for (index in 0 until chips.childCount) {
                        val child = chips.getChildAt(index) as TextView
                        child.background = chipBackground(activity, child === chip)
                        child.setTextColor(if (child === chip) NbPalette.onAccent(activity) else NbPalette.textPrimary(activity))
                    }
                }
            }
            strip.addView(chips)
            list.addView(strip)
        }

        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val parsed = s?.toString()?.toIntOrNull()
                current.text = (parsed ?: 0).toString() + unit
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })

        val confirm = TextView(activity)
        confirm.text = "确定"
        confirm.gravity = android.view.Gravity.CENTER
        confirm.textSize = 15f
        confirm.setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        confirm.setTextColor(NbPalette.onAccent(activity))
        confirm.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 14 * density
            setColor(NbPalette.accent(activity))
        }
        val confirmParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (46 * density).toInt())
        confirmParams.topMargin = (16 * density).toInt()
        list.addView(confirm, confirmParams)
        confirm.setOnClickListener {
            val parsed = field.text.toString().toIntOrNull()
            if (parsed == null) {
                NbUi.toast(activity, "请输入 " + min + " 到 " + max + " 之间的数字")
                return@setOnClickListener
            }
            val fixed = parsed.coerceIn(min, max)
            runCatching { dialog.dismiss() }
            runCatching { onPick(fixed) }
        }

        dialog.setContentView(root)
        runCatching { dialog.show() }
    }

    private fun chipBackground(activity: Activity, active: Boolean): android.graphics.drawable.Drawable {
        val density = activity.resources.displayMetrics.density
        val accent = NbPalette.accent(activity)
        return android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 12 * density
            if (active) {
                setColor(accent)
            } else {
                setColor((accent and 0x00FFFFFF) or (0x14 shl 24))
            }
        }
    }

    private fun choiceRow(
        activity: Activity,
        label: CharSequence,
        desc: CharSequence?,
        active: Boolean,
        onClick: () -> Unit,
    ): View {
        val density = activity.resources.displayMetrics.density
        val accent = NbPalette.accent(activity)
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.HORIZONTAL
        box.gravity = android.view.Gravity.CENTER_VERTICAL
        box.setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
        box.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 15 * density
            if (active) {
                setColor((accent and 0x00FFFFFF) or (0x12 shl 24))
                setStroke((1.4f * density).toInt(), accent)
            } else {
                setColor(0x00000000)
                setStroke((1 * density).toInt(), (NbPalette.textSecondary(activity) and 0x00FFFFFF) or (0x33 shl 24))
            }
        }
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = (8 * density).toInt()
        box.layoutParams = params
        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL
        val title = TextView(activity)
        title.text = label
        title.textSize = 15f
        title.setTextColor(if (active) accent else NbPalette.textPrimary(activity))
        texts.addView(title)
        if (!desc.isNullOrBlank()) {
            val sub = TextView(activity)
            sub.text = desc
            sub.textSize = 11.5f
            sub.setTextColor(NbPalette.textSecondary(activity))
            sub.setPadding(0, (2 * density).toInt(), 0, 0)
            texts.addView(sub)
        }
        box.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val mark = TextView(activity)
        mark.text = if (active) "\u2713" else ""
        mark.textSize = 16f
        mark.setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        mark.setTextColor(accent)
        mark.setPadding((10 * density).toInt(), 0, 0, 0)
        box.addView(mark)
        box.setOnClickListener { onClick() }
        return box
    }

    private fun boardGroupHeader(activity: Activity, group: String, count: Int): View {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = android.view.Gravity.CENTER_VERTICAL
        val density = activity.resources.displayMetrics.density
        row.setPadding(0, (16 * density).toInt(), 0, (7 * density).toInt())
        val mark = View(activity)
        mark.setBackgroundColor(NbPalette.accent(activity))
        row.addView(mark, LinearLayout.LayoutParams((3 * density).toInt(), (12 * density).toInt()))
        val label = TextView(activity)
        label.text = group
        label.textSize = 12f
        label.setTextColor(NbPalette.textPrimary(activity))
        label.setPadding((8 * density).toInt(), 0, 0, 0)
        label.letterSpacing = 0.04f
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val badge = TextView(activity)
        badge.text = count.toString()
        badge.textSize = 11f
        badge.setTextColor(NbPalette.textSecondary(activity))
        row.addView(badge)
        return row
    }

    private fun boardGrid(activity: Activity, items: List<BoardItem>, dialog: BottomSheetDialog): View {
        val density = activity.resources.displayMetrics.density
        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL
        val holder = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        holder.bottomMargin = (2 * density).toInt()
        column.layoutParams = holder
        val perRow = 3
        val tileHeight = (94 * density).toInt()
        var index = 0
        while (index < items.size) {
            val row = LinearLayout(activity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = android.view.Gravity.TOP
            for (slot in 0 until perRow) {
                if (index + slot < items.size) {
                    val tile = boardTile(activity, items[index + slot], dialog)
                    val params = LinearLayout.LayoutParams(0, tileHeight, 1f)
                    if (slot < perRow - 1) params.marginEnd = (8 * density).toInt()
                    row.addView(tile, params)
                } else {
                    val spacer = android.view.View(activity)
                    row.addView(spacer, LinearLayout.LayoutParams(0, tileHeight, 1f))
                }
            }
            val rowParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            rowParams.bottomMargin = (8 * density).toInt()
            column.addView(row, rowParams)
            index += perRow
        }
        return column
    }

    private fun boardTile(activity: Activity, item: BoardItem, dialog: BottomSheetDialog): View {
        val density = activity.resources.displayMetrics.density
        fun px(value: Int) = (value * density).toInt()
        val night = NbPalette.isNight(activity)
        val tint = NbPalette.accent(activity)
        val holder = android.widget.FrameLayout(activity)
        holder.isClickable = true
        holder.isFocusable = true
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = 15 * density
        if (item.active) {
            bg.setColor((tint and 0x00FFFFFF) or 0x22FFFFFF.toInt())
            bg.setStroke(px(1).coerceAtLeast(1), tint)
        } else {
            bg.setColor(if (night) 0x1FFFFFFF else 0xFFFFFFFF.toInt())
            bg.setStroke(px(1).coerceAtLeast(1), if (night) 0x18FFFFFF else 0x12000000)
        }
        holder.background = bg
        val content = LinearLayout(activity)
        content.orientation = LinearLayout.VERTICAL
        content.gravity = android.view.Gravity.CENTER_HORIZONTAL
        content.setPadding(px(6), px(10), px(6), px(6))
        holder.addView(
            content,
            android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        val icon = ImageView(activity)
        icon.setImageResource(if (item.icon != 0) item.icon else R.drawable.ic_nobody_browser_logo)
        icon.setColorFilter(tint)
        content.addView(icon, LinearLayout.LayoutParams(px(22), px(22)))
        val label = TextView(activity)
        label.text = item.label
        label.textSize = 11f
        label.gravity = android.view.Gravity.CENTER
        label.maxLines = 2
        label.minLines = 2
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        label.setTextColor(NbPalette.textPrimary(activity))
        label.setPadding(0, px(6), 0, 0)
        content.addView(
            label,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        val mark = item.badge ?: if (item.active) "已启用" else null
        if (!mark.isNullOrBlank()) {
            val badge = TextView(activity)
            badge.text = mark
            badge.textSize = 9f
            badge.gravity = android.view.Gravity.CENTER
            badge.setTextColor(tint)
            badge.setPadding(px(5), 0, px(5), 0)
            val badgeBg = android.graphics.drawable.GradientDrawable()
            badgeBg.cornerRadius = px(6).toFloat()
            badgeBg.setColor((tint and 0x00FFFFFF) or 0x1A000000)
            badge.background = badgeBg
            val badgeParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.END or android.view.Gravity.TOP,
            )
            badgeParams.topMargin = px(6)
            badgeParams.rightMargin = px(6)
            holder.addView(badge, badgeParams)
        }
        holder.setOnClickListener {
            runCatching { dialog.dismiss() }
            runCatching { item.onClick.invoke() }
        }
        holder.setOnLongClickListener {
            val desc = item.desc?.toString().orEmpty()
            if (desc.isNotBlank()) NbUi.toast(activity, desc)
            desc.isNotBlank()
        }
        return holder
    }

    fun showGrid(
        activity: Activity,
        title: CharSequence,
        subtitle: CharSequence?,
        cells: List<Cell>,
        footer: CharSequence? = null,
        headerIcon: Int = 0,
        headerAction: (() -> Unit)? = null,
    ) {
        if (!NbUi.alive(activity)) return
        val dialog = newSheet(activity)
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_nobody_menu, null)
        bindHeaderAction(dialog, root, headerIcon, headerAction)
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

    private fun bindHeaderAction(
        dialog: BottomSheetDialog,
        root: View,
        icon: Int,
        action: (() -> Unit)?,
    ) {
        val button = root.findViewById<android.widget.ImageButton>(R.id.sheet_header_action) ?: return
        if (action == null) {
            button.visibility = View.GONE
            return
        }
        button.visibility = View.VISIBLE
        if (icon != 0) button.setImageResource(icon)
        button.setOnClickListener {
            runCatching { dialog.dismiss() }
            runCatching { action() }
        }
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
        onCopy: (() -> Unit)? = null,
        onConnect: (() -> Unit)? = null,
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
