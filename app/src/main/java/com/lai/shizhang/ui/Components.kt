package com.lai.shizhang.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

// ---------------------------------------------------------------- 数字与日期

/** 金额格式化：带千分位，默认两位小数 */
fun money(value: Double, decimals: Int = 2): String {
    val safe = if (value.isNaN() || value.isInfinite()) 0.0 else value
    return String.format(Locale.CHINA, "%,.${decimals}f", safe)
}

fun money0(value: Double): String = money(value, 0)

/** ¥ 与数字之间留一点空隙，视觉上不挤 */
@Composable
fun MoneyLarge(
    value: Double,
    color: Color = MaterialTheme.colorScheme.onBackground,
    prefix: String = "¥",
    size: Int = 42
) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            prefix,
            fontSize = (size * 0.5).sp,
            fontWeight = FontWeight.Medium,
            color = color.copy(alpha = 0.75f),
            modifier = Modifier.padding(bottom = (size * 0.16).dp, end = 2.dp)
        )
        Text(
            money(value),
            fontSize = size.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            letterSpacing = (-1.2).sp
        )
    }
}

fun chineseMonthLabel(month: String): String {
    val ym = YearMonth.parse(month)
    return "${ym.year} 年 ${ym.monthValue} 月"
}

fun weekdayCn(date: String): String {
    val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return ""
    return "周" + listOf("一", "二", "三", "四", "五", "六", "日")[d.dayOfWeek.value - 1]
}

fun friendlyDate(date: String, today: String): String {
    val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    val t = runCatching { LocalDate.parse(today) }.getOrNull() ?: return date
    return when (d) {
        t -> "今天"
        t.minusDays(1) -> "昨天"
        t.minusDays(2) -> "前天"
        else -> "${d.monthValue} 月 ${d.dayOfMonth} 日"
    }
}

// ---------------------------------------------------------------- 容器

@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = color,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outlineVariant
        ),
        shadowElevation = 0.dp
    ) {
        Column(Modifier.padding(18.dp)) { content() }
    }
}

@Composable
fun SectionLabel(text: String, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium
        )
        trailing?.invoke()
    }
}

@Composable
fun Pill(
    text: String,
    color: Color,
    background: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = color,
            maxLines = 1
        )
    }
}

@Composable
fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text, fontSize = 12.5.sp, color = fg, fontWeight = FontWeight.Medium)
    }
}

// ---------------------------------------------------------------- 图形

/**
 * 今日额度环。
 * 用进度而不是数字来表达「今天还剩多少」——余光扫一眼就知道，不用读数字。
 * 超过 100% 变红并把环填满。
 */
@Composable
fun QuotaRing(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color,
    trackColor: Color,
    label: String,
    sub: String
) {
    val clamped = progress.coerceIn(0f, 1f)
    val over = progress > 1f
    val shown = if (over) 1f else clamped

    Box(modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(112.dp)) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (shown > 0f) {
                drawArc(
                    color = if (over) PoolColors.Over else color,
                    startAngle = -90f,
                    sweepAngle = 360f * shown,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            Text(sub, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 细进度条，可带一个「理想进度」标记 */
@Composable
fun ThinBar(
    progress: Float,
    color: Color,
    trackColor: Color,
    markerAt: Float? = null,
    height: Int = 9,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(height.dp)
                .clip(RoundedCornerShape(50))
                .background(color)
        )
        if (markerAt != null) {
            Box(
                Modifier
                    .fillMaxWidth(markerAt.coerceIn(0f, 1f))
                    .height(height.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    Modifier
                        .size(width = 2.dp, height = (height + 7).dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                )
            }
        }
    }
}

@Composable
fun StatCell(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color? = null) {
    Column(modifier) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor ?: MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
fun DividerLine() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

@Composable
fun EmptyHint(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 30.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** 分类圆点 */
@Composable
fun Swatch(color: Color, size: Int = 9) {
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color)
    )
}
