package io.nekohasekai.sagernet.nobody.core

class CatBreed(
    val name: String,
    val alias: String,
    val origin: String,
    val weight: String,
    val lifespan: String,
    val coat: String,
    val character: String,
    val care: String,
    val apiId: String = ""
)

object NbCat {

    val all: List<CatBreed> = listOf(
        CatBreed("中华田园猫", "土猫、家猫", "中国", "2.5 – 5.5 千克", "12 – 18 年", "短毛为主，花色极多，狸花、橘、奶牛、三花常见", "适应力强，独立又亲人，捕鼠本能保留得好", "体质结实，注意按时驱虫与疫苗，室内饲养需提供抓板和攀爬空间", "dons"),
        CatBreed("英国短毛猫", "英短", "英国", "4 – 8 千克", "12 – 16 年", "短而密实的绒毛，蓝、银渐层、金渐层最常见", "性格温和稳定，安静，耐得住独处", "易发胖，需控制热量；关注心肌病与多囊肾筛查", "bsh"),
        CatBreed("美国短毛猫", "美短", "美国", "3.5 – 7 千克", "13 – 17 年", "短毛，银虎斑为经典花色", "活泼好奇，运动量大，与儿童相处友好", "需要每天互动玩耍消耗精力，注意肥厚型心肌病筛查", "asho"),
        CatBreed("布偶猫", "仙女猫", "美国", "4.5 – 9 千克", "12 – 15 年", "半长毛，重点色配蓝眼，手感柔软", "极度亲人，被抱起时身体放松，叫声轻柔", "长毛需每天梳理，肠胃偏敏感，换粮要循序渐进", "ragd"),
        CatBreed("暹罗猫", "泰国猫", "泰国", "3 – 5 千克", "12 – 20 年", "短毛重点色，面部与四肢颜色深", "话多，黏人，聪明，可训练叼物", "怕冷，需保暖；关注牙齿与呼吸道问题", "siam"),
        CatBreed("缅因猫", "缅因库恩", "美国", "5 – 11 千克", "10 – 15 年", "长毛，耳毛与蓬松尾巴显著，体型最大的家猫之一", "温和沉稳，被称为温柔的巨人", "生长期长，需高蛋白饮食；关注髋关节与心肌病", "mcoo"),
        CatBreed("波斯猫", "波斯", "伊朗", "3 – 6 千克", "12 – 16 年", "长毛，扁脸，毛量极大", "安静慵懒，喜欢固定环境", "每天梳理防打结，扁脸易流泪需清洁；注意多囊肾", "pers"),
        CatBreed("异国短毛猫", "加菲猫", "美国", "3 – 6 千克", "12 – 15 年", "短毛，扁脸圆眼", "憨厚安静，互动欲不强但很黏主人", "呼吸道较短，避免高温与剧烈运动；每日清洁眼鼻", "esho"),
        CatBreed("苏格兰折耳猫", "折耳", "英国", "2.5 – 5 千克", "11 – 14 年", "短毛或长毛，耳朵向前折", "性格温和安静", "折耳基因伴随软骨发育异常，需定期骨科检查，不建议近亲繁殖", "sfol"),
        CatBreed("俄罗斯蓝猫", "俄蓝", "俄罗斯", "3 – 5 千克", "15 – 20 年", "短毛银蓝色双层被毛，绿眼", "安静羞怯，对陌生人谨慎，对主人专一", "怕环境变化，需固定作息与安静角落", "rblu"),
        CatBreed("孟加拉豹猫", "豹猫", "美国", "4 – 7 千克", "12 – 16 年", "短毛豹纹或大理石纹，毛面有光泽", "精力旺盛，攀爬跳跃能力强，喜欢玩水", "需要大量运动与高处空间，否则易拆家；饮食需高蛋白", "beng"),
        CatBreed("斯芬克斯无毛猫", "无毛猫", "加拿大", "3 – 5.5 千克", "12 – 15 年", "几乎无毛，皮肤有褶皱，体温偏高", "外向黏人，聪明好动", "皮肤需定期清洁，怕冷怕晒，食量比同体型猫更大", "sphx"),
        CatBreed("挪威森林猫", "森林猫", "挪威", "4 – 9 千克", "14 – 18 年", "长毛双层被毛，颈部毛领明显", "独立稳健，擅长攀爬", "毛量大需频繁梳理，关注心脏与髋关节", "norw"),
        CatBreed("曼基康矮脚猫", "矮脚猫", "美国", "2 – 4 千克", "12 – 15 年", "短腿短毛或长毛，体型小巧", "活泼亲人，行动像小跑", "短腿结构易增加脊柱与关节负担，避免高处跳落与肥胖", "munc"),
        CatBreed("阿比西尼亚猫", "阿比", "埃塞俄比亚", "3 – 5 千克", "12 – 15 年", "短毛，被毛有渐层色带，看起来像小野猫", "极度活跃好奇，喜欢参与一切事务", "需要陪伴与互动玩具，独处过久易焦虑", "abys"),
        CatBreed("加菲混血橘猫", "橘猫", "各地", "4 – 8 千克", "12 – 16 年", "橘色虎斑，公猫比例高", "贪吃亲人，性格随和", "易超重，需定量喂食；橘色基因与性别相关，公橘更常见", "dons")
    )

