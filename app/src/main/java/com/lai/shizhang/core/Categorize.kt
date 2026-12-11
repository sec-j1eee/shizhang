package com.lai.shizhang.core

/**
 * 自动分类。
 *
 * 三个优先级：
 * 1. 用户规则（改过一次分类就能沉淀成规则），优先级最高
 * 2. 内置关键词库：按「命中的关键词长度」打分，长的更具体，优先
 * 3. 兜底：支出→其他，收入→收入
 *
 * 每个分类挂一个桶（bucket），决定这笔钱算到哪个池子：
 * - daily 日常池：吃日额度
 * - fun   娱乐池：从攒下的娱乐金里扣
 * - fixed 固定支出：单独统计，不占日额度
 * - ignore 不计入：转账、还款、退款
 * - income 收入
 */

const val BUCKET_DAILY = "daily"
const val BUCKET_FUN = "fun"
const val BUCKET_FIXED = "fixed"
const val BUCKET_IGNORE = "ignore"
const val BUCKET_INCOME = "income"

const val DIR_OUT = "out"
const val DIR_IN = "in"
const val DIR_NEUTRAL = "neutral"

data class CategoryDef(
    val name: String,
    val bucket: String,
    val keywords: List<String>
)

object Categorize {

    /** 顺序即同分时的优先级，越靠前越具体 */
    val TABLE: List<CategoryDef> = listOf(
        CategoryDef("转账还款", BUCKET_IGNORE, listOf(
            "转账", "还款", "信用卡还款", "还花呗", "花呗还款", "借呗", "提现",
            "余额宝", "零钱通", "理财", "基金", "赎回", "充值零钱"
        )),
        CategoryDef("餐饮", BUCKET_DAILY, listOf(
            "美团", "饿了么", "外卖", "肯德基", "麦当劳", "汉堡王", "星巴克", "瑞幸",
            "库迪", "蜜雪", "喜茶", "奈雪", "霸王茶姬", "茶百道", "古茗", "沪上阿姨",
            "咖啡", "奶茶", "餐厅", "饭店", "食堂", "快餐", "烧烤", "火锅", "面馆",
            "米粉", "饺子", "小吃", "早餐", "午餐", "晚餐", "夜宵", "烘焙", "面包",
            "沙县", "兰州拉面", "黄焖鸡", "必胜客", "海底捞", "西贝", "真功夫"
        )),
        CategoryDef("生鲜买菜", BUCKET_DAILY, listOf(
            "盒马", "叮咚买菜", "美团买菜", "朴朴", "永辉", "沃尔玛", "家乐福",
            "大润发", "华润万家", "物美", "钱大妈", "菜市场", "生鲜", "水果",
            "蔬菜", "肉铺", "粮油", "超市"
        )),
        CategoryDef("交通出行", BUCKET_DAILY, listOf(
            "地铁", "轨道交通", "公交", "滴滴", "高德打车", "曹操出行", "T3出行",
            "首汽", "花小猪", "哈啰", "青桔", "美团单车", "共享单车", "停车",
            "加油站", "中国石化", "中国石油", "ETC", "高速", "12306", "火车票",
            "汽车票", "出租车", "打车"
        )),
        CategoryDef("日用百货", BUCKET_DAILY, listOf(
            "便利店", "罗森", "全家", "7-11", "711", "便利蜂", "美宜佳", "名创优品",
            "日用", "纸巾", "洗护", "洗衣", "理发", "五金", "宜家", "无印良品",
            "屈臣氏", "药妆", "宠物"
        )),
        CategoryDef("通讯网络", BUCKET_DAILY, listOf(
            "话费", "流量", "中国移动", "中国联通", "中国电信", "宽带", "手机充值", "广电"
        )),
        CategoryDef("娱乐休闲", BUCKET_FUN, listOf(
            "电影", "影院", "猫眼", "淘票票", "KTV", "游戏", "steam", "网吧",
            "剧本杀", "密室", "演唱会", "音乐节", "话剧", "展览", "门票", "景区",
            "哔哩哔哩", "b站", "爱奇艺", "腾讯视频", "优酷", "网易云", "qq音乐",
            "会员", "订阅", "netflix", "spotify", "桌游", "台球", "保龄球"
        )),
        CategoryDef("购物服饰", BUCKET_FUN, listOf(
            "淘宝", "天猫", "京东", "拼多多", "唯品会", "得物", "抖音电商",
            "优衣库", "zara", "h&m", "服饰", "服装", "鞋", "箱包", "内衣",
            "化妆品", "护肤", "直播", "拼团", "苏宁", "闲鱼"
        )),
        CategoryDef("数码电子", BUCKET_FUN, listOf(
            "apple", "小米", "华为", "oppo", "vivo", "荣耀", "数码", "耳机",
            "键盘", "鼠标", "显示器", "电脑", "手机", "充电", "配件", "相机"
        )),
        CategoryDef("旅行度假", BUCKET_FUN, listOf(
            "携程", "去哪儿", "飞猪", "同程", "马蜂窝", "酒店", "民宿", "机票",
            "旅行", "旅游", "度假", "青旅"
        )),
        CategoryDef("医疗健康", BUCKET_FIXED, listOf(
            "医院", "药房", "药店", "诊所", "体检", "挂号", "牙科", "口腔",
            "眼科", "中医", "医保", "疫苗", "健身", "健身房", "瑜伽"
        )),
        CategoryDef("住房物业", BUCKET_FIXED, listOf(
            "房租", "租金", "物业", "水费", "电费", "燃气", "取暖", "供暖",
            "维修", "装修", "家政", "保洁"
        )),
        CategoryDef("教育学习", BUCKET_FIXED, listOf(
            "学费", "培训", "课程", "书店", "图书", "考试", "网课", "知识付费",
            "得到", "学校", "教育"
        )),
        CategoryDef("人情往来", BUCKET_FIXED, listOf(
            "红包", "礼金", "礼物", "份子", "随礼", "孝敬", "给父母"
        )),
        CategoryDef("保险", BUCKET_FIXED, listOf("保险", "保费", "社保", "公积金")),
        CategoryDef("收入", BUCKET_INCOME, listOf("工资", "薪", "奖金", "报销", "利息", "分红", "收款", "收入"))
    )

