package com.lai.shizhang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lai.shizhang.BuildConfig
import com.lai.shizhang.core.AiClient
import com.lai.shizhang.core.AiProviders
import com.lai.shizhang.core.BUCKET_DAILY
import com.lai.shizhang.core.BUCKET_FIXED
import com.lai.shizhang.core.BUCKET_FUN
import com.lai.shizhang.core.BUCKET_INCOME
import com.lai.shizhang.core.BudgetConfig
import com.lai.shizhang.core.MODE_DEFER
import com.lai.shizhang.core.MODE_ENVELOPE
import com.lai.shizhang.core.MODE_OFF

/**
 * 我的 —— 多级设置。
 *
 * 第一层只放四个入口，每项下面用一句话说清「现在是什么状态」，
 * 不用点进去就知道自己设了多少预算、用哪个模型。
 * 具体参数都在二级页里，改完不用一路返回，靠返回键/左上箭头逐层退。
 */
private enum class MorePage(val title: String) {
    ROOT("我的"),
    BUDGET("预算设置"),
    AI("AI 设置"),
    CATEGORIES("分类管理"),
    DATA("数据管理"),
    ABOUT("关于");

    companion object {
        fun of(id: String?): MorePage = when (id?.lowercase()) {
            "budget" -> BUDGET
            "ai" -> AI
            "categories", "category" -> CATEGORIES
            "data" -> DATA
            "about" -> ABOUT
            else -> ROOT
        }
    }
}

@Composable
fun MoreScreen(
    config: BudgetConfig,
    aiProviderId: String,
    aiBaseUrl: String,
    aiKey: String,
    aiModel: String,
    aiReasoning: String,
    totalCount: Int,
    demoCount: Int,
    customCategories: List<com.lai.shizhang.core.CustomCategory>,
    testState: String?,
    onSaveConfig: (BudgetConfig) -> Unit,
    onSaveAi: (providerId: String, baseUrl: String, apiKey: String, model: String, reasoning: String) -> Unit,
    onTestAi: (baseUrl: String, apiKey: String, model: String, reasoning: String) -> Unit,
    onPurgeDemo: () -> Unit,
    onAddCategory: (name: String, bucket: String, keywords: String) -> String?,
    onDeleteCategory: (name: String) -> Unit,
    onCategoryUsage: (name: String) -> Int,
    onCheckUpdate: () -> Unit,
    autoCheckUpdate: Boolean,
    onAutoCheckUpdateChange: (Boolean) -> Unit,
    updateSourceUrl: String,
    onUpdateSourceChange: (String) -> Unit,
    onImport: () -> Unit,
    onImportText: () -> Unit,
    onExport: () -> Unit,
    onClear: () -> Unit,
    /** 从外部直接打开某一层（深链 / 桌面快捷方式） */
    initialPage: String? = null
) {
    var page by remember { mutableStateOf(MorePage.of(initialPage)) }

    // 二级页返回：先回上一层，不直接退出 App
    BackHandler(enabled = page != MorePage.ROOT) { page = MorePage.ROOT }

    when (page) {
        MorePage.ROOT -> RootPage(
            config = config,
            aiProviderId = aiProviderId,
            aiModel = aiModel,
            totalCount = totalCount,
            customCount = customCategories.size,
            onOpen = { page = it }
        )

        MorePage.BUDGET -> SubPage(MorePage.BUDGET, onBack = { page = MorePage.ROOT }) {
            BudgetPage(config = config, onSave = onSaveConfig)
        }

        MorePage.AI -> SubPage(MorePage.AI, onBack = { page = MorePage.ROOT }) {
            AiPage(
                providerId = aiProviderId,
                baseUrl = aiBaseUrl,
                apiKey = aiKey,
                model = aiModel,
                reasoning = aiReasoning,
                testState = testState,
                onSave = onSaveAi,
                onTest = onTestAi
            )
        }

        MorePage.CATEGORIES -> SubPage(MorePage.CATEGORIES, onBack = { page = MorePage.ROOT }) {
            CategoriesPage(
                custom = customCategories,
                onAdd = onAddCategory,
                onDelete = onDeleteCategory,
                usage = onCategoryUsage
            )
        }

        MorePage.DATA -> SubPage(MorePage.DATA, onBack = { page = MorePage.ROOT }) {
            DataPage(
                totalCount = totalCount,
                demoCount = demoCount,
                onImport = onImport,
                onImportText = onImportText,
                onPurgeDemo = onPurgeDemo,
                onExport = onExport,
                onClear = onClear
            )
        }

        MorePage.ABOUT -> SubPage(MorePage.ABOUT, onBack = { page = MorePage.ROOT }) {
            AboutPage(
                onCheckUpdate = onCheckUpdate,
                autoCheck = autoCheckUpdate,
                onAutoCheckChange = onAutoCheckUpdateChange,
                sourceUrl = updateSourceUrl,
                onSourceChange = onUpdateSourceChange
            )
        }
    }
}

