package io.nekohasekai.sagernet.nobody.core

object NbTermInput {

    const val CTRL_C = "\u0003"
    const val CTRL_D = "\u0004"
    const val CTRL_L = "\u000c"
    const val CTRL_Z = "\u001a"
    const val CTRL_A = "\u0001"
    const val CTRL_E = "\u0005"
    const val TAB = "\t"
    const val ESC = "\u001b"
    const val UP = "\u001b[A"
    const val DOWN = "\u001b[B"
    const val RIGHT = "\u001b[C"
    const val LEFT = "\u001b[D"
    const val HOME = "\u001b[H"
    const val END = "\u001b[F"

    data class Key(val label: String, val payload: String, val hint: String)

    val KEYS: List<Key> = listOf(
        Key("CTRL-C", CTRL_C, "中断当前命令"),
        Key("TAB", TAB, "补全或切换焦点"),
        Key("↑", UP, "上一条命令"),
        Key("↓", DOWN, "下一条命令"),
        Key("←", LEFT, "光标左移"),
        Key("→", RIGHT, "光标右移"),
        Key("CTRL-D", CTRL_D, "结束输入"),
        Key("CTRL-L", CTRL_L, "清屏"),
        Key("ESC", ESC, "退出当前模式"),
    )

    fun ctrlOf(ch: Char): String = when (ch.lowercaseChar()) {
        'a' -> CTRL_A
        'c' -> CTRL_C
        'd' -> CTRL_D
        'e' -> CTRL_E
        'l' -> CTRL_L
        'z' -> CTRL_Z
        else -> ""
    }
}
