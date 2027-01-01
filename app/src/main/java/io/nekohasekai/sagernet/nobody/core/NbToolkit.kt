package io.nekohasekai.sagernet.nobody.core

import android.content.Context
import io.nekohasekai.sagernet.ktx.app

object NbToolkit {

    enum class FieldType { TEXT, MULTI, SELECT }

    data class Field(
        val key: String,
        val label: String,
        val type: FieldType = FieldType.TEXT,
        val default: String = "",
        val options: List<String> = emptyList(),
        val hint: String = "",
    )

    data class Tool(
        val id: String,
        val title: String,
        val cat: String,
        val desc: String,
        val fields: List<Field> = emptyList(),
        val page: Class<*>? = null,
        val net: Boolean = false,
        val url: String = "",
        val aliases: List<String> = emptyList(),
    ) {
        val isWeb: Boolean get() = url.isNotEmpty()
        val keywords: String get() = (title + " " + desc + " " + cat + " " + id + " " + aliases.joinToString(" "))
    }

    const val CAT_KQ = "快程序"
    const val CAT_CODEC = "编码与加密"
    const val CAT_TEXT = "文本处理"
    const val CAT_CALC = "计算与换算"
    const val CAT_TIME = "时间与历法"
    const val CAT_IMAGE = "图像与二维码"
    const val CAT_MEDIA = "影音与阅读"
    const val CAT_DEVICE = "设备与传感"
    const val CAT_NET = "网络与共享"
    const val CAT_WEB = "网页服务"
    const val CAT_FUN = "学习与趣味"
    const val CAT_EFF = "效率与记录"

    val cats = listOf(
        CAT_KQ, CAT_CODEC, CAT_TEXT, CAT_CALC, CAT_TIME, CAT_IMAGE, CAT_MEDIA, CAT_DEVICE, CAT_NET, CAT_WEB, CAT_FUN, CAT_EFF,
    )

    private val modeField = { options: List<String>, key: String ->
        Field(key, "方式", FieldType.SELECT, options.first(), options)
    }

    private val body = Field("body", "内容", FieldType.MULTI, hint = "在这里粘贴或输入内容")

    private val currencies = listOf("CNY", "USD", "EUR", "JPY", "GBP", "HKD", "KRW", "AUD", "CAD", "SGD", "THB", "RUB", "INR", "CHF", "MYR")

    private fun web(id: String, title: String, desc: String, url: String, aliases: List<String> = emptyList()) =
        Tool(id, title, CAT_WEB, desc, page = NbToolPages.WEB, net = true, url = url, aliases = aliases)

