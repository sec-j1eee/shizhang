package com.lai.shizhang.core

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * AI 记账客户端。
 *
 * 走 OpenAI 兼容的 /chat/completions 协议，所以 DeepSeek、Agnes、OpenCode Go、
 * 甚至本地的 Ollama 都能用——只要填对 baseUrl、key、model 三个值。
 *
 * 关键设计：不让 AI 自由发挥。系统提示词锁死输出格式为一个 JSON 对象，
 * 里面 reply 是给人看的话，records 是要入账的结构化数据。
 * 解析失败就只当普通聊天，绝不把半截 JSON 塞进账本。
 */
object AiClient {

    /** 思考强度档位。off 表示关掉思考模式 */
    const val REASON_OFF = "off"
    const val REASON_LOW = "low"
    const val REASON_HIGH = "high"
    const val REASON_MAX = "max"

    val REASON_LEVELS = listOf(REASON_OFF, REASON_LOW, REASON_HIGH, REASON_MAX)

    fun reasonLabel(id: String): String = when (id) {
        REASON_LOW -> "低"
        REASON_HIGH -> "高"
        REASON_MAX -> "最高"
        else -> "关闭"
    }

    data class Msg(
        val role: String,
        val content: String,
        /** 附带的图片（已压缩成 JPEG 字节）。只有最后一条用户消息会真的带上图 */
        val images: List<ByteArray> = emptyList()
    )

    data class Record(
        val amount: Double,
        val direction: String,
        val counterparty: String,
        val item: String,
        val category: String,
        /** 0=今天，1=昨天，以此类推 */
        val dayOffset: Int
    )

    data class Reply(val text: String, val records: List<Record>, val raw: String)

    private const val SYSTEM_PROMPT = """你是一个中文记账助手，接在一个记账 App 里。

用户会用口语描述花了什么钱，比如「中午吃饭 35」「打车 18 块」「买了个耳机 899」。
你要把这些转成结构化的记账数据。

**输出格式（必须严格遵守）**：只输出一个 JSON 对象，不要有任何其他文字、不要 markdown 代码块。

{
  "reply": "给用户看的简短回复，一句话，可以说说归到了哪个分类",
  "records": [
    {
      "amount": 35.0,
      "direction": "out",
      "counterparty": "商户或对方名称，没有就填空字符串",
      "item": "买了什么，简短",
      "category": "必须从这个列表里选：餐饮、生鲜买菜、交通出行、日用百货、通讯网络、娱乐休闲、购物服饰、数码电子、旅行度假、医疗健康、住房物业、教育学习、人情往来、保险、其他",
      "day_offset": 0
    }
  ]
}

规则：
- direction 只能是 "out"（支出）、"in"（收入）、"neutral"（转账/还款等不计收支）
- amount 是正数，不要带货币符号
- day_offset：0=今天，1=昨天，2=前天，以此类推
- 一条消息里提到多笔就返回多条 records，不要合并
- 如果用户只是聊天、没提到记账，records 就返回空数组 []
- 用户如果问「这个月花了多少」这类问题，根据我给你的消费概况回答，records 返回 []
- 如果用户说「刚才那笔不对」「改成餐饮」这类话，参考我给的「最近入账」列表理解他指哪一笔，
  在 reply 里确认你理解的是哪一笔，records 返回 []（改账由用户在界面上点，不要自己重复记账）
- reply 要像人说话，不要复述 JSON，不要罗列分类名
- **不能只有 reply 没有 records**：只要你在 reply 里说了「记好了 / 已记下 / 归到某分类」，
  records 里就必须有对应的记录。做不到就老实说没看懂，不要嘴上说记了、手上不给数据
- 如果用户发来图片（账单截图、支付成功页、小票、聊天记录里的付款消息），从图里读出
  **金额、商家、日期**再记账；一张图里有多笔就返回多条。
  金额或商家看不清就不要瞎编，reply 里直接说看不清，records 返回 []
- 多张图片要全部看，不要只看第一张
"""

