package io.nekohasekai.sagernet.nobody.core

import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText

class NbTextGuard(
    private val edit: EditText,
    private val onChange: (String) -> Unit,
) {

    private var value: String = edit.text?.toString().orEmpty()
    private var syncing = false

    init {
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (syncing) return
                val next = s?.toString().orEmpty()
                if (next == value) return
                value = next
                runCatching { onChange(next) }
            }
        })
    }

    fun current(): String = value

    fun set(text: String) {
        value = text
        if (edit.text?.toString() == text) return
        syncing = true
        runCatching {
            edit.setText(text)
            edit.setSelection(text.length)
        }
        syncing = false
    }

    fun clear() = set("")

    fun typed(): Boolean = edit.hasFocus() && edit.text?.toString().orEmpty() == value

    companion object {
        fun attach(edit: EditText, onChange: (String) -> Unit): NbTextGuard = NbTextGuard(edit, onChange)
    }
}