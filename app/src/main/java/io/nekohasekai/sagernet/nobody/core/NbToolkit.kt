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
    )

    const val CAT_CODEC = "编码与加密"
    const val CAT_TEXT = "文本处理"
    const val CAT_CALC = "计算与换算"
    const val CAT_TIME = "时间与历法"
    const val CAT_DEVICE = "设备与传感"
    const val CAT_IMAGE = "图像与二维码"
    const val CAT_FUN = "学习与趣味"
    const val CAT_EFF = "效率与记录"
    const val CAT_NET = "网络与共享"

    val cats = listOf(
        CAT_CODEC, CAT_TEXT, CAT_CALC, CAT_TIME, CAT_DEVICE, CAT_IMAGE, CAT_FUN, CAT_EFF, CAT_NET,
    )

    private val modeField = { options: List<String>, key: String ->
        Field(key, "方式", FieldType.SELECT, options.first(), options)
    }

    private val body = Field("body", "内容", FieldType.MULTI, hint = "在这里粘贴或输入内容")

    private val currencies = listOf("CNY", "USD", "EUR", "JPY", "GBP", "HKD", "KRW", "AUD", "CAD", "SGD", "THB", "RUB", "INR", "CHF", "MYR")

    val tools: List<Tool> = listOf(
        Tool("b64", "Base64 编解码", CAT_CODEC, "文本与 Base64 互转，自动兼容 URL 安全字符",
            listOf(modeField(listOf("编码", "解码"), "mode"), body)),
        Tool("url", "URL 编解码", CAT_CODEC, "百分号转义互转，适合处理带中文参数的链接",
            listOf(modeField(listOf("编码", "解码"), "mode"), body)),
        Tool("hex", "十六进制互转", CAT_CODEC, "文本按 UTF-8 转成十六进制字节，或反向还原",
            listOf(modeField(listOf("文本转十六进制", "十六进制转文本"), "mode"), body)),
        Tool("uni", "Unicode 转义", CAT_CODEC, "把非 ASCII 字符转成 \\uXXXX，或还原转义文本",
            listOf(modeField(listOf("转义", "还原"), "mode"), body)),
        Tool("b32", "Base32 编解码", CAT_CODEC, "RFC 4648 标准 Base32，常用于验证码与密钥展示",
            listOf(modeField(listOf("编码", "解码"), "mode"), body)),
        Tool("morse", "摩斯电码", CAT_CODEC, "字母数字与点划互转，单词之间用 / 分隔",
            listOf(modeField(listOf("编码", "解码"), "mode"), body)),
        Tool("radix", "进制转换", CAT_CODEC, "任意 2 到 36 进制之间转换，支持大数",
            listOf(
                Field("value", "数值", hint = "例如 255 或 ff"),
                Field("from", "源进制", FieldType.SELECT, "10", (2..36).map { it.toString() }),
                Field("to", "目标进制", FieldType.SELECT, "16", (2..36).map { it.toString() }),
            )),
        Tool("hash", "文本摘要", CAT_CODEC, "计算 MD5、SHA-1、SHA-256、SHA-512 摘要值",
            listOf(
                Field("algo", "算法", FieldType.SELECT, "SHA-256", listOf("MD5", "SHA-1", "SHA-256", "SHA-512")),
                body,
            )),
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
            )),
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
            )),
        Tool("stats", "文本统计", CAT_TEXT, "统计字数、词数、行数、字节与预计阅读时间",
            listOf(body)),
        Tool("style", "命名风格转换", CAT_TEXT, "一次给出全部常见命名风格写法",
            listOf(Field("body", "文本", FieldType.MULTI, hint = "例如 user profile name"))),
        Tool("lines", "行批量处理", CAT_TEXT, "去空行、去重、排序、加前缀后缀等 14 种处理",
            listOf(
                Field("op", "操作", FieldType.SELECT, "去空行", listOf(
                    "去空行", "去重保序", "去重并排序", "升序排序", "降序排序", "反转行序", "加行号",
                    "去首尾空格", "去所有空格", "加前缀", "加后缀", "合并为一行", "按分隔符拆行", "随机打乱",
                )),
                Field("arg", "参数", hint = "加前缀或后缀时填内容，合并或拆行时填分隔符"),
                Field("body", "内容", FieldType.MULTI),
            )),
        Tool("json", "JSON 格式化", CAT_TEXT, "校验并美化或压缩 JSON 文本",
            listOf(
                Field("mode", "方式", FieldType.SELECT, "美化", listOf("美化", "压缩")),
                body,
            )),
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
        Tool("units", "单位换算", CAT_CALC, "长度、重量、面积、体积、速度、数据、时间等 12 类",
            listOf(
                Field("cat", "类别", FieldType.SELECT, "长度", NbToolCalc.unitGroupNames()),
                Field("value", "数值", default = "1"),
                Field("from", "从", hint = "源单位，可先点“单位清单”查看"),
                Field("to", "到", hint = "目标单位"),
            )),
        Tool("expr", "算式计算器", CAT_CALC, "支持括号、幂与常用函数的一行算式求值",
            listOf(Field("body", "算式", hint = "例如 (12+8)*3/4 或 sqrt(2)+sin(30)"))),
        Tool("loan", "贷款还款测算", CAT_CALC, "等额本息与等额本金两种还款方式的月供与总利息",
            listOf(
                Field("amount", "贷款金额（元）", hint = "例如 500000"),
                Field("rate", "年利率（%）", hint = "例如 4.2"),
                Field("months", "期数（月）", hint = "例如 240"),
                Field("mode", "方式", FieldType.SELECT, "等额本息", listOf("等额本息", "等额本金")),
            )),
        Tool("deposit", "存款利息测算", CAT_CALC, "单利与复利到期本息对比",
            listOf(
                Field("amount", "本金（元）"),
                Field("rate", "年利率（%）"),
                Field("years", "年限", hint = "支持小数，例如 1.5"),
                Field("mode", "计息方式", FieldType.SELECT, "单利", listOf("单利", "复利")),
            )),
        Tool("bmi", "身高体重指数", CAT_CALC, "按中国成人标准给出 BMI 判定与理想体重区间",
            listOf(
                Field("height", "身高（厘米）"),
                Field("weight", "体重（千克）"),
            )),
        Tool("rate", "汇率换算", CAT_CALC, "联网获取公开汇率，换算常用货币", listOf(
            Field("amount", "金额", default = "100"),
            Field("from", "从", FieldType.SELECT, "CNY", currencies),
            Field("to", "到", FieldType.SELECT, "USD", currencies),
        ), net = true),
        Tool("ts", "时间戳转换", CAT_TIME, "时间戳与日期互转，同时给出北京时间与 UTC",
            listOf(Field("body", "时间戳或日期", hint = "例如 1767225600 或 2027-01-01 08:00:00"))),
        Tool("datecalc", "日期计算", CAT_TIME, "两个日期相差多少天，或从某天往后推算",
            listOf(
                Field("start", "起始日期", hint = "例如 2026-09-01"),
                Field("end", "结束日期", hint = "可留空"),
                Field("add", "加减天数", hint = "可留空，例如 100 或 -30"),
            )),
        Tool("world", "世界时钟", CAT_TIME, "22 个主要城市当前时间与北京时间的时差"),
        Tool("lunar", "农历与节气", CAT_TIME, "公历转农历、干支生肖，并给出前后节气",
            listOf(Field("body", "公历日期", hint = "留空为今天，例如 2027-01-01"))),
        Tool("zodiac", "星座查询", CAT_TIME, "按生日判定星座，附带娱乐向关键词",
            listOf(Field("body", "生日", hint = "留空为今天，例如 2006-08-15"))),
        Tool("devinfo", "设备与电池信息", CAT_DEVICE, "系统版本、芯片、内存、存储、屏幕与电池状态", page = NbToolPages.DEVICE),
        Tool("sensor", "传感器工具", CAT_DEVICE, "指南针、水平仪、分贝仪与节拍器", page = NbToolPages.SENSOR),
        Tool("timer", "计时工具", CAT_DEVICE, "秒表、倒计时与番茄钟", page = NbToolPages.TIMER),
        Tool("qrgen", "二维码生成", CAT_IMAGE, "文本转二维码，可保存到相册或分享", page = NbToolPages.QR),
        Tool("qrscan", "二维码识别", CAT_IMAGE, "从相册选图识别二维码与常见条码", page = NbToolPages.QR_SCAN),
        Tool("imgzip", "图片压缩", CAT_IMAGE, "按目标质量与最长边压缩图片，保留原图", page = NbToolPages.IMAGE),
        Tool("watermark", "图片加水印", CAT_IMAGE, "在图片上添加文字水印并导出新文件", page = NbToolPages.WATERMARK),
        Tool("color", "颜色解析与配色", CAT_IMAGE, "HEX、RGB、HSL 互转并生成同色系配色",
            listOf(Field("body", "颜色", hint = "例如 #1E88E5 或 rgb(30,136,229)，留空看示例"))),
        Tool("periodic", "元素周期表", CAT_FUN, "118 种元素的中文名、符号、原子量与分类", page = NbToolPages.PERIODIC),
        Tool("gua", "六爻排盘", CAT_FUN, "手工或铜钱起卦，给出本卦、动爻与六亲", page = NbToolPages.GUA),
        Tool("cat", "猫咪品鉴图鉴", CAT_FUN, "常见猫咪品种的体型、性格与养护要点", page = NbToolPages.CAT),
        Tool("random", "随机工具", CAT_FUN, "骰子、硬币、随机整数与名单抽取",
            listOf(
                Field("mode", "方式", FieldType.SELECT, "随机整数", listOf("随机整数", "掷骰子", "抛硬币", "名单抽取")),
                Field("a", "参数一", hint = "随机整数填最小值；骰子填面数；硬币填次数；名单填候选项"),
                Field("b", "参数二", hint = "随机整数填最大值；骰子填个数；名单填抽取个数"),
            )),
        Tool("note", "笔记与待办", CAT_EFF, "本地保存的笔记与待办清单，不联网", page = NbToolPages.NOTE),
        Tool("netip", "IP 与网络诊断", CAT_NET, "本机公网 IP、归属地，以及域名解析结果", listOf(
            Field("host", "域名", hint = "留空只查公网 IP，填写后附带解析结果"),
        ), net = true),
        Tool("lan", "局域网互传", CAT_NET, "本机开一个网页传文件服务，同一局域网内互传", page = NbToolPages.LAN),
    )

    fun byId(id: String): Tool? = tools.firstOrNull { it.id == id }

    fun ofCat(cat: String): List<Tool> = tools.filter { it.cat == cat }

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

    fun run(tool: Tool, values: Map<String, String>, context: Context?): String {
        fun text(key: String): String = values[key] ?: ""
        fun body(): String = values["body"] ?: ""
        return when (tool.id) {
            "b64" -> if (text("mode") == "编码") NbToolCodec.base64Encode(body()) else NbToolCodec.base64Decode(body())
            "url" -> if (text("mode") == "编码") NbToolCodec.urlEncode(body()) else NbToolCodec.urlDecode(body())
            "hex" -> if (text("mode") == "文本转十六进制") NbToolCodec.hexEncode(body()) else NbToolCodec.hexDecode(body())
            "uni" -> if (text("mode") == "转义") NbToolCodec.unicodeEscape(body()) else NbToolCodec.unicodeUnescape(body())
            "b32" -> if (text("mode") == "编码") NbToolCodec.base32Encode(body()) else NbToolCodec.base32Decode(body())
            "morse" -> if (text("mode") == "编码") NbToolCodec.morseEncode(body()) else NbToolCodec.morseDecode(body())
            "radix" -> NbToolCodec.radix(text("value"), text("from").toIntOrNull() ?: 10, text("to").toIntOrNull() ?: 16)
            "hash" -> NbToolCodec.hash(text("algo"), body())
            "hmac" -> NbToolCodec.hmac(text("algo"), text("key"), body())
            "aes" -> if (text("mode") == "加密") NbToolCodec.aesEncrypt(text("pwd"), body()) else NbToolCodec.aesDecrypt(text("pwd"), body())
            "classic" -> when (text("mode")) {
                "凯撒移位" -> {
                    val shift = text("key").trim().toIntOrNull() ?: throw IllegalArgumentException("凯撒移位请填 1 到 25 的整数")
                    NbToolCodec.caesar(body(), shift) + "\n\n反向解密：填入相反位移即可还原"
                }
                "ROT13" -> NbToolCodec.caesar(body(), 13)
                "Atbash" -> NbToolCodec.atbash(body())
                "异或加密" -> NbToolCodec.xorCipher(body(), text("key"))
                else -> NbToolCodec.xorDecode(body(), text("key"))
            }
            "pwd" -> {
                val len = text("len").trim().toIntOrNull() ?: 16
                val charset = text("charset")
                val upper = charset == "全部" || charset == "字母加数字" || charset == "仅字母"
                val lower = charset != "仅数字"
                val digit = charset != "仅字母"
                val symbol = charset == "全部"
                NbToolCodec.password(len, upper, lower, digit, symbol) +
                    "\n\n长度：" + len + " · 字符集：" + charset + " · 随机源：系统 SecureRandom"
            }
            "stats" -> NbToolCodec.textStats(body())
            "style" -> NbToolCodec.caseStyles(body())
            "lines" -> NbToolCodec.lines(body(), text("op"), text("arg"))
            "json" -> NbToolCodec.json(body(), text("mode") == "美化")
            "regex" -> NbToolCodec.regex(body(), text("pattern"), text("replacement"))
            "escape" -> NbToolCodec.escape(body(), text("mode"))
            "units" -> {
                val value = text("value").trim().toDoubleOrNull() ?: throw IllegalArgumentException("数值请填数字")
                NbToolCalc.convertUnit(text("cat"), value, text("from").trim(), text("to").trim())
            }
            "expr" -> NbToolCalc.expression(body())
            "loan" -> NbToolCalc.loan(
                text("amount").trim().toDoubleOrNull() ?: throw IllegalArgumentException("贷款金额请填数字"),
                text("rate").trim().toDoubleOrNull() ?: throw IllegalArgumentException("年利率请填数字"),
                text("months").trim().toIntOrNull() ?: throw IllegalArgumentException("期数请填整数月数"),
                text("mode"),
            )
            "deposit" -> NbToolCalc.deposit(
                text("amount").trim().toDoubleOrNull() ?: throw IllegalArgumentException("本金请填数字"),
                text("rate").trim().toDoubleOrNull() ?: throw IllegalArgumentException("年利率请填数字"),
                text("years").trim().toDoubleOrNull() ?: throw IllegalArgumentException("年限请填数字"),
                text("mode"),
            )
            "bmi" -> NbToolCalc.bmi(
                text("height").trim().toDoubleOrNull() ?: throw IllegalArgumentException("身高请填厘米数"),
                text("weight").trim().toDoubleOrNull() ?: throw IllegalArgumentException("体重请填千克数"),
            )
            "rate" -> NbToolNet.rate(
                text("amount").trim().toDoubleOrNull() ?: throw IllegalArgumentException("金额请填数字"),
                text("from"),
                text("to"),
            )
            "netip" -> NbToolNet.ip(text("host").trim())
            "ts" -> NbToolCalc.timestamp(body())
            "datecalc" -> NbToolCalc.dateDiff(text("start"), text("end"), text("add"))
            "world" -> NbToolCalc.worldClock()
            "lunar" -> NbLunar.solarToLunar(body())
            "zodiac" -> NbToolCalc.zodiac(body())
            "color" -> NbToolCodec.colorInspect(body())
            "random" -> when (text("mode")) {
                "随机整数" -> NbToolCalc.randomInt(text("a"), text("b"))
                "掷骰子" -> NbToolCalc.dice(
                    text("a").trim().toIntOrNull() ?: 6,
                    text("b").trim().toIntOrNull() ?: 1,
                )
                "抛硬币" -> NbToolCalc.coin(text("a").trim().toIntOrNull() ?: 1)
                else -> NbToolCalc.draw(text("a"), text("b"))
            }
            else -> throw IllegalArgumentException("该工具需要在专用页面中打开")
        }
    }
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
}