// ---------------------------------------------------------------- 第一层

@Composable
private fun RootPage(
    config: BudgetConfig,
    aiProviderId: String,
    aiModel: String,
    totalCount: Int,
    customCount: Int,
    onOpen: (MorePage) -> Unit
) {
    val provider = AiProviders.byId(aiProviderId)

    val modeLabel = when (config.rolloverMode) {
        MODE_ENVELOPE -> "结余进娱乐池"
        MODE_DEFER -> "结余加到明天"
        else -> "不结转"
    }
    val aiLabel = when {
        provider != null && aiModel.isNotBlank() -> "${provider.name} · $aiModel"
        provider != null -> provider.name
        aiModel.isNotBlank() -> aiModel
        else -> "未配置"
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(Modifier.padding(bottom = 6.dp)) {
                Text(
                    "我的",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    "共 $totalCount 笔记录 · 数据只存在这台手机上",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            PaperCard(Modifier.padding(0.dp)) {
                EntryRow(
                    icon = Icons.Rounded.Tune,
                    title = "预算设置",
                    subtitle = "月预算 ${money0(config.monthlyBudget)} · $modeLabel",
                    tint = PoolColors.Daily,
                    onClick = { onOpen(MorePage.BUDGET) }
                )
                Spacer(Modifier.height(6.dp))
                EntryRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "AI 设置",
                    subtitle = aiLabel,
                    tint = PoolColors.Fun,
                    onClick = { onOpen(MorePage.AI) }
                )
                Spacer(Modifier.height(6.dp))
                EntryRow(
                    icon = Icons.Rounded.Category,
                    title = "分类管理",
                    subtitle = if (customCount > 0) "自定义 $customCount 个 · 可增删" else "自定义分类与关键词",
                    tint = PoolColors.Income,
                    onClick = { onOpen(MorePage.CATEGORIES) }
                )
                Spacer(Modifier.height(6.dp))
                EntryRow(
                    icon = Icons.Rounded.Storage,
                    title = "数据管理",
                    subtitle = "导入账单 · 导出 CSV · 清空",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = { onOpen(MorePage.DATA) }
                )
                Spacer(Modifier.height(6.dp))
                EntryRow(
                    icon = Icons.Rounded.Info,
                    title = "关于",
                    subtitle = "版本 ${BuildConfig.VERSION_NAME}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = { onOpen(MorePage.ABOUT) }
                )
            }
        }
    }
}

@Composable
private fun EntryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                subtitle,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Icon(
            Icons.Rounded.ChevronRight, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp)
        )
    }
}

// ---------------------------------------------------------------- 二级页外壳

@Composable
private fun SubPage(
    page: MorePage,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.ArrowBack, null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                page.title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        content()
    }
}

// ---------------------------------------------------------------- 预算

