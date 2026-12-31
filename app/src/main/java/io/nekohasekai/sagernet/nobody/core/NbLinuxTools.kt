package io.nekohasekai.sagernet.nobody.core

import android.content.Context

object NbLinuxTools {

    data class Tool(
        val id: String,
        val name: String,
        val summary: String,
        val packages: String,
        val probe: String,
        val size: String = "",
        val group: String = "常用",
    )

    const val GROUP_BASE = "基础"
    const val GROUP_DEV = "开发"
    const val GROUP_NET = "网络"
    const val GROUP_UTIL = "工具"

    val ALL: List<Tool> = listOf(
        Tool("base", "基础工具", "bash、curl、wget、nano 与常用文件命令", "bash curl wget nano coreutils findutils grep sed tar gzip unzip ca-certificates", "bash", "≈18MB", GROUP_BASE),
        Tool("archive", "压缩解压", "zip、unzip、xz、tar 完整支持", "zip unzip xz tar", "xz", "≈4MB", GROUP_BASE),
        Tool("crypto", "证书与哈希", "openssl 与 sha 系列工具", "openssl coreutils", "openssl", "≈3MB", GROUP_BASE),
        Tool("python", "Python 3", "python3 与 pip，可跑脚本与虚拟环境", "python3 py3-pip", "python3", "≈55MB", GROUP_DEV),
        Tool("java", "Java 运行环境", "openjdk17 JRE，跑 jar 与 Java 程序", "openjdk17-jre-headless", "java", "≈120MB", GROUP_DEV),
        Tool("jdk", "Java 开发工具", "openjdk17 JDK，含 javac 编译", "openjdk17", "javac", "≈230MB", GROUP_DEV),
        Tool("git", "Git", "克隆、提交与查看仓库", "git", "git", "≈22MB", GROUP_DEV),
        Tool("node", "Node.js", "node 与 npm 运行时", "nodejs", "node", "≈40MB", GROUP_DEV),
        Tool("build", "编译工具链", "gcc、make、musl-dev", "build-base", "gcc", "≈150MB", GROUP_DEV),
        Tool("editor", "进阶编辑器", "vim 与 nano 增强", "vim nano", "vim", "≈14MB", GROUP_DEV),
        Tool("ssh", "SSH 客户端", "ssh、scp、sftp，连远程主机", "openssh-client", "ssh", "≈6MB", GROUP_NET),
        Tool("sshd", "SSH 服务端", "把手机当远程终端登录", "openssh-server", "sshd", "≈5MB", GROUP_NET),
        Tool("net", "网络工具", "ping、traceroute、nmap、nc", "iputils traceroute nmap netcat-openbsd", "nmap", "≈20MB", GROUP_NET),
        Tool("dns", "域名诊断", "dig、nslookup、host 查询解析", "bind-tools iputils", "dig", "≈10MB", GROUP_NET),
        Tool("rsync", "增量同步", "跨设备增量拷贝与镜像备份", "rsync", "rsync", "≈2MB", GROUP_NET),
        Tool("media", "媒体工具", "ffmpeg 与 imagemagick", "ffmpeg imagemagick", "ffmpeg", "≈90MB", GROUP_UTIL),
        Tool("sys", "系统监控", "htop、ps、tree、file 查看进程与文件", "htop procps tree file", "htop", "≈6MB", GROUP_UTIL),
        Tool("tmux", "会话保持", "tmux 后台会话，断线不丢任务", "tmux", "tmux", "≈2MB", GROUP_UTIL),
        Tool("jq", "JSON 处理", "jq 解析与筛选 JSON", "jq", "jq", "≈1MB", GROUP_UTIL),
        Tool("sqlite", "SQLite", "sqlite3 命令行数据库", "sqlite", "sqlite3", "≈2MB", GROUP_UTIL),
    )

    fun find(id: String): Tool? = ALL.firstOrNull { it.id == id }

    fun groups(): List<String> = listOf(GROUP_BASE, GROUP_DEV, GROUP_NET, GROUP_UTIL)

    fun of(group: String): List<Tool> = ALL.filter { it.group == group }

    fun ready(context: Context, tool: Tool): Boolean {
        if (!NbLinux.installed(context)) return false
        val result = NbLinux.execIn(context, "command -v " + tool.probe + " >/dev/null 2>&1 && echo yes", 40)
        return result.ok && result.output.contains("yes")
    }

    fun state(context: Context): Map<String, Boolean> {
        val map = LinkedHashMap<String, Boolean>()
        for (tool in ALL) map[tool.id] = false
        if (!NbLinux.installed(context)) return map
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
        val space = NbLinux.freeSpace(context)
        if (space < 120L * 1024 * 1024) {
            onLine("剩余空间不足 120MB，建议先清理后再装 " + tool.name)
        }
        val command = "apk update -q && apk add --no-cache -q --no-progress " + tool.packages
        var result = NbLinux.execIn(context, command, 1800)
        onLine(result.output)
        if (!result.ok) {
            onLine("直连地址没成功，自动换成 http 源重试")
            NbLinux.repairSources(context)
            result = NbLinux.execIn(context, command, 1800)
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
