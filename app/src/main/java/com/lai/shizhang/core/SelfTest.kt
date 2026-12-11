package com.lai.shizhang.core

import android.util.Log
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 设备端自测。
 *
 * 为什么要有这个东西：构建环境里没有 JVM 单元测试依赖（junit 不在离线缓存里），
 * 而 xlsx 解析依赖 android.util.Xml——这个只有真机/模拟器上有。
 * 所以把关键断言做成一段自测，用 adb 触发，结果写进 logcat。
 *
 * 只在 debug 包通过 `--ez selfTest true` 触发，正式版不会执行。
 */
object SelfTest {

    private const val TAG = "SHIZHANG_TEST"
    private var pass = 0
    private var fail = 0

    private fun check(name: String, cond: Boolean, detail: String = "") {
        if (cond) {
            pass++
            Log.i(TAG, "ok   $name")
        } else {
            fail++
            Log.e(TAG, "FAIL $name  $detail")
        }
    }

    private fun near(a: Double, b: Double, tol: Double = 0.02) = kotlin.math.abs(a - b) <= tol

    fun run() {
        pass = 0
        fail = 0
        Log.i(TAG, "======== 开始自测 ========")

        testBudget()
        testNoData()
        testCategorize()
        testCustomCategories()
        testCsvParser()
        testXlsxParser()
        testAiProviders()
        testUpdateCompare()
        testMultimodalPayload()

        Log.i(TAG, "======== 通过 $pass · 失败 $fail ========")
    }

    // ------------------------------------------------------------ 服务商预设

    private fun testAiProviders() {
        val ds = AiProviders.byId("deepseek")
        check("deepseek 预设存在", ds != null && ds.baseUrl.contains("api.deepseek.com"))

        val agnes = AiProviders.byId("agnes")
        check("agnes 预设存在", agnes != null && agnes.baseUrl.contains("agnes-ai.com"))

        val go = AiProviders.byId("opencode")
        check("opencode 预设存在",
            go != null && go.baseUrl == "https://opencode.ai/inference/go/openai/v1",
            "实际 ${go?.baseUrl}")

        // 看图能力是「拍账单」能不能用的前提，标错了用户会很困惑
        check("agnes-3.0-flash 支持图片",
            AiProviders.modelOf("agnes", "agnes-3.0-flash")?.vision == true)
        check("deepseek-v4.1-flash 支持图片",
            AiProviders.modelOf("opencode", "deepseek-v4.1-flash")?.vision == true)
        check("deepseek-v4-pro 不支持图片",
            AiProviders.modelOf("opencode", "deepseek-v4-pro")?.vision == false)
        check("官方 deepseek-flash 支持图片",
            AiProviders.modelOf("deepseek", "deepseek-flash")?.vision == true)

        // 老名字已停用，不该再出现在预设里
        check("预设里没有已停用的 deepseek-chat",
            AiProviders.byId("deepseek")?.models?.none { it.id == "deepseek-chat" } == true)
        check("预设里没有已停用的 deepseek-reasoner",
            AiProviders.byId("deepseek")?.models?.none { it.id == "deepseek-reasoner" } == true)

        // 老数据只有 baseUrl 时能反查出服务商
        check("按 baseUrl 反查服务商",
            AiProviders.byBaseUrl("https://apihub.agnes-ai.com/v1/")?.id == "agnes")
        // 少了 /v1 也要能认出来（真实场景里存进去的就是这种）
        check("缺 /v1 也能认出来",
            AiProviders.byBaseUrl("https://apihub.agnes-ai.com")?.id == "agnes")
        check("大小写和尾斜杠不影响",
            AiProviders.byBaseUrl("https://API.DeepSeek.com/")?.id == "deepseek")
        check("未知 baseUrl 返回 null",
            AiProviders.byBaseUrl("https://example.com/v1") == null)
    }

    // ------------------------------------------------------------ 多模态

    // ------------------------------------------------------------ AI 探针

