package io.nekohasekai.sagernet.nobody.core

class Element(
    val number: Int,
    val symbol: String,
    val name: String,
    val mass: Double,
    val category: String,
    val period: Int,
    val group: Int,
    val state: String
) {
    val massText: String
        get() = if (mass == mass.toLong().toDouble()) mass.toLong().toString() else mass.toString()
}

object NbElements {

    val all: List<Element> = listOf(
        Element(1, "H", "氢", 1.008, "非金属", 1, 1, "气体"),
        Element(2, "He", "氦", 4.0026, "稀有气体", 1, 18, "气体"),
        Element(3, "Li", "锂", 6.94, "碱金属", 2, 1, "固体"),
        Element(4, "Be", "铍", 9.0122, "碱土金属", 2, 2, "固体"),
        Element(5, "B", "硼", 10.81, "类金属", 2, 7, "固体"),
        Element(6, "C", "碳", 12.011, "非金属", 2, 8, "固体"),
        Element(7, "N", "氮", 14.007, "非金属", 2, 9, "气体"),
        Element(8, "O", "氧", 15.999, "非金属", 2, 10, "气体"),
        Element(9, "F", "氟", 18.998, "卤素", 2, 11, "气体"),
        Element(10, "Ne", "氖", 20.18, "稀有气体", 2, 12, "气体"),
        Element(11, "Na", "钠", 22.99, "碱金属", 3, 1, "固体"),
        Element(12, "Mg", "镁", 24.305, "碱土金属", 3, 2, "固体"),
        Element(13, "Al", "铝", 26.982, "后过渡金属", 3, 7, "固体"),
        Element(14, "Si", "硅", 28.085, "类金属", 3, 8, "固体"),
        Element(15, "P", "磷", 30.974, "非金属", 3, 9, "固体"),
        Element(16, "S", "硫", 32.06, "非金属", 3, 10, "固体"),
        Element(17, "Cl", "氯", 35.45, "卤素", 3, 11, "气体"),
        Element(18, "Ar", "氩", 39.95, "稀有气体", 3, 12, "气体"),
        Element(19, "K", "钾", 39.098, "碱金属", 4, 1, "固体"),
        Element(20, "Ca", "钙", 40.078, "碱土金属", 4, 2, "固体"),
        Element(21, "Sc", "钪", 44.956, "过渡金属", 4, 3, "固体"),
        Element(22, "Ti", "钛", 47.867, "过渡金属", 4, 4, "固体"),
        Element(23, "V", "钒", 50.942, "过渡金属", 4, 5, "固体"),
        Element(24, "Cr", "铬", 51.996, "过渡金属", 4, 6, "固体"),
        Element(25, "Mn", "锰", 54.938, "过渡金属", 4, 7, "固体"),
        Element(26, "Fe", "铁", 55.845, "过渡金属", 4, 8, "固体"),
        Element(27, "Co", "钴", 58.933, "过渡金属", 4, 9, "固体"),
        Element(28, "Ni", "镍", 58.693, "过渡金属", 4, 10, "固体"),
        Element(29, "Cu", "铜", 63.546, "过渡金属", 4, 11, "固体"),
        Element(30, "Zn", "锌", 65.38, "过渡金属", 4, 12, "固体"),
        Element(31, "Ga", "镓", 69.723, "后过渡金属", 4, 13, "固体"),
        Element(32, "Ge", "锗", 72.63, "类金属", 4, 14, "固体"),
        Element(33, "As", "砷", 74.922, "类金属", 4, 15, "固体"),
        Element(34, "Se", "硒", 78.971, "非金属", 4, 16, "固体"),
        Element(35, "Br", "溴", 79.904, "卤素", 4, 17, "液体"),
        Element(36, "Kr", "氪", 83.798, "稀有气体", 4, 18, "气体"),
        Element(37, "Rb", "铷", 85.468, "碱金属", 5, 1, "固体"),
        Element(38, "Sr", "锶", 87.62, "碱土金属", 5, 2, "固体"),
        Element(39, "Y", "钇", 88.906, "过渡金属", 5, 3, "固体"),
        Element(40, "Zr", "锆", 91.224, "过渡金属", 5, 4, "固体"),
        Element(41, "Nb", "铌", 92.906, "过渡金属", 5, 5, "固体"),
        Element(42, "Mo", "钼", 95.95, "过渡金属", 5, 6, "固体"),
        Element(43, "Tc", "锝", 98, "过渡金属", 5, 7, "固体"),
        Element(44, "Ru", "钌", 101.07, "过渡金属", 5, 8, "固体"),
        Element(45, "Rh", "铑", 102.91, "过渡金属", 5, 9, "固体"),
        Element(46, "Pd", "钯", 106.42, "过渡金属", 5, 10, "固体"),
        Element(47, "Ag", "银", 107.87, "过渡金属", 5, 11, "固体"),
        Element(48, "Cd", "镉", 112.41, "过渡金属", 5, 12, "固体"),
        Element(49, "In", "铟", 114.82, "后过渡金属", 5, 13, "固体"),
        Element(50, "Sn", "锡", 118.71, "后过渡金属", 5, 14, "固体"),
        Element(51, "Sb", "锑", 121.76, "类金属", 5, 15, "固体"),
        Element(52, "Te", "碲", 127.6, "类金属", 5, 16, "固体"),
        Element(53, "I", "碘", 126.9, "卤素", 5, 17, "固体"),
        Element(54, "Xe", "氙", 131.29, "稀有气体", 5, 18, "气体"),
        Element(55, "Cs", "铯", 132.91, "碱金属", 6, 1, "固体"),
        Element(56, "Ba", "钡", 137.33, "碱土金属", 6, 2, "固体"),
        Element(57, "La", "镧", 138.91, "镧系", 6, 3, "固体"),
        Element(58, "Ce", "铈", 140.12, "镧系", 6, 3, "固体"),
        Element(59, "Pr", "镨", 140.91, "镧系", 6, 3, "固体"),
        Element(60, "Nd", "钕", 144.24, "镧系", 6, 3, "固体"),
        Element(61, "Pm", "钷", 145, "镧系", 6, 3, "固体"),
        Element(62, "Sm", "钐", 150.36, "镧系", 6, 3, "固体"),
        Element(63, "Eu", "铕", 151.96, "镧系", 6, 3, "固体"),
        Element(64, "Gd", "钆", 157.25, "镧系", 6, 3, "固体"),
        Element(65, "Tb", "铽", 158.93, "镧系", 6, 3, "固体"),
        Element(66, "Dy", "镝", 162.5, "镧系", 6, 3, "固体"),
        Element(67, "Ho", "钬", 164.93, "镧系", 6, 3, "固体"),
        Element(68, "Er", "铒", 167.26, "镧系", 6, 3, "固体"),
        Element(69, "Tm", "铥", 168.93, "镧系", 6, 3, "固体"),
        Element(70, "Yb", "镱", 173.05, "镧系", 6, 3, "固体"),
        Element(71, "Lu", "镥", 174.97, "镧系", 6, 3, "固体"),
        Element(72, "Hf", "铪", 178.49, "过渡金属", 6, 4, "固体"),
        Element(73, "Ta", "钽", 180.95, "过渡金属", 6, 5, "固体"),
        Element(74, "W", "钨", 183.84, "过渡金属", 6, 6, "固体"),
        Element(75, "Re", "铼", 186.21, "过渡金属", 6, 7, "固体"),
        Element(76, "Os", "锇", 190.23, "过渡金属", 6, 8, "固体"),
        Element(77, "Ir", "铱", 192.22, "过渡金属", 6, 9, "固体"),
        Element(78, "Pt", "铂", 195.08, "过渡金属", 6, 10, "固体"),
        Element(79, "Au", "金", 196.97, "过渡金属", 6, 11, "固体"),
        Element(80, "Hg", "汞", 200.59, "过渡金属", 6, 12, "液体"),
        Element(81, "Tl", "铊", 204.38, "后过渡金属", 6, 13, "固体"),
        Element(82, "Pb", "铅", 207.2, "后过渡金属", 6, 14, "固体"),
        Element(83, "Bi", "铋", 208.98, "后过渡金属", 6, 15, "固体"),
        Element(84, "Po", "钋", 209, "后过渡金属", 6, 16, "固体"),
        Element(85, "At", "砹", 210, "类金属", 6, 17, "固体"),
        Element(86, "Rn", "氡", 222, "稀有气体", 6, 18, "气体"),
        Element(87, "Fr", "钫", 223, "碱金属", 7, 1, "固体"),
        Element(88, "Ra", "镭", 226, "碱土金属", 7, 2, "固体"),
        Element(89, "Ac", "锕", 227, "锕系", 7, 3, "固体"),
        Element(90, "Th", "钍", 232.04, "锕系", 7, 3, "固体"),
        Element(91, "Pa", "镤", 231.04, "锕系", 7, 3, "固体"),
        Element(92, "U", "铀", 238.03, "锕系", 7, 3, "固体"),
        Element(93, "Np", "镎", 237, "锕系", 7, 3, "固体"),
        Element(94, "Pu", "钚", 244, "锕系", 7, 3, "固体"),
        Element(95, "Am", "镅", 243, "锕系", 7, 3, "固体"),
        Element(96, "Cm", "锔", 247, "锕系", 7, 3, "固体"),
        Element(97, "Bk", "锫", 247, "锕系", 7, 3, "固体"),
        Element(98, "Cf", "锎", 251, "锕系", 7, 3, "固体"),
        Element(99, "Es", "锿", 252, "锕系", 7, 3, "固体"),
        Element(100, "Fm", "镄", 257, "锕系", 7, 3, "固体"),
        Element(101, "Md", "钔", 258, "锕系", 7, 3, "固体"),
        Element(102, "No", "锘", 259, "锕系", 7, 3, "固体"),
        Element(103, "Lr", "铹", 266, "锕系", 7, 3, "固体"),
        Element(104, "Rf", "钅卢", 267, "超重元素", 7, 4, "固体"),
        Element(105, "Db", "钅杜", 268, "超重元素", 7, 5, "固体"),
        Element(106, "Sg", "钅喜", 269, "超重元素", 7, 6, "固体"),
        Element(107, "Bh", "钅波", 270, "超重元素", 7, 7, "固体"),
        Element(108, "Hs", "钅黑", 269, "超重元素", 7, 8, "固体"),
        Element(109, "Mt", "鿏", 278, "超重元素", 7, 9, "固体"),
        Element(110, "Ds", "鐽", 281, "超重元素", 7, 10, "固体"),
        Element(111, "Rg", "錀", 282, "超重元素", 7, 11, "固体"),
        Element(112, "Cn", "鎶", 285, "超重元素", 7, 12, "固体"),
        Element(113, "Nh", "鉨", 286, "后过渡金属", 7, 13, "固体"),
        Element(114, "Fl", "鈇", 289, "后过渡金属", 7, 14, "固体"),
        Element(115, "Mc", "镆", 290, "后过渡金属", 7, 15, "固体"),
        Element(116, "Lv", "鉝", 293, "后过渡金属", 7, 16, "固体"),
        Element(117, "Ts", "鿬", 294, "卤素", 7, 17, "固体"),
        Element(118, "Og", "鿫", 294, "稀有气体", 7, 18, "固体")

    )

