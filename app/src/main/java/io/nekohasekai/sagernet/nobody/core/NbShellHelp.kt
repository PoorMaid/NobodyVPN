package io.nekohasekai.sagernet.nobody.core

object NbShellHelp {

    data class Entry(
        val name: String,
        val brief: String,
        val usage: String,
        val sample: String,
    )

    private val ENTRIES = listOf(
        Entry("apk", "Alpine 包管理器，装/删软件", "apk add 包名 | apk del 包名 | apk update | apk search 关键词", "apk add python3"),
        Entry("ls", "列出目录内容", "ls [-l] [-a] [目录]", "ls -l /etc"),
        Entry("cd", "切换目录", "cd 目录", "cd /root"),
        Entry("pwd", "显示当前目录", "pwd", "pwd"),
        Entry("cat", "查看文件内容", "cat 文件", "cat /etc/alpine-release"),
        Entry("less", "分页查看文件", "less 文件", "less /etc/profile"),
        Entry("grep", "在文本里搜索关键词", "grep 关键词 文件", "grep root /etc/passwd"),
        Entry("find", "按条件找文件", "find 目录 -name 文件名", "find / -name '*.conf'"),
        Entry("mkdir", "新建目录", "mkdir [-p] 目录", "mkdir -p /root/work"),
        Entry("rm", "删除文件或目录", "rm [-rf] 路径", "rm -rf /root/tmp"),
        Entry("cp", "复制", "cp [-r] 源 目标", "cp a.txt /root/b.txt"),
        Entry("mv", "移动或改名", "mv 源 目标", "mv a.txt b.txt"),
        Entry("chmod", "改权限", "chmod 755 文件", "chmod +x run.sh"),
        Entry("tar", "打包解包", "tar -czf 包.tar.gz 目录 | tar -xzf 包.tar.gz", "tar -xzf app.tar.gz"),
        Entry("unzip", "解压 zip", "unzip 文件.zip -d 目录", "unzip code.zip -d /root"),
        Entry("ps", "看进程", "ps -ef", "ps -ef | grep python"),
        Entry("top", "实时看资源占用", "top", "top -b -n 1"),
        Entry("free", "看内存", "free -m", "free -m"),
        Entry("df", "看磁盘空间", "df -h", "df -h"),
        Entry("du", "看目录占用", "du -sh 目录", "du -sh /root"),
        Entry("ping", "测连通性", "ping -c 4 域名", "ping -c 4 baidu.com"),
        Entry("curl", "发 HTTP 请求", "curl [-o 文件] 网址", "curl -o a.txt https://example.com"),
        Entry("wget", "下载文件", "wget 网址", "wget https://example.com/a.zip"),
        Entry("ssh", "登录远程主机", "ssh 用户@主机 -p 端口", "ssh root@192.168.1.1"),
        Entry("scp", "远程拷贝", "scp 文件 用户@主机:路径", "scp a.txt root@1.2.3.4:/root"),
        Entry("git", "版本管理", "git clone / status / add / commit / push", "git clone https://github.com/x/y.git"),
        Entry("python3", "运行 Python", "python3 脚本.py", "python3 main.py"),
        Entry("pip", "装 Python 包", "pip install 包名", "pip install requests"),
        Entry("node", "运行 Node.js", "node 脚本.js", "node app.js"),
        Entry("java", "运行 Java", "java -jar 包.jar", "java -jar app.jar"),
        Entry("javac", "编译 Java", "javac 文件.java", "javac Main.java"),
        Entry("tmux", "后台会话，断线不丢任务", "tmux new -s 名字 | tmux a -t 名字 | tmux ls", "tmux new -s work"),
        Entry("vi", "编辑文件", "vi 文件", "vi /root/a.sh"),
        Entry("nano", "简单编辑器", "nano 文件", "nano /root/a.sh"),
        Entry("sh", "执行脚本", "sh 脚本.sh", "sh run.sh"),
        Entry("export", "设置环境变量", "export 名=值", "export PATH=\$PATH:/root/bin"),
        Entry("echo", "打印文本", "echo 文本", "echo hello"),
        Entry("whoami", "当前用户", "whoami", "whoami"),
        Entry("uname", "系统信息", "uname -a", "uname -a"),
        Entry("clear", "清屏", "clear", "clear"),
        Entry("exit", "退出会话", "exit", "exit"),
        Entry("bash", "换成 bash 交互", "bash", "bash"),
        Entry("which", "查命令位置", "which 命令", "which python3"),
        Entry("ln", "建快捷链接", "ln -s 目标 链接名", "ln -s /root/a.sh /usr/bin/a"),
        Entry("kill", "结束进程", "kill -9 进程号", "kill -9 1234"),
        Entry("htop", "图形化看进程", "htop", "htop"),
        Entry("dig", "查域名解析", "dig 域名", "dig example.com"),
        Entry("traceroute", "查路由跳点", "traceroute 域名", "traceroute example.com"),
        Entry("nc", "端口连通测试", "nc -zv 主机 端口", "nc -zv 1.2.3.4 443"),
        Entry("nmap", "扫描开放端口", "nmap 主机", "nmap 192.168.1.1"),
        Entry("rsync", "增量同步文件", "rsync -av 源 目标", "rsync -av /root/a /sdcard/a"),
        Entry("jq", "处理 JSON", "jq . 文件.json", "jq . config.json"),
        Entry("sqlite3", "命令行数据库", "sqlite3 文件.db", "sqlite3 app.db"),
        Entry("tree", "树形看目录", "tree 目录", "tree /root"),
        Entry("file", "看文件类型", "file 文件", "file a.apk"),
        Entry("ffmpeg", "音视频转码", "ffmpeg -i 输入 输出", "ffmpeg -i a.mp4 a.mp3"),
        Entry("openssl", "加密与证书", "openssl sha256 文件", "openssl sha256 a.apk"),
        Entry("sshd", "启动 SSH 服务", "sshd", "sshd"),
    )

