package io.nekohasekai.sagernet.nobody.core

object NbToolFun {

    private val groups = mapOf(
        "代数" to listOf(
            "平方差" to "a² - b² = (a + b)(a - b)",
            "完全平方" to "(a ± b)² = a² ± 2ab + b²",
            "立方和差" to "a³ ± b³ = (a ± b)(a² ∓ ab + b²)",
            "一元二次求根" to "x = (-b ± √(b² - 4ac)) / 2a",
            "韦达定理" to "x₁ + x₂ = -b/a，x₁·x₂ = c/a",
            "等差数列求和" to "Sₙ = n(a₁ + aₙ) / 2",
            "等比数列求和" to "Sₙ = a₁(1 - qⁿ) / (1 - q)，q ≠ 1",
            "对数换底" to "logₐb = logᶜb / logᶜa",
            "排列组合" to "C(n,m) = n! / (m!(n-m)!)，A(n,m) = n! / (n-m)!",
            "二项式展开" to "(a + b)ⁿ = Σ C(n,k) aⁿ⁻ᵏ bᵏ",
        ),
        "几何" to listOf(
            "圆面积" to "S = πr²，周长 L = 2πr",
            "扇形面积" to "S = (θ/360)·πr²，弧长 L = (θ/360)·2πr",
            "三角形面积" to "S = ½·底·高 = √(p(p-a)(p-b)(p-c))，海伦公式 p 为半周长",
            "正弦定理" to "a/sinA = b/sinB = c/sinC = 2R",
            "余弦定理" to "c² = a² + b² - 2ab·cosC",
            "勾股定理" to "a² + b² = c²",
            "球体积" to "V = 4/3·πr³，表面积 S = 4πr²",
            "圆柱体积" to "V = πr²h，侧面积 S = 2πrh",
            "圆锥体积" to "V = 1/3·πr²h，侧面积 S = πrl",
            "点到直线距离" to "d = |Ax₀ + By₀ + C| / √(A² + B²)",
            "两点距离" to "d = √((x₂-x₁)² + (y₂-y₁)²)",
            "直线斜率" to "k = (y₂ - y₁) / (x₂ - x₁)",
        ),
        "三角函数" to listOf(
            "基本恒等式" to "sin²θ + cos²θ = 1",
            "正切定义" to "tanθ = sinθ / cosθ",
            "和角公式" to "sin(a±b) = sin a cos b ± cos a sin b",
            "余弦和角" to "cos(a±b) = cos a cos b ∓ sin a sin b",
            "二倍角" to "sin2θ = 2sinθcosθ，cos2θ = 2cos²θ - 1",
            "正弦定理补充" to "面积 S = ½ab·sinC",
        ),
        "物理" to listOf(
            "匀变速速度" to "v = v₀ + at",
            "匀变速位移" to "s = v₀t + ½at²，v² - v₀² = 2as",
            "牛顿第二定律" to "F = ma",
            "动能" to "Eₖ = ½mv²",
            "重力势能" to "Eₚ = mgh",
            "动量" to "p = mv，冲量 I = Ft",
            "圆周运动向心加速度" to "a = v²/r = ω²r",
            "万有引力" to "F = G·m₁m₂/r²",
            "电功率" to "P = UI = I²R = U²/R",
            "欧姆定律" to "I = U/R",
            "电阻串联并联" to "串联 R = R₁ + R₂，并联 1/R = 1/R₁ + 1/R₂",
            "库仑定律" to "F = k·q₁q₂/r²",
            "电磁感应" to "ε = -n·ΔΦ/Δt",
            "波长频率" to "v = λf",
        ),
        "化学" to listOf(
            "物质的量" to "n = m / M",
            "气体状态方程" to "pV = nRT",
            "质量分数" to "w = m溶质 / m溶液 × 100%",
            "物质的量浓度" to "c = n / V",
            "稀释定律" to "c₁V₁ = c₂V₂",
            "pH 定义" to "pH = -lg[H⁺]",
            "反应热" to "ΔH = Σ(生成物键能) - Σ(反应物键能)",
        ),
    )

    private val constants = listOf(
        "真空光速 c" to "299 792 458 m/s（精确值）",
        "普朗克常数 h" to "6.62607015×10⁻³⁴ J·s",
        "元电荷 e" to "1.602176634×10⁻¹⁹ C",
        "阿伏伽德罗常数 Nₐ" to "6.02214076×10²³ /mol",
        "玻尔兹曼常数 k" to "1.380649×10⁻²³ J/K",
        "万有引力常数 G" to "6.67430×10⁻¹¹ N·m²/kg²",
        "理想气体常数 R" to "8.314462618 J/(mol·K)",
        "电子质量 mₑ" to "9.1093837015×10⁻³¹ kg",
        "质子质量 mₚ" to "1.67262192369×10⁻²⁷ kg",
        "中子质量 mₙ" to "1.67492749804×10⁻²⁷ kg",
        "标准重力加速度 g" to "9.80665 m/s²",
        "标准大气压" to "101 325 Pa",
        "水的密度（4℃）" to "1000 kg/m³",
        "斯特藩-玻尔兹曼常数 σ" to "5.670374419×10⁻⁸ W/(m²·K⁴)",
        "真空介电常数 ε₀" to "8.8541878128×10⁻¹² F/m",
        "真空磁导率 μ₀" to "1.25663706212×10⁻⁶ H/m",
    )

    fun formula(group: String): String {
        val items = groups[group] ?: throw IllegalArgumentException("没有这个分类")
        val builder = StringBuilder()
        builder.append(group).append("常用公式（").append(items.size).append(" 条）\n\n")
        for ((name, value) in items) {
            builder.append("· ").append(name).append('\n').append("　").append(value).append("\n\n")
        }
        builder.append("公式用于速查，具体题目请按条件代入")
        return builder.toString().trimEnd()
    }

    fun constants(): String {
        val builder = StringBuilder()
        builder.append("物理与化学基本常数（").append(constants.size).append(" 条，2019 修订 SI 值）\n\n")
        for ((name, value) in constants) {
            builder.append(name).append("\n　").append(value).append("\n\n")
        }
        return builder.toString().trimEnd()
    }

    fun groups(): List<String> = groups.keys.toList()
}
