package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.NbUi

object BrowserAiLive {

    @Volatile var running = false
        private set

    @Volatile var task = ""
        private set

    @Volatile var startedAt = 0L
        private set

    private val lines = ArrayList<String>()

    @Volatile private var listener: ((String) -> Unit)? = null

    @Volatile var onState: (() -> Unit)? = null

    @Volatile var selfNav = false

    private val notes = ArrayList<String>()

    fun note(text: String) {
        if (text.isBlank()) return
        synchronized(notes) { notes.add(text) }
    }

    fun takeNotes(): List<String> = synchronized(notes) {
        val copy = notes.toList()
        notes.clear()
        copy
    }

    fun start(newTask: String) {
        synchronized(lines) { lines.clear() }
        task = newTask
        startedAt = System.currentTimeMillis()
        running = true
        notifyState()
    }

    fun push(line: String) {
        synchronized(lines) {
            lines.add(line)
            while (lines.size > 800) lines.removeAt(0)
        }
        val target = listener
        if (target != null) NbUi.post { target.invoke(line) }
    }

    fun finish() {
        running = false
        notifyState()
    }

    fun dump(): String = synchronized(lines) { lines.joinToString("\n\n") }

    fun attach(target: ((String) -> Unit)?) {
        listener = target
    }

    fun clear() {
        synchronized(lines) { lines.clear() }
    }

    private fun notifyState() {
        val hook = onState ?: return
        NbUi.post { hook.invoke() }
    }
}
