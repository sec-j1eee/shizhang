package com.lai.shizhang.core

import java.time.LocalDate
import kotlin.random.Random

/**
 * 示例数据。
 *
 * 第一次打开 App 时账本是空的，什么都看不到，很容易以为坏了。
 * 这里生成两个多月的模拟流水，让人一眼就能看懂「今日额度 / 娱乐池」怎么运作。
 *
 * 金额刻意调成「日常偶尔超、大多数时候有结余」的节奏——
 * 每天都结余会显得很假，天天超支又看不出攒钱的效果。
 */
object Demo {

    private data class Item(
        val counterparty: String,
        val item: String,
        val min: Double,
        val max: Double,
        val prob: Double,
        val source: String = "wechat"
    )

    private val FOOD = listOf(
        Item("美团", "外卖订单", 18.0, 42.0, 0.55),
        Item("饿了么", "外卖订单", 18.0, 40.0, 0.22),
        Item("沙县小吃", "拌面+蒸饺", 12.0, 22.0, 0.16),
        Item("瑞幸咖啡", "生椰拿铁", 12.0, 19.0, 0.28, "alipay"),
        Item("蜜雪冰城", "柠檬水", 4.0, 12.0, 0.14),
        Item("公司食堂", "午餐", 12.0, 20.0, 0.40),
        Item("星巴克", "馥芮白", 28.0, 38.0, 0.10, "alipay")
    )

    private val TRANSPORT = listOf(
        Item("广州地铁", "地铁乘车", 3.0, 7.0, 0.55, "alipay"),
        Item("滴滴出行", "快车", 15.0, 55.0, 0.13, "alipay"),
        Item("哈啰单车", "骑行", 1.5, 3.0, 0.10, "alipay")
    )

    private val GROCERY = listOf(
        Item("盒马鲜生", "生鲜蔬菜", 45.0, 160.0, 0.09, "alipay"),
        Item("永辉超市", "日用采购", 60.0, 220.0, 0.07, "alipay"),
        Item("钱大妈", "蔬菜", 20.0, 55.0, 0.09, "alipay"),
        Item("7-11便利店", "饮料零食", 8.0, 30.0, 0.18)
    )

    private val FUN = listOf(
        Item("猫眼电影", "电影票", 38.0, 78.0, 0.05, "alipay"),
        Item("Steam", "游戏", 48.0, 268.0, 0.02, "alipay"),
        Item("哔哩哔哩", "大会员", 25.0, 25.0, 0.01, "alipay"),
        Item("网易云音乐", "黑胶VIP", 15.0, 15.0, 0.01, "alipay")
    )

    private val SHOPPING = listOf(
        Item("淘宝", "日用百货订单", 25.0, 180.0, 0.10, "alipay"),
        Item("京东", "数码配件订单", 49.0, 399.0, 0.04, "alipay"),
        Item("拼多多", "水果拼团", 15.0, 60.0, 0.05, "alipay"),
        Item("优衣库", "T恤", 79.0, 299.0, 0.02, "alipay")
    )

    private val PAY_METHODS = listOf("零钱", "招商银行储蓄卡(1234)", "花呗", "余额宝")

    fun build(rng: Random = Random(20261207), monthsBack: Int = 1): List<ParsedTxn> {
        val today = LocalDate.now()
        val out = ArrayList<ParsedTxn>()

        val starts = ArrayList<LocalDate>()
        for (i in monthsBack downTo 0) {
            starts.add(today.withDayOfMonth(1).minusMonths(i.toLong()))
        }

        for (start in starts) {
            val isCurrent = start.year == today.year && start.monthValue == today.monthValue
            val last = if (isCurrent) today else start.withDayOfMonth(start.lengthOfMonth())

            var d = start
            while (!d.isAfter(last)) {
                fun add(
                    cp: String, it: String, amount: Double, source: String,
                    direction: String = DIR_OUT, tradeType: String = "商户消费"
                ) {
                    val hh = 8 + rng.nextInt(14)
                    val mm = rng.nextInt(60)
                    val ts = String.format(
                        "%s %02d:%02d:00", d.toString(), hh, mm
                    )
                    val t = ParsedTxn(
                        ts = ts,
                        date = ts.substring(0, 10),
                        month = ts.substring(0, 7),
                        amount = Math.round(amount * 100.0) / 100.0,
                        direction = direction,
                        counterparty = cp,
                        item = it,
                        tradeType = tradeType,
                        payMethod = PAY_METHODS[rng.nextInt(PAY_METHODS.size)],
                        status = if (direction == DIR_IN) "已到账" else "支付成功",
                        source = source,
                        externalId = "demo${rng.nextInt(100000, 999999)}${d.dayOfYear}",
                        note = "",
                        fingerprint = ""
                    )
                    out.add(t.copy(fingerprint = BillParser.fingerprint(t)))
                }

                for (group in listOf(FOOD, TRANSPORT, GROCERY, FUN, SHOPPING)) {
                    for (item in group) {
                        if (rng.nextDouble() < item.prob) {
                            val amount = item.min + rng.nextDouble() * (item.max - item.min)
                            add(item.counterparty, item.item, amount, item.source)
                        }
                    }
                }

                // 固定支出
                if (d.dayOfMonth == 5) add("房租", "房租", 3200.0, "manual", DIR_OUT, "转账")
                if (d.dayOfMonth == 8) add("中国移动", "话费充值", 59.0, "alipay")
                if (d.dayOfMonth == 12) add("国家电网", "电费", 120.0, "alipay")
                if (d.dayOfMonth == 10) add("某某科技有限公司", "工资", 18500.0, "alipay", DIR_IN, "收入")
                if (d.dayOfMonth == 11) add("余额宝", "转入余额宝", 2000.0, "alipay", DIR_NEUTRAL, "转账")
                if (d.dayOfMonth == 16) add("信用卡还款", "还款", 1800.0, "wechat", DIR_NEUTRAL, "转账")

                d = d.plusDays(1)
            }
        }
        return out
    }
}