    /**
     * 用真实接口跑一小段对话，验证「模型只说话不给记录」有没有修好。
     *
     * 模拟的是最容易退化的场景：连续几轮简单记账。每轮都把模型的**原始输出**
     * 回放进历史（跟 App 里一致），否则测出来的不是真实现状。
     */
    fun runAiProbe(
        baseUrl: String,
        apiKey: String,
        model: String,
        reasoning: String,
        thinking: Boolean,
        structured: Boolean
    ) {
        Log.i(TAG, "======== AI 探针开始 model=$model structured=$structured ========")
        val history = ArrayList<AiClient.Msg>()
        val turns = listOf("午饭10", "桶装水 3.5", "打车 18", "买了个耳机 899")
        var withRecords = 0

        for (t in turns) {
            history.add(AiClient.Msg("user", t))
            try {
                val r = AiClient.chat(
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    model = model,
                    history = history,
                    contextSummary = "今天测试，预算 3800，日额度 126.67，本月已花 0",
                    reasoning = reasoning,
                    thinkingSupported = thinking,
                    structuredOutput = structured
                )
                val n = r.records.size
                if (n > 0) withRecords++
                Log.i(TAG, "轮次[$t] records=$n text=${r.text.take(40)}")
                r.records.forEach { rec ->
                    Log.i(TAG, "    -> ${rec.category} ${rec.counterparty.ifBlank { rec.item }} ${rec.amount}")
                }
                // 关键：回放原文，跟 App 的行为保持一致
                history.add(AiClient.Msg("assistant", r.raw))
            } catch (e: Exception) {
                Log.e(TAG, "轮次[$t] 失败：${e.message}")
            }
        }
        Log.i(TAG, "======== AI 探针结束：$withRecords/${turns.size} 轮产出了记录 ========")
    }

    // ------------------------------------------------------------ 版本比较

    private fun testUpdateCompare() {
        check("0.6.0 比 0.5.0 新", UpdateChecker.isNewer("0.6.0", "0.5.0"))
        check("v 前缀被忽略", UpdateChecker.isNewer("v0.5.1", "0.5.0"))
        check("同版本不算更新", !UpdateChecker.isNewer("0.6.0", "0.6.0"))
        check("旧版本不算更新", !UpdateChecker.isNewer("0.5.0", "0.6.0"))
        // 字符串比较会把 "0.10.0" 判成小于 "0.9.0"，必须按数字段比
        check("0.10.0 比 0.9.0 新", UpdateChecker.isNewer("0.10.0", "0.9.0"))
        check("1.0 补零后比 0.9.9 新", UpdateChecker.isNewer("1.0", "0.9.9"))
        check("带后缀也能比", UpdateChecker.isNewer("0.6.0-debug", "0.5.9"))
    }

    private fun testMultimodalPayload() {
        val fakeImage = ByteArray(200) { 0x41 }

        val withImage = AiClient.buildMessages(
            listOf(AiClient.Msg("user", "这是昨天的晚饭", listOf(fakeImage))),
            "测试上下文"
        )
        val last = withImage.optJSONObject(withImage.length() - 1)
        val content = last?.optJSONArray("content")
        check("带图消息的 content 是数组", content != null, "实际 ${last?.opt("content")}")

        var hasText = false
        var hasImageUrl = false
        var dataUrlOk = false
        if (content != null) {
            for (i in 0 until content.length()) {
                val part = content.optJSONObject(i) ?: continue
                when (part.optString("type")) {
                    "text" -> if (part.optString("text").contains("晚饭")) hasText = true
                    "image_url" -> {
                        hasImageUrl = true
                        val url = part.optJSONObject("image_url")?.optString("url") ?: ""
                        dataUrlOk = url.startsWith("data:image/jpeg;base64,") && url.length > 40
                    }
                }
            }
        }
        check("多模态含文本段", hasText)
        check("多模态含 image_url 段", hasImageUrl)
        check("图片是 base64 data URL", dataUrlOk)

        // 多图：一张消息里要出现多个 image_url 段，不能只发第一张
        val two = AiClient.buildMessages(
            listOf(AiClient.Msg("user", "两张账单", listOf(fakeImage, fakeImage))),
            "ctx"
        )
        val twoContent = two.optJSONObject(two.length() - 1)?.optJSONArray("content")
        var imageCount = 0
        if (twoContent != null) {
            for (i in 0 until twoContent.length()) {
                if (twoContent.optJSONObject(i)?.optString("type") == "image_url") imageCount++
            }
        }
        check("多图消息里有 2 个 image_url", imageCount == 2, "实际 $imageCount")

        // 没图时必须还是普通字符串，不能被误包成数组
        val noImage = AiClient.buildMessages(listOf(AiClient.Msg("user", "午饭 35")), "ctx")
        val plain = noImage.optJSONObject(noImage.length() - 1)
        check("无图消息 content 仍是字符串",
            plain?.opt("content") is String, "实际 ${plain?.opt("content")?.javaClass?.simpleName}")

        // system 只能有一条：两条的话有些兼容实现会忽略第二条
        var systemCount = 0
        for (i in 0 until withImage.length()) {
            if (withImage.optJSONObject(i)?.optString("role") == "system") systemCount++
        }
        check("system 消息只有一条", systemCount == 1, "实际 $systemCount")
    }

