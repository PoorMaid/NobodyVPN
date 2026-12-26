# NobodyVPN 功能路线（浏览器板块 · UI 优化）

状态标记：`[x]` 已完成并入版 / `[~]` 本轮开始做 / `[ ]` 待做 / `[!]` 有技术前提需说明

## 一、订阅源与节点（本轮先做）

- [x] 内置新增 `https://www.352187.xyz/wh`（网页订阅，格式按返回内容自动识别）
- [x] 内置新增 `https://www.352187.xyz/xiaotian.yaml`（Clash yaml，含分组与规则）
- [x] 探测失败自动换备用地址（`https://cp.cloudflare.com/generate_204`）重测一次，减少「一会行一会不行」的误判
- [x] 测速菜单新增「只重测失效节点」：先清掉失效冷却再测，测通即回到可用
- [x] 「全部」列表包含可用 / 失效 / 未测三类，不再只显示可用
- [!] 「可用」的判定：现有探测已经是 UrlTest（真的用该节点发起 HTTP 请求），不是 TCP 握手；后续把判定文案与筛选口径写清楚，并支持自定义探测 URL
- [ ] 节点详情里显示「最近一次真连测试结果 + 时间 + 用时」，与 TCP 延迟分开标注

## 二、UI / 动画（本轮先做）

- [x] 关闭页面横向滑动（底栏切换），解决滑动时下方控件点不到
- [x] 连接页：光晕呼吸 + 已连接脉冲光环 + 按钮按下缩放反馈
- [x] 保活页：订阅类按钮改整行全宽，长名称不再被截成「CLASH META FOR」
- [x] 首页显示「最近更新 X 分钟前」
- [ ] 模糊 / 波粒背景：Android 9 没有 `RenderEffect`，用分层径向渐变 + 缓慢位移动画模拟，省电优先
- [ ] 列表进入/删除动画、下拉刷新动效、设置项展开折叠动效
- [ ] 全站统一 8dp 网格与圆角（12/16dp）、统一卡片描边

## 三、内置浏览器（主体工程，分轮推进）

### 3.1 骨架与起始页
- [x] 独立浏览器 Activity，WebView + 顶栏（返回 / 前进 / 刷新 / 地址栏 / 菜单）
- [x] 起始页：居中搜索框，左侧引擎切换按钮，点开抽屉面板选完自动收起
- [x] 快捷访问图标墙：编辑模式增删改，点按打开
- [x] 快捷访问默认：抖音、快手、哔哩哔哩、GitHub、官网
- [x] 快捷访问自定义：名称/网址/图标地址，留空自动按域名取 favicon 并圆角裁切
- [ ] 拖动排序
- [ ] 本地图片作为图标
- [x] 地址栏输入即搜：非 URL 走当前搜索引擎

### 3.2 搜索引擎
- [x] 默认 Google，第二 Bing，第三 Bing 国内版，随后百度、搜狗、360、神马、DuckDuckGo、Yandex、Brave、Startpage、Qwant、Mojeek、Ecosia、Yahoo、Naver、GitHub、StackOverflow、维基、YouTube、X、知乎、微博、哔哩哔哩、淘宝、京东、豆瓣、贴吧
- [x] 自由添加（名称 + 含 `%s` 的搜索地址）、编辑、删除内置自建
- [ ] 排序调整
- [x] 起始页与设置页共用同一份引擎列表

### 3.3 历史与收藏
- [x] 历史：自动记录、单条/多选批量删除、按时间范围清理
- [ ] 按天分组显示
- [x] 收藏：多分组（新建/重命名/删除）、移动到分组、单条/多选删除
- [x] 导入导出：历史与收藏（含分组结构）JSON，导入可选合并或覆盖
- [x] 搜索历史/收藏内条目

### 3.4 数据清理
- [x] 清除浏览数据：10 分钟 / 30 分钟 / 1 小时 / 1 天 / 3 天 / 7 天 / 1 个月 / 全部
- [ ] 分项勾选清理范围（目前 Cookie/缓存/站点数据整体清空，已在弹窗说明）
- [~] 单站点数据：可对单个站点清除 Cookie，容量统计待做

### 3.5 站点权限（类似 Chrome 的站点设置）
- [ ] 按站点记录并控制：位置、麦克风、摄像头、通知、剪贴板、弹窗、自动播放、JavaScript
- [ ] WebView 侧 `onPermissionRequest` / `onGeolocationPermissionsShowPrompt` 接入真实授权弹窗并持久化选择

### 3.6 浏览器身份
- [x] UA 模板：Android / iPhone / iPad / Windows / macOS / 自定义
- [ ] 设备像素比、语言、时区可调
- [x] 强制深色网页（WebView 算法暗化，关闭即跟随网页本身）
- [x] 菜单里一键切换桌面版 / 手机版（换 UA 并刷新）

### 3.7 浏览增强
- [x] 广告拦截：内置常见广告域名与广告位选择器，可在菜单/设置里开关
- [x] 无图模式：只省流量不加载图片
- [x] 页内查找：输入关键词、下一个、取消清除高亮
- [x] 保存网页：把当前 DOM 存成 html 到下载目录
- [x] 查看网页源码：取原始 HTML 弹窗阅读，可选中复制
- [x] 分享当前页：标题 + 链接交给系统分享
- [x] 隐私模式：开启后不写浏览历史
- [x] 长截图：整页滚动拼接成一张 png，存到 Download/NobodyBrowser
- [x] 保存网页（含资源）：WebView 原生 mht 归档，离线带图
- [x] 任意网址分享 / 复制链接 / 下载该链接文件（菜单 + 长按链接）
- [x] 长按图片：查看 / 保存 / 复制图片地址
- [x] 下载管理页：按日期分组、大小与来源域名、分享 / 重命名 / 删除、已用与总空间
- [x] 下载设置：保存位置、询问保存位置、自动打开 PDF、外部下载
- [x] 阅读模式（正文抽取 + 干净排版）
- [x] 强制复制：解除 `user-select:none` 与右键/复制拦截
- [ ] 网页翻译：走微软翻译接口，整页或选中段落
- [ ] 资源嗅探：抓页面里的视频/音频/图片直链，可交给下载器
- [ ] 视频增强：全屏、倍速、手势亮度/音量、画中画（按站点适配）

### 3.8 文件与上传
- [x] 网页上传：接系统文件选择器，支持多选
- [~] 下载：走系统 DownloadManager（通知栏可见、可断点），自建队列与并发待做
- [ ] 每个下载任务可单独选择「走代理 / 直连」
- [ ] 内置 aria2 核心（可开关），线程数、分片、限速用按钮/滑块调节，不暴露命令行

