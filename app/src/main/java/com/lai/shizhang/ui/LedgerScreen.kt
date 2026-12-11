package com.lai.shizhang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lai.shizhang.core.BUCKET_DAILY
import com.lai.shizhang.core.BUCKET_FIXED
import com.lai.shizhang.core.BUCKET_FUN
import com.lai.shizhang.core.BUCKET_IGNORE
import com.lai.shizhang.core.BUCKET_INCOME
import com.lai.shizhang.core.Categorize
import com.lai.shizhang.core.DIR_IN
import com.lai.shizhang.core.DIR_NEUTRAL
import com.lai.shizhang.data.MonthView
import com.lai.shizhang.data.Txn

/**
 * 账本。按天分组的流水。
 *
 * 分类用彩色小标签直接标在每一行上——不改分类也能看出这笔算到哪个池子；
 * 点一下就能改，改完还能「记住这个商家」，下次自动归类。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerScreen(
    view: MonthView,
    bucketFilter: String?,
    custom: List<com.lai.shizhang.core.CustomCategory> = emptyList(),
    onBucketFilter: (String?) -> Unit,
    onCategoryChange: (Txn, String) -> Unit,
    onRememberMerchant: (Txn, String) -> Unit,
    onDelete: (Txn) -> Unit
) {
    var selected by remember { mutableStateOf<Txn?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val filtered = remember(view, bucketFilter) {
        if (bucketFilter == null) view.txns else view.txns.filter { it.bucket == bucketFilter }
    }

    val grouped = remember(filtered) {
        val map = LinkedHashMap<String, MutableList<Txn>>()
        filtered.forEach { map.getOrPut(it.date) { ArrayList() }.add(it) }
        map.toList()
    }

    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "账本",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "${view.month.replace("-", " 年 ")} 月 · ${filtered.size} 笔",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val filters = listOf(
                    null to "全部",
                    BUCKET_DAILY to "日常",
                    BUCKET_FUN to "娱乐",
                    BUCKET_FIXED to "固定",
                    BUCKET_IGNORE to "不计",
                    BUCKET_INCOME to "收入"
                )
                filters.forEach { (value, label) ->
                    Chip(label, bucketFilter == value) { onBucketFilter(value) }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (grouped.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (view.totalCount == 0) "这个月还没有交易" else "这个分类下没有交易",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                grouped.forEach { (date, list) ->
                    item(key = "h-$date") {
                        DayHeader(date, list, view.today)
                    }
                    items(list, key = { it.id }) { tx ->
                        TxnRow(tx) { selected = tx }
                    }
                }
            }
        }
    }

    val current = selected
    if (current != null) {
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            CategorySheet(
                tx = current,
                custom = custom,
                onPick = { cat ->
                    onCategoryChange(current, cat)
                    selected = null
                },
                onRemember = { cat ->
                    onRememberMerchant(current, cat)
                    selected = null
                },
                onDelete = {
                    onDelete(current)
                    selected = null
                }
            )
        }
    }
}

@Composable
private fun DayHeader(date: String, list: List<Txn>, today: String) {
    val spent = list.filter { it.direction != DIR_IN && it.direction != DIR_NEUTRAL }.sumOf { it.amount }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            "${friendlyDate(date, today)} · ${weekdayCn(date)}",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "支出 ${money(spent)}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TxnRow(tx: Txn, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                tx.counterparty.ifBlank { tx.item.ifBlank { "未知商户" } },
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tx.ts.substring(11, 16),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (tx.item.isNotBlank()) {
                    Text(
                        " · ${tx.item}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (if (tx.direction == DIR_IN) "+" else if (tx.direction == DIR_NEUTRAL) "" else "-") +
                    money(tx.amount),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    tx.direction == DIR_IN -> PoolColors.Income
                    tx.bucket == BUCKET_IGNORE -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onBackground
                }
            )
            Spacer(Modifier.height(3.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(bucketSoft(tx.bucket))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(tx.category, fontSize = 10.sp, color = bucketColor(tx.bucket))
            }
        }
    }
}

@Composable
private fun CategorySheet(
    tx: Txn,
    custom: List<com.lai.shizhang.core.CustomCategory>,
    onPick: (String) -> Unit,
    onRemember: (String) -> Unit,
    onDelete: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Text(
            tx.counterparty.ifBlank { tx.item.ifBlank { "这笔交易" } },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(3.dp))
        Text(
            "${tx.ts} · ${money(tx.amount)} · 当前：${tx.category}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(16.dp))
        Text("改成", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))

        CategoryPicker(
            selected = tx.category,
            custom = custom,
            onSelect = { name -> if (name != null) onPick(name) }
        )

        Spacer(Modifier.height(8.dp))
        DividerLine()
        Spacer(Modifier.height(14.dp))

        val merchant = tx.counterparty.ifBlank { tx.item }
        if (merchant.isNotBlank()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PoolColors.DailySoft)
                    .clickable { onRemember(tx.category) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "记住「${merchant.take(12)}」→ 以后自动归到 ${tx.category}",
                    fontSize = 13.sp,
                    color = PoolColors.Daily,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(PoolColors.OverSoft)
                .clickable(onClick = onDelete)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Delete, null,
                tint = PoolColors.Over, modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("删除这笔", fontSize = 13.sp, color = PoolColors.Over, fontWeight = FontWeight.Medium)
        }
    }
}

fun bucketColor(bucket: String): Color = when (bucket) {
    BUCKET_FUN -> PoolColors.Fun
    BUCKET_FIXED -> PoolColors.Fixed
    BUCKET_IGNORE -> Color(0xFF8A8578)
    BUCKET_INCOME -> PoolColors.Income
    else -> PoolColors.Daily
}

fun bucketSoft(bucket: String): Color = when (bucket) {
    BUCKET_FUN -> PoolColors.FunSoft
    BUCKET_FIXED -> PoolColors.FixedSoft
    BUCKET_IGNORE -> Color(0xFFF0EEE9)
    BUCKET_INCOME -> PoolColors.DailySoft
    else -> PoolColors.DailySoft
}