    // ------------------------------------------------------------ 预算

    private fun testBudget() {
        val cfg = BudgetConfig(monthlyBudget = 3000.0, funCap = 0.0)
        val spend = mapOf("2026-11-01" to 40.0, "2026-11-02" to 100.0)
        val led = Budget.compute(
            listOf("2026-11"), cfg, spend, emptyMap(), emptyMap(), "2026-11-30",
            dataStart = "2026-11-01"
        )["2026-11"]!!

        check("11 月 30 天，日额度 100", near(led.base, 100.0), "实际 ${led.base}")
        val d1 = led.days[0]
        check("11-01 花 40 结余 60", near(d1.surplus, 60.0), "实际 ${d1.surplus}")
        check("11-01 转娱乐池 60", near(d1.toFun, 60.0), "实际 ${d1.toFun}")
        check("11-03 后娱乐池 160", near(led.days[2].funBalance, 160.0), "实际 ${led.days[2].funBalance}")

        // 超支结转
        val cfg2 = BudgetConfig(monthlyBudget = 3000.0)
        val spend2 = mapOf("2026-11-01" to 160.0)
        val led2 = Budget.compute(
            listOf("2026-11"), cfg2, spend2, emptyMap(), emptyMap(), "2026-11-30",
            dataStart = "2026-11-01"
        )["2026-11"]!!
        check("超支不产生娱乐金", near(led2.days[0].toFun, 0.0))
        check("超支 60 结转次日", near(led2.days[0].carryOut, -60.0), "实际 ${led2.days[0].carryOut}")
        check("次日额度变 40", near(led2.days[1].quota, 40.0), "实际 ${led2.days[1].quota}")
        check("次日结余 40 进池", near(led2.days[1].funBalance, 40.0), "实际 ${led2.days[1].funBalance}")

        // 月预算按时长天数切分
        val cfg3 = BudgetConfig(monthlyBudget = 3000.0)
        val feb = Budget.compute(
            listOf("2026-02"), cfg3, emptyMap(), emptyMap(), emptyMap(), "2026-02-28",
            dataStart = "2026-02-01"
        )["2026-02"]!!
        check("2 月 28 天日额度 107.14", near(feb.base, 107.14, 0.01), "实际 ${feb.base}")
    }

    private fun testNoData() {
        // 没有任何交易时，不能凭空攒出娱乐金
        val cfg = BudgetConfig(monthlyBudget = 3000.0)
        val led = Budget.compute(
            listOf("2026-11"), cfg, emptyMap(), emptyMap(), emptyMap(), "2026-11-30",
            dataStart = "9999-12-31"
        )["2026-11"]!!
        check("无数据时娱乐池为 0", near(led.funEnd, 0.0), "实际 ${led.funEnd}")

        // 月中才开始记账：前半段不能算省钱
        val spend = mapOf("2026-11-16" to 50.0)
        val led2 = Budget.compute(
            listOf("2026-11"), cfg, spend, emptyMap(), emptyMap(), "2026-11-30",
            dataStart = "2026-11-16"
        )["2026-11"]!!
        check("月中开始记账，11-15 不攒钱", near(led2.days[14].funBalance, 0.0),
            "实际 ${led2.days[14].funBalance}")
        check("11-16 才开始攒", near(led2.days[15].funBalance, 50.0),
            "实际 ${led2.days[15].funBalance}")
    }