@Composable
private fun BudgetPage(config: BudgetConfig, onSave: (BudgetConfig) -> Unit) {
    var budget by remember(config) { mutableStateOf(config.monthlyBudget.toInt().toString()) }
    var mode by remember(config) { mutableStateOf(config.rolloverMode) }
    var rate by remember(config) { mutableStateOf(config.rolloverRate.toString()) }
    var funCap by remember(config) { mutableStateOf(config.funCap.toInt().toString()) }
    var dailyCap by remember(config) { mutableStateOf(config.dailyCap.toInt().toString()) }
    var funCarry by remember(config) { mutableStateOf(config.funCarry) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PaperCard {
                SectionLabel("预算")
                Spacer(Modifier.height(12.dp))

                FieldLabel("每月日常预算（不含房租等固定支出）")
                NumberField(budget) { budget = it }
                Hint("系统会把它平均到当月每一天，得到「日额度」。")

                Spacer(Modifier.height(14.dp))
                FieldLabel("结余怎么处理")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip("转入娱乐池", mode == MODE_ENVELOPE, Modifier.weight(1f)) { mode = MODE_ENVELOPE }
                    ModeChip("加到明天", mode == MODE_DEFER, Modifier.weight(1f)) { mode = MODE_DEFER }
                    ModeChip("不结转", mode == MODE_OFF, Modifier.weight(1f)) { mode = MODE_OFF }
                }
                Hint(
                    when (mode) {
                        MODE_ENVELOPE -> "省下的钱进娱乐池，只有娱乐类支出能花。超支会从后面的结余里扣。"
                        MODE_DEFER -> "省下的钱直接加到明天的额度上，额度自己滚动。"
                        else -> "每天固定额度，用不完不累积。"
                    }
                )

                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        FieldLabel("转入比例")
                        DecimalField(rate) { rate = it }
                        Hint("1 = 全部")
                    }
                    Column(Modifier.weight(1f)) {
                        FieldLabel("单日额度上限")
                        NumberField(dailyCap) { dailyCap = it }
                        Hint("0 = 不限")
                    }
                }

                Spacer(Modifier.height(14.dp))
                FieldLabel("娱乐池上限")
                NumberField(funCap) { funCap = it }
                Hint("攒到上限就不再累积，防止余额膨胀到失去意义。0 = 无上限。")

                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "娱乐池余额跨月结转",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(checked = funCarry, onCheckedChange = { funCarry = it })
                }

                Spacer(Modifier.height(16.dp))
                PrimaryButton("保存预算设置") {
                    onSave(
                        BudgetConfig(
                            monthlyBudget = budget.toDoubleOrNull() ?: config.monthlyBudget,
                            rolloverMode = mode,
                            rolloverRate = (rate.toDoubleOrNull() ?: 1.0).coerceIn(0.0, 1.0),
                            funStart = config.funStart,
                            funCap = funCap.toDoubleOrNull() ?: 0.0,
                            dailyCap = dailyCap.toDoubleOrNull() ?: 0.0,
                            funCarry = funCarry
                        )
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- AI

@Composable
private fun AiPage(
    providerId: String,
    baseUrl: String,
    apiKey: String,
    model: String,
    reasoning: String,
    testState: String?,
    onSave: (String, String, String, String, String) -> Unit,
    onTest: (String, String, String, String) -> Unit
) {
    var provider by remember(providerId) { mutableStateOf(providerId) }
    var url by remember(baseUrl) { mutableStateOf(baseUrl) }
    var key by remember(apiKey) { mutableStateOf(apiKey) }
    var currentModel by remember(model) { mutableStateOf(model) }
    var effort by remember(reasoning) { mutableStateOf(reasoning) }

    val selected = AiProviders.byId(provider)
    val modelInfo = AiProviders.modelOf(provider, currentModel)

    // 选服务商时顺手把 url 和模型填好，用户只需要贴 Key
    fun pickProvider(id: String) {
        provider = id
        val p = AiProviders.byId(id) ?: return
        if (p.baseUrl.isNotEmpty()) url = p.baseUrl
        if (p.models.isNotEmpty()) currentModel = p.models.first().id
        else if (p.id == "custom") currentModel = ""
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PaperCard {
                SectionLabel("服务商")
                Spacer(Modifier.height(10.dp))

                AiProviders.ALL.forEach { p ->
                    val isSel = provider == p.id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSel) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .clickable { pickProvider(p.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                p.name,
                                fontSize = 13.5.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                p.note,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSel) {
                            Text(
                                "✓",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                }
            }
        }

        item {
            PaperCard {
                SectionLabel("模型")
                Spacer(Modifier.height(10.dp))

                val models = selected?.models ?: emptyList()
                if (models.isEmpty()) {
                    FieldLabel("模型名")
                    TextField(currentModel, { currentModel = it }, "例如 gpt-4o-mini、qwen2.5")
                    Hint("自定义服务需要自己填模型名。")
                } else {
                    models.forEach { m ->
                        val isSel = currentModel == m.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    if (isSel) PoolColors.DailySoft else Color.Transparent
                                )
                                .clickable { currentModel = m.id }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                m.label,
                                fontSize = 13.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            if (m.vision) {
                                Pill("可看图", PoolColors.Fun, PoolColors.FunSoft)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                if (modelInfo != null && !modelInfo.vision) {
                    Hint("这个模型只能读文字，发图片会报错。想拍账单就用带「可看图」的模型。")
                }
            }
        }

        item {
            PaperCard {
                SectionLabel("思考强度")
                Spacer(Modifier.height(4.dp))

                if (modelInfo?.thinking != true) {
                    Text(
                        "这个模型不需要（或不支持）设置思考强度，会自动用服务商的默认值。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "记账是从一句话里抽金额和分类，用不着长篇推理。关掉更快更省钱；" +
                            "只有在让它分析「这个月哪里花超了」这类问题时，调高才有意义。",
                        fontSize = 11.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiClient.REASON_LEVELS.forEach { level ->
                            ModeChip(
                                AiClient.reasonLabel(level),
                                effort == level,
                                Modifier.weight(1f)
                            ) { effort = level }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Hint(
                        when (effort) {
                            AiClient.REASON_OFF -> "默认。关掉思考模式，响应最快，日常记账够用。"
                            AiClient.REASON_LOW -> "轻量思考，稍微稳一点，速度影响不大。"
                            AiClient.REASON_HIGH -> "官方默认值。分析类问题更准，但记账会慢几秒。"
                            else -> "最重的一档，慢且贵，只适合复杂的统计追问。"
                        }
                    )
                }
            }
        }

        item {
            PaperCard {
                SectionLabel("接入")
                Spacer(Modifier.height(10.dp))

                FieldLabel("Base URL")
                TextField(url, { url = it }, "https://…")
                Hint("选内置服务商会自动填好；填到 /v1 结尾也可以，会自动补全路径。")

                Spacer(Modifier.height(12.dp))
                FieldLabel("API Key")
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    placeholder = {
                        Text(selected?.keyHint ?: "你的 API Key", fontSize = 13.sp)
                    },
                    textStyle = MaterialTheme.typography.bodyMedium
                )
                Hint("只存在这台手机上，除了你自己填的这个接口，不会发给别处。")

                Spacer(Modifier.height(16.dp))
                PrimaryButton("保存 AI 设置") { onSave(provider, url, key, currentModel, effort) }

                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("测试连接", Modifier.weight(1f)) {
                        onTest(url, key, currentModel, effort)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Hint("AI 只生成草稿。入账永远要你在对话里点「确认入账」——模型认错金额的概率不低，账本不该被悄悄写脏。")

                if (testState != null) {
                    Spacer(Modifier.height(10.dp))
                    val ok = testState.startsWith("✓")
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (ok) PoolColors.DailySoft else PoolColors.OverSoft
                            )
                            .padding(11.dp)
                    ) {
                        Text(
                            testState,
                            fontSize = 12.sp,
                            color = if (ok) PoolColors.Daily else PoolColors.Over
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 分类管理

@Composable
private fun CategoriesPage(
    custom: List<com.lai.shizhang.core.CustomCategory>,
    onAdd: (String, String, String) -> String?,
    onDelete: (String) -> Unit,
    usage: (String) -> Int
) {
    var name by remember { mutableStateOf("") }
    var bucket by remember { mutableStateOf(BUCKET_DAILY) }
    var keywords by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PaperCard {
                SectionLabel("分类决定什么")
                Spacer(Modifier.height(8.dp))
                Text(
                    "分类不只是个标签——它决定这笔钱从哪个池子扣：\n" +
                        "· 日常池：吃今天的额度\n" +
                        "· 娱乐池：花攒下来的娱乐金\n" +
                        "· 固定支出：单独统计，不占日额度",
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---------------------------------------------------- 新增
        item {
            PaperCard {
                SectionLabel("新增分类")
                Spacer(Modifier.height(10.dp))

                FieldLabel("分类名")
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(8); error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = { Text("例如 宠物、烟酒、摄影", fontSize = 13.sp) },
                    textStyle = MaterialTheme.typography.bodyMedium
                )

                Spacer(Modifier.height(12.dp))
                FieldLabel("算到哪个池子")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip(
                        "日常", bucket == BUCKET_DAILY,
                        Modifier.weight(1f)
                    ) { bucket = BUCKET_DAILY }
                    ModeChip(
                        "娱乐", bucket == BUCKET_FUN,
                        Modifier.weight(1f)
                    ) { bucket = BUCKET_FUN }
                    ModeChip(
                        "固定", bucket == BUCKET_FIXED,
                        Modifier.weight(1f)
                    ) { bucket = BUCKET_FIXED }
                }

                Spacer(Modifier.height(12.dp))
                FieldLabel("自动识别关键词（可选）")
                OutlinedTextField(
                    value = keywords,
                    onValueChange = { keywords = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = { Text("逗号分隔，例如 宠物医院,猫粮,狗粮", fontSize = 13.sp) },
                    textStyle = MaterialTheme.typography.bodyMedium
                )
                Hint("导入账单或 AI 记账时，命中这些词就自动归到这个分类。不填也能用，只是要手动选。")

                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, fontSize = 12.sp, color = PoolColors.Over)
                }

                Spacer(Modifier.height(14.dp))
                PrimaryButton("添加分类") {
                    val err = onAdd(name, bucket, keywords)
                    if (err == null) {
                        name = ""
                        keywords = ""
                        error = null
                    } else {
                        error = err
                    }
                }
            }
        }

        // ---------------------------------------------------- 自定义列表
        item {
            PaperCard {
                SectionLabel("自定义分类（${custom.size}）")
                Spacer(Modifier.height(8.dp))
                if (custom.isEmpty()) {
                    Text(
                        "还没有自定义分类。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    custom.forEach { c ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Swatch(bucketSoftOf(c.bucket), 8)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        c.name,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        bucketLabelOf(c.bucket),
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (c.keywords.isNotEmpty()) {
                                    Text(
                                        c.keywords.joinToString("、"),
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                            Text(
                                "删除",
                                fontSize = 12.sp,
                                color = PoolColors.Over,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { pendingDelete = c.name }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------- 内置分类
        item {
            PaperCard {
                SectionLabel("内置分类（不可删除）")
                Spacer(Modifier.height(8.dp))
                listOf(
                    BUCKET_DAILY to "日常池",
                    BUCKET_FUN to "娱乐池",
                    BUCKET_FIXED to "固定支出",
                    BUCKET_INCOME to "收入"
                ).forEach { (b, label) ->
                    val names = com.lai.shizhang.core.Categorize.TABLE
                        .filter { it.bucket == b }
                        .map { it.name }
                    if (names.isNotEmpty()) {
                        Row(Modifier.padding(vertical = 4.dp)) {
                            Text(
                                label,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(64.dp)
                            )
                            Text(
                                names.joinToString("、"),
                                fontSize = 11.5.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    val del = pendingDelete
    if (del != null) {
        val used = usage(del)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除「$del」？", fontSize = 16.sp) },
            text = {
                Text(
                    if (used > 0)
                        "已经有 $used 笔记录用了这个分类。删除后它们仍然保留，只是不再能选这个分类。"
                    else "这个分类还没有被用过。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(del)
                    pendingDelete = null
                }) { Text("删除", color = PoolColors.Over) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }
}

private fun bucketLabelOf(bucket: String): String = when (bucket) {
    BUCKET_FUN -> "娱乐池"
    BUCKET_FIXED -> "固定支出"
    BUCKET_INCOME -> "收入"
    else -> "日常池"
}

private fun bucketSoftOf(bucket: String): Color = when (bucket) {
    BUCKET_FUN -> PoolColors.Fun
    BUCKET_FIXED -> PoolColors.Fixed
    BUCKET_INCOME -> PoolColors.Income
    else -> PoolColors.Daily
}

// ---------------------------------------------------------------- 数据

@Composable
private fun DataPage(
    totalCount: Int,
    demoCount: Int,
    onImport: () -> Unit,
    onImportText: () -> Unit,
    onPurgeDemo: () -> Unit,
    onExport: () -> Unit,
    onClear: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 有示例数据时置顶提醒，给一个一键摘掉的口子
        if (demoCount > 0) {
            item {
                PaperCard(color = PoolColors.FunSoft) {
                    Text(
                        "检测到 $demoCount 笔示例数据",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PoolColors.Fun
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "这些是「载入示例」生成的假账，混在真实记录里会让额度和统计都不准。" +
                            "移除只删示例，真实账单和手动记的都不会动。",
                        fontSize = 11.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(PoolColors.Fun)
                            .clickable(onClick = onPurgeDemo)
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "移除这 $demoCount 笔示例数据",
                            fontSize = 13.sp,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item {
            PaperCard {
                SectionLabel("导入")
                Spacer(Modifier.height(4.dp))
                Text(
                    "支持微信 / 支付宝导出的 csv、xlsx、未加密 zip。重复导入会自动去重。",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("选择文件", Modifier.weight(1f), onImport)
                    SecondaryButton("粘贴文本", Modifier.weight(1f), onImportText)
                }
            }
        }

        item {
            PaperCard {
                SectionLabel("当前数据")
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("记录总数", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "$totalCount 笔",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Spacer(Modifier.height(12.dp))
                SecondaryButton("导出 CSV", Modifier.fillMaxWidth(), onExport)
            }
        }

        item {
            PaperCard {
                SectionLabel("危险操作")
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(PoolColors.OverSoft)
                        .clickable(onClick = onClear)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "清空全部数据",
                        fontSize = 13.sp,
                        color = PoolColors.Over,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 关于

@Composable
private fun AboutPage(
    onCheckUpdate: () -> Unit,
    autoCheck: Boolean,
    onAutoCheckChange: (Boolean) -> Unit,
    sourceUrl: String,
    onSourceChange: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PaperCard {
                SectionLabel("拾账")
                Spacer(Modifier.height(8.dp))
                Text(
                    "把月预算拆成「今天能花多少」，每天没花完的钱攒进娱乐池。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(onClick = onCheckUpdate)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "检查更新",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Hint("更新来自 GitHub Releases：查到新版会在应用内提示并下载，不需要重装。")
            }
        }

        item {
            PaperCard {
                SectionLabel("更新")
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "启动时自动检查更新",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (autoCheck) "打开 App 时静默查一次，有新版会弹窗问你"
                            else "不自动查，只有你点「检查更新」时才查",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = autoCheck, onCheckedChange = onAutoCheckChange)
                }
                Spacer(Modifier.height(10.dp))
                Hint("无论开关如何，更新都不会自动安装——必须你在弹窗里点「下载并安装」。")

                Spacer(Modifier.height(14.dp))
                DividerLine()
                Spacer(Modifier.height(12.dp))

                var src by remember(sourceUrl) { mutableStateOf(sourceUrl) }
                FieldLabel("自建更新源（可选）")
                OutlinedTextField(
                    value = src,
                    onValueChange = { src = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = { Text("https://shizhang-updates.xxx.workers.dev", fontSize = 12.5.sp) },
                    textStyle = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("保存更新源", Modifier.weight(1f)) { onSourceChange(src) }
                    SecondaryButton("用 GitHub", Modifier.weight(1f)) {
                        src = ""
                        onSourceChange("")
                    }
                }
                Hint("填了就先从你自己的 Cloudflare 分发读清单（快、稳定）；拉不到会自动回落到 GitHub。留空 = 只用 GitHub。")
            }
        }

        item {
            PaperCard {
                SectionLabel("账单从哪来")
                Spacer(Modifier.height(8.dp))
                Text(
                    "微信：我 → 服务 → 钱包 → 账单 → ⋯ → 下载账单 → 「用于个人对账」，\n" +
                        "会收到一个 xlsx 文件。\n\n" +
                        "支付宝：我的 → 账单 → ⋯ → 开具交易流水证明 → 「用于个人对账」，\n" +
                        "邮箱会收到带密码的 zip。手机解不了密码包，请在电脑上解压后再导入里面的 csv / xlsx。",
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            PaperCard {
                SectionLabel("数据")
                Spacer(Modifier.height(8.dp))
                Text(
                    "全部存在本机 SQLite（应用私有目录），不上传、不需要账号。\n" +
                        "卸载 App 数据会一起没掉，重要数据请先导出 CSV。",
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 小组件

@Composable
private fun FieldLabel(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 5.dp)
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        fontSize = 10.5.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() }) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun DecimalField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() || c == '.' }) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun TextField(value: String, onChange: (String) -> Unit, placeholder: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        placeholder = { Text(placeholder, fontSize = 13.sp) },
        textStyle = MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun ModeChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.primary)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 13.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 12.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium
        )
    }
}