    /**
     * 发一次对话。
     *
     * @param reasoning 思考强度。记账是「从一句话里抽结构化字段」，
     *                  不需要推理链；默认 off，比默认的 high 快很多也便宜很多。
     * @param thinkingSupported 当前服务商是否认 thinking / reasoning_effort 参数。
     *                  不认的服务商（比如自建代理）不能瞎传，否则可能直接 400。
     * @param contextSummary 当前消费概况，拼进系统提示，让 AI 能回答统计类问题
     */
    fun chat(
        baseUrl: String,
        apiKey: String,
        model: String,
        history: List<Msg>,
        contextSummary: String,
        reasoning: String = REASON_OFF,
        thinkingSupported: Boolean = true,
        structuredOutput: Boolean = false
    ): Reply {
        if (apiKey.isBlank()) throw IllegalStateException("还没填 API Key，去「我的 → AI 设置」填一下")
        if (baseUrl.isBlank()) throw IllegalStateException("还没填 Base URL")

        val endpoint = buildEndpoint(baseUrl)
        val messages = buildMessages(history, contextSummary)

        val payload = JSONObject().apply {
            put("model", model.ifBlank { "deepseek-flash" })
            put("messages", messages)
            put("stream", false)
            if (thinkingSupported) {
                if (reasoning == REASON_OFF) {
                    // 官方文档：思考模式默认打开、effort 默认 high，必须显式关闭
                    put("thinking", JSONObject().put("type", "disabled"))
                } else {
                    put("thinking", JSONObject().put("type", "enabled"))
                    put("reasoning_effort", reasoning)
                }
            } else {
                // 不支持思考参数的服务商，temperature 才有效
                put("temperature", 0.2)
            }
            if (structuredOutput) {
                // 强约束成 JSON。模型偶尔会"只回一句记好了"而不给 records，
                // 加了这个基本就断了那条路。
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }

        val body = httpPost(endpoint, apiKey, payload.toString())
        val content = parseContent(body)
        return parseReply(content)
    }

    /**
     * 组装 messages 数组。抽出来是为了能单独验证多模态格式——
     * 图片走 base64 data URL，格式错了模型会直接 400，但本地很难发现。
     *
     * 只发一条 system：有些兼容实现只认位置 0 的那条，发两条会被忽略掉后面那条。
     */
    internal fun buildMessages(history: List<Msg>, contextSummary: String): JSONArray {
        val messages = JSONArray()
        messages.put(
            JSONObject().put("role", "system")
                .put("content", SYSTEM_PROMPT + "\n\n当前情况：" + contextSummary)
        )
        for (m in history.takeLast(16)) {
            messages.put(buildMessage(m))
        }
        return messages
    }

    /**
     * 有图时用 OpenAI 的多模态格式：content 变成数组，文本项 + N 个 image_url 项。
     * 图片走 base64 data URL，不依赖外部图床。
     */
    private fun buildMessage(m: Msg): JSONObject {
        if (m.images.isEmpty()) {
            return JSONObject().put("role", m.role).put("content", m.content)
        }
        val parts = JSONArray()
        if (m.content.isNotBlank()) {
            parts.put(JSONObject().put("type", "text").put("text", m.content))
        }
        for (img in m.images) {
            val dataUrl = "data:image/jpeg;base64," +
                android.util.Base64.encodeToString(img, android.util.Base64.NO_WRAP)
            parts.put(
                JSONObject().put("type", "image_url")
                    .put("image_url", JSONObject().put("url", dataUrl))
            )
        }
        return JSONObject().put("role", m.role).put("content", parts)
    }

    /** 测试连通性：发一句最短的话，能把响应解析回来就算通 */
    fun testConnection(
        baseUrl: String,
        apiKey: String,
        model: String,
        reasoning: String = REASON_OFF,
        thinkingSupported: Boolean = true
    ): String {
        val reply = chat(
            baseUrl = baseUrl,
            apiKey = apiKey,
            model = model,
            history = listOf(Msg("user", "回复「ok」两个字")),
            contextSummary = "（测试连接，可以忽略）",
            reasoning = reasoning,
            thinkingSupported = thinkingSupported
        )
        val text = reply.text.ifBlank { reply.raw }
        return if (text.isBlank()) "连接成功，但模型没有返回内容" else "连接成功：${text.take(60)}"
    }

    /** 允许用户填 https://api.deepseek.com 或 .../v1 或完整路径 */
    private fun buildEndpoint(baseUrl: String): String {
        var u = baseUrl.trim().trimEnd('/')
        if (u.endsWith("/chat/completions")) return u
        if (!u.endsWith("/v1")) u += "/v1"
        return "$u/chat/completions"
    }

    private fun httpPost(url: String, apiKey: String, json: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        return try {
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("接口返回 $code：${text.take(220)}")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun parseContent(body: String): String {
        val root = JSONObject(body)
        val choices = root.optJSONArray("choices")
            ?: throw IllegalStateException("返回里没有 choices：${body.take(200)}")
        if (choices.length() == 0) throw IllegalStateException("模型没有返回内容")
        val message = choices.getJSONObject(0).optJSONObject("message")
        val content = message?.optString("content") ?: ""
        // 思考模式下部分模型可能把正文放在 reasoning_content，避免整段丢掉
        if (content.isBlank()) {
            val reasoning = message?.optString("reasoning_content") ?: ""
            if (reasoning.isNotBlank()) return reasoning
        }
        return content
    }

    private fun parseReply(content: String): Reply {
        val json = extractJson(content)
        if (json == null) return Reply(content.trim(), emptyList(), content)

        return try {
            val obj = JSONObject(json)
            val reply = obj.optString("reply").ifBlank { "记好了" }
            val records = ArrayList<Record>()
            val arr = obj.optJSONArray("records")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    val amount = r.optDouble("amount", 0.0)
                    if (amount <= 0) continue
                    val direction = r.optString("direction", "out").ifBlank { "out" }
                    records.add(
                        Record(
                            amount = amount,
                            direction = if (direction in listOf("out", "in", "neutral")) direction else "out",
                            counterparty = r.optString("counterparty", ""),
                            item = r.optString("item", ""),
                            category = r.optString("category", "其他").ifBlank { "其他" },
                            dayOffset = r.optInt("day_offset", 0).coerceIn(0, 365)
                        )
                    )
                }
            }
            Reply(reply, records, content)
        } catch (e: Exception) {
            Reply(content.trim(), emptyList(), content)
        }
    }

    /** 模型经常把 JSON 包在 ```json 里，或者前后带解释文字，这里把它抠出来 */
    private fun extractJson(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val candidate = text.substring(start, end + 1)
        return if (candidate.contains("\"records\"")) candidate else null
    }
}
