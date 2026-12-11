package com.lai.shizhang.core

/**
 * 内置的服务商与模型清单。
 *
 * 为什么要把这些写死：让用户自己去查 base URL、记模型名，是劝退的第一步。
 * 这里把常用服务的接入点内置，选一个、贴个 Key 就能用；不在这几个里的，
 * 还有「自定义」兜底。
 *
 * 数据来源（2026-12 核对）：
 * - OpenCode Go：https://opencode.ai/inference/go/v1/models
 * - Agnes AI：本机 DSH 配置里的 provider 定义
 */
data class AiModel(
    val id: String,
    val label: String,
    /** 能不能读图片。决定「拍账单记账」能不能用 */
    val vision: Boolean,
    /**
     * 认不认 thinking / reasoning_effort 参数。
     * 不认的服务商传了可能直接 400，所以这个标记必须准确。
     */
    val thinking: Boolean = false,
    /** 认不认 response_format=json_object。认的话能强约束输出结构。 */
    val structuredOutput: Boolean = false
)

data class AiProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val models: List<AiModel>,
    val keyHint: String,
    val note: String
)

object AiProviders {

    /**
     * DeepSeek 官方。
     *
     * 模型名要注意：老一代的 `deepseek-chat` / `deepseek-reasoner` 已在
     * 2026-07-24 停用（官方更新日志 2026-04-24 公告），继续用会直接报错。
     * 现在的名字是 `deepseek-flash`（V4.1-Flash）和 `deepseek-v4-pro`。
     *
     * 而且 flash 是**原生多模态**的，能读图——所以官方这条路也能拍照记账，
     * 价格还是全场最低的一档。
     */
    val DEEPSEEK = AiProvider(
        id = "deepseek",
        name = "DeepSeek 官方",
        baseUrl = "https://api.deepseek.com",
        models = listOf(
            AiModel("deepseek-flash", "DeepSeek V4.1 Flash", vision = true, thinking = true, structuredOutput = true),
            AiModel("deepseek-v4-pro", "DeepSeek V4 Pro", vision = false, thinking = true, structuredOutput = true)
        ),
        keyHint = "sk-…",
        note = "按量计费，闲时半价。flash 支持图片，便宜。"
    )

    val AGNES = AiProvider(
        id = "agnes",
        name = "Agnes AI",
        baseUrl = "https://apihub.agnes-ai.com/v1",
        models = listOf(
            // 不确定它的 thinking 参数长什么样，先不传，避免 400
            AiModel("agnes-3.0-flash", "agnes-3.0-flash", vision = true, thinking = false)
        ),
        keyHint = "agnes 的 API Key",
        note = "支持图片，可以直接拍账单让它认。"
    )

    val OPENCODE = AiProvider(
        id = "opencode",
        name = "OpenCode Go 订阅",
        baseUrl = "https://opencode.ai/inference/go/openai/v1",
        models = listOf(
            AiModel("deepseek-v4.1-flash", "DeepSeek V4.1 Flash", vision = true, thinking = true, structuredOutput = true),
            AiModel("deepseek-v4-pro", "DeepSeek V4 Pro", vision = false, thinking = true, structuredOutput = true)
        ),
        keyHint = "OpenCode Go 的 API Key",
        note = "订阅制。flash 支持图片，pro 只支持纯文本。"
    )

    val CUSTOM = AiProvider(
        id = "custom",
        name = "自定义",
        baseUrl = "",
        models = emptyList(),
        keyHint = "你的 API Key",
        note = "任何 OpenAI 兼容接口都可以，自己填地址和模型名。"
    )

    val ALL = listOf(DEEPSEEK, AGNES, OPENCODE, CUSTOM)

    fun byId(id: String?): AiProvider? = ALL.firstOrNull { it.id == id }

    /** 按 baseUrl 反查是哪个服务，用于老数据升级和展示 */
    fun byBaseUrl(url: String): AiProvider? {
        val u = canonical(url)
        if (u.isEmpty()) return null
        return ALL.firstOrNull { it.baseUrl.isNotEmpty() && canonical(it.baseUrl) == u }
    }

    /**
     * 归一化 URL 再比较。
     *
     * 用户（和老版本）经常存成 `https://apihub.agnes-ai.com`，少了末尾的 `/v1`——
     * 严格比对就会匹配不上，界面表现为「一个服务商都没选中」，
     * 明明配好了却像没配。
     */
    private fun canonical(url: String): String {
        var u = url.trim().lowercase().trimEnd('/')
        if (u.endsWith("/v1")) u = u.dropLast(3).trimEnd('/')
        return u
    }

    /** 当前模型是否支持图片 */
    fun modelOf(providerId: String?, modelId: String?): AiModel? {
        val p = byId(providerId) ?: return null
        return p.models.firstOrNull { it.id == modelId }
    }
}
