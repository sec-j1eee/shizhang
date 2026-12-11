package com.lai.shizhang.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.max
import kotlin.math.min

/**
 * 双池预算引擎。
 *
 * 这是整个 App 的核心，也是它跟别的记账软件最不一样的地方：
 *
 * 1. 日常池（daily）：月预算平摊到每一天，得到「今天能花多少」。
 *    今天没花完的钱，按比例转进娱乐池。
 * 2. 娱乐池（fun）：只有电影、游戏、购物这类「享受型」支出才能从这里扣，
 *    不占用当天的日常额度。
 *
 * 超支处理：今天超了，欠账结转到明天，从明天的额度里扣掉。
 * 这样「超支」不是一句统计数字，而是真的会让明天的额度变少。
 *
 * 全部结果都是从「交易 + 配置」实时算出来的，不存中间表。
 * 好处是改分类、改预算、重新导入之后，账永远对得上。
 */

const val MODE_ENVELOPE = "envelope"
const val MODE_DEFER = "defer"
const val MODE_OFF = "off"

data class BudgetConfig(
    val monthlyBudget: Double = 3800.0,
    /** envelope: 结余转娱乐池; defer: 结余加到明天额度; off: 不结转 */
    val rolloverMode: String = MODE_ENVELOPE,
    /** 结余转娱乐池的比例，0~1 */
    val rolloverRate: Double = 1.0,
    /** 娱乐池初始余额 */
    val funStart: Double = 0.0,
    /** 娱乐池上限，0 表示不限 */
    val funCap: Double = 0.0,
    /** 单日额度上限，0 表示不限（防止攒太多一次暴花） */
    val dailyCap: Double = 0.0,
    /** 娱乐池是否跨月结转 */
    val funCarry: Boolean = true
)

data class DayRow(
    val date: String,
    val day: Int,
    /** 当日可用日常额度（含结转） */
    val quota: Double,
    val base: Double,
    val spentDaily: Double,
    val spentFun: Double,
    /** quota - spentDaily */
    val surplus: Double,
    val toFun: Double,
    val carryOut: Double,
    val funBalance: Double,
    val count: Int,
    val future: Boolean,
    /** 这一天早于最早一条交易，属于「还没开始记账」，不是「没花钱」 */
    val noData: Boolean = false
)

data class MonthLedger(
    val month: String,
    val daysInMonth: Int,
    val base: Double,
    val days: List<DayRow>,
    val funStart: Double,
    val funEnd: Double,
    val funIn: Double,
    val funOut: Double
)

data class TodayInfo(
    val quota: Double?,
    val spentDaily: Double,
    val spentFun: Double,
    val left: Double?,
    val count: Int
)

data class FunInfo(
    val balance: Double,
    val start: Double,
    val funIn: Double,
    val funOut: Double,
    val cap: Double
)

data class Summary(
    val month: String,
    val monthlyBudget: Double,
    val baseDaily: Double,
    val daysInMonth: Int,
    val elapsedDays: Int,
    val remainingDays: Int,
    val spentDaily: Double,
    val spentFun: Double,
    val spentTotal: Double,
    val spentDailyFull: Double,
    val spentFunFull: Double,
    val spentFixed: Double,
    val budgetLeft: Double,
    val idealSoFar: Double,
    /** 正数=比均速省，负数=超 */
    val deltaVsPace: Double,
    val projected: Double,
    val overspentDays: Int,
    val underDays: Int,
    val today: TodayInfo,
    /** 娱乐池。字段名不能叫 fun——那是 Kotlin 关键字，做不了具名参数 */
    val funPool: FunInfo
)

object Budget {

    fun monthDays(month: String): Int = YearMonth.parse(month).lengthOfMonth()

    fun shiftMonth(month: String, delta: Int): String =
        YearMonth.parse(month).plusMonths(delta.toLong()).toString()

    fun monthRange(start: String, end: String): List<String> {
        val out = ArrayList<String>()
        var cur = YearMonth.parse(start)
        val stop = YearMonth.parse(end)
        var guard = 0
        while (!cur.isAfter(stop) && guard < 600) {
            out.add(cur.toString())
            cur = cur.plusMonths(1)
            guard++
        }
        return out
    }

    private fun round2(v: Double): Double = Math.round(v * 100.0) / 100.0

