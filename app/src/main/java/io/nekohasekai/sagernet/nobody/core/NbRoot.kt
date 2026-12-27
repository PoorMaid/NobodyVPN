package io.nekohasekai.sagernet.nobody.core

object NbRoot {

    fun available(): Boolean = NbPriv.rootAvailable()

    fun run(command: String, timeout: Long = 8): String =
        NbPriv.exec(application, command, NbPriv.ROOT, timeout.toInt()).output

    fun exec(command: String, timeout: Long = 8): Boolean = run(command, timeout).isNotEmpty()

    fun reset() = Unit

    private val application: android.content.Context
        get() = io.nekohasekai.sagernet.SagerNet.application
}