### 3.9 脚本（类油猴）
- [ ] 脚本管理：列表、启用开关、编辑、删除、更新检查
- [ ] 导入：URL 导入、文件导入、手写新建
- [ ] 元数据解析（`@name` `@match` `@grant` `@run-at`）
- [ ] 注入执行：页面加载前/后两个时机
- [ ] 联网能力：提供受限 `GM_xmlhttpRequest` 代理到应用内网络层
- [ ] 更新策略：手动 / 每 1 小时 / 6 小时 / 1 天 / 3 天 / 7 天
- [ ] 内置去广告脚本若干（按站点匹配，可关闭）

### 3.10 代理与分享
- [x] 浏览器流量自然走隧道；「浏览器走代理」开关已加，关闭时的真实限制写在设置说明里[!]
- [x] 分享链接到本应用直接打开（ACTION_SEND / ACTION_VIEW 均接）
- [ ] 打开外链时优先用内置浏览器可切换

## 四、分轮交付计划

1. **v1.45（本轮）**：多标签（网格/列表、Tab=0 新建、关闭提示、重启恢复）、网页缩放（50–200% 滑块 + 双指自由缩放 + 自适应宽度）、页内查找条（n/m 计数 + 上/下一个）、浏览习惯与隐私安全两组设置、下载管理页
1. **v1.44**：长截图 · mht 离线保存 · 复制 / 分享 / 下载链接 · 长按图片菜单 · 下载管理页与下载设置 · PDF 自动打开
1. **v1.43**：广告拦截 · 无图模式 · 隐私模式 · 页内查找 · 保存网页 · 查看源码 · 分享页面 · 桌面版切换（叠加在 1.42 的浏览器骨架上）
1. **v1.42**：浏览器骨架 + 起始页 + 30 个搜索引擎 + 快捷访问 + 历史/收藏分组与多选 + 导入导出 + 分时段清理 + UA 模板 + 强制深色 + 文件上传 + 下载 + 分享到应用
1. **v1.41**：订阅源 + 失效重测 + 探测兜底 + 去滑动 + 连接页动画 + 保活页排版 + 本清单
2. **v1.42**：浏览器骨架 + 起始页 + 搜索引擎全套 + 快捷访问（含编辑模式）
3. **v1.43**：历史 / 收藏分组与多选 / 导入导出 / 分时段清理 / 单站点数据
4. **v1.44**：UA 模板与自定义、强制深浅色、站点权限、上传文件、下载队列与走代理开关
5. **v1.45**：阅读模式、强制复制、微软翻译、资源嗅探、视频增强
6. **v1.46**：脚本系统（管理 / 导入 / 编辑 / 更新 / 联网能力）+ 内置去广告脚本
7. **v1.47**：aria2 集成与快捷设置面板、分享到应用、整体动效收尾

## 第三轮增补（对照 Via/孤猴截图，逐条落地）

- [x] 多标签：网格/列表切换、Tab=0 自动补起始页、关闭提示、重启恢复标签与页面
- [x] 底部导航栏：主页 / 标签页（数量）/ 工作台 / 菜单
- [x] 工作台宫格：书签、历史、下载、设置、桌面模式、翻译、页内查找、缩放、长截图、阅读模式、网站设置、新建标签
- [x] 网页缩放：50%–200% 滑块 + 双指自由缩放 + 自适应屏幕宽度 + 字号联动
- [x] 页内查找条：输入即查、n/m 计数、上一个/下一个、关闭清高亮
- [x] 网站设置：14 项权限（位置/摄像头/麦克风/通知/嵌入内容/传感器/NFC/USB/串口/文件/剪贴板/VR/AR/使用情况），三态（先询问·允许·不允许），摄像头麦克风位置已真实接管
- [x] 所有网站：域名 + 协议 + Cookie 数 + 占用大小，逐站清除（Cookie/WebStorage/表单），支持搜索
- [x] 设置页搜索框：输入即时过滤所有开关与条目
- [x] 缓存大小：真实统计 cache 目录，可一键清空
- [x] 设为默认浏览器：跳系统默认应用设置
- [x] 阅读模式：正文抽取 + 干净排版（标题/段落/引用/代码块）
- [x] 网页翻译：微软 Edge 翻译接口，按块回写、每批 20 段
- [x] 划词菜单：朗读（系统 TTS，中英自动）、翻译（弹窗可再朗读）、放大字号
- [x] 沉浸模式：隐藏顶栏 + 全屏沉浸
- [x] 视频增强：playsinline + 全宽 + 黑底
- [x] 添加到主屏幕：8.0+ 桌面快捷方式，低版本广播兜底
- [x] 添加到首页快捷栏：当前页一键进快捷访问
- [x] Devtools：开启 WebView 调试并给出 chrome://inspect 指引
- [x] 隐私标签：新标签不写历史
- [x] 下拉刷新网页（可关）、滑动隐藏工具栏（可关）、隐藏状态栏、最高刷新率
- [x] 第三方 Cookie 开关、Do Not Track、一律 HTTPS、WebView 安全浏览
- [~] 底部栏自定义排序、地址栏顶部/底部切换：结构已预留，后续版本做拖拽排序

## v1.46.0 第三批（对照 Via 19 张截图）

### 已完成
- [x] 代理模式新增「仅本软件」：只有本软件（浏览器/订阅更新）走代理，其余应用直连
- [x] 首页定制：自定义图标图片 / 宽高 / 圆角 / 恢复默认
- [x] 首页定制：搜索框圆角、不透明度、描边粗细、宽度
- [x] 首页定制：背景图片、背景不透明度、清除背景
- [x] 首页定制：自定义 CSS 注入、主页收藏编辑、一键重置外观
- [x] 脚本系统：新建 / 链接下载 / 文件导入 / 编辑 / 启停 / 删除，UserScript 元数据解析，按 @match 注入
- [x] 高级：强制缩放、允许调试网页、禁用 Custom Tabs
- [x] 高级：忽略 SSL 证书警告（确认弹窗 + 六类证书错误勾选）
- [x] 隐私：禁用 WebRTC（页面脚本层屏蔽）、不出售或分享数据（Sec-GPC）
- [x] 不跟踪 DNT 请求头
- [x] 关于页：版本、检查更新、项目主页、问题反馈、使用协议、隐私政策、开源许可
- [x] 划词菜单扩展：朗读、翻译、搜索、复制、分享、放大字号
- [x] 工作台新增：字体大小、朗读网页、屏幕方向、关闭拦截、首页定制、脚本
- [x] 顶栏/底栏玻璃质感背景，首页图标/背景/搜索框全部可定制
- [x] 自制透明底浏览器图标（矢量，替换 Via logo）

### 待办
- [ ] 设置拆成六大分类独立入口页（当前为单页分区）
- [ ] 定制页做成 Logo/搜索框/背景/主页收藏/高级 五页签
- [ ] 扫描二维码、标记广告、举报网站、AI 面板
- [ ] 数据导入导出（书签/设置/脚本/广告规则）、密码管理器、同步
- [ ] 工具栏设置、定制菜单、定制长按菜单、操作设定（手势/功能键）

