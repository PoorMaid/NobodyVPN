# 写脚本并执行

脚本也放在 AI 空间里，跟记忆、笔记一样不会被清理。

## 目录

- scripts/ 放脚本
- scripts/*.js 在网页里跑
- scripts/*.sh 走系统 shell 跑
- tmp/ 放脚本产生的中间输出

## 网页脚本

1. 先写：

{"tool":"fs_write","args":{"path":"scripts/probe.js","text":"var s=window.S||{};return JSON.stringify({money:s.money,lv:s.lv});"}}

2. 再跑：

{"tool":"run_js","args":{"path":"scripts/probe.js"}}

规则：

- 脚本本身就是函数体，可以直接写 return，return 的值被序列化后返回给你，最多 4000 字
- 想输出多段信息就 return 一个对象或 JSON 字符串
- 报错会带 error 字段，按它改脚本，不要盲试
- 一次任务建议固定一个脚本名反复改，改完就跑，比每步 eval 一段长代码省步数

## 系统脚本

{"tool":"fs_write","args":{"path":"scripts/check.sh","text":"#!/system/bin/sh\nid\nls /sdcard\n"}}

{"tool":"run_sh","args":{"path":"scripts/check.sh"}}

返回 code、channel、output。需要 root 的动作，channel 由 sh 自己按 Root、Shizuku、DHizuku、应用身份的顺序选。

## 找源码片段

页面内联脚本很长时，不要一段段切片读，直接按正则找：

{"tool":"find_code","args":{"pattern":"money\\s*:","limit":6,"context":200}}

返回每条命中的脚本序号、偏移和前后文，一次就能拿到要用到的那几行。