    val tools: List<Tool> = listOf(
        Tool("fastapp", "快程序运行时", CAT_KQ, "云端官方程序集，安装后在本机离线运行，支持更新与卸载", page = NbToolPages.KQ, net = true, aliases = listOf("快程序", "云应用", "应用集")),

        Tool("b64", "Base64 编解码", CAT_CODEC, "文本与 Base64 互转，自动兼容 URL 安全字符",
            listOf(modeField(listOf("编码", "解码"), "mode"), body), aliases = listOf("base64", "编码")),
        Tool("url", "URL 编解码", CAT_CODEC, "百分号转义互转，适合处理带中文参数的链接",
            listOf(modeField(listOf("编码", "解码"), "mode"), body), aliases = listOf("链接编码", "urlencode")),
        Tool("hex", "十六进制互转", CAT_CODEC, "文本按 UTF-8 转成十六进制字节，或反向还原",
            listOf(modeField(listOf("文本转十六进制", "十六进制转文本"), "mode"), body)),
        Tool("uni", "Unicode 转义", CAT_CODEC, "把非 ASCII 字符转成 \\uXXXX，或还原转义文本",
            listOf(modeField(listOf("转义", "还原"), "mode"), body)),
        Tool("b32", "Base32 编解码", CAT_CODEC, "RFC 4648 标准 Base32，常用于验证码与密钥展示",
            listOf(modeField(listOf("编码", "解码"), "mode"), body)),
        Tool("b58", "Base58 编解码", CAT_CODEC, "比特币与链上地址常用进制，去掉易混字符",
            listOf(modeField(listOf("编码", "解码"), "mode"), body)),
        Tool("b85", "Base85 编解码", CAT_CODEC, "Adobe Ascii85 变体，PDF 与部分协议使用",
            listOf(modeField(listOf("编码", "解码"), "mode"), body)),
        Tool("morse", "摩斯电码", CAT_CODEC, "字母数字与点划互转，单词之间用 / 分隔",
            listOf(modeField(listOf("编码", "解码"), "mode"), body)),
        Tool("radix", "进制转换", CAT_CODEC, "任意 2 到 36 进制之间转换，支持大数",
            listOf(
                Field("value", "数值", hint = "例如 255 或 ff"),
                Field("from", "源进制", FieldType.SELECT, "10", (2..36).map { it.toString() }),
                Field("to", "目标进制", FieldType.SELECT, "16", (2..36).map { it.toString() }),
            ), aliases = listOf("二进制", "十六进制", "hex")),
        Tool("bit", "二进制与字节", CAT_CODEC, "文本、二进制串与字节序列三种表示互转",
            listOf(
                Field("mode", "方式", FieldType.SELECT, "文本转二进制", listOf("文本转二进制", "二进制转文本", "文本转字节", "字节转文本")),
                body,
            )),
        Tool("hash", "文本摘要", CAT_CODEC, "计算 MD5、SHA-1、SHA-256、SHA-512 摘要值",
            listOf(
                Field("algo", "算法", FieldType.SELECT, "SHA-256", listOf("MD5", "SHA-1", "SHA-256", "SHA-512")),
                body,
            ), aliases = listOf("md5", "sha256", "校验")),
        Tool("hmac", "HMAC 签名", CAT_CODEC, "用密钥对文本做 HMAC 消息认证码",
            listOf(
                Field("algo", "算法", FieldType.SELECT, "SHA-256", listOf("MD5", "SHA-1", "SHA-256", "SHA-512")),
                Field("key", "密钥", hint = "用于派生的口令或密钥串"),
                body,
            )),
        Tool("aes", "AES 文本加解密", CAT_CODEC, "口令派生 AES-256-GCM，自带盐与随机向量",
            listOf(
                modeField(listOf("加密", "解密"), "mode"),
                Field("pwd", "口令", hint = "解密时必须与加密时一致"),
                body,
            ), aliases = listOf("加密", "解密")),
        Tool("jwt", "JWT 解析", CAT_CODEC, "拆解令牌的头部与载荷，并给出过期时间",
            listOf(Field("body", "令牌", FieldType.MULTI, hint = "粘贴 eyJ 开头的完整令牌")), aliases = listOf("token", "令牌")),
        Tool("totp", "动态口令 TOTP", CAT_CODEC, "按 Base32 密钥生成本期六位验证码，并给出剩余时间",
            listOf(
                Field("secret", "密钥", hint = "两步验证提供的 Base32 密钥"),
                Field("digits", "位数", FieldType.SELECT, "6", listOf("6", "7", "8")),
                Field("period", "周期秒", FieldType.SELECT, "30", listOf("30", "60")),
            ), aliases = listOf("验证码", "2fa", "otp")),
        Tool("charmap", "字符编码查询", CAT_CODEC, "查一个字符的 Unicode、UTF-8、HTML 与 URL 编码",
            listOf(Field("body", "字符或短句", hint = "例如 蜥")), aliases = listOf("unicode", "字符")),
        Tool("classic", "经典替换密码", CAT_CODEC, "凯撒移位、ROT13、Atbash 与异或，适合趣味编码",
            listOf(
                Field("mode", "方式", FieldType.SELECT, "凯撒移位", listOf("凯撒移位", "ROT13", "Atbash", "异或加密", "异或还原")),
                Field("key", "位移或密钥", hint = "凯撒填 1 到 25 的整数，异或填密钥字符串"),
                body,
            )),
        Tool("pwd", "随机密码", CAT_CODEC, "使用系统安全随机源生成强密码，默认排除易混字符",
            listOf(
                Field("len", "长度", hint = "4 到 128，默认 16", default = "16"),
                Field("charset", "字符集", FieldType.SELECT, "全部", listOf("全部", "字母加数字", "仅数字", "仅字母", "无符号")),
            ), aliases = listOf("密码生成", "password")),
        Tool("strength", "口令强度评估", CAT_CODEC, "按长度与字符集估算熵值、破解耗时并给出改进建议",
            listOf(Field("body", "口令", FieldType.MULTI, hint = "只在本机计算，不会上传")), aliases = listOf("密码强度")),

        Tool("stats", "文本统计", CAT_TEXT, "统计字数、词数、行数、字节与预计阅读时间",
            listOf(body), aliases = listOf("字数", "统计")),
        Tool("style", "命名风格转换", CAT_TEXT, "一次给出全部常见命名风格写法",
            listOf(Field("body", "文本", FieldType.MULTI, hint = "例如 user profile name")), aliases = listOf("驼峰", "下划线")),
        Tool("slug", "短名生成", CAT_TEXT, "把任意文字转成网址或变量可用的短名",
            listOf(Field("body", "文本", FieldType.MULTI), modeField(listOf("短横线", "下划线", "驼峰", "帕斯卡"), "mode"))),
        Tool("lines", "行批量处理", CAT_TEXT, "去空行、去重、排序、加前后缀等 14 种处理",
            listOf(
                Field("op", "操作", FieldType.SELECT, "去空行", listOf(
                    "去空行", "去重保序", "去重并排序", "升序排序", "降序排序", "反转行序", "加行号",
                    "去首尾空格", "去所有空格", "加前缀", "加后缀", "合并为一行", "按分隔符拆行", "随机打乱",
                )),
                Field("arg", "参数", hint = "加前后缀时填内容，合并或拆行时填分隔符"),
                Field("body", "内容", FieldType.MULTI),
            ), aliases = listOf("排序", "去重")),
        Tool("wrap", "段落排版", CAT_TEXT, "按指定宽度折行，或把断行合并成整段",
            listOf(
                modeField(listOf("按宽度折行", "合并段落", "去多余空行"), "mode"),
                Field("width", "每行字数", default = "28", hint = "折行时生效，8 到 120"),
                Field("body", "内容", FieldType.MULTI),
            )),
        Tool("json", "JSON 格式化", CAT_TEXT, "校验并美化或压缩 JSON 文本",
            listOf(
                Field("mode", "方式", FieldType.SELECT, "美化", listOf("美化", "压缩")),
                body,
            ), aliases = listOf("json格式化", "校验")),
        Tool("csv", "表格转换", CAT_TEXT, "CSV 转 Markdown 表格、JSON 或 SQL 语句",
            listOf(
                Field("mode", "方式", FieldType.SELECT, "转表格", listOf("转表格", "转 JSON", "转 SQL")),
                Field("delimiter", "分隔符", default = ",", hint = "逗号或制表符，制表符可填 tab"),
                Field("body", "内容", FieldType.MULTI, hint = "直接粘贴 CSV 内容，第一行当表头"),
            ), aliases = listOf("csv", "excel", "表格")),
        Tool("regex", "正则匹配替换", CAT_TEXT, "正则提取、计数与替换，支持 $1 分组引用",
            listOf(
                Field("pattern", "正则表达式", hint = "例如 \\d{3,}"),
                Field("replacement", "替换为", hint = "留空表示只统计，$1 代表第一个分组"),
                body,
            )),
        Tool("escape", "转义与清洗", CAT_TEXT, "HTML 转义、去标签、CSV 引号、全角半角转换",
            listOf(
                Field("mode", "方式", FieldType.SELECT, "HTML 转义", listOf(
                    "HTML 转义", "HTML 反转义", "去 HTML 标签", "CSV 加引号",
                    "换行转字面量", "字面量转换行", "全角转半角", "半角转全角",
                )),
                body,
            )),
        Tool("pinyin", "汉字转拼音", CAT_TEXT, "整段汉字转成拼音，可保留或去掉声调",
            listOf(modeField(listOf("带声调", "不带声调"), "tone"), body), aliases = listOf("拼音")),
        Tool("zhconv", "简繁转换", CAT_TEXT, "简体与繁体互转，按系统 ICU 词库处理",
            listOf(modeField(listOf("简体转繁体", "繁体转简体"), "mode"), body), aliases = listOf("繁体", "简体")),
        Tool("diff", "文本对比", CAT_TEXT, "逐行对比两段文字，标出新增、删除与相似度",
            listOf(
                Field("left", "原文", FieldType.MULTI),
                Field("right", "新文", FieldType.MULTI),
            ), aliases = listOf("diff", "对比", "差异")),
        Tool("wordfreq", "词频统计", CAT_TEXT, "统计高频词条与占比，中英文混排可一起算",
            listOf(
                Field("limit", "条数", default = "30"),
                Field("body", "内容", FieldType.MULTI),
            )),
        Tool("similar", "文本相似度", CAT_TEXT, "按编辑距离给出两段文字的相似百分比",
            listOf(
                Field("left", "第一段", FieldType.MULTI),
                Field("right", "第二段", FieldType.MULTI),
            )),
        Tool("md", "Markdown 转网页", CAT_TEXT, "把 Markdown 转成可直接粘贴的 HTML 片段",
            listOf(Field("body", "Markdown", FieldType.MULTI)), aliases = listOf("markdown")),

        Tool("units", "单位换算", CAT_CALC, "长度、重量、面积、体积、速度、数据、时间等 12 类",
            listOf(
                Field("cat", "类别", FieldType.SELECT, "长度", NbToolCalc.unitGroupNames()),
                Field("value", "数值", default = "1"),
                Field("from", "从", hint = "源单位，可先点“单位清单”查看"),
                Field("to", "到", hint = "目标单位"),
            ), aliases = listOf("换算", "英寸", "公斤")),
        Tool("expr", "算式计算器", CAT_CALC, "支持括号、幂与常用函数的一行算式求值",
            listOf(Field("body", "算式", hint = "例如 (12+8)*3/4 或 sqrt(2)+sin(30)")), aliases = listOf("计算器")),
        Tool("percent", "百分比与折扣", CAT_CALC, "占比、增减幅、打折与加价一次算清",
            listOf(
                Field("mode", "方式", FieldType.SELECT, "占比", listOf("占比", "增减幅", "折扣", "加成", "含税价")),
                Field("value", "第一个值", hint = "占比填分子，折扣填原价，含税价填不含税金额"),
                Field("base", "第二个值", hint = "占比填分母，折扣填折数，含税价填税率"),
            )),
        Tool("salary", "工资与个税", CAT_CALC, "按月薪估算五险一金、个税与到手工资",
            listOf(
                Field("monthly", "月薪（元）", hint = "例如 12000"),
                Field("insurance", "五险一金比例（%）", default = "10.5"),
                Field("special", "专项附加扣除（元）", default = "0"),
            ), aliases = listOf("个税", "到手")),
        Tool("loan", "贷款还款测算", CAT_CALC, "等额本息与等额本金两种还款方式的月供与总利息",
            listOf(
                Field("amount", "贷款金额（元）", hint = "例如 500000"),
                Field("rate", "年利率（%）", hint = "例如 4.2"),
                Field("months", "期数（月）", hint = "例如 240"),
                Field("mode", "方式", FieldType.SELECT, "等额本息", listOf("等额本息", "等额本金")),
            ), aliases = listOf("房贷", "月供")),
        Tool("deposit", "存款利息测算", CAT_CALC, "单利与复利到期本息对比",
            listOf(
                Field("amount", "本金（元）"),
                Field("rate", "年利率（%）"),
                Field("years", "年限", hint = "支持小数，例如 1.5"),
                Field("mode", "计息方式", FieldType.SELECT, "单利", listOf("单利", "复利")),
            )),
        Tool("recipe", "配比缩放", CAT_CALC, "按倍数换算配料用量，自动取整到便于称量的精度",
            listOf(
                Field("base", "原始用量"),
                Field("factor", "倍数", default = "1.5"),
                Field("unit", "单位", hint = "例如 克、毫升"),
            ), aliases = listOf("菜谱", "配方")),
        Tool("bmi", "身高体重指数", CAT_CALC, "按中国成人标准给出 BMI 判定与理想体重区间",
            listOf(
                Field("height", "身高（厘米）"),
                Field("weight", "体重（千克）"),
            ), aliases = listOf("体重", "肥胖")),
        Tool("equation", "一元二次求根", CAT_CALC, "输入三个系数，给出实根或复根与判别式",
            listOf(
                Field("a", "二次项 a", default = "1"),
                Field("b", "一次项 b", default = "-3"),
                Field("c", "常数项 c", default = "2"),
            ), aliases = listOf("方程", "求根")),
        Tool("geometry", "几何计算", CAT_CALC, "常见平面与立体的面积、周长与体积",
            listOf(
                Field("shape", "形状", FieldType.SELECT, "圆", listOf("圆", "矩形", "三角形", "圆柱", "圆锥", "梯形")),
                Field("p1", "参数一", hint = "半径或边长"),
                Field("p2", "参数二", hint = "高度或另一条边，可留空"),
            )),
        Tool("statmath", "数列统计", CAT_CALC, "平均、中位、标准差与四分位一次给出",
            listOf(Field("body", "数列", FieldType.MULTI, hint = "用空格、逗号或换行分隔的数字")), aliases = listOf("方差", "标准差")),
        Tool("rate", "汇率换算", CAT_CALC, "联网获取公开汇率，换算常用货币", listOf(
            Field("amount", "金额", default = "100"),
            Field("from", "从", FieldType.SELECT, "CNY", currencies),
            Field("to", "到", FieldType.SELECT, "USD", currencies),
        ), net = true),

        Tool("ts", "时间戳转换", CAT_TIME, "时间戳与日期互转，同时给出北京时间与 UTC",
            listOf(Field("body", "时间戳或日期", hint = "例如 1767225600 或 2027-01-01 08:00:00")), aliases = listOf("timestamp", "时间")),
        Tool("datecalc", "日期计算", CAT_TIME, "两个日期相差多少天，或从某天往后推算",
            listOf(
                Field("start", "起始日期", hint = "例如 2026-09-01"),
                Field("end", "结束日期", hint = "可留空"),
                Field("add", "加减天数", hint = "可留空，例如 100 或 -30"),
            )),
        Tool("target", "推算日期", CAT_TIME, "从今天或指定日期前后推算若干天是几号",
            listOf(
                Field("days", "天数", hint = "可填负数，例如 100 或 -30"),
                Field("base", "起始日期", hint = "留空为今天"),
            )),
        Tool("workdays", "工作日计算", CAT_TIME, "统计两个日期之间的工作日与周末天数",
            listOf(
                Field("start", "起始日期", hint = "例如 2027-01-01"),
                Field("end", "结束日期", hint = "例如 2027-02-01"),
            ), aliases = listOf("工作日", "周末")),
        Tool("age", "年龄与生日", CAT_TIME, "算周岁、已过天数与下次生日倒计时",
            listOf(Field("body", "生日", hint = "例如 2006-08-15")), aliases = listOf("生日")),
        Tool("isoweek", "周数与年内天", CAT_TIME, "给出 ISO 周数、年内第几天与季度",
            listOf(Field("body", "日期", hint = "留空为今天")), aliases = listOf("第几周")),
        Tool("countdown", "纪念日倒计时", CAT_TIME, "距离某个日子还有多少天",
            listOf(
                Field("date", "日期", hint = "例如 2027-06-07"),
                Field("label", "名称", hint = "可留空，例如 高考"),
            ), aliases = listOf("倒计时", "纪念日")),
        Tool("tz", "时区换算", CAT_TIME, "按 UTC 偏移把北京时间换到目标时区",
            listOf(
                Field("hour", "北京时间小时", hint = "0 到 23"),
                Field("zone", "目标时区", hint = "例如 +8、-5、+5.5"),
            ), aliases = listOf("时区", "时差")),
        Tool("world", "世界时钟", CAT_TIME, "22 个主要城市当前时间与北京时间的时差", aliases = listOf("世界时间")),
        Tool("lunar", "农历与节气", CAT_TIME, "公历转农历、干支生肖，并给出前后节气",
            listOf(Field("body", "公历日期", hint = "留空为今天，例如 2027-01-01")), aliases = listOf("农历", "节气", "生肖")),
        Tool("zodiac", "星座查询", CAT_TIME, "按生日判定星座，附带娱乐向关键词",
            listOf(Field("body", "生日", hint = "留空为今天，例如 2006-08-15")), aliases = listOf("星座")),
        Tool("cron", "cron 表达式", CAT_TIME, "解析五段式定时表达式，列出接下来几次执行时间",
            listOf(
                Field("body", "表达式", hint = "例如 0 8 * * 1-5"),
                Field("count", "次数", default = "5"),
            ), aliases = listOf("定时", "计划任务")),

        Tool("qrgen", "二维码生成", CAT_IMAGE, "文本转二维码，可保存到相册或分享", page = NbToolPages.QR, aliases = listOf("二维码")),
        Tool("qrscan", "二维码识别", CAT_IMAGE, "从相册选图识别二维码与常见条码", page = NbToolPages.QR_SCAN, aliases = listOf("扫一扫", "识别码")),
        Tool("imgzip", "图片压缩", CAT_IMAGE, "按目标质量与最长边压缩图片，保留原图", page = NbToolPages.IMAGE),
        Tool("watermark", "图片加水印", CAT_IMAGE, "在图片上添加文字水印并导出新文件", page = NbToolPages.WATERMARK, aliases = listOf("水印")),
        Tool("color", "颜色解析与配色", CAT_IMAGE, "HEX、RGB、HSL 互转并生成同色系配色",
            listOf(Field("body", "颜色", hint = "例如 #1E88E5 或 rgb(30,136,229)，留空看示例")), aliases = listOf("颜色", "配色", "rgb")),

        Tool("devinfo", "设备与电池信息", CAT_DEVICE, "系统版本、芯片、内存、存储、屏幕与电池状态", page = NbToolPages.DEVICE, aliases = listOf("设备信息")),
        Tool("sensor", "传感器工具", CAT_DEVICE, "指南针、水平仪、分贝仪与节拍器", page = NbToolPages.SENSOR, aliases = listOf("指南针", "分贝")),
        Tool("timer", "计时工具", CAT_DEVICE, "秒表、倒计时与番茄钟", page = NbToolPages.TIMER, aliases = listOf("秒表", "番茄钟")),
        Tool("storage", "存储占用", CAT_DEVICE, "分区容量、使用率与常用目录体积", aliases = listOf("空间", "内存")),
        Tool("netstatus", "网络状态", CAT_DEVICE, "当前连接类型、本机地址与流量统计", aliases = listOf("wifi", "网络")),

        Tool("netip", "IP 与网络诊断", CAT_NET, "本机公网 IP、归属地，以及域名解析结果", listOf(
            Field("host", "域名", hint = "留空只查公网 IP，填写后附带解析结果"),
        ), net = true, aliases = listOf("ip", "公网")),
        Tool("dns", "DNS 解析", CAT_NET, "查询域名的 IPv4 与 IPv6 记录，或对地址做反查", listOf(
            Field("host", "域名或 IP", hint = "例如 example.com"),
            Field("mode", "方式", FieldType.SELECT, "正向解析", listOf("正向解析", "反查")),
        ), net = true, aliases = listOf("域名")),
        Tool("ping", "连通性测试", CAT_NET, "解析域名并测三次 TCP 连接耗时与成功率", listOf(
            Field("host", "域名或 IP"),
            Field("port", "端口", default = "443"),
        ), net = true, aliases = listOf("ping", "延迟")),
        Tool("http", "HTTP 请求调试", CAT_NET, "发一次 GET 或 HEAD，看状态码、响应头与正文", listOf(
            Field("url", "地址", hint = "例如 https://example.com"),
            Field("method", "方法", FieldType.SELECT, "GET", listOf("GET", "HEAD")),
        ), net = true, aliases = listOf("接口", "状态码")),
        Tool("speed", "网速测试", CAT_NET, "从测速端点边走边算，给出平均与峰值速率", listOf(
            Field("size", "测试体积（MB）", default = "10"),
        ), net = true, aliases = listOf("测速", "带宽")),
        Tool("ipcalc", "子网计算", CAT_NET, "按 CIDR 给出网络地址、广播地址与可用主机数", listOf(
            Field("body", "CIDR", hint = "例如 192.168.1.10/24"),
        ), aliases = listOf("掩码", "局域网")),
        Tool("lan", "局域网互传", CAT_NET, "本机开一个网页传文件服务，同一局域网内互传", page = NbToolPages.LAN, aliases = listOf("传文件", "互传")),

        web("w-kuaidi", "快递查询", "聚合主流快递单号查询，打开后输入单号即可", "https://www.kuaidi100.com/", listOf("快递", "单号")),
        web("w-ip", "IP 归属地", "查出口 IP 与运营商归属，验证网络是否走了代理", "https://myip.ipip.net/", listOf("ip", "归属")),
        web("w-whois", "域名 WHOIS", "查域名注册人、注册商与到期时间", "https://whois.chinaz.com/", listOf("域名", "备案")),
        web("w-fanyi", "在线翻译", "百度翻译，支持长文与多语种互译", "https://fanyi.baidu.com/", listOf("翻译", "英文")),
        web("w-cidian", "在线词典", "有道词典，查释义、例句与发音", "https://dict.youdao.com/", listOf("词典", "单词")),
        web("w-tianqi", "天气预报", "墨迹天气网页版，看未来一周与空气质量", "https://tianqi.moji.com/", listOf("天气", "气温")),
        web("w-huihui", "外汇牌价", "中国银行外汇牌价，看现汇买入与卖出价", "https://www.boc.cn/sourcedb/whpj/", listOf("汇率", "外汇")),
        web("w-gupiao", "股票行情", "雪球行情页，查个股与指数走势", "https://xueqiu.com/", listOf("股票", "基金", "行情")),
        web("w-ditu", "地图查询", "百度地图网页版，查地点、路线与公交", "https://map.baidu.com/", listOf("地图", "导航", "公交")),
        web("w-lunwen", "学术检索", "知网检索入口，查论文与期刊", "https://www.cnki.net/", listOf("论文", "文献")),
        web("w-json", "JSON 在线校验", "粘贴 JSON 在线校验与格式化，适合排查接口返回", "https://www.json.cn/", listOf("json", "校验")),
        web("w-regex", "正则在线测试", "边写边测正则，实时高亮匹配结果", "https://regex101.com/", listOf("正则", "regex")),
        web("w-tupian", "图片在线压缩", "TinyPNG 在线压缩，适合处理需要上传的图片", "https://tinypng.com/", listOf("压缩", "图片")),
        web("w-fapiao", "发票查验", "国家税务总局全国增值税发票查验平台", "https://inv-veri.chinatax.gov.cn/", listOf("发票", "查验")),
        web("w-huoche", "火车票查询", "铁路 12306 官方入口，查车次与余票", "https://www.12306.cn/", listOf("火车", "高铁", "余票")),
        web("w-hangban", "航班动态", "航旅纵横网页版，查航班动态与延误", "https://www.umetrip.com/", listOf("航班", "机票")),

        web("w-music163", "网易云音乐", "在线听歌、看歌单与排行榜，登录后可同步收藏", "https://music.163.com/", listOf("音乐", "听歌", "歌单")),
        web("w-qqmusic", "QQ 音乐", "曲库全，支持歌单、排行榜与在线试听", "https://y.qq.com/", listOf("音乐", "听歌", "qq")),
        web("w-kugou", "酷狗音乐", "在线听歌与 MV，搜索歌手与歌名即播", "https://www.kugou.com/", listOf("音乐", "听歌", "酷狗")),
        web("w-migu", "咪咕音乐", "移动旗下曲库，正版音乐在线听", "https://music.migu.cn/", listOf("音乐", "听歌")),
        web("w-kuwo", "酷我音乐", "在线曲库与排行榜，网页直接听", "https://www.kuwo.cn/", listOf("音乐", "听歌", "曲库")),
        web("w-ximalaya", "喜马拉雅", "听书、播客与电台，免登录可听免费内容", "https://www.ximalaya.com/", listOf("听书", "播客", "电台")),
        web("w-qtfm", "蜻蜓 FM", "广播电台与有声书，按频道收听", "https://www.qtfm.cn/", listOf("电台", "听书")),
        web("w-yangshipin", "央视频", "央视与卫视直播、免费影视与纪录片", "https://www.yangshipin.cn/", listOf("直播", "电视", "纪录片")),
        web("w-cctv", "央视网直播", "CCTV 各频道在线直播入口", "https://tv.cctv.com/", listOf("直播", "电视", "央视")),
        web("w-miguvideo", "咪咕视频", "体育赛事与影视内容，部分免费", "https://www.miguvideo.com/", listOf("视频", "体育", "直播")),
        web("w-acfun", "AcFun", "弹幕视频站，番剧与鬼畜区", "https://www.acfun.cn/", listOf("视频", "番剧", "弹幕")),
        web("w-vqq", "腾讯视频", "免费剧集、综艺与动漫在线看", "https://v.qq.com/", listOf("视频", "看剧", "电视剧")),
        web("w-iqiyi", "爱奇艺", "热门剧集与电影在线看，部分免费", "https://www.iqiyi.com/", listOf("视频", "看剧", "电影")),
        web("w-youku", "优酷", "剧集、电影、纪录片在线看", "https://www.youku.com/", listOf("视频", "看剧", "电影")),
        web("w-mgtv", "芒果 TV", "综艺与剧集为主，多数可免费看", "https://www.mgtv.com/", listOf("视频", "综艺", "看剧")),
        web("w-bili", "哔哩哔哩", "番剧、纪录片与知识区视频，免登录也能看", "https://www.bilibili.com/", listOf("视频", "番剧", "b站")),
        web("w-douyin", "抖音网页版", "网页刷短视频，不装客户端也能看", "https://www.douyin.com/", listOf("视频", "短视频", "抖音")),
        web("w-4399", "4399 小游戏", "免登录网页小游戏合集，直接点开就玩", "https://www.4399.com/", listOf("游戏", "小游戏", "网页游戏")),
        web("w-7k7k", "7k7k 小游戏", "经典网页小游戏站，品类多、免登录", "https://www.7k7k.com/", listOf("游戏", "小游戏")),
        web("w-poki", "Poki 游戏站", "海外免费网页游戏聚合，免安装免登录", "https://poki.com/", listOf("游戏", "小游戏", "海外")),
        web("w-crazygames", "CrazyGames", "上千款免费网页游戏，分类齐全", "https://www.crazygames.com/", listOf("游戏", "小游戏", "海外")),
        web("w-github", "GitHub", "全球开源项目主页，搜项目、看源码与发行版", "https://github.com/", listOf("github", "开源", "代码")),
        web("w-trending", "GitHub 趋势榜", "按语言看当日热门开源项目，找工具与源码", "https://github.com/trending", listOf("github", "趋势", "热门")),
        web("w-gitee", "Gitee 码云", "国内代码托管，找国内开源项目与镜像", "https://gitee.com/", listOf("gitee", "开源", "代码")),
        web("w-zhihu", "知乎", "问答与专栏，查经验与评测", "https://www.zhihu.com/", listOf("问答", "经验")),
        web("w-weibo", "微博", "热搜与实时话题", "https://weibo.com/", listOf("热搜", "话题")),
        web("w-douban", "豆瓣", "电影评分、书评与榜单，挑片先看分", "https://www.douban.com/", listOf("电影", "评分", "书评")),
        web("w-toutiao", "今日头条", "资讯聚合，看新闻与热点", "https://www.toutiao.com/", listOf("新闻", "资讯")),
        web("w-xiachufang", "下厨房", "家常菜谱与做法，按食材搜", "https://www.xiachufang.com/", listOf("菜谱", "做饭")),
        web("w-pan", "网盘网页版", "百度网盘网页入口，取分享链接与文件", "https://pan.baidu.com/", listOf("网盘", "分享")),
        web("w-koutu", "在线抠图", "网页端一键去背景，导出透明底图片", "https://www.huitu.com/", listOf("抠图", "去背景")),

        Tool("game", "蜥蜴小游戏", CAT_FUN, "六个离线小游戏加三十多个免登录网页游戏站（4399、7k7k、Poki、复古街机、DOS 游戏等），站内游戏由内置浏览器打开", page = NbToolPages.GAME, net = true, aliases = listOf("游戏", "小游戏", "2048", "贪吃蛇", "4399", "7k7k", "街机", "复古")),
        Tool("vod", "免费影视", CAT_MEDIA, "内置六个公开采集源，搜片名后选集直连播放，支持自定义源与换源换线路", page = NbToolPages.VOD, net = true, aliases = listOf("影视", "电影", "电视剧", "看剧", "追剧", "TVBox", "免费影视")),
        Tool("music", "在线音乐播放器", CAT_MEDIA, "搜索与榜单直接播放，支持后台播放、通知栏控制与时间轴歌词", page = NbToolPages.MUSIC, net = true, aliases = listOf("音乐", "听歌", "播放器", "榜单", "歌词")),
        Tool("rss", "RSS 阅读", CAT_MEDIA, "内置两百多个公开订阅源，按分类筛选，也能自己添加源", page = NbToolPages.RSS, net = true, aliases = listOf("订阅", "阅读", "资讯", "RSS")),
        Tool("darkroom", "暗房调色", CAT_IMAGE, "选图后套滤镜、调亮度对比饱和度、旋转镜像，导出到相册", page = NbToolPages.DARKROOM, aliases = listOf("修图", "调色", "滤镜", "暗房")),
        Tool("battery", "电池与耗电排行", CAT_DEVICE, "实时电量、温度、电压、健康，并按系统统计列出各应用耗电", page = NbToolPages.BATTERY, aliases = listOf("电池", "耗电", "电量", "温度")),

        Tool("periodic", "元素周期表", CAT_FUN, "118 种元素的中文名、符号、原子量与分类", page = NbToolPages.PERIODIC, aliases = listOf("元素", "化学")),
        Tool("formula", "理科公式速查", CAT_FUN, "代数、几何、三角、物理与化学常用公式", listOf(
            Field("group", "分类", FieldType.SELECT, "代数", NbToolFun.groups()),
        ), aliases = listOf("公式", "物理公式")),
        Tool("constants", "物理常数表", CAT_FUN, "光速、普朗克常数等基本常数与单位", aliases = listOf("常数")),
        Tool("gua", "六爻排盘", CAT_FUN, "手工或铜钱起卦，给出本卦、动爻与六亲", page = NbToolPages.GUA, aliases = listOf("起卦", "周易")),
        Tool("cat", "猫咪品鉴图鉴", CAT_FUN, "常见猫咪品种的体型、性格与养护要点", page = NbToolPages.CAT, aliases = listOf("猫")),
        Tool("roman", "罗马数字", CAT_FUN, "阿拉伯数字与罗马数字互转", listOf(
            Field("mode", "方式", FieldType.SELECT, "数字转罗马", listOf("数字转罗马", "罗马转数字")),
            body,
        )),
        Tool("random", "随机工具", CAT_FUN, "骰子、硬币、随机整数与名单抽取",
            listOf(
                Field("mode", "方式", FieldType.SELECT, "随机整数", listOf("随机整数", "掷骰子", "抛硬币", "名单抽取")),
                Field("a", "参数一", hint = "随机整数填最小值；骰子填面数；硬币填次数；名单填候选项"),
                Field("b", "参数二", hint = "随机整数填最大值；骰子填个数；名单填抽取个数"),
            ), aliases = listOf("骰子", "抽签")),

        Tool("note", "笔记与待办", CAT_EFF, "本地保存的笔记与待办清单，不联网", page = NbToolPages.NOTE, aliases = listOf("待办", "便签")),
    )