## v1.47.0 第四批（同步 / 备份 / 密码 / 底栏）

### 已完成
- [x] 底部栏拖拽排序：9+ 可选按钮（主页/标签/工作台/菜单/刷新/分享/收藏/查找/设置/后退/前进），长按拖动，勾选显示
- [x] 密码管理：AES-GCM 加密本地存储，新增/编辑/删除/复制密码
- [x] 自动填充：按域名匹配账号，一键填充用户名+密码并派发 input 事件
- [x] 保存密码提示：页面提交表单时拦截并询问是否保存
- [x] 网站通知开关：控制下载完成通知
- [x] 无障碍：字体缩放 70–200%、高对比度、粗体文字、减少动画
- [x] 语言：跟随系统 / 简体中文 / English
- [x] 导入导出 zip：历史、收藏（含分组）、快捷栏、设置、脚本、Cookie、缓存、设备信息，逐项勾选
- [x] 合并导入：历史/收藏/快捷栏/脚本按 URL/名称去重后追加，不覆盖原有数据；覆盖模式才整体替换
- [x] Cookie 导出导入：按历史/收藏/快捷栏网址逐域名 getCookie，导入时 setCookie + flush，不要求环境一致
- [x] GitHub 私人仓库同步：令牌登录校验、自动创建私有仓库、上传、拉取，补充/覆盖两种模式
- [x] 网页缓存导出还原：WebView 缓存目录打包进 zip

### 待办
- [ ] OAuth 网页登录（当前用 GitHub 令牌，避免内置 client secret）
- [ ] 云端冲突逐条对比界面（当前按 URL 去重合并）
- [ ] 设置六大分类拆页、定制五页签、扫码、AI

## v1.48.0 第五批（扫码 / 无障碍 / 个人中心 / 站点设置）

### 已完成
- [x] 首页右上角扫描二维码入口：拍照识别、相册识别、手动输入链接，识别结果可直接访问或复制
- [x] 无障碍页：默认缩放 70–200%（带实时预览卡）、主菜单显示缩放选项、强制启用缩放、简化版视图提示、高对比度、粗体、减少动画
- [x] 个人中心：头像（本地图片）、昵称、邮箱、云同步开关、同步内容勾选、密码管理入口、帮助与反馈、退出登录、账号注销
- [x] 设置首页新增「账户 / 浏览」分组，个人资料与云同步状态直达
- [x] 站点独立设置：站点信息、Cookie 与网站数据（数量/清除）、上次访问时间、桌面版、本站缩放、本站广告拦截、本站显示图片
- [x] 站点设置从菜单进入时自动带入当前站点
- [x] 二维码解码使用 ZXing core（纯 Java，无相机权限以外的原生依赖）

### 待办
- [ ] 相机实时预览扫码（当前为拍照/相册识别）
- [ ] 设置拆六大独立分类页、DevTools 本地页面、AI 面板

## v1.49.0 第六批（框架收口 / 资源嗅探 / 控制台 / 数据安全）

### 框架
- [x] 新增 `BrowserFrame.kt`：`BrowserPageActivity` 基类（返回栏+滚动容器+section/row/switch/button/hint）、`NbB` 统一构建器、`BrowserA11y`、`BrowserLimits`
- [x] 全部 10 个页面的 dp 换算统一走 `NbB.dp`
- [x] 关于页、无障碍页迁移到基类，代码量各减一半以上
- [x] 历史写入、下载、嗅探、控制台、导入包、站点、密码库全部设上限

### 新功能
- [x] 资源嗅探：页面加载时收集图片/媒体/文件地址（含下载回调），独立页面按类型筛选、打开、下载、复制
- [x] 控制台日志：网页 console 与脚本错误进环形缓冲，菜单内查看、复制、清空

### 修复
- [x] 无障碍文字缩放此前完全没有作用到网页（`applyA11y` 忽略了 `a11yFontScale`），改为与页面缩放相乘
- [x] 无障碍 CSS 关闭后样式残留，改为每次都注入当前值
- [x] Cookie 导入导出改为结构化记录（域名/名/值/路径/secure），逐条 setCookie，修复多 Cookie 拼接写入失败
- [x] zip 导入增加目录穿越校验与单条/整包大小上限
- [x] 清除站点数据改为逐条过期真实 Cookie（http/https 双协议）+ 清 localStorage + 清站点级设置
- [x] 同步内容勾选真正参与上传与拉取
- [x] 强制缩放真正控制 WebView 缩放开关并注入 viewport（此前只有开关没有行为）

### 待办
- [ ] 设置拆六大分类独立页、DevTools 本地页面
- [ ] 站点页「所有网站」列表补协议与上次访问
- [ ] 相机实时预览扫码

## v1.50.0 第七批（视频 / 全屏 / 小窗 / 功能门控）

### 视频与播放
- [x] 视频增强：`playsinline`、宽度自适应、控件强制显示、播放速率记忆
- [x] 视频倍速：0.5×–3× 七档，菜单与工作台可切，页面内所有 video 立即生效，之后新页面自动套用
- [x] HTML5 全屏：`onShowCustomView` 覆盖层播放，退出恢复，返回键先退全屏
- [x] 全屏自动横屏（可关），退出恢复用户设定方向
- [x] 小窗播放：Android 8+ 画中画，按视频真实比例进入，进入前把视频滚到可见区并隐藏顶栏底栏
- [x] 视频下载：渐进式走系统下载器（带 UA），m3u8 走自研分片下载并合并为 .ts，进度提示，失败回退说明

### 方向与显示
- [x] 屏幕方向可持久化（跟随/竖/横/自动），启动时恢复
- [x] 全屏/横屏与画中画的界面显隐联动，不出现空白栏

### 功能门控（开关关闭时确实不工作）
- [x] 用户脚本总开关：关闭后不再注入任何脚本
- [x] 资源嗅探开关：关闭后不再记录地址
- [x] 控制台日志开关：关闭后不再收集
- [x] 视频增强开关、全屏横屏开关、默认倍速、方向都在设置「媒体与视频」统一管理

### 待办
- [ ] 设置拆六大分类独立页
- [ ] 密码库密钥迁 Android Keystore（需迁移方案）
- [ ] 相机实时预览扫码

## 第八批（v1.51）：BetterVia 风格增强

参考 `JiGuroLGC/BetterVia`（注入 Via 的 Xposed 模块），只移植"属于浏览器本身"的功能，注入部分全部丢弃，改为原生实现。

