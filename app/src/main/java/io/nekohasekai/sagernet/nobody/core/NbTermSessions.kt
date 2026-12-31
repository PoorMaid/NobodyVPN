package io.nekohasekai.sagernet.nobody.core

import android.content.Context

object NbTermSessions {

    class Tab(
        val id: Int,
        var title: String,
        val channel: Int,
        val linux: Boolean,
        val buffer: StringBuilder = StringBuilder(),
        var session: NbTermSession? = null,
        var running: Boolean = false,
        var exitCode: Int = 0,
        var created: Long = System.currentTimeMillis(),
    )

    interface Sink {
        fun onUpdate(id: Int)
        fun onExit(id: Int, code: Int)
    }

    private const val LIMIT = 120000
    private const val TRIM = 40000
    private val tabs = ArrayList<Tab>()
    private var sink: Sink? = null
    private var nextId = 1

    var activeId = 0
        private set

    fun bind(target: Sink?) {
        sink = target
    }

    fun list(): List<Tab> = ArrayList(tabs)

    fun find(id: Int): Tab? {
        for (tab in tabs) if (tab.id == id) return tab
        return null
    }

    fun active(): Tab? = find(activeId)

    fun count(): Int = tabs.size

    fun running(): Int = tabs.count { it.running }

    fun select(id: Int): Boolean {
        if (find(id) == null) return false
        activeId = id
        return true
    }

    fun open(context: Context, channel: Int, linux: Boolean, title: String): String {
        val app = context.applicationContext
        if (linux) NbLinux.ensureLibs(app)
        val argv = if (linux) NbLinux.startArgv(app) else arrayOf("/system/bin/sh")
        val env = if (linux) NbLinux.startEnv(app) else emptyArray()
        val workDir = if (linux) NbLinux.rootfs(app).absolutePath else "/"
        val id = nextId++
        val tab = Tab(id, title, channel, linux)
        val session = NbTermSession(app, argv, env, if (linux) NbPriv.APP else channel, workDir)
        val error = session.start(object : NbTermSession.Listener {
            override fun onOutput(text: String) {
                write(tab, text)
            }

            override fun onExit(code: Int) {
                tab.running = false
                tab.exitCode = code
                write(tab, System.lineSeparator() + "[会话已结束，退出码 " + code + "]" + System.lineSeparator())
                sink?.onExit(id, code)
            }
        })
        if (error.isNotEmpty()) {
            runCatching { session.stop() }
            return error
        }
        tab.session = session
        tab.running = true
        if (tab.buffer.isEmpty()) {
            write(tab, System.lineSeparator() + "NobodyVPN 终端 · " + title + System.lineSeparator())
        }
        tabs.add(tab)
        activeId = id
        return ""
    }

    fun close(id: Int) {
        val tab = find(id) ?: return
        runCatching { tab.session?.stop() }
        tab.running = false
        tab.session = null
        tabs.remove(tab)
        if (activeId == id) {
            activeId = if (tabs.isEmpty()) 0 else tabs[tabs.size - 1].id
        }
    }

    fun closeAll() {
        for (tab in ArrayList(tabs)) {
            runCatching { tab.session?.stop() }
            tab.running = false
            tab.session = null
        }
        tabs.clear()
        activeId = 0
    }

    fun rename(id: Int, title: String) {
        val tab = find(id) ?: return
        tab.title = if (title.isBlank()) tab.title else title.trim()
    }

    fun append(text: String) {
        val tab = active() ?: return
        write(tab, text)
    }

    fun appendTo(id: Int, text: String) {
        val tab = find(id) ?: return
        write(tab, text)
    }

    fun text(id: Int): String {
        val tab = find(id) ?: return ""
        return synchronized(tab.buffer) { tab.buffer.toString() }
    }

    fun clear(id: Int) {
        val tab = find(id) ?: return
        synchronized(tab.buffer) { tab.buffer.setLength(0) }
        sink?.onUpdate(id)
    }

    fun send(line: String) {
        sendRaw(line + "\n")
    }

    fun sendRaw(text: String) {
        val tab = active() ?: return
        val session = tab.session ?: return
        session.sendRaw(text)
    }

    fun sendTo(id: Int, text: String) {
        val tab = find(id) ?: return
        tab.session?.sendRaw(text)
    }

    private fun write(tab: Tab, text: String) {
        if (text.isEmpty()) return
        synchronized(tab.buffer) {
            tab.buffer.append(text)
            if (tab.buffer.length > LIMIT) {
                tab.buffer.delete(0, TRIM)
            }
        }
        sink?.onUpdate(tab.id)
    }
}
