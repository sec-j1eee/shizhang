package com.lai.shizhang.data

/** 一笔账。字段跟账单解析结果对齐，方便直接入库。 */
data class Txn(
    val id: Long = 0,
    val ts: String,
    val date: String,
    val month: String,
    val amount: Double,
    val direction: String,
    val counterparty: String,
    val item: String,
    val tradeType: String,
    val payMethod: String,
    val status: String,
    val source: String,
    val externalId: String,
    val note: String,
    val category: String,
    val bucket: String,
    val manualCategory: Boolean,
    val fingerprint: String
)

data class UserRule(
    val id: Long,
    val keyword: String,
    val category: String,
    val priority: Int
)

data class CategoryStat(
    val name: String,
    val bucket: String,
    val amount: Double,
    val count: Int,
    val color: Long
)

/** 某个月的原始聚合结果，预算引擎的输入 */
data class MonthAgg(
    val month: String,
    val spendDaily: Map<String, Double>,
    val spendFun: Map<String, Double>,
    val counts: Map<String, Int>,
    val fixed: Double,
    val income: Double,
    val byCategory: List<CategoryStat>
)

data class InsertStats(val inserted: Int, val duplicated: Int, val total: Int)

data class MonthView(
    val month: String,
    val summary: com.lai.shizhang.core.Summary,
    val ledger: com.lai.shizhang.core.MonthLedger,
    val categories: List<CategoryStat>,
    val txns: List<Txn>,
    val months: List<String>,
    val today: String,
    val income: Double,
    val totalCount: Int
)