    /**
     * 从起始月顺序推到结束月，娱乐池余额一路结转。
     * 必须按月累进，因为上个月攒下的娱乐金会影响下个月能花多少。
     *
     * @param dataStart 最早一条交易的日期。早于它的日子是「没有数据」，
     *                  不是「省下了钱」——否则新装 App 或者月中才导入账单时，
     *                  前半段会凭空生成几百上千的娱乐金，一眼假。
     */
    fun compute(
        months: Collection<String>,
        cfg: BudgetConfig,
        spendByDate: Map<String, Double>,
        funByDate: Map<String, Double>,
        countByDate: Map<String, Int>,
        today: String,
        dataStart: String? = null
    ): Map<String, MonthLedger> {
        var funBal = cfg.funStart
        val result = LinkedHashMap<String, MonthLedger>()

        for (month in months.sorted()) {
            val ym = YearMonth.parse(month)
            val ndays = ym.lengthOfMonth()
            val base = if (ndays > 0) cfg.monthlyBudget / ndays else 0.0

            var carry = 0.0
            val funStart = funBal
            var funIn = 0.0
            var funOut = 0.0
            val days = ArrayList<DayRow>(ndays)

            for (d in 1..ndays) {
                val date = "$month-${d.toString().padStart(2, '0')}"
                val future = date > today
                val noData = dataStart != null && date < dataStart
                // 未来的日子和「还没开始记账」的日子都不结算
                val inactive = future || noData

                val rawQuota = base + if (cfg.rolloverMode != MODE_OFF) carry else 0.0
                val quota = if (cfg.dailyCap > 0) min(rawQuota, cfg.dailyCap) else rawQuota

                val spentD = spendByDate[date] ?: 0.0
                val spentF = funByDate[date] ?: 0.0
                val surplus = quota - spentD

                var toFun = 0.0
                val carryOut: Double
                if (inactive) {
                    when (cfg.rolloverMode) {
                        MODE_DEFER -> carryOut = carry
                        MODE_ENVELOPE -> carryOut = min(quota, 0.0)
                        else -> carryOut = 0.0
                    }
                } else {
                    when (cfg.rolloverMode) {
                        MODE_ENVELOPE -> {
                            toFun = max(surplus, 0.0) * cfg.rolloverRate
                            carryOut = min(surplus, 0.0)
                        }
                        MODE_DEFER -> {
                            toFun = 0.0
                            carryOut = surplus
                        }
                        else -> {
                            toFun = 0.0
                            carryOut = 0.0
                        }
                    }
                    funBal += toFun - spentF
                    funIn += toFun
                    funOut += spentF
                    if (cfg.funCap > 0 && funBal > cfg.funCap) funBal = cfg.funCap
                }

                days.add(
                    DayRow(
                        date = date,
                        day = d,
                        quota = round2(quota),
                        base = round2(base),
                        spentDaily = round2(spentD),
                        spentFun = round2(spentF),
                        surplus = round2(surplus),
                        toFun = round2(toFun),
                        carryOut = round2(carryOut),
                        funBalance = round2(funBal),
                        count = countByDate[date] ?: 0,
                        future = future,
                        noData = noData
                    )
                )
                carry = carryOut
            }

            if (!cfg.funCarry) funBal = 0.0

            result[month] = MonthLedger(
                month = month,
                daysInMonth = ndays,
                base = round2(base),
                days = days,
                funStart = round2(funStart),
                funEnd = round2(funBal),
                funIn = round2(funIn),
                funOut = round2(funOut)
            )
        }
        return result
    }

    fun summarize(
        ledger: MonthLedger,
        cfg: BudgetConfig,
        fixedSpent: Double,
        today: String
    ): Summary {
        val ndays = ledger.daysInMonth
        val elapsed = when {
            today.substring(0, 7) == ledger.month -> today.substring(8, 10).toInt()
            today.substring(0, 7) > ledger.month -> ndays
            else -> 0
        }
        val actual = ledger.days.filter { it.day <= elapsed }
        val spentDaily = round2(actual.sumOf { it.spentDaily })
        val spentFun = round2(actual.sumOf { it.spentFun })
        val spentDailyFull = round2(ledger.days.sumOf { it.spentDaily })
        val spentFunFull = round2(ledger.days.sumOf { it.spentFun })

        val todayRow = if (today.substring(0, 7) == ledger.month)
            ledger.days.firstOrNull { it.day == elapsed } else null

        val ideal = round2(ledger.base * elapsed)
        val delta = round2(ideal - spentDaily)
        val projected = when {
            elapsed in 1 until ndays -> round2(spentDaily / elapsed * ndays)
            elapsed >= ndays -> spentDailyFull
            else -> 0.0
        }

        return Summary(
            month = ledger.month,
            monthlyBudget = round2(cfg.monthlyBudget),
            baseDaily = round2(ledger.base),
            daysInMonth = ndays,
            elapsedDays = elapsed,
            remainingDays = max(ndays - elapsed, 0),
            spentDaily = spentDaily,
            spentFun = spentFun,
            spentTotal = round2(spentDaily + spentFun),
            spentDailyFull = spentDailyFull,
            spentFunFull = spentFunFull,
            spentFixed = round2(fixedSpent),
            budgetLeft = round2(cfg.monthlyBudget - spentDaily),
            idealSoFar = ideal,
            deltaVsPace = delta,
            projected = projected,
            overspentDays = actual.count { it.surplus < -0.005 },
            underDays = actual.count { it.surplus > 0.005 },
            today = TodayInfo(
                quota = todayRow?.quota,
                spentDaily = todayRow?.spentDaily ?: 0.0,
                spentFun = todayRow?.spentFun ?: 0.0,
                left = todayRow?.let { round2(it.quota - it.spentDaily) },
                count = todayRow?.count ?: 0
            ),
            funPool = FunInfo(
                balance = ledger.funEnd,
                start = ledger.funStart,
                funIn = ledger.funIn,
                funOut = ledger.funOut,
                cap = round2(cfg.funCap)
            )
        )
    }

    fun today(): String = LocalDate.now().toString()
}
