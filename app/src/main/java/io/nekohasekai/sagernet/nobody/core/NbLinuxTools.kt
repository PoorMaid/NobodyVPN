package io.nekohasekai.sagernet.nobody.core

import android.content.Context

object NbLinuxTools {

    data class Tool(
        val id: String,
        val name: String,
        val summary: String,
        val packages: String,
        val probe: String,
    )

    val ALL: List<Tool> = listOf(
        Tool("base", "基础工具", "bash、curl、wget、nano 与常用文件命令", "bash curl wget nano coreutils findutils grep sed tar gzip unzip ca-certificates", "bash"),
        Tool("python", "Python 3", "python3 与 pip，可跑脚本与虚拟环境", "python3 py3-pip", "python3"),
        Tool("ssh", "SSH 客户端", "ssh、scp、sftp，连远程主机", "openssh-client", "ssh"),
        Tool("sshd", "SSH 服务端", "把手机当远程终端登录", "openssh-server", "sshd"),
        Tool("git", "Git", "克隆、提交与查看仓库", "git", "git"),
        Tool("node", "Node.js", "node 与 npm 运行时", "nodejs npm", "node"),
        Tool("build", "编译工具链", "gcc、make、musl-dev", "build-base", "gcc"),
        Tool("editor", "进阶编辑器", "vim 与 nano 增强", "vim nano", "vim"),
        Tool("net", "网络工具", "ping、traceroute、nmap、nc", "iputils traceroute nmap netcat-openbsd", "nmap"),
        Tool("media", "媒体工具", "ffmpeg 与 imagemagick", "ffmpeg imagemagick", "ffmpeg"),
        Tool("archive", "压缩解压", "zip、unzip、xz、tar 完整支持", "zip unzip xz tar", "xz"),
        Tool("crypto", "证书与哈希", "openssl、sha 系列工具", "openssl coreutils", "openssl"),
    )

    fun find(id: String): Tool? = ALL.firstOrNull { it.id == id }

    fun ready(context: Context, tool: Tool): Boolean {
        if (!NbLinux.installed(context)) return false
        val result = NbLinux.execIn(context, "command -v " + tool.probe + " >/dev/null 2>&1 && echo yes", 40)
        return result.ok && result.output.contains("yes")
    }

    fun state(context: Context): Map<String, Boolean> {
        val map = LinkedHashMap<String, Boolean>()
        if (!NbLinux.installed(context)) {
            for (tool in ALL) map[tool.id] = false
            return map
        }
        val probe = StringBuilder()
        for (tool in ALL) {
            probe.append("command -v ").append(tool.probe).append(" >/dev/null 2>&1 && echo ").append(tool.id).append(" || true; ")
        }
        val result = NbLinux.execIn(context, probe.toString(), 90)
        val hit = result.output.lineSequence().map { it.trim() }.toHashSet()
        for (tool in ALL) map[tool.id] = hit.contains(tool.id)
        return map
    }

    fun install(context: Context, tool: Tool, onLine: (String) -> Unit): Boolean {
        if (!NbLinux.installed(context)) {
            onLine("请先安装 Linux 环境")
            return false
        }
        if (ready(context, tool)) {
            onLine(tool.name + " 已经装好了")
            return true
        }
        val command = "apk update -q && apk add --no-cache -q --no-progress " + tool.packages
        var result = NbLinux.execIn(context, command, 1500)
        onLine(result.output)
        if (!result.ok) {
            onLine("直连镜像没成功，自动换回 http 源重试")
            NbLinux.repairSources(context)
            result = NbLinux.execIn(context, command, 1500)
            onLine(result.output)
        }
        if (!result.ok) {
            onLine("安装命令返回失败，退出码 " + result.code)
            return false
        }
        val ok = ready(context, tool)
        onLine(if (ok) tool.name + " 已就绪" else "命令执行完成但找不到 " + tool.probe + "，可能源里缺包")
        return ok
    }

    fun remove(context: Context, tool: Tool, onLine: (String) -> Unit): Boolean {
        if (!NbLinux.installed(context)) return false
        val result = NbLinux.execIn(context, "apk del " + tool.packages, 600)
        onLine(result.output)
        if (!result.ok) return false
        return !ready(context, tool)
    }
}