    fun byId(id: String): Tool? = tools.firstOrNull { it.id == id }

    fun ofCat(cat: String): List<Tool> = tools.filter { it.cat == cat }

    fun search(key: String): List<Tool> {
        val clean = key.trim().lowercase()
        if (clean.isEmpty()) return tools
        return tools.filter { it.keywords.lowercase().contains(clean) }
    }

    private val prefs by lazy { app.getSharedPreferences("nobody_toolkit", Context.MODE_PRIVATE) }

    fun recent(): List<String> {
        val raw = prefs.getString("recent", "") ?: ""
        return raw.split(",").filter { it.isNotBlank() }
    }

    fun touch(id: String) {
        val list = recent().toMutableList()
        list.remove(id)
        list.add(0, id)
        while (list.size > 8) list.removeAt(list.size - 1)
        prefs.edit().putString("recent", list.joinToString(",")).apply()
    }

    fun favs(): Set<String> {
        val raw = prefs.getString("favs", "") ?: ""
        return raw.split(",").filter { it.isNotBlank() }.toSet()
    }

    fun toggleFav(id: String): Boolean {
        val set = favs().toMutableSet()
        val added = if (set.contains(id)) {
            set.remove(id)
            false
        } else {
            set.add(id)
            true
        }
        prefs.edit().putString("favs", set.joinToString(",")).apply()
        return added
    }