| 功能 | 实现 | 开关键 | 备注 |
| --- | --- | --- | --- |
| 启动执行 | `BrowserStartup.show` 在 `BrowserLock` 放行后叠加启动图，点击可跳过，1–10 秒自动消失 | `startupEnabled` | 图片/音乐拷贝到 `filesDir/startup`，避免 URI 权限失效 |
| 启动音乐 | `MediaPlayer` 播放本地音频，播完自动释放 | `startupMusic` | 退出浏览器时 `stopMusic` |
| 启动提示 | 三态：关闭 / 自定义文案 / 一言（`v1.hitokoto.cn`，7 个分类） | `startupHintType` `startupHitokotoType` | 网络失败保持省略号，不阻塞启动 |
| 隐私锁 | PIN 4–6 位，PBKDF2-HmacSHA1 12000 轮 256 位，会话内只解锁一次 | `lockEnabled` `lockHash` `lockSalt` | 忘记密码只能清数据，设置页有说明 |
| 护眼模式 | 页面之上叠暖色 `View`，强度 1–100 | `eyeEnabled` `eyeStrength` | 浏览器主页与全部设置页统一挂载 |
| 截屏防护 | `FLAG_SECURE` | `screenProtect` | 浏览器与设置页同时生效 |
| 随机浏览器标识 | 会话内随机一个移动 UA | `randomUa` | 与自定义 UA、桌面模式互斥，优先级：自定义 > 随机 > 指定 > 默认 |
| 脚本大全 | 拉 `JiGuroLGC/CDN` 的 `scripts.json`（Raw / jsDelivr / ghproxy 三源 + 自定义源），按分类列出，安装写入 `ScriptStore` | `scriptLibSource` | 只装用户点过的，不静默装 |

未移植：一键主题更换（已有主题背景与定制页）、莫奈取色（需 Android 12 动态色，本机 Android 9 无法验证）、解除白名单（我们没有 Via 的白名单机制）、广告规则下载（现有脚本式拦截已覆盖常见场景）。

新增页面：`BrowserExtrasActivity`（增强功能）、`BrowserScriptLibActivity`（脚本大全）；入口在设置页「增强功能」「脚本大全」与工作台宫格「增强功能」。

## 第九批（v1.52）：玻璃 UI 与首页一屏

崩溃修复：`BrowserActivity.renderBottomBar` 用 `ContextCompat.getDrawable(this, android.R.attr.selectableItemBackgroundBorderless)` 取主题 drawable，在自建主题里该属性没有定义 → `Resources$NotFoundException: Resource ID #0x101045c`，一进浏览器就闪退。改为 `NbUi.borderless(context)`：先按 `TypedValue` 解析 attr，取到 resourceId 再取 drawable，取不到就代码构造 `RippleDrawable`，任何主题都不会再抛。

新增 `NbGlass.kt`：

| 组件 | 职责 |
| --- | --- |
| `NbGlass.apply(root)` | 页面底色：上深下浅渐变 + 顶部 accent 径向光斑，玻璃卡叠在上面才有"透"的感觉 |
| `NbGlassCard` | 自绘玻璃卡：白/黑双向渐变填充、右上 accent 光、1.2dp 顶部高光、1dp 描边，`accentEdge` 时描边与光更强 |
| `NbFitLayout` | 一屏自适应：先按可用宽度测自然高度，超出就等比缩放（下限 0.7），并把测量宽度按 1/scale 放大，缩放后正好铺满宽度，不留左右白边 |

首页 `fragment_nobody_home.xml`：去掉 ScrollView，改 `NbFitLayout` + 玻璃卡，内容压到一屏——标题与版本同行、状态卡（accent 描边）、会话卡、连接/换节点/刷新三按钮、订阅源一行、内置浏览器与官网两块瓦片、GitHub 与邮箱两块瓦片、NekoBox 与日志并排、防失联按钮、底部一行署名与口号。

保活页 `activity_nobody_antilost.xml`：同样去掉 ScrollView，免费 VPN 三个按钮排成「两列 + WARP 独占一行」，订阅客户端 2×2 宫格，链接与复制按钮、footer 压到一屏。

全局：13 个布局里的 ScrollView / NestedScrollView / HorizontalScrollView 统一 `scrollbars="none"`，不再出现右侧那条灰条。浏览器内所有设置页 `BrowserPageActivity` 背景改玻璃渐变，`NbB.row/switchRow/card` 改用 `bg_nobody_glass`（半透明填充 + 1dp 细描边 + 16dp 圆角，日夜两套色值）。

## 第十批（v1.53）：主题一致性、横屏出口、权限

反馈问题与真实原因：

| 现象 | 原因 | 修法 |
| --- | --- | --- |
| 卡片框完全看不见 | 自绘玻璃用硬编码 11% 白，深色底上几乎与背景同色 | 改为从主题属性 `nobodyGlass` / `nobodyGlassStroke` 取色，日夜两套色值（白卡 92% / 深卡 13% + 22% 描边） |
| 调了白天还是黑的、上面什么都看不到 | 页面背景由 `NbGlass` 自绘渐变，硬编码深色；文字由 DayNight 资源切换成深色，出现深底深字 | `NbPalette.apply` 在 nightTheme==2 时叠加 `ThemeOverlay.Nobody.Day`（背景 `#F4F7FC`、主文字 `#12151A`），`NbGlass` 底色也按白天取浅色 |
| 全屏横屏后按钮点不到、切不回竖屏 | 全屏覆盖层盖住顶栏，退出后 `applyOrientation()` 在自动旋转关闭时仍停在横屏 | 全屏层右上角加「退出全屏」按钮；进入全屏记录原方向，退出时先恢复原方向再按设置还原 |
| 浏览器找不到退出入口 | 顶栏只有网页后退，没有关闭浏览器 | 顶栏最左新增关闭按钮（X），点击 `finishBrowser()` 直接回 VPN 主界面 |
| 点拍照扫描报「无法打开相机」 | 声明了 CAMERA 却从未申请，直接拉系统相机失败 | 新增 `NbPerm`（统一权限队列 + 永久拒绝跳设置），点击时先申请 CAMERA；没有相机应用时自动改走相册 |
| 站点要摄像头/麦克风时被直接拒绝 | `onPermissionRequest` 缺权限直接 `deny()` | 缺权限改为 `NbPerm.askAll` 申请，授予后再 `grant`；定位同理 |
| 右侧灰条像网页套壳 | ScrollView 默认显示滚动条 | 全部布局 `scrollbars="none"` + `overScrollMode="never"` |

`NbPerm` 约定：`ask(permission, onResult)`、`askAll(list, onResult)`、`askOnce(key, permission)`、`granted(permission)`；永久拒绝时弹「去设置」，不再静默失败。

## 第十一批（v1.54.0）扫码鲁棒性、主题同源、首页主入口、连接打断、DevTools

用户验收 v1.53 后反馈五类问题，逐条对应修法：