    private val PACKAGES = listOf(
        "python3", "py3-pip", "openjdk17-jre-headless", "openjdk17", "openssh-client",
        "openssh-server", "git", "nodejs", "build-base", "vim", "nano", "htop",
        "tmux", "jq", "sqlite", "rsync", "nmap", "netcat-openbsd", "bind-tools",
        "ffmpeg", "openssl", "curl", "wget", "unzip", "zip", "xz", "bash",
        "imagemagick", "procps", "iputils", "tree", "file", "traceroute",
    )

    fun find(word: String): Entry? = ENTRIES.firstOrNull { it.name == word }

    fun suggest(prefix: String, limit: Int = 8): List<String> {
        val key = prefix.trim()
        if (key.isEmpty()) return emptyList()
        val head = key.substringBefore(' ').substringBeforeLast('/').substringAfterLast('/')
        if (head.isEmpty()) return emptyList()
        val afterAdd = key.startsWith("apk add ") || key.startsWith("apk del ")
        val pool = if (afterAdd) PACKAGES else ENTRIES.map { it.name }
        val out = ArrayList<String>()
        for (item in pool) {
            if (item.startsWith(head) && item != head) {
                out.add(if (afterAdd) key.substringBeforeLast(' ') + " " + item else item)
                if (out.size >= limit) break
            }
        }
        return out
    }

    fun brief(name: String): String = find(name)?.brief ?: ""

    fun render(): String = render(null)

    fun render(word: String?): String {
        if (!word.isNullOrBlank()) {
            val entry = find(word.trim())
                ?: return "没有「" + word.trim() + "」的中文说明，可直接试 " + word.trim() + " --help"
            return buildString {
                append(entry.name).append("　").append(entry.brief).append('\n')
                append("用法：").append(entry.usage).append('\n')
                append("示例：").append(entry.sample).append('\n')
            }
        }
        val builder = StringBuilder()
        builder.append("NobodyVPN 终端 · 中文帮助").append('\n')
        builder.append("输入 help 命令名 看单条说明，例如 help apk").append('\n')
        builder.append("输入时下方会出现补全候选，点一下直接填").append('\n')
        builder.append('\n')
        builder.append("【装软件】").append('\n')
        builder.append("  apk update          刷新软件索引").append('\n')
        builder.append("  apk add 包名        安装软件，例：apk add python3").append('\n')
        builder.append("  apk del 包名        卸载软件").append('\n')
        builder.append('\n')
        builder.append("【常用命令】").append('\n')
        for (entry in ENTRIES) {
            builder.append("  ").append(entry.name.padEnd(9, ' ')).append(' ').append(entry.brief).append('\n')
        }
        builder.append('\n')
        builder.append("【一键安装】点下方快捷条或右上角图层图标，按分组装好常用工具").append('\n')
        return builder.toString()
    }
}
