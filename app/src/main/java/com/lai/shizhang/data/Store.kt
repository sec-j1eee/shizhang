package com.lai.shizhang.data

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.lai.shizhang.core.BUCKET_DAILY
import com.lai.shizhang.core.Budget
import com.lai.shizhang.core.BudgetConfig
import com.lai.shizhang.core.Categorize
import com.lai.shizhang.core.CustomCategory
import com.lai.shizhang.core.MODE_ENVELOPE
import com.lai.shizhang.core.ParsedTxn
import com.lai.shizhang.core.Summary
import kotlin.math.abs

/**
 * 数据层。
 *
 * 用系统自带的 SQLiteOpenHelper，不上 Room——这个规模用不上注解处理器，
 * 而且少一个 KSP 依赖，构建更快、出问题更容易定位。
 *
 * 关键设计：预算结果不落库，永远从交易实时算。改分类、改预算、重新导入之后，
 * 账不可能对不上——这是记账软件最容易踩的坑。
 */
class DbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "shizhang.db"
        const val DB_VERSION = 1
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts TEXT NOT NULL,
                date TEXT NOT NULL,
                month TEXT NOT NULL,
                amount REAL NOT NULL,
                direction TEXT NOT NULL,
                counterparty TEXT NOT NULL DEFAULT '',
                item TEXT NOT NULL DEFAULT '',
                trade_type TEXT NOT NULL DEFAULT '',
                pay_method TEXT NOT NULL DEFAULT '',
                status TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT 'manual',
                external_id TEXT NOT NULL DEFAULT '',
                note TEXT NOT NULL DEFAULT '',
                category TEXT NOT NULL,
                bucket TEXT NOT NULL,
                manual_category INTEGER NOT NULL DEFAULT 0,
                fingerprint TEXT NOT NULL UNIQUE,
                created_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_tx_month ON transactions(month)")
        db.execSQL("CREATE INDEX idx_tx_date ON transactions(date)")
        db.execSQL(
            """
            CREATE TABLE rules (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                keyword TEXT NOT NULL,
                category TEXT NOT NULL,
                priority INTEGER NOT NULL DEFAULT 100
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 目前只有 v1，将来加字段时在这里做迁移
    }
}

object Store {

    private lateinit var helper: DbHelper
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (::helper.isInitialized) return
        helper = DbHelper(context.applicationContext)
        prefs = context.applicationContext.getSharedPreferences("shizhang", Context.MODE_PRIVATE)
    }

    private val db: SQLiteDatabase get() = helper.writableDatabase

    // ------------------------------------------------------------ 配置

    fun config(): BudgetConfig = BudgetConfig(
        monthlyBudget = prefs.getFloat("monthlyBudget", 3800f).toDouble(),
        rolloverMode = prefs.getString("rolloverMode", MODE_ENVELOPE) ?: MODE_ENVELOPE,
        rolloverRate = prefs.getFloat("rolloverRate", 1f).toDouble(),
        funStart = prefs.getFloat("funStart", 0f).toDouble(),
        funCap = prefs.getFloat("funCap", 0f).toDouble(),
        dailyCap = prefs.getFloat("dailyCap", 0f).toDouble(),
        funCarry = prefs.getBoolean("funCarry", true)
    )

    fun saveConfig(cfg: BudgetConfig) {
        prefs.edit()
            .putFloat("monthlyBudget", cfg.monthlyBudget.toFloat())
            .putString("rolloverMode", cfg.rolloverMode)
            .putFloat("rolloverRate", cfg.rolloverRate.toFloat())
            .putFloat("funStart", cfg.funStart.toFloat())
            .putFloat("funCap", cfg.funCap.toFloat())
            .putFloat("dailyCap", cfg.dailyCap.toFloat())
            .putBoolean("funCarry", cfg.funCarry)
            .apply()
    }

    // AI 设置
    fun aiProvider(): String = prefs.getString("aiProvider", "") ?: ""
    fun aiBaseUrl(): String = prefs.getString("aiBaseUrl", "https://api.deepseek.com") ?: ""
    fun aiApiKey(): String = prefs.getString("aiApiKey", "") ?: ""
    fun aiModel(): String = prefs.getString("aiModel", "deepseek-flash") ?: "deepseek-flash"

    /** 思考强度。默认关闭：记账只做字段抽取，开思考只会更慢更贵 */
    fun aiReasoning(): String =
        prefs.getString("aiReasoning", com.lai.shizhang.core.AiClient.REASON_OFF)
            ?: com.lai.shizhang.core.AiClient.REASON_OFF

    fun saveAi(providerId: String, baseUrl: String, apiKey: String, model: String, reasoning: String = "") {
        val editor = prefs.edit()
            .putString("aiProvider", providerId.trim())
            .putString("aiBaseUrl", baseUrl.trim())
            .putString("aiApiKey", apiKey.trim())
            .putString("aiModel", model.trim())
        if (reasoning.isNotBlank()) editor.putString("aiReasoning", reasoning.trim())
        editor.apply()
    }

    // ------------------------------------------------------------ 对话持久化

    /**
     * 聊天记录存本地。
     *
     * 之前只放在内存里，切到后台被系统回收后对话就没了——
     * 用户体感就是「聊着聊着它把前面忘了」，很影响信任。
     */
    fun saveChat(json: String) {
        prefs.edit().putString("chatHistory", json).apply()
    }

    fun loadChat(): String? = prefs.getString("chatHistory", null)

    fun clearChat() {
        prefs.edit().remove("chatHistory").apply()
    }

    // ------------------------------------------------------------ 应用内更新

    /** 用户点过「稍后」的版本，同一个版本不再弹 */
    fun skippedVersion(): String = prefs.getString("skippedVersion", "") ?: ""

    fun setSkippedVersion(version: String) {
        prefs.edit().putString("skippedVersion", version).apply()
    }

    fun autoCheckUpdates(): Boolean = prefs.getBoolean("autoCheckUpdates", true)

    fun setAutoCheckUpdates(value: Boolean) {
        prefs.edit().putBoolean("autoCheckUpdates", value).apply()
    }

    /**
     * 自建更新源（server/ 里的 Cloudflare Worker）。
     * 留空就用 GitHub Releases。
     */
    fun updateSourceUrl(): String = prefs.getString("updateSourceUrl", "") ?: ""

    fun setUpdateSourceUrl(url: String) {
        prefs.edit().putString("updateSourceUrl", url.trim()).apply()
    }

    /** 老数据没有 provider 字段时按 baseUrl 反查，避免升级后选项空着 */
    fun effectiveProviderId(): String {
        val saved = aiProvider()
        if (saved.isNotBlank()) return saved
        return com.lai.shizhang.core.AiProviders.byBaseUrl(aiBaseUrl())?.id ?: ""
    }

    // ------------------------------------------------------------ 规则

    fun rules(): List<UserRule> {
        val out = ArrayList<UserRule>()
        db.rawQuery("SELECT id, keyword, category, priority FROM rules ORDER BY priority ASC, id ASC", null)
            .use { c ->
                while (c.moveToNext()) {
                    out.add(UserRule(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3)))
                }
            }
        return out
    }

    private fun coreRules(): List<Categorize.UserRule> =
        rules().map { Categorize.UserRule(it.keyword, it.category, it.priority) }

    fun addRule(keyword: String, category: String): Long {
        val v = ContentValues().apply {
            put("keyword", keyword.trim())
            put("category", category)
            put("priority", 100)
        }
        val id = db.insert("rules", null, v)
        // 把历史里能命中的自动分类记录重刷一遍
        reclassify(keyword.trim(), category)
        return id
    }

    fun deleteRule(id: Long) {
        db.delete("rules", "id=?", arrayOf(id.toString()))
    }

    private fun reclassify(keyword: String, category: String) {
        val bucket = Categorize.bucketOf(category, customCategories())
        val sql = """
            UPDATE transactions SET category=?, bucket=?
            WHERE manual_category=0 AND (
                counterparty LIKE ? OR item LIKE ? OR note LIKE ? OR trade_type LIKE ?
            )
        """.trimIndent()
        val like = "%$keyword%"
        db.execSQL(sql, arrayOf(category, bucket, like, like, like, like))
    }

    // ------------------------------------------------------------ 自定义分类

    /**
     * 用户自定义分类。存成 JSON 放 preferences 里——
     * 数量很少（几十个顶天），没必要为它开一张表。
     */
    fun customCategories(): List<CustomCategory> {
        val raw = prefs.getString("customCategories", null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = o.optString("name").trim()
                if (name.isEmpty()) return@mapNotNull null
                CustomCategory(
                    name = name,
                    bucket = o.optString("bucket", BUCKET_DAILY),
                    keywords = CustomCategory.parseKeywords(o.optString("keywords", ""))
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveCustomCategories(list: List<CustomCategory>) {
        val arr = org.json.JSONArray()
        list.forEach { c ->
            arr.put(
                org.json.JSONObject()
                    .put("name", c.name)
                    .put("bucket", c.bucket)
                    .put("keywords", c.keywordsRaw())
            )
        }
        prefs.edit().putString("customCategories", arr.toString()).apply()
    }

    /**
     * 新增自定义分类。
     * 返回 null 表示成功，否则是给用户看的错误原因。
     */
    fun addCustomCategory(name: String, bucket: String, keywordsRaw: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "分类名不能为空"
        if (n.length > 8) return "分类名最多 8 个字"
        val existing = Categorize.allNames(customCategories())
        if (existing.contains(n)) return "已经有「$n」这个分类了"
        val list = customCategories().toMutableList()
        list.add(
            CustomCategory(
                name = n,
                bucket = bucket,
                keywords = CustomCategory.parseKeywords(keywordsRaw)
            )
        )
        saveCustomCategories(list)
        return null
    }

    fun deleteCustomCategory(name: String) {
        saveCustomCategories(customCategories().filterNot { it.name == name })
    }

    /** 某个分类被多少笔交易用过（删除前提示用） */
    fun countByCategory(name: String): Int =
        count("SELECT COUNT(*) FROM transactions WHERE category='" + name.replace("'", "''") + "'")

    // ------------------------------------------------------------ 交易

    fun insertTxns(items: List<ParsedTxn>): InsertStats {
        var inserted = 0
        var duplicated = 0
        val rules = coreRules()
        val custom = customCategories()
        val now = Budget.today()
        db.beginTransaction()
        try {
            for (tx in items) {
                val cls = Categorize.classify(
                    tx.counterparty, tx.item, tx.note, tx.tradeType, tx.direction, rules, custom
                )
                val bucket = Categorize.bucketOf(cls.category, custom)
                val v = ContentValues().apply {
                    put("ts", tx.ts)
                    put("date", tx.date)
                    put("month", tx.month)
                    put("amount", tx.amount)
                    put("direction", tx.direction)
                    put("counterparty", tx.counterparty)
                    put("item", tx.item)
                    put("trade_type", tx.tradeType)
                    put("pay_method", tx.payMethod)
                    put("status", tx.status)
                    put("source", tx.source)
                    put("external_id", tx.externalId)
                    put("note", tx.note)
                    put("category", cls.category)
                    put("bucket", bucket)
                    put("manual_category", 0)
                    put("fingerprint", tx.fingerprint)
                    put("created_at", now)
                }
                val id = db.insertWithOnConflict(
                    "transactions", null, v, SQLiteDatabase.CONFLICT_IGNORE
                )
                if (id == -1L) duplicated++ else inserted++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return InsertStats(inserted, duplicated, inserted + duplicated)
    }

    /** 手动记一笔 / AI 记账 */
    fun insertManual(
        ts: String,
        amount: Double,
        direction: String,
        counterparty: String,
        item: String,
        category: String?,
        note: String = ""
    ): Long {
        val date = ts.substring(0, 10)
        val month = ts.substring(0, 7)
        val custom = customCategories()
        val cls = if (category.isNullOrBlank()) {
            Categorize.classify(counterparty, item, note, "手动", direction, coreRules(), custom)
        } else {
            Categorize.Result(category, "manual")
        }
        val bucket = Categorize.bucketOf(cls.category, custom)
        val pseudo = ParsedTxn(
            ts = ts, date = date, month = month,
            amount = Math.round(abs(amount) * 100.0) / 100.0,
            direction = direction, counterparty = counterparty, item = item,
            tradeType = "手动", payMethod = "", status = "手动记账",
            source = "manual", externalId = "", note = note, fingerprint = ""
        )
        val v = ContentValues().apply {
            put("ts", ts)
            put("date", date)
            put("month", month)
            put("amount", pseudo.amount)
            put("direction", direction)
            put("counterparty", counterparty)
            put("item", item)
            put("trade_type", "手动")
            put("pay_method", "")
            put("status", "手动记账")
            put("source", "manual")
            put("external_id", "")
            put("note", note)
            put("category", cls.category)
            put("bucket", bucket)
            put("manual_category", if (category.isNullOrBlank()) 0 else 1)
            put("fingerprint", "manual-${System.nanoTime()}-$ts-$amount")
            put("created_at", Budget.today())
        }
        return db.insert("transactions", null, v)
    }

    fun updateCategory(id: Long, category: String): Int {
        val bucket = Categorize.bucketOf(category, customCategories())
        val v = ContentValues().apply {
            put("category", category)
            put("bucket", bucket)
            put("manual_category", 1)
        }
        return db.update("transactions", v, "id=?", arrayOf(id.toString()))
    }

    fun deleteTxn(id: Long) {
        db.delete("transactions", "id=?", arrayOf(id.toString()))
    }

    fun monthsWithData(): List<String> {
        val out = ArrayList<String>()
        db.rawQuery("SELECT DISTINCT month FROM transactions ORDER BY month DESC", null).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    fun totalCount(): Int =
        db.rawQuery("SELECT COUNT(*) FROM transactions", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    /** 最早一条交易的日期。用来区分「没数据」和「没花钱」。 */
    fun earliestDate(): String? =
        db.rawQuery("SELECT MIN(date) FROM transactions", null).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }

    fun listTxns(month: String, limit: Int = 500): List<Txn> {
        val out = ArrayList<Txn>()
        db.rawQuery(
            "SELECT * FROM transactions WHERE month=? ORDER BY ts DESC, id DESC LIMIT ?",
            arrayOf(month, limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Txn(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        ts = c.getString(c.getColumnIndexOrThrow("ts")),
                        date = c.getString(c.getColumnIndexOrThrow("date")),
                        month = c.getString(c.getColumnIndexOrThrow("month")),
                        amount = c.getDouble(c.getColumnIndexOrThrow("amount")),
                        direction = c.getString(c.getColumnIndexOrThrow("direction")),
                        counterparty = c.getString(c.getColumnIndexOrThrow("counterparty")),
                        item = c.getString(c.getColumnIndexOrThrow("item")),
                        tradeType = c.getString(c.getColumnIndexOrThrow("trade_type")),
                        payMethod = c.getString(c.getColumnIndexOrThrow("pay_method")),
                        status = c.getString(c.getColumnIndexOrThrow("status")),
                        source = c.getString(c.getColumnIndexOrThrow("source")),
                        externalId = c.getString(c.getColumnIndexOrThrow("external_id")),
                        note = c.getString(c.getColumnIndexOrThrow("note")),
                        category = c.getString(c.getColumnIndexOrThrow("category")),
                        bucket = c.getString(c.getColumnIndexOrThrow("bucket")),
                        manualCategory = c.getInt(c.getColumnIndexOrThrow("manual_category")) == 1,
                        fingerprint = c.getString(c.getColumnIndexOrThrow("fingerprint"))
                    )
                )
            }
        }
        return out
    }

    fun clearAll() {
        db.execSQL("DELETE FROM transactions")
        db.execSQL("DELETE FROM rules")
    }

    /**
     * 只删示例数据。
     *
     * 示例记录的 external_id 都以 "demo" 开头，真实账单的单号是纯数字、
     * 手动/AI 记的又是空串，所以这个前缀可以安全地当标记用。
     * 误点「载入示例」之后靠它把假数据摘出来，不动真实账目。
     */
    fun purgeDemo(): Int {
        val before = count("SELECT COUNT(*) FROM transactions WHERE external_id LIKE 'demo%'")
        db.execSQL("DELETE FROM transactions WHERE external_id LIKE 'demo%'")
        return before
    }

    private fun count(sql: String): Int =
        db.rawQuery(sql, null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun demoCount(): Int =
        count("SELECT COUNT(*) FROM transactions WHERE external_id LIKE 'demo%'")

    /**
     * 最近的几笔，给 AI 当上下文。
     *
     * 没有这个，用户说「刚才那笔改成餐饮」时模型完全不知道「刚才那笔」是什么，
     * 只能反问或者瞎猜——这就是「感觉笨笨的」最直接的原因。
     *
     * 条数别给太少：一张账单截图动辄识别出十几笔，只给 6 条的话，
     * 用户接着问「上面那几张里的第三笔」时模型根本看不到。
     */
    fun recentForContext(limit: Int = 30): List<String> {
        val out = ArrayList<String>()
        db.rawQuery(
            "SELECT date, counterparty, item, category, amount, direction FROM transactions " +
                "WHERE bucket != 'ignore' ORDER BY ts DESC, id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val date = c.getString(0)
                val cp = c.getString(1).ifBlank { c.getString(2) }
                val cat = c.getString(3)
                val amount = c.getDouble(4)
                val dir = c.getString(5)
                val sign = if (dir == "in") "+" else "-"
                out.add("${date.substring(5)} $cp $cat $sign${String.format("%.2f", amount)}")
            }
        }
        return out
    }

    // ------------------------------------------------------------ 聚合

    fun aggregate(month: String): MonthAgg {
        val spendDaily = HashMap<String, Double>()
        val spendFun = HashMap<String, Double>()
        val counts = HashMap<String, Int>()
        var fixed = 0.0
        var income = 0.0
        val catAgg = LinkedHashMap<String, Triple<Double, Int, String>>()

        db.rawQuery(
            "SELECT date, bucket, category, direction, amount FROM transactions WHERE month=?",
            arrayOf(month)
        ).use { c ->
            while (c.moveToNext()) {
                val date = c.getString(0)
                val bucket = c.getString(1)
                val category = c.getString(2)
                val direction = c.getString(3)
                val amount = c.getDouble(4)

                counts[date] = (counts[date] ?: 0) + 1

                if (bucket == "ignore") continue
                if (direction == "in" || bucket == "income") {
                    income += amount
                    continue
                }
                if (direction == "neutral") continue

                when (bucket) {
                    "fixed" -> fixed += amount
                    "fun" -> spendFun[date] = (spendFun[date] ?: 0.0) + amount
                    else -> spendDaily[date] = (spendDaily[date] ?: 0.0) + amount
                }

                if (bucket == "daily" || bucket == "fun" || bucket == "fixed") {
                    val prev = catAgg[category]
                    catAgg[category] = Triple(
                        (prev?.first ?: 0.0) + amount,
                        (prev?.second ?: 0) + 1,
                        bucket
                    )
                }
            }
        }

        val byCategory = catAgg.map { (name, v) ->
            CategoryStat(name, v.third, v.first, v.second, colorOf(name))
        }.sortedByDescending { it.amount }

        return MonthAgg(month, spendDaily, spendFun, counts, fixed, income, byCategory)
    }

    private fun colorOf(category: String): Long = when (category) {
        "餐饮" -> 0xFFD2691E
        "生鲜买菜" -> 0xFF4C7A4A
        "交通出行" -> 0xFF3E6B8C
        "日用百货" -> 0xFF5E7F86
        "通讯网络" -> 0xFF6A5A8C
        "娱乐休闲" -> 0xFFB8792B
        "购物服饰" -> 0xFF9C5573
        "数码电子" -> 0xFF7A6BA8
        "旅行度假" -> 0xFFC08A3E
        "医疗健康" -> 0xFFA5433A
        "住房物业" -> 0xFF6B6660
        "教育学习" -> 0xFF4A7A80
        "人情往来" -> 0xFF8C5A8C
        "保险" -> 0xFF8A8578
        "转账还款" -> 0xFFA9A399
        "收入" -> 0xFF4C7A4A
        else -> 0xFF8A8578
    }

    // ------------------------------------------------------------ 月度视图

    fun buildMonthView(month: String): MonthView {
        val today = Budget.today()
        val cfg = config()
        val monthsData = monthsWithData()
        val target = month.take(7)
        val candidates = monthsData.filter { it <= target }
        val start = candidates.minOrNull() ?: target
        val months = Budget.monthRange(start, target)

        val mergedDaily = HashMap<String, Double>()
        val mergedFun = HashMap<String, Double>()
        val mergedCounts = HashMap<String, Int>()
        val aggs = HashMap<String, MonthAgg>()
        for (m in months) {
            val agg = aggregate(m)
            aggs[m] = agg
            mergedDaily.putAll(agg.spendDaily)
            mergedFun.putAll(agg.spendFun)
            mergedCounts.putAll(agg.counts)
        }

        val ledgers = Budget.compute(
            months, cfg, mergedDaily, mergedFun, mergedCounts, today,
            // 没有任何数据时给一个「永远在将来」的哨兵，让所有日子都算「还没开始记账」。
            // 否则新装 App 的第一屏会显示一个凭空攒出来的娱乐池余额。
            dataStart = earliestDate() ?: "9999-12-31"
        )
        val ledger = ledgers[target] ?: ledgers.values.last()
        val agg = aggs[target]
        val summary: Summary = Budget.summarize(ledger, cfg, agg?.fixed ?: 0.0, today)

        val picker = (monthsData + target + today.substring(0, 7)).distinct().sortedDescending()

        return MonthView(
            month = target,
            summary = summary,
            ledger = ledger,
            categories = agg?.byCategory ?: emptyList(),
            txns = listTxns(target),
            months = picker,
            today = today,
            income = agg?.income ?: 0.0,
            totalCount = totalCount()
        )
    }
}