    // ------------------------------------------------------------ 分类

    private fun testCategorize() {
        val cases = listOf(
            Triple("美团", "外卖订单", "餐饮"),
            Triple("滴滴出行", "快车", "交通出行"),
            Triple("盒马鲜生", "蔬菜", "生鲜买菜"),
            Triple("猫眼电影", "电影票", "娱乐休闲"),
            Triple("淘宝", "订单", "购物服饰"),
            Triple("房租", "房租", "住房物业"),
            Triple("余额宝", "转入", "转账还款")
        )
        cases.forEach { (cp, item, expect) ->
            val r = Categorize.classify(cp, item, "", "商户消费", DIR_OUT)
            check("分类 $cp → $expect", r.category == expect, "实际 ${r.category}")
        }
        check("娱乐进 fun 桶", Categorize.bucketOf("娱乐休闲") == BUCKET_FUN)
        check("房租进 fixed 桶", Categorize.bucketOf("住房物业") == BUCKET_FIXED)

        val rule = Categorize.classify(
            "美团", "外卖", "", "商户消费", DIR_OUT,
            listOf(Categorize.UserRule("美团", "娱乐休闲", 1))
        )
        check("用户规则覆盖内置", rule.category == "娱乐休闲", "实际 ${rule.category}")
    }

    // ------------------------------------------------------------ CSV

    private val WECHAT_CSV = """
        微信支付账单明细,,,,,,,,,,
        微信昵称：[张三],,,,,,,,,,
        起始时间：[2026-11-01 00:00:00] 终止时间：[2026-11-30 23:59:59],,,,,,,,,,
        ,,,,,,,,,,
        交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
        2026-11-01 08:15:32,商户消费,瑞幸咖啡,生椰拿铁,支出,¥16.90,零钱,支付成功,4200001234202611010001,1000123456,"/"
        2026-11-01 12:30:05,商户消费,美团,外卖订单,支出,¥32.50,零钱,支付成功,4200001234202611010002,1000123457,"/"
        2026-11-02 21:10:00,转账,张三,转账,不计收支,¥500.00,零钱,已转账,4200001234202611020003,1000123458,"/"
        2026-11-05 19:45:12,商户消费,盒马鲜生,生鲜蔬菜,支出,"¥1,258.00",招商银行储蓄卡(1234),支付成功,4200001234202611050005,1000123460,"/"
    """.trimIndent()

    // ------------------------------------------------------------ 自定义分类

    private fun testCustomCategories() {
        val pet = CustomCategory("宠物", BUCKET_FUN, listOf("猫粮", "宠物医院"))
        val custom = listOf(pet)

        check("自定义分类出现在可选列表里", Categorize.allNames(custom).contains("宠物"))
        check("自定义分类的桶生效", Categorize.bucketOf("宠物", custom) == BUCKET_FUN)
        check("没传自定义时不会冒出「宠物」", !Categorize.allNames().contains("宠物"))

        // 关键词参与自动归类
        val r = Categorize.classify("宠物医院", "打疫苗", "", "商户消费", DIR_OUT, emptyList(), custom)
        check("自定义关键词能命中", r.category == "宠物", "实际 ${r.category}")

        // 自定义分类不能抢过内置更长关键词
        val r2 = Categorize.classify("盒马鲜生", "猫粮", "", "商户消费", DIR_OUT, emptyList(), custom)
        check("内置长词仍优先（盒马→生鲜买菜）", r2.category == "生鲜买菜", "实际 ${r2.category}")

        // 关键词分隔符解析
        val kws = CustomCategory.parseKeywords("猫粮, 狗粮，宠物医院 磨牙棒")
        check("关键词能按中英文逗号/空格拆开", kws.size == 4, "实际 $kws")
        check("关键词去重", CustomCategory.parseKeywords("猫粮,猫粮").size == 1)

        // 自定义桶影响预算归属：娱乐池的分类要能正确映射
        check("自定义娱乐分类进 fun 桶",
            Categorize.bucketOf("宠物", custom) == BUCKET_FUN)
    }

