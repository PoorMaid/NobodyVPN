# 执行系统命令

sh 工具能跑 Android 系统命令，也能把命令送进 Linux 容器跑。通道可以自己指定，不指定就按可用情况自动挑。

## 用法

{"tool":"sh","args":{"cmd":"id","channel":"auto"}}

- cmd 要执行的命令，用 /system/bin/sh -c 执行；channel=linux 时按容器里的 sh 解释
- channel 可选 app、root、shizuku、linux、auto，默认 auto，按 Root → Shizuku → 应用身份 挑可用通道；linux 要显式指定
- cwd 工作目录，默认 /（容器通道忽略）
- timeout 秒，默认 20，最大 60

返回 code（0 表示成功）、channel（实际走的通道）、output（输出，最多 6000 字）。

## 通道说明

- 应用身份（app）：跑普通命令，读写本应用目录、/sdcard 共享目录，不需要任何提权
- Root（root）：su 可用时直接用，权限最高
- Shizuku（shizuku）：通过已授权的 shell 服务执行，能力接近 root
- Linux（linux）：命令进 Linux 容器跑，先把容器装好即可，容器里能装完整工具链
- Dhizuku 不是 shell 通道，它只给系统接口权限，不能创建子进程，所以 sh 不接受它；接口类动作走 api 工具

## 接口类操作走 api

{"tool":"api","args":{"op":"app_disable","pkg":"com.example.weather"}}

- op 支持 app_state（查是否启用）、app_enable、app_disable
- 内部按可用的提权通道调用系统接口，不拼接 shell 语法

## 先看清有哪些环境

{"tool":"env","args":{}}

返回应用身份、Root、Shizuku、Dhizuku 接口权限、Linux 容器各自的可用状态，以及 sh 的通道可选值。

## 常见用法

看设备与权限
{"tool":"sh","args":{"cmd":"id; getprop ro.build.version.sdk"}}

列目录
{"tool":"sh","args":{"cmd":"ls -l /sdcard"}}

读写共享目录与本机文件
{"tool":"sh","args":{"cmd":"echo test > /sdcard/nb.txt && cat /sdcard/nb.txt"}}

跑自己的脚本
{"tool":"sh","args":{"cmd":"sh /data/data/com.nobodyvpn.tyxyfree/files/ai_space/scripts/a.sh","channel":"app"}}

进 Linux 容器跑
{"tool":"sh","args":{"cmd":"uname -a; python3 -V","channel":"linux","timeout":40}}

## 注意

1. 命令要幂等、可复现，不要写 rm -rf 这类不可逆操作，除非用户明确要求。
2. 长时间命令把 timeout 调大，但不要超过 60 秒。
3. 失败要看 output 第一行，那是真实原因，不要猜。
4. 不确定用哪个通道就先发 env，再决定。