    val categories: List<String> = listOf("全部", "非金属", "稀有气体", "碱金属", "碱土金属", "过渡金属", "后过渡金属", "类金属", "卤素", "镧系", "锕系", "超重元素")

    fun byNumber(number: Int): Element? = all.firstOrNull { it.number == number }

    fun bySymbol(symbol: String): Element? = all.firstOrNull { it.symbol.equals(symbol, true) }

    fun find(keyword: String): List<Element> {
        val text = keyword.trim()
        if (text.isEmpty()) return all
        val lower = text.lowercase()
        return all.filter {
            it.symbol.lowercase().contains(lower) || it.name.contains(text) || it.number.toString() == text
        }
    }

    fun ofCategory(category: String): List<Element> {
        if (category == "全部") return all
        return all.filter { it.category == category }
    }

    fun detail(element: Element): List<String> = listOf(
        "原子序数 " + element.number + " · 符号 " + element.symbol,
        "中文名 " + element.name,
        "相对原子质量 " + element.massText,
        "类别 " + element.category,
        "周期表位置 第 " + element.period + " 周期 · 第 " + element.group + " 族",
        "标准状态 " + element.state,
        "核外电子数 " + element.number + " · 质子数 " + element.number,
        "中子数约 " + Math.round(element.mass).toInt().let { if (it - element.number < 0) 0 else it - element.number }
    )

    fun companion(element: Element): String = when (element.category) {
        "碱金属" -> "活泼金属，遇水剧烈反应生成强碱与氢气，须隔绝空气与水保存"
        "碱土金属" -> "活动性略弱于碱金属，常见化合价为 +2，燃烧呈特征焰色"
        "卤素" -> "强氧化性非金属，随原子序数增大颜色加深、氧化性减弱"
        "稀有气体" -> "外层电子结构稳定，化学性质极不活泼，常用于保护气与照明"
        "非金属" -> "多为共价化合物的重要组成，电负性较高"
        "过渡金属" -> "具有可变成化合价与空的 d 轨道，常见于催化剂与合金"
        "后过渡金属" -> "熔点相对较低，质地较软，多用于低熔点合金与镀层"
        "类金属" -> "导电性介于金属与非金属之间，是半导体材料的核心元素"
        "镧系" -> "稀土元素，4f 轨道逐步填充，化学性质相近且常共生"
        "锕系" -> "多为放射性元素，5f 轨道填充，铀与钚是核燃料关键元素"
        else -> "人工合成的超重元素，半衰期极短，仅在实验室以极少量存在"
    }
}