    private fun testCsvParser() {
        // 故意用 GBK 编码，模拟真实账单
        val gbk = WECHAT_CSV.toByteArray(charset("GBK"))
        val res = BillParser.parse(gbk, "微信支付账单(20261101-20261130).csv")
        check("GBK 账单识别 4 笔", res.rows.size == 4, "实际 ${res.rows.size}")
        check("来源判定 wechat", res.source == "wechat", "实际 ${res.source}")
        if (res.rows.isNotEmpty()) {
            check("¥ 金额解析", near(res.rows[0].amount, 16.90), "实际 ${res.rows[0].amount}")
            check("时间精确", res.rows[0].ts == "2026-11-01 08:15:32", "实际 ${res.rows[0].ts}")
        }
        if (res.rows.size >= 4) {
            check("千分位解析", near(res.rows[3].amount, 1258.0), "实际 ${res.rows[3].amount}")
        }

        // 重复解析指纹必须一致（去重前提）
        val again = BillParser.parse(gbk, "另一份不同的文件名.csv")
        check(
            "同一笔指纹稳定",
            res.rows.isNotEmpty() && again.rows.isNotEmpty() &&
                res.rows[0].fingerprint == again.rows[0].fingerprint
        )
    }

    // ------------------------------------------------------------ XLSX

    private fun testXlsxParser() {
        val bytes = buildWeChatXlsx()
        check("xlsx 生成成功", bytes.size > 500 && bytes[0] == 'P'.code.toByte())

        // 先验证读取器（依赖 android.util.Xml，只能在设备上验证）
        val grid = runCatching { XlsxReader.read(bytes) }.getOrNull()
        check("xlsx 读取器可用", grid != null)
        if (grid == null) return

        // 空行在 xlsx 里不产生 <row>，读出来会被跳过，所以不能用绝对行号断言。
        // 真正的约束是「表头能被找到」和「表头之后的数据正确」——这也正是解析器依赖的。
        val headerIdx = grid.indexOfFirst { it.firstOrNull() == "交易时间" }
        check("表头能被定位", headerIdx >= 0, "实际 ${headerIdx}")

        val first = grid.getOrNull(headerIdx + 1)
        check(
            "日期序列号还原（含时分秒）",
            first?.getOrNull(0) == "2026-11-01 08:15:32",
            "实际 ${first?.getOrNull(0)}"
        )
        check("金额是数字", first?.getOrNull(5)?.startsWith("16.9") == true,
            "实际 ${first?.getOrNull(5)}")
        check("表头字段正确", grid.getOrNull(headerIdx)?.getOrNull(5) == "金额(元)",
            "实际 ${grid.getOrNull(headerIdx)?.getOrNull(5)}")

        val res = BillParser.parse(bytes, "微信支付账单.xlsx")
        check("xlsx 解析 3 笔", res.rows.size == 3, "实际 ${res.rows.size} ${res.warnings}")
        if (res.rows.isNotEmpty()) {
            check("xlsx 金额正确", near(res.rows[0].amount, 16.90), "实际 ${res.rows[0].amount}")
            check("xlsx 分类正确", Categorize.classify(
                res.rows[0].counterparty, res.rows[0].item, "", res.rows[0].tradeType,
                res.rows[0].direction
            ).category == "餐饮")
        }
    }