| 反馈 | 真实原因 | 修法 |
| --- | --- | --- |
| 本地二维码照片识别不出来 | 只做一次 `HybridBinarizer` 解码，无旋转、无裁剪、无对比增强、无放大、无反色 | 新增 `QrDecoder`：先按最大边 1600 规整，再依次尝试原图、对比增强、旋转 90/180/270、中心裁剪 72%、小图放大、反色；每个候选先 Hybrid 再 GlobalHistogram；格式覆盖 QR/DataMatrix/Aztec/PDF417/一维码 |
| 白昼模式仍是黑底、白卡配黑底 | 卡片取色读 `nobodyGlass` 资源，背景取色读 `colorBackground` 亮度，两者可能相反；`ThemeOverlay.Nobody.Day` 只在 `nightTheme==2` 时叠加 | `NbGlass.isLight` 改为「卡片亮度 + 文字亮度」双判定，冲突时按浅色处理；`NbPalette.apply` 在 `isLight` 为真时叠加 Day overlay；新增 `NbPalette.darkBase/lightBase/pageBackground/textOn/subOn/onAccent` 统一取色出口 |
| 首页看不见内置浏览器入口 | 入口与官网并排 58dp 小卡，与普通功能同权重 | 内置浏览器改为全宽 96dp、主题色实心大卡（白字 + 箭头 + 引导语），其余六个入口（官网 / GitHub / 反馈邮箱 / NEKOBOX / 开启日志 / 防失联）改为 2×3 等宽按钮 |
| 测速中选节点不连接、一直"少女祈祷中" | `switchAndConnect` 未取消正在跑的 `fullRefresh` / 自动优化任务，测速结束后又把节点切回去 | `switchAndConnect` 开头 `cancelBackgroundWork()` 取消 `running`、`autoJob` 并复位 `runningTest`；节点页新增 `stopTesting()`，点节点或长按验证前先停测速并恢复按钮态 |
| DevTools 只能去电脑看 | 入口只弹一段说明文字 | 新增 `BrowserDevtoolsActivity`：手机端直接看控制台实时日志（1.5s 自动刷新、清空、复制全部），并在页内提供「允许电脑端调试」开关（接 `BrowserStore.allowDebug`） |

另加：浏览器顶栏新增收藏星标（已收藏=金黄色实心，未收藏=空心，点一次收藏再点取消），刷新按钮加载期间旋转动画。

## 第十二批（v1.55.0）主题与浏览器稳定性

### 一、启动崩溃（P0）
日志 12:51:59 主线程崩在 `MainActivity` inflate 第 24 行 `BottomNavigationView`，根因链：
`NavigationBarMenuView.createDefaultColorStateList` → `MaterialResources.getColorStateList` → `Resources.getValue(0)` → `Resources$NotFoundException: Resource ID #0x0`。
即 Material 组件按主题属性取 ColorStateList 时拿到 resourceId 0。

修法三层：
1. `layout_main_nobody.xml` 给 `BottomNavigationView` 显式 `app:itemIconTint` / `app:itemTextColor` 指向 `@color/nobody_bottom_nav`（新 selector，纯颜色资源），阻断 Material 默认解析链。
2. `MainActivity.applyNavColors()` 用 `NbPalette.accent/textSecondary` 二次覆盖，跟随当前调色板。
3. `Theme.SagerNet` 补 `colorSurface/colorOnSurface/colorOnSurfaceVariant/colorOutline/colorError/colorOnError` 全为颜色资源，避免其它 Material 组件重演。

### 二、主题取色同源
- 八套 `ThemeOverlay.Nobody.Palette.*` 的 `colorPrimary/colorPrimaryVariant/colorSecondary/nobodyAccent/nobodyAccentSoft` 全部由字面量改为 `@color/material_*` 资源引用（字面量会让 `TypedValue.resourceId == 0`，正是上面崩溃的温床）。
- `NbPalette.accent/accentSoft` 改走 `NbGlass.colorOf`，可正确解析资源引用与字面量两种情况。
- `NbPalette.onAccent` 按强调色亮度自适应：亮色（琥珀）自动用深字，其余用白字，解决"黄底白字看不见"。
- 新增 `nobody_on_accent_dark`、`nobody_force_light_surface` 等不随夜间切换的固定色，供 Day overlay 使用。

### 三、底栏留白自适应
`pager` 原固定 `marginBottom=64dp`，字体缩放或标签换行时会被底栏压住。改为 `MainActivity` 监听底栏实际高度并同步 `pager` 底部间距。

### 四、浏览器渲染进程崩溃自恢复
- `WebViewClient.onRenderProcessGone` 返回 true 并走 `handleRenderCrash()`：先 `syncCurrentTab()` 保存现场，toast 提示，再 `recreate()` 重建，避免整应用被系统判为崩溃。
- API 26+ 设置 `setRendererPriorityPolicy(RENDERER_PRIORITY_BOUND, true)`，降低后台被回收概率。

### 五、页面注入收口
原 `onPageFinished` 里 6 次独立 `evaluateJavascript`（广告拦截/视口/视频增强/自动填充/WebRTC/自定义 CSS）合并为 `injectPage()` 单次调用，减少跨进程往返；顺带修掉"用上一页 host 判定广告拦截"的旧 bug（先算 host 再注入）。

### 六、底栏彻底去 Material（v1.55.1）
v1.55.0 已给 `BottomNavigationView` 配 `itemIconTint`、并补齐主题 `colorOnSurface`，用户实测仍在 inflate 第 26 行崩同一处。
原因：`NavigationBarMenuView` 在**构造函数内部**就调用 `createDefaultColorStateList()`，读的是主题属性，与 XML 上的 itemIconTint 无关，因此外层修法无效。

改法：删除 `BottomNavigationView`，`layout_main_nobody.xml` 换成自绘 `LinearLayout` 四等分（`nav_home/nav_connect/nav_servers/nav_keepalive`，各含 `icon_*` + `label_*`），选中态由 `MainActivity.selectNav()` 用 `NbPalette.accent/textSecondary` 直接上色。
连带简化：`pagerIds` 删除，所有 `selectedItemId` 赋值改为 `selectNav(index, move)`；底栏高度监听挂到 `nav_bar`。

### 七、黑白基底与文字色同源（v1.55.2）
现象：浅色外观下首页/保活/下载页整页黑底、文字深灰不可读，而同一屏里的卡片却是浅色。
根因：`NbGlass.isLight()` 不是看配置，而是拿 `?attr` 反推（卡片亮度 + 文字亮度）。同一个函数在不同 context 下结果不一致——`MaterialCardView` 会包一层 `MaterialThemeOverlay` 的 context，属性解析与页面根 context 不同，于是"卡片判为浅色、页面判为深色"，出现半套主题。

