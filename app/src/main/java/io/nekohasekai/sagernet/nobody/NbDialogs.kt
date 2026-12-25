package io.nekohasekai.sagernet.nobody

import android.app.Activity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.nekohasekai.sagernet.R

object NbDialogs {

    fun round(activity: Activity, dialog: AlertDialog) {
        dialog.setOnShowListener {
            try {
                dialog.window?.setBackgroundDrawableResource(R.drawable.bg_nobody_dialog)
                val width = (activity.resources.displayMetrics.widthPixels * 0.9f).toInt()
                dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            } catch (e: Throwable) {
            }
        }
    }

    fun input(
        activity: Activity,
        title: CharSequence,
        hint: CharSequence,
        maxLength: Int,
        initial: String,
        onDone: (String?) -> Unit,
    ) {
        val density = activity.resources.displayMetrics.density
        val pad = (density * 22).toInt()
        val container = FrameLayout(activity).apply {
            setPadding(pad, (density * 6).toInt(), pad, 0)
        }
        val layout = TextInputLayout(activity).apply {
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            setBoxCornerRadiusTopStart(density * 14f)
            setBoxCornerRadiusTopEnd(density * 14f)
            setBoxCornerRadiusBottomStart(density * 14f)
            setBoxCornerRadiusBottomEnd(density * 14f)
            this.hint = hint
            isCounterEnabled = true
            setCounterMaxLength(maxLength)
        }
        val edit = TextInputEditText(activity).apply {
            setSingleLine(true)
            setText(initial)
            setSelection(text?.length ?: 0)
        }
        layout.addView(
            edit,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        container.addView(
            layout,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ -> onDone(edit.text?.toString() ?: "") }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onDone(null) }
            .create()
        round(activity, dialog)
        dialog.show()
    }
}
