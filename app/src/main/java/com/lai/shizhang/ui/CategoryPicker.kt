package com.lai.shizhang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.lai.shizhang.core.BUCKET_DAILY
import com.lai.shizhang.core.BUCKET_FIXED
import com.lai.shizhang.core.BUCKET_FUN
import com.lai.shizhang.core.BUCKET_INCOME
import com.lai.shizhang.core.Categorize
import com.lai.shizhang.core.CustomCategory

/**
 * 分类选择器。
 *
 * 上一版把所有分类平铺成一行横向滚动，问题是**看不出选了它会怎样**。
 * 这个 App 的核心是双池预算——「餐饮」吃今天额度、「电影」吃攒下的娱乐金、
 * 「房租」根本不进预算。分类不是标签，它决定这笔钱从哪个池子扣。
 *
 * 所以这里按池子分组，每组带一句说明和对应颜色。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryPicker(
    selected: String?,
    custom: List<CustomCategory>,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val names = Categorize.allNames(custom)

    // 内置的「其他」是兜底，放日常池；「退款」不计入
    val groups = listOf(
        Triple(BUCKET_DAILY, "日常池", "从今天的额度里扣"),
        Triple(BUCKET_FUN, "娱乐池", "从攒下的娱乐金里扣"),
        Triple(BUCKET_FIXED, "固定支出", "单独统计，不占日额度"),
        Triple("ignore", "不计入", "转账、还款、退款"),
        Triple(BUCKET_INCOME, "收入", "进账，不影响支出额度")
    )

    Column(modifier) {
        groups.forEach { (bucket, title, hint) ->
            val items = names.filter { name ->
                val b = if (name == "退款") "ignore" else Categorize.bucketOf(name, custom)
                b == bucket
            }
            if (items.isEmpty()) return@forEach

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(bucketDot(bucket))
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    title,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    hint,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                items.forEach { name ->
                    CategoryChip(name, name == selected) {
                        onSelect(if (name == selected) null else name)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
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

private fun bucketDot(bucket: String): Color = when (bucket) {
    BUCKET_FUN -> PoolColors.Fun
    BUCKET_FIXED -> PoolColors.Fixed
    "ignore" -> Color(0xFF8A8578)
    BUCKET_INCOME -> PoolColors.Income
    else -> PoolColors.Daily
}

/** 分类对应的池子说明，用在别处（比如详情页） */
fun bucketHint(bucket: String): String = when (bucket) {
    BUCKET_FUN -> "娱乐池"
    BUCKET_FIXED -> "固定支出"
    "ignore" -> "不计入"
    BUCKET_INCOME -> "收入"
    else -> "日常池"
}
