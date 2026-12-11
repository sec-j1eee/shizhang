package com.lai.shizhang.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lai.shizhang.core.AiClient

/**
 * 一条消息。records 非空表示这条 AI 回复里带了要入账的数据，
 * 需要用户点一下确认才真的写进账本——AI 不能替用户做账，
 * 但可以把它当草稿。
 */
data class ChatMsg(
    val role: String, // "user" | "assistant"
    val text: String,
    val records: List<AiClient.Record> = emptyList(),
    val error: Boolean = false,
    val saved: Boolean = false,
    /**
     * 模型的原始输出（就是那段 JSON 字符串本身）。
     *
     * 为什么要留着：回放历史时如果只放「记好了」这句人话，模型看到的历史里
     * 全是纯文本，几轮之后就开始模仿这个格式，慢慢不吐 records 了。
     * 回放原文才能让它一直看到正确范例。
     */
    val raw: String? = null,
    /** 用户发的图（已压缩的 JPEG 字节），用于在气泡里回显 */
    val images: List<ByteArray> = emptyList()
)

/** 单条消息最多带几张图。太多会顶爆请求体，也没必要 */
const val MAX_IMAGES = 5

@Composable
fun ChatScreen(
    messages: List<ChatMsg>,
    input: String,
    busy: Boolean,
    aiConfigured: Boolean,
    pendingImages: List<ByteArray>,
    visionSupported: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onConfirmRecords: (ChatMsg) -> Unit,
    onOpenSettings: () -> Unit,
    onPickImage: () -> Unit,
    onRemoveImage: (Int) -> Unit,
    onClearChat: () -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, busy) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "AI 记账",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    "说一句话记账，或者发账单截图（最多 $MAX_IMAGES 张）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (messages.isNotEmpty()) {
                Text(
                    "清空",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onClearChat)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        if (!aiConfigured) {
            Box(Modifier.padding(16.dp)) {
                PaperCard(color = PoolColors.FunSoft) {
                    Text(
                        "还没配置 AI",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PoolColors.Fun
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "填一个 API Key 就能用了。支持任何 OpenAI 兼容接口：DeepSeek、Agnes、OpenCode Go、本地 Ollama 都行。",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(PoolColors.Fun)
                            .clickable(onClick = onOpenSettings)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("去设置", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
                        EmptyHint("试试这样说：")
                        SuggestionRow(listOf("午饭 32", "打车 18", "这个月还剩多少", "刚才那笔不对"))
                    }
                }
            }
            items(messages.size) { idx ->
                val msg = messages[idx]
                MessageBubble(
                    msg = msg,
                    onConfirm = { onConfirmRecords(msg) }
                )
            }
            if (busy) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "想一想…",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            // 拍照记账：一次可以选多张
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (pendingImages.isNotEmpty()) PoolColors.FunSoft
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable(enabled = !busy, onClick = onPickImage),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.AddPhotoAlternate,
                    null,
                    tint = if (pendingImages.isNotEmpty()) PoolColors.Fun
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(8.dp))

            Column(Modifier.weight(1f)) {
                // 已选待发的图片：横排缩略图，每张可单独移除
                if (pendingImages.isNotEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .padding(8.dp)
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pendingImages.forEachIndexed { index, bytes ->
                                Box {
                                    Thumb(bytes, 54)
                                    Box(
                                        Modifier
                                            .size(18.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(Color(0xCC000000))
                                            .clickable { onRemoveImage(index) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close, null,
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when {
                                !visionSupported -> "当前模型看不了图，去「我的 → AI 设置」换个带「可看图」的"
                                pendingImages.size == 1 -> "1 张图 · 可以补充一句说明，也可以直接发"
                                else -> "${pendingImages.size} 张图 · 一张图里有多笔会一起识别"
                            },
                            fontSize = 11.sp,
                            color = if (visionSupported) MaterialTheme.colorScheme.onSurfaceVariant
                            else PoolColors.Over
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            if (pendingImages.isNotEmpty()) "可以补充一句，比如「这是昨天的晚饭」"
                            else "说一句话，或者问点什么",
                            fontSize = 13.5.sp
                        )
                    },
                    shape = RoundedCornerShape(22.dp),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    textStyle = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(Modifier.width(8.dp))
            val canSend = (input.isNotBlank() || pendingImages.isNotEmpty()) && !busy
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (canSend) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable(enabled = canSend, onClick = onSend),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Send,
                    null,
                    tint = if (canSend) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

/** 把 JPEG 字节画成缩略图 */
@Composable
private fun Thumb(bytes: ByteArray, size: Int) {
    val bmp = remember(bytes) {
        runCatching { android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
    }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "账单图片",
            modifier = Modifier
                .size(size.dp)
                .clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
    }
}

@Composable
private fun SuggestionRow(items: List<String>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { text ->
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: ChatMsg, onConfirm: () -> Unit) {
    val isUser = msg.role == "user"
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            Modifier
                .fillMaxWidth(if (isUser) 0.86f else 0.92f)
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp
                    )
                )
                .background(
                    when {
                        isUser -> MaterialTheme.colorScheme.primaryContainer
                        msg.error -> PoolColors.OverSoft
                        else -> MaterialTheme.colorScheme.surface
                    }
                )
                .padding(13.dp)
        ) {
            if (msg.images.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    msg.images.forEach { bytes ->
                        Thumb(bytes, 120)
                    }
                }
                if (msg.text.isNotBlank()) Spacer(Modifier.height(8.dp))
            }

            if (msg.text.isNotBlank()) {
                Text(
                    msg.text,
                    fontSize = 13.5.sp,
                    color = if (msg.error) PoolColors.Over else MaterialTheme.colorScheme.onSurface
                )
            }

            if (msg.records.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                msg.records.forEach { r ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            (r.counterparty.ifBlank { r.item }).take(14) + " · " + r.category,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            (if (r.direction == "in") "+" else if (r.direction == "neutral") "" else "-") +
                                money(r.amount),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (msg.saved) {
                    Text(
                        "✓ 已入账",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = PoolColors.Daily
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(PoolColors.Daily)
                            .clickable(onClick = onConfirm)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "确认入账 ${msg.records.size} 笔",
                            fontSize = 13.sp,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
