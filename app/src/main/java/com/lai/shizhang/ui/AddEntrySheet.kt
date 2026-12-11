package com.lai.shizhang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lai.shizhang.core.Categorize
import com.lai.shizhang.core.DIR_IN
import com.lai.shizhang.core.DIR_NEUTRAL
import com.lai.shizhang.core.DIR_OUT
import java.time.LocalDate

/**
 * 手动记一笔。
 *
 * 为什么一定要有：AI 会抽错、账单只能按月导，总有些账（临时现金、别人替你付的）
 * 只能手动敲进去。没有这个入口，App 就只是个"账单查看器"。
 *
 * 交互取舍：
 * - 金额是唯一必填项，其它都能空着——记账最怕流程长，先记下来最重要
 * - 日期默认今天，给「今天 / 昨天」两个快捷，改别的日期再手填
 * - 分类默认不选（走自动规则），想指定再点
 */
@Composable
fun AddEntrySheet(
    onDismiss: () -> Unit,
    onSave: (ts: String, amount: Double, direction: String, counterparty: String,
             item: String, category: String?, note: String) -> Unit,
    today: String,
    custom: List<com.lai.shizhang.core.CustomCategory> = emptyList()
) {
    var amount by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf(DIR_OUT) }
    var date by remember { mutableStateOf(today) }
    var counterparty by remember { mutableStateOf("") }
    var item by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }

    val amountValue = amount.toDoubleOrNull() ?: 0.0
    val canSave = amountValue > 0

    Column(
        Modifier
            .fillMaxWidth()
            // 分类按池子分组后内容变长了，给到接近全屏，不然分类区总被截在折叠线外
            .fillMaxHeight(0.92f)
            .imePadding()
    ) {
        // 顶部：金额
        Column(Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))
            Text(
                "记一笔",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "¥",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp, end = 4.dp)
                )
                androidx.compose.foundation.text.BasicTextField(
                    value = amount,
                    onValueChange = { s ->
                        // 只留数字和一个小数点，最多两位小数
                        val cleaned = s.filter { it.isDigit() || it == '.' }
                        if (cleaned.count { it == '.' } <= 1) amount = cleaned
                    },
                    textStyle = MaterialTheme.typography.displaySmall.copy(
                        color = if (canSave) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    decorationBox = { inner ->
                        if (amount.isEmpty()) {
                            Text(
                                "0.00",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            )
                        }
                        inner()
                    }
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DirChip("支出", direction == DIR_OUT, Modifier.weight(1f)) { direction = DIR_OUT }
                DirChip("收入", direction == DIR_IN, Modifier.weight(1f)) { direction = DIR_IN }
                DirChip("不计收支", direction == DIR_NEUTRAL, Modifier.weight(1f)) { direction = DIR_NEUTRAL }
            }
        }

        Spacer(Modifier.height(14.dp))

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            // 日期
            Label("日期")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val yesterday = LocalDate.parse(today).minusDays(1).toString()
                SmallChip("今天", date == today) { date = today }
                SmallChip("昨天", date == yesterday) { date = yesterday }
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    textStyle = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(Modifier.height(14.dp))
            Label("商户 / 对方")
            OutlinedTextField(
                value = counterparty,
                onValueChange = { counterparty = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                placeholder = { Text("例如 湖南大学食堂", fontSize = 13.sp) },
                textStyle = MaterialTheme.typography.bodyMedium
            )

            Spacer(Modifier.height(12.dp))
            Label("买的是什么（可选）")
            OutlinedTextField(
                value = item,
                onValueChange = { item = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                placeholder = { Text("不填就用商户名", fontSize = 13.sp) },
                textStyle = MaterialTheme.typography.bodyMedium
            )

            Spacer(Modifier.height(14.dp))
            Label("分类（不选就自动判断）")
            CategoryPicker(
                selected = category,
                custom = custom,
                onSelect = { category = it }
            )

            Spacer(Modifier.height(14.dp))
            Label("备注（可选）")
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                textStyle = MaterialTheme.typography.bodyMedium
            )

            Spacer(Modifier.height(20.dp))
        }

        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (canSave) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable(enabled = canSave) {
                        // 日期是自由输入，可能被写成 2026-12-7 这种。
                        // 解析失败就当今天，总比塞进库里破坏按月分组好。
                        val safeDate = runCatching { LocalDate.parse(date).toString() }
                            .getOrDefault(today)
                        onSave(
                            "$safeDate 12:00:00",
                            amountValue,
                            direction,
                            counterparty.trim(),
                            item.trim(),
                            category,
                            note.trim()
                        )
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (canSave) "保存" else "输入金额",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (canSave) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        fontSize = 11.5.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun DirChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SmallChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) PoolColors.DailySoft else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) PoolColors.Daily else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