    /** 手搓一个最小 xlsx，结构跟微信「用于个人对账」导出的那种一致 */
    private fun buildWeChatXlsx(): ByteArray {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        val shared = listOf(
            "微信支付账单明细", "微信昵称：[张三]", "导出类型：[全部]",
            "交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)",
            "支付方式", "当前状态", "交易单号", "商户单号", "备注",
            "商户消费", "瑞幸咖啡", "生椰拿铁", "支出", "零钱", "支付成功",
            "美团", "外卖订单", "盒马鲜生", "生鲜蔬菜", "招商银行储蓄卡(1234)",
            "4200001234202611010001", "1000123456", "4200001234202611010002",
            "1000123457", "4200001234202611050005", "1000123460", "/"
        )
        fun s(text: String): Int = shared.indexOf(text).let { if (it < 0) shared.size - 1 else it }

        // 2026-11-01 08:15:32 的 Excel 序列号
        fun serial(y: Int, mo: Int, d: Int, h: Int, mi: Int, se: Int): Double {
            val base = LocalDate.of(1899, 12, 30)
            val days = java.time.temporal.ChronoUnit.DAYS.between(base, LocalDate.of(y, mo, d))
            return days + (h * 3600 + mi * 60 + se) / 86400.0
        }

        fun cellS(ref: String, text: String) = """<c r="$ref" t="s"><v>${s(text)}</v></c>"""
        fun cellD(ref: String, v: Double) = """<c r="$ref" s="1"><v>$v</v></c>"""

        val rowsXml = StringBuilder()
        rowsXml.append("""<row r="1">${cellS("A1", "微信支付账单明细")}</row>""")
        rowsXml.append("""<row r="2">${cellS("A2", "微信昵称：[张三]")}</row>""")
        rowsXml.append("""<row r="3">${cellS("A3", "导出类型：[全部]")}</row>""")
        rowsXml.append("""<row r="5">${cellS("A5", "交易时间")}${cellS("B5", "交易类型")}${cellS("C5", "交易对方")}${cellS("D5", "商品")}${cellS("E5", "收/支")}${cellS("F5", "金额(元)")}${cellS("G5", "支付方式")}${cellS("H5", "当前状态")}${cellS("I5", "交易单号")}${cellS("J5", "商户单号")}</row>""")

        fun txnRow(
            r: Int, y: Int, mo: Int, d: Int, h: Int, mi: Int, se: Int,
            cp: String, item: String, dir: String, amount: Double,
            pay: String, status: String, txId: String, mid: String
        ) {
            rowsXml.append(
                "<row r=\"$r\">" +
                    cellD("A$r", serial(y, mo, d, h, mi, se)) +
                    cellS("B$r", "商户消费") +
                    cellS("C$r", cp) +
                    cellS("D$r", item) +
                    cellS("E$r", dir) +
                    """<c r="F$r" s="2"><v>$amount</v></c>""" +
                    cellS("G$r", pay) +
                    cellS("H$r", status) +
                    cellS("I$r", txId) +
                    cellS("J$r", mid) +
                    "</row>"
            )
        }

        txnRow(6, 2026, 11, 1, 8, 15, 32, "瑞幸咖啡", "生椰拿铁", "支出", 16.90,
            "零钱", "支付成功", "4200001234202611010001", "1000123456")
        txnRow(7, 2026, 11, 1, 12, 30, 5, "美团", "外卖订单", "支出", 32.50,
            "零钱", "支付成功", "4200001234202611010002", "1000123457")
        txnRow(8, 2026, 11, 5, 19, 45, 12, "盒马鲜生", "生鲜蔬菜", "支出", 1258.00,
            "招商银行储蓄卡(1234)", "支付成功", "4200001234202611050005", "1000123460")

        val sheet = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |<sheetData>$rowsXml</sheetData></worksheet>""".trimMargin()

        val sst = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${shared.size}" uniqueCount="${shared.size}">
            |${shared.joinToString("") { "<si><t>${esc(it)}</t></si>" }}</sst>""".trimMargin()

        val styles = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |<numFmts count="1"><numFmt numFmtId="164" formatCode="yyyy-mm-dd hh:mm:ss"/></numFmts>
            |<cellXfs count="3">
            |<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
            |<xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
            |<xf numFmtId="2" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
            |</cellXfs></styleSheet>""".trimMargin()

        val workbook = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
            | xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
            |<sheets><sheet name="账单明细" sheetId="1" r:id="rId1"/></sheets></workbook>""".trimMargin()

        val workbookRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
            |<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>
            |<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
            |</Relationships>""".trimMargin()

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
            |</Relationships>""".trimMargin()

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
            |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
            |<Default Extension="xml" ContentType="application/xml"/>
            |<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
            |<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
            |<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
            |<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
            |</Types>""".trimMargin()

        val buf = ByteArrayOutputStream()
        ZipOutputStream(buf).use { zos ->
            fun put(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            put("[Content_Types].xml", contentTypes)
            put("_rels/.rels", rootRels)
            put("xl/workbook.xml", workbook)
            put("xl/_rels/workbook.xml.rels", workbookRels)
            put("xl/styles.xml", styles)
            put("xl/sharedStrings.xml", sst)
            put("xl/worksheets/sheet1.xml", sheet)
        }
        return buf.toByteArray()
    }
}