改法：
1. `NbPalette.isDark(context)` 只认 `resources.configuration.uiMode`（真实渲染配置），`isLight = !isDark`；`NbGlass.isLight` 直接委托它。
2. `NbPalette.textPrimary/textSecondary` 不再读主题属性，直接按 `isDark` 返回固定黑白（浅 `#12151A`/`#5A6472`，深 `#ECF1F7`/`#A7B0BB`）。
3. 删除 `NbPalette.apply` 里运行时叠加 `ThemeOverlay.Nobody.Day` 的整段逻辑——日夜切换统一交给 `AppCompatDelegate.setDefaultNightMode` + `values/values-night` 资源，避免"文字变了底没变"。
4. `NbPalette.isNight()` 改为委托 `isDark()`，浏览器那批 `isNight` 调用点自动同源。
5. 主题选择对话框：外观（跟随/深色/浅色）移到最上面，并加说明「外观决定黑白底色，主题色只用于按钮和强调元素」。

### 八、浅色即白底（v1.55.3）
再收一层，让"浅色 = 白底"成为不可争的事实：
1. `NbGlass.apply()` 不再画深色渐变：浅色直接铺 `#FFFFFF` 实心，深色铺 `#0E1116`，只在顶部叠一层 7%/16% 的主题色柔光。
2. `NbPalette.lightBase` 与 `nobody_glass_surface` 都改纯白，卡片在白底上靠 `#22000000` 描边区分。
3. `ThemedActivity.onCreate` 统一 `window.setBackgroundDrawable(pageBackground)`，窗口层兜底，页面即使透明也不会透出黑。
4. `NbPalette.applySystemBars(activity)` 统一状态栏/导航栏底色与图标明暗，浅色下状态栏图标转深。
5. `NbPalette.isDark` 改为三级优先：`nightTheme` 明确值 → `AppCompatDelegate.getDefaultNightMode()` → Activity 的 uiMode；并把 context 逐层解包到 Activity，避免拿到 Application 的旧配置。
6. 补 `ThemeOverlay.Nobody.Palette.Black`，`Theme.BLACK`/`Theme.GREY` 不再错落到青色，主题色只影响按钮。

## 增量路线（v1.55.6 – v1.60.0）

### v1.55.6 – v1.57.0：能力补齐
- 双主题基底与页面底色同源，卡片/弹窗/状态栏统一取 `?attr`。
- 四面板控制台（日志/网络/元素/存储）与调试入口收口。
- 翻译重做：微软 Edge 通道优先、Google 兜底、token 缓存、持续翻译轮询。
- 规则订阅改造：EasyList 五系内建源 + 自动更新三档 + 每源规则行数与更新时间回显。
- 广告拦截页：拦截统计、内建规则、自定义规则、自动展开全文。
- AI 设置：六家服务商（无/DeepSeek/OpenAI/Moonshot/智谱/自定义）+ 提示词。
- 菜单定制：`BrowserMenuConfig` 53 项，主菜单与长按菜单分三页签网格勾选与排序。
- 以图搜图 11 源；外部应用枚举与「用其它应用打开」。
- 站点级高级选项：脚本、Cookie、弹窗、重定向、打开应用、返回不重载、UA 例外、浏览器标识例外网站。

### v1.58.0：保活页可见性与订阅源接入
- 保活页「只显示上半屏、下半空」根因是 `ScrollView` 用 `match_parent` 被工具条顶出屏幕，改 `0dp + weight=1` 后可完整滚动。
- `NbSources` 内置源扩到 17 条，保活页动态渲染，点击复制、长按加入/关闭订阅；`SourceManagerActivity` 支持长按复制链接。
- 主菜单 +4（其它应用打开、打印 PDF、游戏模式、清除浏览数据），长按菜单 +10（新标签打开、复制链接文字、二维码、看图模式、分享图片、复制图片、保存图片等）。
- 通用设置 +字体大小、操作设定、退出时清除数据。

### v1.59.0：多入口去重与抽屉手势
- 抽屉手势从 `BottomSheetBehavior` 拆出：可见拖动条独立跟手，超 96dp 关闭、否则回弹；内容滚到顶后继续上滑才关闭；点空白关闭；180ms 位移动画保留。
- 两个菜单键只留顶栏一个（58 项 + 搜索 + 六段分组标题）；底栏第四格改为「快捷板」，`bottom_quick_v1` 一次性迁移旧配置。
- 快捷板与工作台改用同一套抽屉网格（分组标题 + 每行四格 + 角标），工作台原 21 项全保留。
- 订阅源精简：默认只开 4 个小池约 77 节点（freefq 15 / ripaojiedian 22 / ermaozi01 20 / pawdroid 20），其余默认关；`migrateDefaultsV4` 处理旧标记与已失效源。

### v1.60.0：框架收口与体检中心
- 规则引擎：`WildPattern` 预编译、host 后缀建索引、`LinkedHashMap` LRU（1536）命中缓存，`shouldBlockUrl` 不再逐条线性扫 6000 条通配。
- 线程收口：7 处裸 `Thread {}`（一言、AI、规则 reload/bootstrap/autoUpdate/download、规则页全量更新、翻译批次）并入 `NbTask`；`nobody` 包内不再自建线程。
- 新增体检中心 `BrowserCheckupActivity`：五段判定（内容拦截 / 订阅与节点 / 隐私 / 翻译与 AI / 运行环境），逐项标「正常 / 要注意 / 异常」并给跳转，另提供重载规则、恢复被自动关闭的源、清临时文件。
- 文档补齐：线程模型、规则缓存模型、存储键位表（见 `doc/架构与分类.md` 第十节）、代码索引增量表。

### v1.60.1：抽屉跟手与温馨提示时序
- 抽屉改经典跟手拖拽：遮罩与内容都能按住下拉，超 96dp 或 22% 高度走 180ms 位移动画关闭，不足则回弹；点遮罩等同关闭；内容滚到顶继续上滑仍关闭。
- 「温馨提示」在新机只闪一下：由 `onCreate` 移到 `onWindowFocusChanged` 后延迟 320ms，加 `isAttachedToWindow` 复核与 `handled` 复位。

### v1.61.0：规则缓存失效与按域名统计
- 规则更新后旧判定缓存不失效：`RuleEngine.reload` 后清 `decisionCache`。
- 新增 `RuleEngine.explain(url)`，广告拦截页可「为什么没拦住某个网址」，并一键把域名加进自定义规则。
- 按域名拦截统计（上限 200 站，`hitHost`/`topHosts`/`hostCount`，随 `flush` 落盘 `BrowserStore.adblockHosts`）。
- 内建域名匹配改后缀集合，免逐条拼接。
- 新增稍后读板块 `BrowserReadLaterActivity` + `BrowserReadLater`。
- WebView 渲染崩溃记住崩溃前 URL（`BrowserStore.restoreUrl` + `restoreAfterCrash`），补 `onTrimMemory`。
- 体积格式化收口到 `NbFmt`；温馨提示倒计时与翻译回调加兜底。