    val BUCKET_LABEL = mapOf(
        BUCKET_DAILY to "日常池",
        BUCKET_FUN to "娱乐池",
        BUCKET_FIXED to "固定支出",
        BUCKET_IGNORE to "不计入",
        BUCKET_INCOME to "收入"
    )

    private val bucketMap: Map<String, String> = buildMap {
        TABLE.forEach { put(it.name, it.bucket) }
        put("其他", BUCKET_DAILY)
        put("退款", BUCKET_IGNORE)
    }

    /** 内置分类 + 用户自定义，一起参与打分 */
    fun mergedTable(custom: List<CustomCategory>): List<CategoryDef> =
        TABLE + custom.map { CategoryDef(it.name, it.bucket, it.keywords) }

    fun bucketOf(category: String, custom: List<CustomCategory> = emptyList()): String {
        custom.firstOrNull { it.name == category }?.let { return it.bucket }
        return bucketMap[category] ?: BUCKET_DAILY
    }

    /** 分类展示顺序：内置 → 自定义 → 兜底两个 */
    fun allNames(custom: List<CustomCategory> = emptyList()): List<String> =
        (TABLE.map { it.name } + custom.map { it.name } + listOf("其他", "退款")).distinct()

    /** 兼容旧调用 */
    val NAMES: List<String> get() = allNames()

    private val REFUND_HINTS = listOf("退款", "退货", "已退", "部分退款")
    private val IGNORE_TRADE_TYPES = listOf(
        "转账", "红包", "零钱提现", "信用卡还款", "余额宝", "亲属卡", "群收款"
    )

    private fun textOf(counterparty: String, item: String, note: String, tradeType: String): String =
        listOf(counterparty, item, note, tradeType)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .lowercase()

    private fun bestBuiltin(text: String, table: List<CategoryDef>): String? {
        var best: String? = null
        var bestScore = 0
        for (def in table) {
            for (kw in def.keywords) {
                val key = kw.lowercase()
                if (key.isNotEmpty() && text.contains(key) && key.length > bestScore) {
                    bestScore = key.length
                    best = def.name
                }
            }
        }
        return best
    }

    data class UserRule(val keyword: String, val category: String, val priority: Int)

    data class Result(val category: String, val reason: String)

    fun classify(
        counterparty: String,
        item: String,
        note: String,
        tradeType: String,
        direction: String,
        rules: List<UserRule> = emptyList(),
        custom: List<CustomCategory> = emptyList()
    ): Result {
        val text = textOf(counterparty, item, note, tradeType)

        if (REFUND_HINTS.any { text.contains(it) }) return Result("退款", "refund")
        if (IGNORE_TRADE_TYPES.any { tradeType.contains(it) }) return Result("转账还款", "transfer")

        // 用户规则优先（"记住这个商家"沉淀下来的）
        for (rule in rules.sortedBy { it.priority }) {
            val kw = rule.keyword.trim().lowercase()
            if (kw.isNotEmpty() && text.contains(kw)) return Result(rule.category, "rule:${rule.keyword}")
        }

        if (direction == DIR_NEUTRAL) return Result("转账还款", "neutral")

        val table = mergedTable(custom)
        val cat = bestBuiltin(text, table)
        if (direction == DIR_IN) {
            return if (cat != null && bucketOf(cat, custom) == BUCKET_INCOME) Result(cat, "income")
            else Result("收入", "income")
        }
        return if (cat != null && bucketOf(cat, custom) != BUCKET_INCOME) Result(cat, "builtin")
        else Result("其他", "fallback")
    }
}
