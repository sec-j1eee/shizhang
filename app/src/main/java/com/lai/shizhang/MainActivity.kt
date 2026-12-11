package com.lai.shizhang

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.lai.shizhang.core.UpdateChecker
import com.lai.shizhang.ui.UpdateDialog
import com.lai.shizhang.ui.UpdateUi
import com.lai.shizhang.core.AiClient
import com.lai.shizhang.core.AiProviders
import com.lai.shizhang.core.BillParser
import com.lai.shizhang.core.Budget
import com.lai.shizhang.core.Demo
import com.lai.shizhang.core.ImageUtil
import com.lai.shizhang.data.MonthView
import com.lai.shizhang.data.Store
import com.lai.shizhang.ui.AddEntrySheet
import com.lai.shizhang.ui.ChatMsg
import com.lai.shizhang.ui.ChatScreen
import com.lai.shizhang.ui.LedgerScreen
import com.lai.shizhang.ui.MAX_IMAGES
import com.lai.shizhang.ui.MoreScreen
import com.lai.shizhang.ui.ShiZhangTheme
import com.lai.shizhang.ui.TodayScreen
import com.lai.shizhang.ui.money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)

        // 支持从外部直接打开某个标签：
        //   adb shell am start -n <包名>/com.lai.shizhang.MainActivity --es tab ledger
        val startTab = intent?.getStringExtra("tab")?.lowercase()
        val startMorePage = intent?.getStringExtra("morePage")
        val startAddEntry = intent?.getBooleanExtra("addEntry", false) == true
        val startAutoUpdate = intent?.getBooleanExtra("autoUpdate", false) == true

        // 只在 debug 包里认这几个开关，避免正式版被外部数据塞满
        // 截图用：先清空再灌示例，拍完把数据库还原即可
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("wipeData", false) == true) {
            Store.clearAll()
        }
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("seedDemo", false) == true) {
            if (Store.totalCount() == 0) Store.insertTxns(Demo.build())
            // 示例流水是按月预算 ¥3800 造的。沿用用户自己的预算（比如 2000）会算成
            // 天天超支、娱乐池巨额透支，演示截图完全没法看。所以给演示配一套参数。
            Store.saveConfig(
                Store.config().copy(
                    monthlyBudget = 3800.0,
                    rolloverMode = "envelope",
                    rolloverRate = 1.0,
                    funCap = 3000.0,
                    funStart = 0.0,
                    dailyCap = 0.0
                )
            )
        }
        // 调试用：临时指定更新源（比如本地 wrangler dev 的 http://127.0.0.1:8787）
        if (BuildConfig.DEBUG && intent?.hasExtra("updateSource") == true) {
            Store.setUpdateSourceUrl(intent.getStringExtra("updateSource") ?: "")
        }

        // 测速探针：在真机上量各下载源的速度（不下载整个包）
        if (BuildConfig.DEBUG && intent?.hasExtra("probeUrl") == true) {
            val url = intent.getStringExtra("probeUrl") ?: ""
            Thread {
                UpdateChecker.sources(url).forEach { s ->
                    val bps = UpdateChecker.probe(s.url)
                    android.util.Log.i(
                        "SHIZHANG_TEST",
                        "probe ${s.label}: ${if (bps > 0) "${bps / 1024} KB/s" else "失败"}"
                    )
                }
                val (best, speed) = UpdateChecker.pickFastest(url)
                android.util.Log.i("SHIZHANG_TEST", "选中 ${best.label}  ${speed / 1024} KB/s")
            }.start()
        }
        // 更新探针：只查不发，验证 GitHub API 解析和版本比较
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("checkUpdate", false) == true) {
            Thread {
                val src = Store.updateSourceUrl()
                val info = runCatching { UpdateChecker.fetchLatestSmart(src) }.getOrNull()
                android.util.Log.i(
                    "SHIZHANG_TEST",
                    "update source=${src.ifBlank { "GitHub" }} latest=${info?.tag} size=${info?.sizeBytes} " +
                        "apk=${info?.apkName} newer=${info?.let { UpdateChecker.isNewer(it.version, BuildConfig.VERSION_NAME) }} " +
                        "current=${BuildConfig.VERSION_NAME}"
                )
            }.start()
        }
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("selfTest", false) == true) {
            Thread { com.lai.shizhang.core.SelfTest.run() }.start()
        }
        // 误点「载入示例」后，只清掉示例数据，不碰真实账目
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("purgeDemo", false) == true) {
            Thread {
                val removed = Store.purgeDemo()
                android.util.Log.i(
                    "SHIZHANG_TEST",
                    "purgeDemo removed=$removed remaining=${Store.totalCount()}"
                )
            }.start()
        }
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("aiProbe", false) == true) {
            // 用真实接口跑一段对话，验证「只说话不给记录」是否修好
            val forceNoStructured = intent.getBooleanExtra("noStructured", false)
            Thread {
                val pid = Store.effectiveProviderId()
                val info = AiProviders.modelOf(pid, Store.aiModel())
                com.lai.shizhang.core.SelfTest.runAiProbe(
                    baseUrl = Store.aiBaseUrl(),
                    apiKey = Store.aiApiKey(),
                    model = Store.aiModel(),
                    reasoning = Store.aiReasoning(),
                    thinking = info?.thinking ?: false,
                    structured = if (forceNoStructured) false else (info?.structuredOutput ?: false)
                )
            }.start()
        }

        setContent {
            ShiZhangTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppRoot(startTab, startMorePage, startAddEntry, startAutoUpdate)
                }
            }
        }
    }
}

