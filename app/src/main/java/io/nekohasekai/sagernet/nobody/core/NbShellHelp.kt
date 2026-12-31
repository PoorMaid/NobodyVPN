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

    private val SUBS = mapOf(
        "am" to listOf("start", "force-stop", "broadcast", "startservice", "kill", "instrument"),
        "pm" to listOf("list", "packages", "path", "enable", "disable-user", "disable", "clear", "install", "uninstall", "dump"),
        "cmd" to listOf("wifi", "activity", "package", "appops", "device_policy", "input", "settings", "statusbar", "netstats"),
        "settings" to listOf("get", "put", "delete", "list"),
        "dumpsys" to listOf("activity", "package", "meminfo", "battery", "wifi", "window", "display", "input", "media.session"),
        "svc" to listOf("power", "wifi", "data", "bluetooth", "nfc"),
        "logcat" to listOf("-d", "-t", "-s", "-c", "-v", "-b"),
        "apk" to listOf("add", "del", "update", "search", "info", "upgrade", "policy"),
        "ip" to listOf("addr", "route", "link", "rule", "neigh"),
        "dpm" to listOf("set-active-admin", "set-device-owner", "remove-active-admin", "set-user-restriction", "list-owners"),
        "devicePolicy" to listOf("lockNow", "reboot", "wipeData", "setStatusBarDisabled", "setScreenCaptureDisabled"),
        "appControl" to listOf("setApplicationHidden", "setApplicationEnabled", "uninstall", "installExisting"),
        "userRestriction" to listOf("addUserRestriction", "clearUserRestriction", "getUserRestrictions"),
    )

    private val PACKAGES = listOf(
        "python3", "py3-pip", "openjdk17-jre-headless", "openjdk17", "openssh-client",
        "openssh-server", "git", "nodejs", "build-base", "vim", "nano", "htop",
        "tmux", "jq", "sqlite", "rsync", "nmap", "netcat-openbsd", "bind-tools",
        "ffmpeg", "openssl", "curl", "wget", "unzip", "zip", "xz", "bash",
        "imagemagick", "procps", "iputils", "tree", "file", "traceroute",
    )

    const val ENV_ANDROID = 0
    const val ENV_SHIZUKU = 1
    const val ENV_DHIZUKU = 2
    const val ENV_ROOT = 3
    const val ENV_LINUX = 4

    private val BASIC_NAMES = setOf(
        "ls", "cd", "pwd", "cat", "grep", "find", "mkdir", "rm", "cp", "mv",
        "chmod", "tar", "unzip", "ps", "top", "free", "df", "du", "ping", "curl",
        "wget", "sh", "echo", "whoami", "uname", "clear", "exit", "which", "ln",
        "kill", "file", "export",
    )

    private val ANDROID_ENTRIES = listOf(
        Entry("am", "管理应用界面：启动、停止、发广播", "am start -n 包名/类名 | am force-stop 包名 | am start -a 动作", "am start -n com.android.settings/.Settings"),
        Entry("pm", "应用包管理：列出、启用、停用、清数据", "pm list packages [-3] | pm enable 包名 | pm disable-user 包名 | pm clear 包名", "pm list packages -3"),
        Entry("cmd", "调用系统服务命令接口", "cmd 服务 子命令", "cmd wifi status"),
        Entry("settings", "读写系统设置项", "settings get 命名空间 键 | settings put 命名空间 键 值", "settings get global airplane_mode_on"),
        Entry("getprop", "读系统属性", "getprop [属性名]", "getprop ro.build.version.release"),
        Entry("setprop", "写系统属性，多数键需要更高权限", "setprop 属性 值", "setprop debug.hwui.renderer skiagl"),
        Entry("input", "模拟按键、点击与输入文字", "input keyevent 键值 | input tap x y | input text 文字", "input keyevent 26"),
        Entry("dumpsys", "查看系统服务内部状态", "dumpsys 服务名", "dumpsys activity top"),
        Entry("logcat", "读系统日志，定位闪退必备", "logcat -d -t 200 | logcat -d -s 标签", "logcat -d -t 200"),
        Entry("screencap", "截取屏幕到图片文件", "screencap -p 文件路径", "screencap -p /sdcard/shot.png"),
        Entry("wm", "屏幕分辨率与密度", "wm size [宽x高] | wm density [数值]", "wm size"),
        Entry("svc", "电源、无线开关控制", "svc power reboot | svc wifi enable | svc data disable", "svc wifi enable"),
        Entry("monkey", "随机点击压测应用", "monkey -p 包名 -v 次数", "monkey -p com.nobodyvpn.tyxyfree -v 200"),
        Entry("ip", "网络地址与路由", "ip addr | ip route", "ip addr"),
    )

    private val ROOT_ENTRIES = listOf(
        Entry("su", "切换到 root 执行", "su -c \"命令\"", "su -c \"id\""),
        Entry("magisk", "Magisk 管理，查模块与版本", "magisk -v | magisk --list", "magisk -v"),
        Entry("iptables", "防火墙与转发规则", "iptables -L | iptables -t nat -L", "iptables -t nat -L"),
        Entry("chown", "改文件属主，系统目录需要 root", "chown 用户:组 路径", "chown 0:0 /data/local/tmp/a"),
        Entry("reboot", "重启设备", "reboot [bootloader|recovery]", "reboot"),
    )

    private val SHIZUKU_ENTRIES = listOf(
        Entry("rish", "用 Shizuku 的 shell 身份执行命令", "rish -c \"命令\"", "rish -c \"pm list packages -3\""),
        Entry("shizuku", "查看 Shizuku 服务状态", "shizuku status", "shizuku status"),
    )

    private val DHIZUKU_ENTRIES = listOf(
        Entry("devicePolicy", "Dhizuku 设备策略 API：锁定、恢复出厂等设备级操作", "由「提权与权限」页调用，不能当 shell 命令执行", "在「提权与权限」里调用设备策略"),
        Entry("appControl", "Dhizuku 应用控制 API：停用、卸载、隐藏应用", "由应用管理页调用，不能当 shell 命令执行", "应用管理里停用某个应用"),
        Entry("userRestriction", "Dhizuku 用户限制 API：限制安装、相机、截屏等", "由权限页调用，不能当 shell 命令执行", "在权限页设置用户限制"),
        Entry("policyApi", "Dhizuku 只提供设备管理 API，没有子进程", "需要执行命令请切到 Root、Shizuku 或本机 Linux", "先切到 Shizuku 再执行 am / pm"),
    )

    fun find(word: String): Entry? = ENTRIES.firstOrNull { it.name == word }

    fun entries(env: Int): List<Entry> {
        val basic = ENTRIES.filter { it.name in BASIC_NAMES }
        return when (env) {
            ENV_LINUX -> ENTRIES
            ENV_ROOT -> basic + ANDROID_ENTRIES + ROOT_ENTRIES
            ENV_SHIZUKU -> basic + ANDROID_ENTRIES + SHIZUKU_ENTRIES
            ENV_DHIZUKU -> DHIZUKU_ENTRIES
            else -> basic + ANDROID_ENTRIES
        }
    }

    fun envName(env: Int): String = when (env) {
        ENV_LINUX -> "本机 Linux"
        ENV_ROOT -> "Root"
        ENV_SHIZUKU -> "Shizuku"
        ENV_DHIZUKU -> "Dhizuku"
        else -> "应用权限"
    }

    fun find(word: String, env: Int): Entry? {
        val key = word.trim()
        return entries(env).firstOrNull { it.name == key } ?: ENTRIES.firstOrNull { it.name == key }
    }

    fun suggest(prefix: String, env: Int = ENV_LINUX, limit: Int = 8): List<String> {
        val key = prefix.trim()
        if (key.isEmpty()) return emptyList()
        if (env == ENV_LINUX && (key.startsWith("apk add ") || key.startsWith("apk del "))) {
            val word = key.substringAfterLast(' ')
            val base = key.substringBeforeLast(' ')
            val out = ArrayList<String>()
            for (item in PACKAGES) {
                if (item.startsWith(word) && item != word) {
                    out.add(base + " " + item)
                    if (out.size >= limit) break
                }
            }
            return out
        }
        if (key.contains(' ')) {
            val first = key.substringBefore(' ')
            val last = key.substringAfterLast(' ')
            val base = key.substringBeforeLast(last)
            val pool = SUBS[first] ?: emptyList<String>()
            val out = ArrayList<String>()
            for (item in pool) {
                if (item.startsWith(last) && item != last) {
                    out.add(base + item)
                    if (out.size >= limit) break
                }
            }
            if (out.isNotEmpty()) return out
        }
        val head = key.substringBefore(' ').substringBeforeLast('/').substringAfterLast('/')
        if (head.isEmpty()) return emptyList()
        val pool = entries(env).map { it.name }
        val out = ArrayList<String>()
        for (item in pool) {
            if (item.startsWith(head) && item != head) {
                out.add(item)
                if (out.size >= limit) break
            }
        }
        return out
    }

    fun brief(name: String): String = find(name)?.brief ?: ""

    fun brief(name: String, env: Int): String = find(name, env)?.brief ?: ""

    fun render(): String = render(null, ENV_LINUX)

    fun render(word: String?): String = render(word, ENV_LINUX)

    fun render(env: Int): String = render(null, env)

    fun render(word: String?, env: Int): String {
        val name = envName(env)
        if (!word.isNullOrBlank()) {
            val entry = find(word, env)
                ?: return "在「" + name + "」里没有「" + word.trim() + "」的说明，可试 help 看全部命令，或执行 " + word.trim() + " --help"
            return buildString {
                append(entry.name).append("　").append(entry.brief).append('\n')
                append("用法：").append(entry.usage).append('\n')
                append("示例：").append(entry.sample).append('\n')
            }
        }
        val builder = StringBuilder()
        builder.append("NobodyVPN 终端 · 中文帮助 · 当前环境：").append(name).append('\n')
        builder.append("输入 help 命令名 看单条说明，例如 help ").append(entries(env).firstOrNull()?.name ?: "ls").append('\n')
        builder.append("输入时下方只出现本环境能用的命令，点一下直接填").append('\n')
        builder.append('\n')
        if (env == ENV_LINUX) {
            builder.append("【装软件】").append('\n')
            builder.append("  apk update          刷新软件索引").append('\n')
            builder.append("  apk add 包名        安装软件，例：apk add python3").append('\n')
            builder.append("  apk del 包名        卸载软件").append('\n')
            builder.append('\n')
        }
        if (env == ENV_DHIZUKU) {
            builder.append("【说明】Dhizuku 只给设备管理 API，不能开子进程").append('\n')
            builder.append("需要跑命令请在「执行身份」里切到 Root、Shizuku 或本机 Linux").append('\n')
            builder.append('\n')
        }
        builder.append("【本环境可用】").append('\n')
        for (entry in entries(env)) {
            builder.append("  ").append(entry.name.padEnd(10, ' ')).append(' ').append(entry.brief).append('\n')
        }
        builder.append('\n')
        if (env == ENV_LINUX) {
            builder.append("【一键安装】点右上角图层图标，按分组装好常用工具").append('\n')
        } else {
            builder.append("【提示】切换执行身份后，帮助和补全会跟着换成本环境能用的命令").append('\n')
        }
        return builder.toString()
    }
}