    fun find(keyword: String): List<CatBreed> {
        val text = keyword.trim()
        if (text.isEmpty()) return all
        return all.filter { it.name.contains(text) || it.alias.contains(text) || it.origin.contains(text) || it.character.contains(text) }
    }

    fun detail(breed: CatBreed): List<String> = listOf(
        "别名 " + breed.alias,
        "原产地 " + breed.origin,
        "体重 " + breed.weight,
        "寿命 " + breed.lifespan,
        "被毛 " + breed.coat,
        "性格 " + breed.character,
        "饲养要点 " + breed.care
    )

    fun imageApi(breed: CatBreed, limit: Int = 6): String {
        if (breed.apiId.isBlank()) return "https://api.thecatapi.com/v1/images/search?limit=" + limit
        return "https://api.thecatapi.com/v1/images/search?limit=" + limit + "&breed_ids=" + breed.apiId
    }

    class ImageSource(val name: String, val url: String)

    fun imageSources(breed: CatBreed): List<ImageSource> {
        val list = ArrayList<ImageSource>()
        if (breed.apiId.isNotBlank()) {
            list.add(ImageSource("品种图库", "https://api.thecatapi.com/v1/images/search?limit=6&breed_ids=" + breed.apiId))
        }
        list.add(ImageSource("随机图库", "https://api.thecatapi.com/v1/images/search?limit=6"))
        list.add(ImageSource("备用图库", "https://cataas.com/cat?json=true"))
        return list
    }

    fun pickImage(json: String): String {
        val text = json.trim()
        if (text.startsWith("{")) {
            val single = runCatching { org.json.JSONObject(text) }.getOrNull() ?: return ""
            val url = single.optString("url")
            if (url.isBlank()) return ""
            return if (url.startsWith("http")) url else "https://cataas.com" + url
        }
        val array = runCatching { org.json.JSONArray(text) }.getOrNull() ?: return ""
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val url = item.optString("url")
            if (url.isNotBlank()) return if (url.startsWith("http")) url else "https://cataas.com" + url
        }
        return ""
    }

    fun humanAge(catYears: Double): String {
        if (catYears <= 0) return "请输入大于 0 的年龄"
        val human = when {
            catYears <= 1.0 -> catYears * 15
            catYears <= 2.0 -> 15 + (catYears - 1) * 9
            else -> 24 + (catYears - 2) * 4
        }
        val stage = when {
            catYears < 0.5 -> "幼猫期，需要幼猫粮与高频少量喂食"
            catYears < 1.0 -> "生长期，疫苗与驱虫要按程序完成"
            catYears < 7.0 -> "成年期，注意体重与牙齿"
            catYears < 11.0 -> "中年期，建议每年体检一次"
            else -> "老年期，建议每半年体检并关注肾功能"
        }
        return "约相当于人类 " + String.format(java.util.Locale.US, "%.1f", human) + " 岁\n" + stage
    }

    fun food(weightKg: Double, kitten: Boolean, neutered: Boolean): String {
        if (weightKg <= 0) return "请输入大于 0 的体重"
        val factor = if (kitten) 2.5 else 1.2
        val rest = 70 * Math.pow(weightKg, 0.75)
        val energy = rest * factor * (if (neutered) 0.9 else 1.0)
        val grams = energy / 4.0
        return "每日建议热量约 " + String.format(java.util.Locale.US, "%.0f", energy) + " 千卡\n干粮约 " +
            String.format(java.util.Locale.US, "%.0f", grams) + " 克，分 " + (if (kitten) 4 else 2) +
            " 餐喂食\n" + (if (neutered) "已绝育代谢下降，热量按 90% 折算" else "未绝育按标准代谢计算")
    }
}
