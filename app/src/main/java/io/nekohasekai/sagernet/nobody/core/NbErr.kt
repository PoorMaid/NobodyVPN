package io.nekohasekai.sagernet.nobody.core

object NbErr {

    fun text(error: Throwable?): String {
        if (error == null) return "未知错误"
        val raw = error.message?.trim().orEmpty()
        val mapped = map(error)
        if (raw.isEmpty()) return mapped
        if (mapped.isEmpty()) return raw.take(300)
        return mapped + "：" + raw.take(300)
    }

    fun brief(error: Throwable?): String {
        if (error == null) return "未知错误"
        val raw = error.message?.trim().orEmpty()
        if (raw.isNotEmpty()) return raw.take(120)
        return map(error)
    }

    fun chain(error: Throwable?): List<String> {
        val out = ArrayList<String>()
        var current = error
        var depth = 0
        while (current != null && depth < 5) {
            out.add(current.javaClass.simpleName + " · " + text(current))
            current = current.cause
            depth++
        }
        return out
    }

    private fun map(error: Throwable): String = when (error) {
        is java.io.FileNotFoundException -> "文件不存在或没有读取权限"
        is SecurityException -> "系统拒绝了这项操作"
        is java.net.UnknownHostException -> "域名解析失败，检查网络或代理"
        is java.net.SocketTimeoutException -> "连接超时"
        is java.net.ConnectException -> "连接被拒绝"
        is java.io.IOException -> "读写或网络中断"
        is ClassCastException -> "控件类型不匹配，界面版本不一致"
        is OutOfMemoryError -> "内存不足"
        is NullPointerException -> "取到了空值"
        is IllegalStateException -> "当前状态不允许这个操作"
        is InterruptedException -> "操作被中断"
        is java.util.concurrent.TimeoutException -> "等待超时"
        else -> byName(error.javaClass.simpleName)
    }

    private fun byName(name: String): String = when (name) {
        "AccessDeniedException" -> "没有写入权限"
        "FileSystemException" -> "文件系统拒绝了这次操作"
        "ErrnoException" -> "系统调用失败"
        "SSLException" -> "加密连接失败"
        "SSLHandshakeException" -> "证书或加密握手失败"
        "JSONException" -> "返回内容不是有效数据"
        "NumberFormatException" -> "数字格式不对"
        "IndexOutOfBoundsException" -> "数组或列表越界"
        "ActivityNotFoundException" -> "设备上没有能打开它的应用"
        else -> ""
    }
}
