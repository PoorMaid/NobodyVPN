# 执行系统命令

sh 工具可以跑 Android 的系统命令，按当前可用的提权通道自动选路。

## 用法

{"tool":"sh","args":{"cmd":"id","channel":"auto"}}

- cmd 要执行的命令，用 /system/bin/sh -c 执行
- channel 可选 app、root、shizuku、dhizuku、auto，默认 auto，按 Root → Shizuku → DHizuku → 应用身份 的顺序挑可用通道
- cwd 工作目录，默认 /
- timeout 秒，默认 20，最大 60

返回 code（0 表示成功）、channel（实际走的通道）、output（输出，最多 6000 字）。

## 通道说明

- 应用身份：能跑普通命令，读写自己目录、/sdcard 共享目录
- Root：su 可用时直接用，权限最高
- Shizuku / DHizuku：通过已授权的提权服务执行，能力接近 root，受服务端策略限制
- 没有提权时 sh 仍然可用，只是权限受限

## 常见用法

看设备与权限
{"tool":"sh","args":{"cmd":"id; getprop ro.build.version.sdk"}}

列目录
{"tool":"sh","args":{"cmd":"ls -l /sdcard"}}

读写共享目录
{"tool":"sh","args":{"cmd":"echo test > /sdcard/nb.txt && cat /sdcard/nb.txt"}}

跑自己的脚本
{"tool":"sh","args":{"cmd":"sh /data/data/com.nobodyvpn.tyxyfree/files/ai_space/scripts/a.sh","channel":"app"}}

## 注意

1. 命令要幂等、可复现，不要写 rm -rf 这类不可逆操作，除非用户明确要求。
2. 长时间命令把 timeout 调大，但不要超过 60 秒。
3. 失败要看 output 第一行，那是真实原因，不要猜。