### v1.62.0：假开关接线
- 语言：`applyLanguage` 原来只改当前页 resources（退出即失效、只影响一页），改 `NbLocale` + `AppCompatDelegate.setApplicationLocales` 全应用生效，`SagerNet.onCreate` 启动时套用。
- 后台播放：`bgVideo` 之前无任何读取点，改 `onPause` 关掉时 `web.onPause()`、`onResume` 恢复。
- 标签零新建：`tabZeroNew` 之前被 `closeTab` 硬编码忽略，改 `BrowserTabsActivity` 与 `loadTabs`/`syncCurrentTab`/`onResume` 全部尊重，并补 0 标签索引保护（`coerceIn(0, -1)` 崩溃隐患）。
- 下载目录：`askSavePath` 之前无落点，改下载完成后用 SAF（`ACTION_OPEN_DOCUMENT_TREE` + `DocumentsContract`）复制到用户选定目录，失败不影响私有目录主流程。
- 预热：`preload` 之前未实现，改 Wi-Fi 下对历史最多 3 个站点做 HEAD 预热，10 分钟内不重复。
- 网页深色增强：`darkSite` 之前无读取点，改注入算法反色 CSS（图片二次反色），并新增站点级「本站深色增强」。
- 浏览器走代理：原为假开关，改真入口行，点进分应用代理页。
- 外链拦截：`disableCustomTabs` 与 `blockExternal` 合并为「站外链接一律留在浏览器」同一行为。
- 无痕保留：`keepIncognito` 接入退出清数据判定，并补设置开关。
- 站点设定返回后自动重载，改完立即生效。

### v1.63.0：缓存优先预览
- 新增 `BrowserCache`：磁盘副本（`cacheDir/nb_preview`），单页上限 3MB，总量按 8–512MB 可调，超限按最旧淘汰。
- 访问过的页面在主框架请求命中缓存时先回本地副本秒开，同时后台按 `If-None-Match` 重新取一次；内容变化后默认自动刷新覆盖，也可改成弹「立即刷新」提示由用户决定。
- 安全边界：只处理主框架 GET；带 `Cookie`、`Range`、`X-Requested-With`、`application/json`、`text/event-stream` 的请求一律不碰；无痕与隐私模式不写缓存；`httpsOnly` 下不接管 http。
- 设置页新增「缓存预览」段：开关、自动覆盖、上限档位、已用大小与页数、命中与节省流量、一键清空；体检中心显示状态与命中次数。
- 左边缘滑动返回接线：`gestureBack` 之前无实现，改为 `dispatchTouchEvent` 边缘 28dp 起手、横向超 72dp 且竖向小于 48dp 触发 `goBack`，设置页可开关，默认关闭。

### v1.64.0：抽屉手势回归原生、面板与菜单分层
- 抽屉手势改回 `BottomSheetBehavior` 原生拖拽（`isDraggable = true`）：内容不满一屏时在面板任意位置按住下滑即可关闭；内容可滚时滚到顶再下滑关闭；遮罩拖动关闭保留。原先手写的 `sheet_root.setOnTouchListener` 因为子 View 消费事件根本收不到，等于只有把手能拖。
- 面板外观：`sheet_root` 背景改透明（原实色背景把 26dp 圆角切成直角）、左右各留 8dp、分隔线改跟随主题的 `colorControlNormal` + 12% 透明、标题左侧加 3dp accent 竖条、右上角新增齿轮按钮直进浏览器设置。
- 快捷板去掉「全部菜单」格子（原来是二阶入口），换成「刷新本页」；快捷板与工作台的 footer 文案同步成「按住任意位置下滑或点空白即可关闭」。
- 菜单分层：`menuActionList()` 拆出动作清单；「密码管理 / 导入导出 / 账号与同步 / 底部栏定制 / 首页定制 / 无障碍 / 关于」七项收进「更多设置」二级，主菜单只留高频动作，右上角齿轮同进设置；菜单定制页补说明这几项只在二级里。
- 面板分组文案收口到 `BrowserPanels`（`COMMON/DEV/DEBUG/PAGE/MEDIA/DATA/SETTINGS` + `SETTINGS_IDS` + `isSecondary`），不再散落字符串。
- 修 v1.62.0 的插入错位：`bgVideo` 恢复与 `warmUpFrequentSites()` 被误插到 `toggleDesktop()` 里，导致预热从未在 `onResume` 生效，现已归位到 `onResume`。

### v1.65.0：规则独立通道、地址栏可下移、稍后读离线正文、预览层拆分
- 线程模型加第三条通道：`NbTask` 由「轻 3 / 重 2」扩成「轻 3 / 重 2 / 规则 1」，`rulesScope` + `launchRules()`；`BrowserRules` 的四个解析/抓取入口、规则页的全量更新都改走规则通道，首次解析 6000 行规则不再和抓取抢线程。
- 「地址栏放到底部」接线：`applyBarPosition()` 用 `ConstraintLayout.LayoutParams` 动态改约束（开：`top_bar` 贴 `bottom_bar` 上方、进度条回贴父顶；关：还原），`onCreate`/`onResume` 各调一次，设置页新增开关。
- 修 `find_bar` 缺纵向约束：原来没有任何 `constraintTop`，实际停在 (0,0) 并压住进度条，现补 `top_toBottomOf=web_progress`。
- 稍后读新增离线正文快照：存稍后读时用 JS 取 `article/main` 的 `innerText`（上限 20 万字符），生成自带样式的本地 HTML 存 `cacheDir/nb_readlater`；列表里标「可离线读」，点开走 `EXTRA_READ_LATER` 由 `loadDataWithBaseURL` 直接渲染，断网可看；删除条目与清空时同步删快照。体检中心新增「稍后读离线正文」状态行。
- 预览层拆文件：`serveFromPreview` / `revalidatePreview` / `capturePreview` / `showPreviewBar` / 稍后读快照抓取与渲染整体搬到 `BrowserPreviewHost.kt`（`internal fun BrowserActivity.xxx`），`BrowserActivity` 从 3542 行降到 3377 行；只把 `binding`、`currentTitle`、`incognito`、`currentUserAgent()`、`openInput()` 与两个预览状态字段放宽为 `internal`，行为零变更。
- 标签上限保护：`newTab()` 达到 24 个时提示并中止，避免低内存机型把 WebView 实例堆到 OOM。