    fun lastValues(id: String): Map<String, String> {
        val raw = prefs.getString("v_" + id, "") ?: ""
        val result = LinkedHashMap<String, String>()
        for (line in raw.split("\n")) {
            if (line.isBlank()) continue
            val index = line.indexOf('=')
            if (index <= 0) continue
            result[line.substring(0, index)] = line.substring(index + 1)
        }
        return result
    }

    fun saveValues(id: String, values: Map<String, String>) {
        val sb = StringBuilder()
        for ((key, value) in values) {
            if (value.contains("\n")) continue
            sb.append(key).append('=').append(value).append('\n')
        }
        prefs.edit().putString("v_" + id, sb.toString()).apply()
    }

    fun run(tool: Tool, values: Map<String, String>, context: Context?): String = NbToolExec.run(tool, values, context)
}

object NbToolPages {
    val DEVICE: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbDeviceInfoActivity")
    val SENSOR: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbSensorActivity")
    val TIMER: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbTimerActivity")
    val QR: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbQrToolActivity")
    val QR_SCAN: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbQrToolActivity")
    val IMAGE: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbImageToolActivity")
    val WATERMARK: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbImageToolActivity")
    val PERIODIC: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbPeriodicActivity")
    val GUA: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbGuaActivity")
    val CAT: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbCatActivity")
    val NOTE: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbNoteActivity")
    val LAN: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbLanActivity")
    val KQ: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbKqActivity")
    val GAME: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbGameActivity")
    val MUSIC: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbMusicActivity")
    val RSS: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbRssActivity")
    val DARKROOM: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbPhotoLabActivity")
    val BATTERY: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbBatteryActivity")
    val VOD: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbVodActivity")
    val WEB: Class<*> get() = Class.forName("io.nekohasekai.sagernet.nobody.browser.NbWebToolActivity")
}
