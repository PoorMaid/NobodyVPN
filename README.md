# NobodyVPN

一款免费、简洁的 Android 代理工具。

## 特点

- 免费使用，无广告
- 节点订阅内置 6 个公开免费源，打开即用，无需手动配置
- 秒连优先：先连缓存里可用的节点，再在后台分批测速，找到更快的自动切换
- 订阅源页可自由开关内置源，也可添加自己的订阅链接
- 节点池自动维护：新节点自动收录，连续失败的节点冷却 12 小时、7 天后清理，池上限 1200
- 服务器列表页可查看节点名称与延迟，支持快速测速（16 个）/ 深度测速（全部）和手动切换
- 支持分应用代理，可自选哪些应用走代理
- 断线自愈：连接掉了自动判死当前节点并换下一个可用节点，连续多次失败自动停手
- 节点收藏：长按任意节点收藏，收藏优先参与首连，列表里带 ★ 置顶
- 订阅自动更新：源过期时在后台静默同步，不用手动点
- 导入节点：分享链接（vmess / vless / ss / trojan / hysteria2）整段粘贴即可入库，订阅地址自动加成订阅源
- 多套配色：青碧 / 湖蓝 / 靛蓝 / 正蓝 / 松绿 / 琥珀 / 石墨 / 夜紫，连接页一键切换，立即生效
- 后台保活向导：电池豁免、系统电池设置两步直达，减少被系统掐后台
- 界面极简，只保留连接所需的最少功能

## 下载

[GitHub Releases](https://github.com/PoorMaid/NobodyVPN/releases)

最新版本：v1.6.0

## 使用说明

1. 打开 App，进入连接页
2. 点击中央大圆按钮，App 先用缓存里的节点连上，再在后台测速、自动切到更快的节点
3. 连接成功后按钮显示绿色对勾；再次点击即可断开
4. 在服务器列表页可查看全部节点与延迟，点右上角可选择快速或深度测速，点节点可手动切换
5. 左上角「订阅源」可开关内置订阅、添加自定义订阅、清理缓存
6. 在分应用代理页可选择哪些应用走代理
7. 服务器列表里长按节点可收藏；「导入节点」可粘贴分享链接；连接页右上角调色盘按钮可换配色

## 捐赠

如果这个 App 对你有帮助，欢迎通过官网页面扫码捐赠。

## 用到的开源项目

本项目基于以下开源项目构建，在此致谢：

- [NekoBox for Android](https://github.com/MatsuriDayo/NekoBoxForAndroid) — Android 客户端基础
- [SagerNet/sing-box](https://github.com/SagerNet/sing-box) — 代理核心
- [SagerNet/SagerNet](https://github.com/SagerNet/SagerNet) — Android GUI 基础
- [shadowsocks-android](https://github.com/shadowsocks/shadowsocks-android) — 部分实现参考

## 相关链接

- 官网：https://nobady.bbroot.com
- 反馈邮箱：tyxypoor@outlook.com

## License

GPL-3.0