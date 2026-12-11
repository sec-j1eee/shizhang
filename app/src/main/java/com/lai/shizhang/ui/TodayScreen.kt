package com.lai.shizhang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lai.shizhang.core.BUCKET_IGNORE
import com.lai.shizhang.core.DIR_IN
import com.lai.shizhang.core.DIR_NEUTRAL
import com.lai.shizhang.data.MonthView

/**
 * 今天。
 *
 * 这一页只回答一个问题：**今天还能花多少**。
 * 所以「今日额度」占最大面积，娱乐池和月度进度是它的补充说明——
 * 为什么额度是这么多（月度进度），以及省下来的钱去哪了（娱乐池）。
 */
@Composable
fun TodayScreen(
    view: MonthView,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onBackToNow: () -> Unit,
    onOpenImport: () -> Unit
) {
    val s = view.summary
    val isCurrent = view.month == view.today.substring(0, 7)

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MonthHeader(view.month, onPrevMonth, onNextMonth, onBackToNow, isCurrent)
        }

        item { TodayQuotaCard(view, isCurrent) }

        item { FunPoolCard(view) }

        item { MonthProgressCard(view) }

        val todayTxns = view.txns.filter { it.date == view.today }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel(if (isCurrent) "今天花了什么" else "这天流水")
                if (view.txns.isEmpty()) {
                    Text(
                        "去导入账单",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClick = onOpenImport)
                    )
                }
            }
        }

        if (todayTxns.isEmpty()) {
            item {
                PaperCard {
                    EmptyHint(
                        if (view.totalCount == 0)
                            "还没有账单。\n\n右下角「+」手动记一笔，\n或者去「我的 → 数据管理」导入微信 / 支付宝账单。"
                        else "今天还没有支出"
                    )
                }
            }
        } else {
            items(todayTxns, key = { it.id }) { tx ->
                TxnRowCompact(tx)
            }
        }
    }
}

@Composable
private fun MonthHeader(
    month: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onBackToNow: () -> Unit,
    isCurrent: Boolean
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                "拾账",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                if (isCurrent) "今天还剩多少，一眼看清" else "历史月份",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NavArrow(Icons.Rounded.ChevronLeft, onPrev)
            Text(
                chineseMonthLabel(month),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onBackToNow)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
            NavArrow(Icons.Rounded.ChevronRight, onNext)
        }
    }
}

@Composable
private fun NavArrow(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun TodayQuotaCard(view: MonthView, isCurrent: Boolean) {
    val s = view.summary
    val t = s.today

    if (!isCurrent || t.quota == null) {
        // 历史月份：这一格改成「整月实花」，不要硬套「今日」的语义
        PaperCard {
            SectionLabel(if (view.month < view.today.substring(0, 7)) "本月已结束" else "本月未开始")
            Spacer(Modifier.height(10.dp))
            MoneyLarge(s.spentDailyFull)
            Spacer(Modifier.height(6.dp))
            Text(
                "日均 ${money(s.elapsedDays.coerceAtLeast(1).let { s.spentDailyFull / it })}" +
                    " · 平均日额度 ${money(s.baseDaily)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            DividerLine()
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatCell("日常支出", money(s.spentDailyFull))
                StatCell("娱乐支出", money(s.spentFunFull))
                StatCell("固定支出", money(s.spentFixed))
            }
        }
        return
    }

    val left = t.left ?: 0.0
    val over = left < 0
    val pct = if ((t.quota ?: 0.0) > 0) (t.spentDaily / t.quota!!).toFloat() else 0f

    PaperCard(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("今日可用额度")
            when {
                over -> Pill("已超支", PoolColors.Over, PoolColors.OverSoft)
                pct > 0.85f -> Pill("接近上限", PoolColors.Fun, PoolColors.FunSoft)
                else -> Pill("额度充足", PoolColors.Daily, PoolColors.DailySoft)
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                if (over) {
                    Text(
                        "超了",
                        fontSize = 13.sp,
                        color = PoolColors.Over,
                        fontWeight = FontWeight.Medium
                    )
                    MoneyLarge(left * -1, color = PoolColors.Over)
                } else {
                    MoneyLarge(left, color = PoolColors.Daily)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        over && (s.funPool.balance > 0) ->
                            "已花 ${money(t.spentDaily)} · 娱乐池还有 ${money(s.funPool.balance)} 可以顶上"
                        over -> "已花 ${money(t.spentDaily)}，会从后面的结余里扣回来"
                        t.spentFun > 0 -> "已花 ${money(t.spentDaily)} · 娱乐池另花 ${money(t.spentFun)}"
                        else -> "已花 ${money(t.spentDaily)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            QuotaRing(
                progress = pct,
                color = PoolColors.Daily,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                label = "${(pct * 100).toInt()}%",
                sub = "已用"
            )
        }

        Spacer(Modifier.height(14.dp))
        DividerLine()
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatCell("日额度", money(t.quota ?: 0.0))
            StatCell("今日已花", money(t.spentDaily))
            StatCell("笔数", "${t.count}")
        }
    }
}