private enum class Tab(val label: String) {
    TODAY("今天"), LEDGER("账本"), CHAT("AI 记账"), MORE("我的")
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AppRoot(
    startTab: String? = null,
    startMorePage: String? = null,
    startAddEntry: Boolean = false,
    startAutoUpdate: Boolean = false
) {    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var tab by remember {
        mutableStateOf(
            when (startTab) {
                "ledger" -> Tab.LEDGER
                "chat", "ai" -> Tab.CHAT
                "more", "me" -> Tab.MORE
                else -> Tab.TODAY
            }
        )
    }
    var month by remember { mutableStateOf(Budget.today().substring(0, 7)) }
    var version by remember { mutableIntStateOf(0) }
    var bucketFilter by remember { mutableStateOf<String?>(null) }

    val view: MonthView = remember(month, version) { Store.buildMonthView(month) }
    val config = remember(version) { Store.config() }
    val demoCount = remember(version) { Store.demoCount() }
    val customCats = remember(version) { Store.customCategories() }
    val providerId = remember(version) { Store.effectiveProviderId() }
    val aiModelId = remember(version) { Store.aiModel() }
    val modelInfo = remember(providerId, aiModelId) { AiProviders.modelOf(providerId, aiModelId) }
    val visionSupported = modelInfo?.vision ?: false
    val thinkingSupported = modelInfo?.thinking ?: false

    // ---------------------------------------------------------- 聊天状态
    // 从本地恢复，避免被杀后台后对话清空——那会让用户觉得「它把前面忘了」
    val messages = remember {
        mutableStateListOf<ChatMsg>().apply { addAll(loadChatFromStore()) }
    }
    var chatInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val pendingImages = remember { mutableStateListOf<ByteArray>() }
    var testState by remember { mutableStateOf<String?>(null) }

    // 有变化就落盘（掉图是故意的：图片只活在当前会话里，不往 prefs 里塞 base64）
    LaunchedEffect(messages.size, messages.lastOrNull()?.saved) {
        saveChatToStore(messages)
    }

    // ---------------------------------------------------------- 选图（多张）
    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_IMAGES)
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val compressed = withContext(Dispatchers.IO) {
                uris.mapNotNull { ImageUtil.compress(context, it) }
            }
            if (compressed.isEmpty()) {
                snackbar.showSnackbar("这些图读不出来，换几张试试")
            } else {
                val room = MAX_IMAGES - pendingImages.size
                pendingImages.addAll(compressed.take(room.coerceAtLeast(0)))
                if (compressed.size > room) {
                    snackbar.showSnackbar("最多 $MAX_IMAGES 张，多的没加进来")
                }
            }
        }
    }

    // ---------------------------------------------------------- 导入 / 导出
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    val name = uri.lastPathSegment ?: "账单"
                    val parsed = BillParser.parse(bytes, name)
                    val stats = if (parsed.rows.isNotEmpty()) Store.insertTxns(parsed.rows) else null
                    parsed to stats
                }
            }
            result.onSuccess { (parsed, stats) ->
                val msg = when {
                    stats == null -> parsed.warnings.firstOrNull() ?: "没能解析出交易"
                    stats.inserted == 0 && stats.duplicated > 0 -> "这 ${stats.duplicated} 笔都已经记过了"
                    stats.inserted > 0 -> "导入 ${stats.inserted} 笔" +
                        if (stats.duplicated > 0) "，跳过 ${stats.duplicated} 笔重复" else ""
                    else -> "没有新增交易"
                }
                snackbar.showSnackbar(msg)
                if (stats != null && stats.inserted > 0) {
                    val firstMonth = parsed.rows.firstOrNull()?.month
                    if (firstMonth != null && firstMonth != month) month = firstMonth
                    version++
                }
            }.onFailure {
                snackbar.showSnackbar("导入失败：${it.message}")
            }
        }
    }

    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val csv = StringBuilder("\uFEFF")
                    csv.append("时间,金额,收/支,交易对方,商品,分类,池子,支付方式,来源,备注\n")
                    Store.listTxns(view.month, 100000).forEach { t ->
                        csv.append(
                            listOf(
                                t.ts,
                                String.format("%.2f", t.amount),
                                if (t.direction == "in") "收入" else if (t.direction == "neutral") "不计" else "支出",
                                t.counterparty, t.item, t.category, t.bucket, t.payMethod, t.source, t.note
                            ).joinToString(",") { esc(it) }
                        ).append('\n')
                    }
                    context.contentResolver.openOutputStream(uri)!!.use {
                        it.write(csv.toString().toByteArray(Charsets.UTF_8))
                    }
                    true
                }.getOrDefault(false)
            }
            snackbar.showSnackbar(if (ok) "已导出" else "导出失败")
        }
    }

    var showPasteDialog by remember { mutableStateOf(false) }
    var showAddEntry by remember { mutableStateOf(startAddEntry) }

    // ---------------------------------------------------------- 应用内更新
    var updateUi by remember { mutableStateOf<UpdateUi?>(null) }
    var lastUpdateInfo by remember { mutableStateOf<UpdateChecker.UpdateInfo?>(null) }

    fun doCheck(silent: Boolean) {
        scope.launch {
            val custom = Store.updateSourceUrl()
            val info = withContext(Dispatchers.IO) { UpdateChecker.fetchLatestSmart(custom) }
            val current = BuildConfig.VERSION_NAME
            when {
                info == null -> if (!silent) snackbar.showSnackbar("检查失败：连不上更新服务器")
                UpdateChecker.isNewer(info.version, current) -> {
                    // 自动检查时，用户对同一版本点过「稍后」就不再打扰
                    if (!silent || Store.skippedVersion() != info.tag) {
                        lastUpdateInfo = info
                        updateUi = UpdateUi.Available(info, current)
                    }
                }
                else -> if (!silent) snackbar.showSnackbar("已是最新版本 v$current")
            }
        }
    }

    fun startDownload(info: UpdateChecker.UpdateInfo) {
        lastUpdateInfo = info
        updateUi = UpdateUi.Downloading(info, 0, info.sizeBytes)
        scope.launch {
            val apk = java.io.File(context.cacheDir, "update.apk")
            apk.delete()
            val ok = withContext(Dispatchers.IO) {
                UpdateChecker.downloadWithFallback(
                    apkUrl = info.apkUrl,
                    dest = apk,
                    expectedSize = info.sizeBytes,
                    onSource = { src ->
                        updateUi = UpdateUi.Downloading(info, 0, info.sizeBytes, src.label)
                    }
                ) { got, total ->
                    // 快照写是线程安全的，直接在下载线程里推进度
                    updateUi = UpdateUi.Downloading(
                        info, got,
                        if (total > 0) total else info.sizeBytes,
                        (updateUi as? UpdateUi.Downloading)?.source ?: ""
                    )
                }
            }
            if (!ok || !apk.exists()) {
                updateUi = UpdateUi.Failed("下载失败，检查一下网络再试。")
                return@launch
            }
            val launched = installApk(context, apk)
            updateUi = null
            if (!launched) {
                snackbar.showSnackbar("请先允许「安装未知应用」，再点一次更新")
            }
        }
    }

    // 启动时静默查一次
    LaunchedEffect(Unit) {
        if (Store.autoCheckUpdates()) doCheck(silent = true)
    }

    // 调试用：自动走完「查→下→装」，方便在没有触控权限的环境里验证链路
    LaunchedEffect(Unit) {
        if (BuildConfig.DEBUG && startAutoUpdate) {
            val info = withContext(Dispatchers.IO) {
                UpdateChecker.fetchLatestSmart(Store.updateSourceUrl())
            }
            if (info != null && UpdateChecker.isNewer(info.version, BuildConfig.VERSION_NAME)) {
                startDownload(info)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            // 手动记账入口：只在能看账的两页出现，AI 页有自己的输入框
            if (tab == Tab.TODAY || tab == Tab.LEDGER) {
                FloatingActionButton(
                    onClick = { showAddEntry = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Rounded.Add, "记一笔")
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                val items = listOf(
                    Triple(Tab.TODAY, Icons.Rounded.Today, "今天"),
                    Triple(Tab.LEDGER, Icons.Rounded.ReceiptLong, "账本"),
                    Triple(Tab.CHAT, Icons.Rounded.AutoAwesome, "AI"),
                    Triple(Tab.MORE, Icons.Rounded.Person, "我的")
                )
                items.forEach { (t, icon, label) ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(icon, null) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (tab) {
                Tab.TODAY -> TodayScreen(
                    view = view,
                    onPrevMonth = { month = Budget.shiftMonth(month, -1) },
                    onNextMonth = { month = Budget.shiftMonth(month, 1) },
                    onBackToNow = { month = Budget.today().substring(0, 7) },
                    onOpenImport = { pickFile.launch(arrayOf("*/*")) }
                )

                Tab.LEDGER -> LedgerScreen(
                    view = view,
                    bucketFilter = bucketFilter,
                    custom = customCats,
                    onBucketFilter = { bucketFilter = it },
                    onCategoryChange = { tx, cat ->
                        Store.updateCategory(tx.id, cat)
                        version++
                        scope.launch { snackbar.showSnackbar("已改为「$cat」") }
                    },
                    onRememberMerchant = { tx, cat ->
                        val keyword = tx.counterparty.ifBlank { tx.item }
                        if (keyword.isBlank()) {
                            scope.launch { snackbar.showSnackbar("这笔没有商家名，记不住") }
                        } else {
                            Store.addRule(keyword, cat)
                            version++
                            scope.launch { snackbar.showSnackbar("以后「$keyword」自动归到 $cat") }
                        }
                    },
                    onDelete = { tx ->
                        Store.deleteTxn(tx.id)
                        version++
                        scope.launch { snackbar.showSnackbar("已删除") }
                    }
                )

                Tab.CHAT -> ChatScreen(
                    messages = messages,
                    input = chatInput,
                    busy = busy,
                    aiConfigured = Store.aiApiKey().isNotBlank(),
                    pendingImages = pendingImages,
                    visionSupported = visionSupported,
                    onInputChange = { chatInput = it },
                    onPickImage = {
                        pickImages.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onRemoveImage = { index -> pendingImages.removeAt(index) },
                    onClearChat = {
                        messages.clear()
                        Store.clearChat()
                    },
                    onSend = {
                        val text = chatInput.trim()
                        val images = pendingImages.toList()
                        if ((text.isNotEmpty() || images.isNotEmpty()) && !busy) {
                            if (images.isNotEmpty() && !visionSupported) {
                                scope.launch {
                                    snackbar.showSnackbar("当前模型看不了图，去「我的 → AI 设置」换个带「可看图」的模型")
                                }
                            } else {
                                messages.add(ChatMsg("user", text, images = images))
                                chatInput = ""
                                pendingImages.clear()
                                busy = true
                                scope.launch {
                                    // 只有最后一条带图：历史图对理解当前这句没帮助，只会把请求撑爆。
                                    // assistant 那条要回放模型原文（含 records 的 JSON），
                                    // 只放「记好了」这种纯文本会让模型几轮后照着学，不再吐结构化数据。
                                    val history = messages.mapIndexed { i, m ->
                                        AiClient.Msg(
                                            m.role,
                                            if (m.role == "assistant") {
                                                m.raw?.takeIf { it.isNotBlank() } ?: m.text
                                            } else {
                                                m.text
                                            },
                                            if (i == messages.lastIndex) m.images else emptyList()
                                        )
                                    }.filter { it.content.isNotBlank() || it.images.isNotEmpty() }

                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            var reply = AiClient.chat(
                                                baseUrl = Store.aiBaseUrl(),
                                                apiKey = Store.aiApiKey(),
                                                model = Store.aiModel(),
                                                history = history,
                                                contextSummary = contextSummary(view),
                                                reasoning = Store.aiReasoning(),
                                                thinkingSupported = thinkingSupported,
                                                structuredOutput = modelInfo?.structuredOutput ?: false
                                            )
                                            // 兜底：模型偶尔只回一句「记好了」却不给 records。
                                            // 这种话看着像成功、其实什么都没记，比报错更坑人，
                                            // 所以明显是记账的消息，补一次纠正请求。
                                            if (reply.records.isEmpty() && looksLikeTxn(text, images.isNotEmpty())) {
                                                val retry = runCatching {
                                                    AiClient.chat(
                                                        baseUrl = Store.aiBaseUrl(),
                                                        apiKey = Store.aiApiKey(),
                                                        model = Store.aiModel(),
                                                        history = history + AiClient.Msg(
                                                            "user",
                                                            "（系统提示）你上一条没有给出 records。" +
                                                                "如果用户那句话是记账，请重新输出完整 JSON，" +
                                                                "records 里填上对应记录；如果确实不是记账，原样再答一次。"
                                                        ),
                                                        contextSummary = contextSummary(view),
                                                        reasoning = Store.aiReasoning(),
                                                        thinkingSupported = thinkingSupported,
                                                        structuredOutput = modelInfo?.structuredOutput ?: false
                                                    )
                                                }.getOrNull()
                                                if (retry != null && retry.records.isNotEmpty()) reply = retry
                                            }
                                            reply
                                        }
                                    }
                                    busy = false
                                    val ok = result.getOrNull()
                                    if (ok != null) {
                                        messages.add(
                                            ChatMsg(
                                                role = "assistant",
                                                text = ok.text,
                                                records = ok.records,
                                                raw = ok.raw
                                            )
                                        )
                                    } else {
                                        messages.add(
                                            ChatMsg(
                                                role = "assistant",
                                                text = result.exceptionOrNull()?.message ?: "请求失败",
                                                error = true
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    },
                    onConfirmRecords = { msg ->
                        val idx = messages.indexOf(msg)
                        scope.launch {
                            withContext(Dispatchers.IO) { commitRecords(msg.records) }
                            if (idx >= 0) messages[idx] = msg.copy(saved = true)
                            version++
                            snackbar.showSnackbar("已入账 ${msg.records.size} 笔")
                        }
                    },
                    onOpenSettings = { tab = Tab.MORE }
                )

                Tab.MORE -> MoreScreen(
                    config = config,
                    aiProviderId = providerId,
                    aiBaseUrl = Store.aiBaseUrl(),
                    aiKey = Store.aiApiKey(),
                    aiModel = aiModelId,
                    aiReasoning = Store.aiReasoning(),
                    totalCount = view.totalCount,
                    demoCount = demoCount,
                    customCategories = customCats,
                    testState = testState,
                    onSaveConfig = { cfg ->
                        Store.saveConfig(cfg)
                        version++
                        scope.launch { snackbar.showSnackbar("预算设置已保存") }
                    },
                    onSaveAi = { pid, base, key, model, effort ->
                        Store.saveAi(pid, base, key, model, effort)
                        version++
                        scope.launch { snackbar.showSnackbar("AI 设置已保存") }
                    },
                    onTestAi = { base, key, model, effort ->
                        testState = "测试中…"
                        scope.launch {
                            val thinking = AiProviders.modelOf(Store.effectiveProviderId(), model)?.thinking ?: false
                            val r = withContext(Dispatchers.IO) {
                                runCatching {
                                    AiClient.testConnection(base, key, model, effort, thinking)
                                }
                            }
                            testState = r.fold(
                                onSuccess = { "✓ $it" },
                                onFailure = { "✗ ${it.message ?: "连接失败"}" }
                            )
                        }
                    },

                    onImport = { pickFile.launch(arrayOf("*/*")) },
                    onImportText = { showPasteDialog = true },
                    onPurgeDemo = {
                        scope.launch {
                            val removed = withContext(Dispatchers.IO) { Store.purgeDemo() }
                            month = Budget.today().substring(0, 7)
                            version++
                            snackbar.showSnackbar("已移除 $removed 笔示例数据，真实记录未动")
                        }
                    },
                    onAddCategory = { name, bucket, keywords ->
                        val err = Store.addCustomCategory(name, bucket, keywords)
                        if (err == null) {
                            version++
                            scope.launch { snackbar.showSnackbar("已添加分类「${name.trim()}」") }
                        }
                        err
                    },
                    onDeleteCategory = { name ->
                        Store.deleteCustomCategory(name)
                        version++
                        scope.launch { snackbar.showSnackbar("已删除「$name」") }
                    },
                    onCategoryUsage = { name -> Store.countByCategory(name) },
                    onCheckUpdate = { doCheck(silent = false) },
                    autoCheckUpdate = Store.autoCheckUpdates(),
                    onAutoCheckUpdateChange = { on ->
                        Store.setAutoCheckUpdates(on)
                        version++
                        scope.launch {
                            snackbar.showSnackbar(if (on) "启动时会自动检查更新" else "已关闭自动检查，需要手动点「检查更新」")
                        }
                    },
                    updateSourceUrl = Store.updateSourceUrl(),
                    onUpdateSourceChange = { url ->
                        Store.setUpdateSourceUrl(url)
                        version++
                        scope.launch {
                            snackbar.showSnackbar(
                                if (url.isBlank()) "已改用 GitHub Releases 作为更新源"
                                else "更新源已设为 $url"
                            )
                        }
                    },
                    onExport = { exportCsv.launch("拾账-${view.month}.csv") },
                    onClear = {
                        Store.clearAll()
                        month = Budget.today().substring(0, 7)
                        version++
                        scope.launch { snackbar.showSnackbar("已清空") }
                    },
                    initialPage = startMorePage
                )
            }
        }
    }

    val currentUpdate = updateUi
    if (currentUpdate != null) {
        UpdateDialog(
            state = currentUpdate,
            onDismiss = {
                // 记住「这个版本我暂时不要」，下次启动不再弹
                (currentUpdate as? UpdateUi.Available)?.let { Store.setSkippedVersion(it.info.tag) }
                updateUi = null
            },
            onDownload = {
                lastUpdateInfo?.let { startDownload(it) }
            },
            onRetry = {
                lastUpdateInfo?.let { startDownload(it) }
            }
        )
    }

    if (showAddEntry) {
        ModalBottomSheet(
            onDismissRequest = { showAddEntry = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            AddEntrySheet(
                today = view.today,
                custom = customCats,
                onDismiss = { showAddEntry = false },
                onSave = { ts, amount, dir, cp, item, cat, note ->
                    showAddEntry = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            Store.insertManual(
                                ts = ts,
                                amount = amount,
                                direction = dir,
                                counterparty = cp,
                                item = item,
                                category = cat,
                                note = note
                            )
                        }
                        version++
                        snackbar.showSnackbar("已记一笔")
                    }
                }
            )
        }
    }

    if (showPasteDialog) {
        PasteDialog(
            onDismiss = { showPasteDialog = false },
            onConfirm = { text ->
                showPasteDialog = false
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val parsed = BillParser.parse(text.toByteArray(Charsets.UTF_8), "粘贴的账单")
                            parsed to (if (parsed.rows.isNotEmpty()) Store.insertTxns(parsed.rows) else null)
                        }
                    }
                    result.onSuccess { (parsed, stats) ->
                        if (stats != null && stats.inserted > 0) {
                            version++
                            snackbar.showSnackbar("导入 ${stats.inserted} 笔")
                        } else {
                            snackbar.showSnackbar(parsed.warnings.firstOrNull() ?: "没解析出交易")
                        }
                    }.onFailure { snackbar.showSnackbar("失败：${it.message}") }
                }
            }
        )
    }
}

// ---------------------------------------------------------------- 入账

/**
 * 把 AI 给的记录写进账本。
 *
 * 只在这里写库：AI 的回复本身永远只是草稿，必须用户点「确认入账」才落到 transactions。
 * 模型认错金额的概率不低，账本被悄悄写脏比「多点一次」麻烦得多。
 */
private fun commitRecords(records: List<AiClient.Record>) {
    if (records.isEmpty()) return
    val today = LocalDate.now()
    records.forEach { r ->
        val d = today.minusDays(r.dayOffset.toLong())
        Store.insertManual(
            ts = "$d 12:00:00",
            amount = r.amount,
            direction = r.direction,
            counterparty = r.counterparty,
            item = r.item.ifBlank { r.category },
            category = r.category
        )
    }
}

// ---------------------------------------------------------------- 对话持久化

/**
 * 只存文字、记录和状态，不存图片。
 * 图片是几 MB 的字节，塞进 SharedPreferences 会拖慢启动；
 * 而且历史图对新一轮对话没什么用。
 */
private fun saveChatToStore(messages: List<ChatMsg>) {
    runCatching {
        val arr = JSONArray()
        messages.takeLast(40).forEach { m ->
            val o = JSONObject()
                .put("role", m.role)
                .put("text", m.text)
                .put("error", m.error)
                .put("saved", m.saved)
            // 原文要留：重启后回放历史还得靠它
            m.raw?.let { o.put("raw", it) }
            if (m.records.isNotEmpty()) {
                val rs = JSONArray()
                m.records.forEach { r ->
                    rs.put(
                        JSONObject()
                            .put("amount", r.amount)
                            .put("direction", r.direction)
                            .put("counterparty", r.counterparty)
                            .put("item", r.item)
                            .put("category", r.category)
                            .put("dayOffset", r.dayOffset)
                    )
                }
                o.put("records", rs)
            }
            arr.put(o)
        }
        Store.saveChat(arr.toString())
    }
}

private fun loadChatFromStore(): List<ChatMsg> {
    val raw = Store.loadChat() ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val records = ArrayList<AiClient.Record>()
            val rs = o.optJSONArray("records")
            if (rs != null) {
                for (k in 0 until rs.length()) {
                    val r = rs.optJSONObject(k) ?: continue
                    records.add(
                        AiClient.Record(
                            amount = r.optDouble("amount", 0.0),
                            direction = r.optString("direction", "out"),
                            counterparty = r.optString("counterparty", ""),
                            item = r.optString("item", ""),
                            category = r.optString("category", "其他"),
                            dayOffset = r.optInt("dayOffset", 0)
                        )
                    )
                }
            }
            ChatMsg(
                role = o.optString("role", "user"),
                text = o.optString("text", ""),
                records = records,
                error = o.optBoolean("error", false),
                saved = o.optBoolean("saved", false),
                raw = o.optString("raw", "").ifBlank { null }
            )
        }
    }.getOrDefault(emptyList())
}

@Composable
private fun PasteDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("粘贴账单文本", fontSize = 16.sp) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxSize(0.25f),
                placeholder = { Text("把微信 / 支付宝账单的 csv 内容粘进来", fontSize = 12.sp) },
                textStyle = MaterialTheme.typography.bodySmall
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (text.isNotBlank()) onConfirm(text) },
                enabled = text.isNotBlank()
            ) { Text("导入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

/**
 * 给 AI 的上下文。
 *
 * 除了预算数字，还把「最近几笔」带上——用户说「刚才那笔不对」时，
 * 模型必须知道「刚才」指什么，否则只能反问，体感就是「笨」。
 */
private fun contextSummary(view: MonthView): String {
    val s = view.summary
    return buildString {
        append("今天是 ${view.today}；")
        append("本月预算 ${money(s.monthlyBudget)}，日额度 ${money(s.baseDaily)}；")
        append("本月已花 ${money(s.spentDaily)}（其中娱乐 ${money(s.spentFun)}，固定 ${money(s.spentFixed)}）；")
        append("今日额度 ${money(s.today.quota ?: 0.0)}，今日已花 ${money(s.today.spentDaily)}；")
        append("娱乐池余额 ${money(s.funPool.balance)}；")
        append("日均实花 ${money(if (s.elapsedDays > 0) s.spentDaily / s.elapsedDays else 0.0)}。")
        if (view.categories.isNotEmpty()) {
            append("分类占比：")
            append(view.categories.take(5).joinToString("，") { "${it.name} ${money(it.amount)}" })
            append("。")
        }
        val recent = Store.recentForContext()
        if (recent.isNotEmpty()) {
            append("最近入账：")
            append(recent.joinToString("；"))
            append("。")
        }
    }
}

private fun esc(s: String): String {
    val needsQuote = s.contains(',') || s.contains('"') || s.contains('\n')
    val body = s.replace("\"", "\"\"")
    return if (needsQuote) "\"$body\"" else body
}

/** 一句话：这句话像不像在记账：带数字，或者发了图 */
private fun looksLikeTxn(text: String, hasImages: Boolean): Boolean =
    hasImages || text.any { it.isDigit() }

/**
 * 拉起系统安装器，返回是否真的启动了。
 *
 * 两个前提：
 * 1. 用户得给这个 App 开「安装未知应用」权限（侧载应用的宿命）
 * 2. 新包和已装包签名一致才能覆盖；换签名就只能先卸载
 *
 * 没权限时不弹提示，直接跳到授权页——用户在那里点一下、返回再点更新即可。
 */
private fun installApk(context: Context, apk: java.io.File): Boolean {
    if (!context.packageManager.canRequestPackageInstalls()) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        return false
    }
    return runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)
}