### v1.65.1：主题对比度收口、菜单扁平化、面板分工、默认必应
- 首页快捷图标兜底文字白字白底的问题：`quick_letter` 改为自带 accent 圆形底板，文字色由 `NbPalette.onAccent()` 按 accent 亮度算黑或白；`QuickAdapter.styleLetter()` 在每次绑定重算，切换任何主题都不会再出现文字与背景同色；`+` 号格子同享同一套底板。
- 新增主题属性 `nobodyOnAccent`：九个 palette（Black/Teal/Cyan/Indigo/Blue/Green/Amber/Graphite/Purple）逐个给值（浅 accent 用深字），并把首页入口卡标题、连接页按钮文字从写死 `#FFFFFF` 换成该属性；快捷图标删除按钮的叉改固定白（底色是半透明黑）。
- 菜单扁平化：去掉「更多设置」二级以及从它再进「浏览器设置」的三层跳转；主菜单只显示 `BrowserMenuConfig.DEFAULT_MAIN` 的 16 个常用动作（可在菜单定制里自己改），底部固定一个「浏览器设置」直达项。
- 快捷板与工作台重新分工，两边不再有重复项：快捷板只放当前页面操作（刷新/前进后退/查找/翻译/阅读/电脑模式/截图/字号/缩放/方向/倍速/小窗/朗读/视频下载/稍后读/分享/复制链接/保存/打印/其它应用/桌面快捷方式/游戏模式）；工作台只放工具与入口（开发工具/嗅探/脚本/脚本大全/增强功能/网站设定/广告拦截/规则订阅/自动刷新/下载/稍后读/书签/历史/订阅源/扫一扫/添加到主页/体检/AI 设置/首页定制/菜单定制/浏览器设置）。
- 搜索引擎默认改为必应：`BrowserDefaults.DEFAULT_ENGINE = "bing"`，未手动选过的用户自动落到必应；`engine()` 找不到 id 时也回落到必应而不是列表第一项。

### v1.66.0：地址栏前往按钮、URL 智能补全、本地网页、连接页测速入口、菜单收窄
- 地址栏右侧新增「前往」按钮（`btn_go`）：输入框获得焦点且内容非空时出现，点一下就走，不必按输入法确认键；内容与当前网址相同则直接刷新当前页。键盘收起、焦点释放后按钮自动隐藏，不占地方。
- URL 补全收口到新建的 `BrowserUrl`：先判 scheme（http/https/file/content/about/javascript/data/blob/ftp）原样放行；`/`、`~/`、`storage/`、`sdcard/`、`C:\` 判为本地路径转 `file://`；含空格、含中文或不像域名的一律走搜索；像域名（TLD 命中常见表或点数 ≥2）补 `https://`；内网与 `localhost`/IP 不补 www。
- 自动补 www 做成「打不开再换」：裸域（只有一级点）先按 `https://host` 打开，若主框架报 DNS/连接类错误（-2/-6/-8/-9/-101/-104/-105/-106）且只重试一次，就自动换成 `www.host` 再试并提示。这样不会把 `github.io`、`m.xxx.com` 这类没有 www 的站点带偏。
- 本地网页：工作台新增「打开本地网页」，用 SAF 选 HTML 后复制到 `cacheDir/nb_local` 再以 `file://` 打开（WebView 开了 `allowFileAccess`/`allowContentAccess`，但不允许 file:// 跨域读其他文件）；地址栏直接输入 `/sdcard/xxx.html` 也能打开。
- 连接页底部卡片新增「前往测速」一行，点一下直接打开浏览器进入 net-pulse 测延迟与丢包，长按复制该网址；不受是否已连接限制。
- 菜单默认项大幅收窄并语义分组：收藏（收藏本站/收藏夹）、历史、下载、网站管理、窗口（标签页/新标签/无痕）、页面（刷新/分享）、数据清理（清除浏览数据/清除历史）、工具与设置（工作台 + 底部固定「浏览器设置」）。用户自己定制过菜单则完全按定制顺序走，不再套默认分组。

### v1.67.0：AI 助手（工具调用 + 内置免费网页通道）
- 新增 `BrowserAiTools`：九个页内工具——`read_page`（取正文）、`query`（选择器查元素）、`click`（按文字或选择器点）、`fill`（写输入框并触发 input/change）、`scroll`、`highlight`（描红定位）、`links`（列链接）、`eval`（任意 JS）、`done`（结束）。前四个与 scroll/highlight/eval 归为「会改页面」，需要单独权限。
- 新增 `BrowserAiAgent`：把系统提示、页面信息、用户指令喂给模型，模型只输出一行 `{"tool":...,"args":{...}}`，逐个执行并把结果回灌，最多 6 步；未开权限时拒绝写操作并在 3 次内收口，避免死循环。工具执行在主线程注入、io 线程用 latch 等待，超时 10 秒兜底。
- 新增 `BrowserAiWeb`：内置免费通道。后台挂一个 1×1 隐藏 WebView（不遮挡界面），加载可配置的 AI 网页，注入脚本自动找输入框写入、找发送按钮或回车提交，再轮询回答容器末条文本，稳定 3 次即回传；默认走 `DEFAULT_AI_WEB_URL`，站点改版可换地址；有 150 秒看门狗与「页面上找不到输入框」的明确失败文案。
- `BrowserAi` 增加多轮 `chat(history)`：有 API 密钥走密钥通道，否则自动落到内置网页通道；`channelName()` 显示当前用的是哪一个。
- 新增「AI 助手」页（`BrowserAiAssistantActivity`）：通道状态、内置通道开关、允许改页面开关、内置站点地址、测试通道、指令输入、逐步执行日志（可复制）。
- 设置页 AI 分区补「AI 助手」入口、内置免费通道开关、允许 AI 操作页面开关、内置站点地址；工作台新增「AI 助手」，与「AI 设置」并列不重复。

### v1.67.1：菜单分工定稿、抽屉手势重做、首启提示与主题对比修复
- 菜单只留「收藏与历史 / 下载与离线 / 网站管理 / 窗口 / 常用开关 / 数据清理」六组，底部固定「浏览器设置」一个按钮；不再出现「更多设置 → 浏览器设置」的二阶跳转；页面动作（刷新、分享、查找、截图、阅读、电脑模式等）全部由快捷板承担。
- 工作台移除与菜单重复的数据入口（下载、稍后读、书签、历史、网站设定），只留工具与配置；快捷板移除与菜单重复的「添加到桌面」。三处功能零重叠。
- 设置页补「内容」分区：书签、历史记录、稍后读、下载记录，保证菜单里的每一项在设置里都能找到。
- 抽屉手势重做：手指落在面板上方的遮罩上即可按住下滑，超过阈值（96dp 与面板高度 22% 取小）带动画关闭，未过阈值回弹；抓手条单独可拖；遮罩、抓手、窗口三层监听互为兜底，点一下遮罩仍然关闭。
- 首启「温馨提示」改为 onResume 触发 + 600ms 稳定后展示；被系统弹窗打断时不再记为已读，下次前台继续展示；用户真正操作过才算读完。
- 字母图标对比度：`NbPalette.onColor()` 按相对亮度 0.46 选择深/浅文字，快捷图标字母、`+` 格、强调色按钮统一走这套规则，白色主题不再出现白字白底。
- 本地预览放宽：带 Cookie 的主框架请求也允许预览，但要求缓存不超过 24 小时；不带 Cookie 仍可用 30 天缓存。
- 快捷板新增「恢复原文」，配合整页翻译一键回退；浏览器退出时统一停止持续翻译、取消 AI 任务、解绑 DevTools。