@Composable
private fun FunPoolCard(view: MonthView) {
    val f = view.summary.funPool
    val capped = f.cap > 0 && f.balance >= f.cap - 0.01
    val negative = f.balance < 0

    PaperCard(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("娱乐 / 自由支配池")
            when {
                negative -> Pill("透支", PoolColors.Over, PoolColors.OverSoft)
                capped -> Pill("已封顶", PoolColors.Fun, PoolColors.FunSoft)
                f.balance > 0 -> Pill("可以花", PoolColors.Fun, PoolColors.FunSoft)
                else -> Pill("累积中", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
            }
        }
        Spacer(Modifier.height(10.dp))
        MoneyLarge(f.balance, color = if (negative) PoolColors.Over else PoolColors.Fun)
        Spacer(Modifier.height(5.dp))
        Text(
            when {
                negative -> "娱乐池透支了，接下来的结余会先补这个洞"
                capped -> "已经到上限，再省的钱不会继续累积"
                else -> "每天省下的日常额度，自动流进来"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(14.dp))
        // 只在设了上限时才画进度条。没上限却画一条固定长度的填充，
        // 是在骗人——用户会以为快满了。
        if (f.cap > 0) {
            val progress = (f.balance / f.cap).toFloat()
            ThinBar(
                progress = progress,
                color = PoolColors.Fun,
                trackColor = PoolColors.FunSoft
            )
            Spacer(Modifier.height(6.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                if (f.cap > 0) "上限 ${money0(f.cap)}" else "无上限",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                if (f.cap > 0) "距上限还差 ${money0((f.cap - f.balance).coerceAtLeast(0.0))}"
                else "本月攒入 ${money0(f.funIn)}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(14.dp))
        DividerLine()
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatCell("本月攒入", money(f.funIn))
            StatCell("本月花掉", money(f.funOut))
            StatCell("月初余额", money(f.start))
        }
    }
}

@Composable
private fun MonthProgressCard(view: MonthView) {
    val s = view.summary
    val pct = if (s.monthlyBudget > 0) (s.spentDaily / s.monthlyBudget).toFloat() else 0f
    val elapsedPct = if (s.daysInMonth > 0) s.elapsedDays.toFloat() / s.daysInMonth else 0f
    val over = s.deltaVsPace < 0

    PaperCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column {
                SectionLabel("本月日常预算")
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        money0(s.spentDaily),
                        fontSize = 27.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        letterSpacing = (-0.6).sp
                    )
                    Text(
                        " / ${money0(s.monthlyBudget)}",
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (s.elapsedDays > 0) {
                Pill(
                    if (over) "比均速超 ${money0(-s.deltaVsPace)}" else "比均速省 ${money0(s.deltaVsPace)}",
                    if (over) PoolColors.Over else PoolColors.Daily,
                    if (over) PoolColors.OverSoft else PoolColors.DailySoft
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        ThinBar(
            progress = pct,
            color = if (pct > 1f) PoolColors.Over else PoolColors.Daily,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            markerAt = elapsedPct,
            height = 10
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "细线是「按天数平均」的进度，条超过它就是在加速花钱",
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(14.dp))
        DividerLine()
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatCell("剩余预算", money(s.budgetLeft))
            StatCell("日均额度", money(s.baseDaily))
            StatCell("日均实花", money(if (s.elapsedDays > 0) s.spentDaily / s.elapsedDays else 0.0))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatCell(
                "预计月末",
                if (s.elapsedDays >= 3) money(s.projected) else "待观察",
                valueColor = if (s.projected > s.monthlyBudget && s.elapsedDays >= 3) PoolColors.Over else null
            )
            StatCell("已过 / 总天数", "${s.elapsedDays}/${s.daysInMonth}")
            StatCell("超支天数", "${s.overspentDays} 天")
        }
    }
}

@Composable
private fun TxnRowCompact(tx: com.lai.shizhang.data.Txn) {
    PaperCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tx.counterparty.ifBlank { tx.item.ifBlank { "未知商户" } },
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.width(6.dp))
                    Swatch(Color(tx.colorHint()), 8)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        tx.category,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (tx.item.isNotBlank()) {
                    Text(
                        tx.item,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                (if (tx.direction == DIR_IN) "+" else if (tx.direction == DIR_NEUTRAL) "" else "-") +
                    money(tx.amount),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    tx.direction == DIR_IN -> PoolColors.Income
                    tx.bucket == BUCKET_IGNORE || tx.direction == DIR_NEUTRAL ->
                        MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onBackground
                }
            )
        }
    }
}

private fun com.lai.shizhang.data.Txn.colorHint(): Long = when (bucket) {
    "fun" -> 0xFFB8792B
    "fixed" -> 0xFF6B6660
    "ignore" -> 0xFFA9A399
    "income" -> 0xFF4C7A4A
    else -> 0xFF3F6B57
}
