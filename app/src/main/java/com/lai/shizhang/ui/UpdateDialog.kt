package com.lai.shizhang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lai.shizhang.core.UpdateChecker

/** 更新流程的几种状态，UI 只认这个 */
sealed interface UpdateUi {
    data class Available(val info: UpdateChecker.UpdateInfo, val current: String) : UpdateUi
    data class Downloading(
        val info: UpdateChecker.UpdateInfo,
        val downloaded: Long,
        val total: Long,
        /** 当前用的下载源，比如「国内镜像 1」 */
        val source: String = ""
    ) : UpdateUi
    data class Failed(val message: String) : UpdateUi
}

/**
 * 更新弹窗。
 *
 * 刻意不做「强制更新」：这是个本地记账工具，用户可能正在地铁上没网，
 * 拦着不让用只会招人烦。所以永远给「稍后」。
 */
@Composable
fun UpdateDialog(
    state: UpdateUi,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onRetry: () -> Unit
) {
    when (state) {
        is UpdateUi.Available -> AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Column {
                    Text("发现新版本 ${state.info.tag}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "当前 ${state.current} · ${formatSize(state.info.sizeBytes)}",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (state.info.notes.isBlank()) {
                        Text("这次更新没有写说明。", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(
                            cleanNotes(state.info.notes),
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "下载后系统会问你是否安装；签名一致才能覆盖升级，不会丢数据。",
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onDownload) { Text("下载并安装") }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("稍后") }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )

        is UpdateUi.Downloading -> {
            val pct = if (state.total > 0) {
                (state.downloaded.toFloat() / state.total * 100).toInt().coerceIn(0, 100)
            } else 0
            AlertDialog(
                onDismissRequest = { /* 下载中不允许取消，避免半截包 */ },
                title = { Text("正在下载 ${state.info.tag}", fontSize = 16.sp) },
                text = {
                    Column {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(if (state.total > 0) pct / 100f else 0f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(PoolColors.Daily)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (state.total > 0)
                                "$pct%  ·  ${formatProgress(state.downloaded)} / ${formatSize(state.total)}"
                            else "已下载 ${formatProgress(state.downloaded)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (state.source.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "来源：${state.source}（失败会自动换源）",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {}, enabled = false) { Text("下载中…") }
                },
                containerColor = MaterialTheme.colorScheme.surface
            )
        }

        is UpdateUi.Failed -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("更新失败", fontSize = 16.sp) },
            text = {
                Text(
                    state.message,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = onRetry) { Text("重试") }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("关闭") }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes <= 0 -> "未知大小"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
}

/** 已下载字节：0 要说「0 KB」，不能沿用「未知大小」 */
private fun formatProgress(bytes: Long): String =
    if (bytes < 1024 * 1024) "${bytes / 1024} KB" else String.format("%.1f MB", bytes / 1024.0 / 1024.0)

/** GitHub release 的正文是 markdown，这里只做最小清理，够读就行 */
private fun cleanNotes(raw: String): String =
    raw.replace("\r\n", "\n")
        .lines()
        .joinToString("\n") { line ->
            line.trimEnd()
                .removePrefix("### ")
                .removePrefix("## ")
                .removePrefix("# ")
                .replace("**", "")
        }
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
