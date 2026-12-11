package com.lai.shizhang.core

import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.math.abs

/**
 * 微信 / 支付宝账单解析。
 *
 * 真实账单里的坑（都在这里处理）：
 * - 文件是 GBK 编码，按 UTF-8 读会乱码
 * - 前面几行是说明文字（昵称、导出时间），不是表头
 * - 表头字段会变：「金额(元)」「金额（元）」「金额」
 * - 金额带 ¥ 和千分位，比如 ¥1,234.50
 * - 末尾有汇总行、分隔线，不是交易
 * - 同一笔重复导入（同一份导两次，或两份账单时间区间重叠）
 *
 * 策略是「表头驱动」而不是按列号硬编码：先在前 40 行里找同时含时间列和金额列
 * 的那一行当表头，再按别名映射列，所以格式变了也不会立刻崩。
 */

data class ParsedTxn(
    val ts: String,
    val date: String,
    val month: String,
    val amount: Double,
    val direction: String,
    val counterparty: String,
    val item: String,
    val tradeType: String,
    val payMethod: String,
    val status: String,
    val source: String,
    val externalId: String,
    val note: String,
    val fingerprint: String
)

data class ParseResult(
    val source: String,
    val rows: List<ParsedTxn>,
    val warnings: List<String>
)

object BillParser {

    private val ALIASES: Map<String, List<String>> = mapOf(
        "ts" to listOf("交易时间", "付款时间", "交易创建时间", "交易日期", "创建时间", "时间"),
        "tradeType" to listOf("交易类型", "交易分类", "类型", "业务类型"),
        "counterparty" to listOf("交易对方", "对方", "商户名称", "对方名称"),
        "item" to listOf("商品", "商品名称", "商品说明", "商品详情", "商品描述"),
        "direction" to listOf("收/支", "收支", "收支类型", "资金流向"),
        "amount" to listOf("金额", "金额(元)", "发生金额", "交易金额", "金额（元）"),
        "payMethod" to listOf("支付方式", "收/付款方式", "付款方式", "收付款方式"),
        "status" to listOf("当前状态", "交易状态", "状态"),
        "txId" to listOf("交易单号", "交易订单号", "交易号", "订单号", "支付宝交易号"),
        "merchantId" to listOf("商户单号", "商家订单号", "商户订单号"),
        "note" to listOf("备注", "说明")
    )

    private val normAliases: Map<String, List<String>> =
        ALIASES.mapValues { (_, v) -> v.map { normalize(it) } }

    private fun normalize(name: String): String =
        name.trim().trim('"').trim('\'')
            .replace('（', '(').replace('）', ')')
            .replace(" ", "")
            .replace("(元)", "").replace("(人民币)", "").replace("元", "")

    private val DATE_RE = Regex("(\\d{4})[-/年.](\\d{1,2})[-/月.](\\d{1,2})")
    private val TIME_RE = Regex("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?")

    // ---------------------------------------------------------------- 入口

    fun parse(bytes: ByteArray, filename: String): ParseResult {
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            val entries = tryUnzip(bytes)
            if (entries != null && entries.containsKey("xl/workbook.xml")) {
                // 本身就是 xlsx
                return parseXlsx(bytes, filename)
            }
            if (entries != null) {
                return parseZip(entries, filename)
            }
            // 支付宝「用于个人对账」的 zip 通常带密码，而 Android 自带的 zip 不支持解密。
            // 直接说清楚，别让人以为是文件坏了。
            return ParseResult(
                "zip", emptyList(),
                listOf("压缩包打不开。支付宝导出的账单 zip 一般有密码，手机端解不了——请在电脑上解压，把里面的 csv / xlsx 单独导进来")
            )
        }
        return parseText(bytes, filename)
    }

    private fun tryUnzip(bytes: ByteArray): Map<String, ByteArray>? {
        val out = LinkedHashMap<String, ByteArray>()
        return try {
            ZipInputStream(bytes.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) out[entry.name] = zis.readBytes()
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            out
        } catch (e: Exception) {
            null
        }
    }

    private fun parseZip(entries: Map<String, ByteArray>, filename: String): ParseResult {
        val warnings = ArrayList<String>()
        val rows = ArrayList<ParsedTxn>()
        var source = "zip"

        val billEntries = entries.entries.filter { (name, _) ->
            val lower = name.lowercase()
            lower.endsWith(".csv") || lower.endsWith(".txt") ||
                lower.endsWith(".xlsx") || lower.endsWith(".xls")
        }
        if (billEntries.isEmpty()) {
            return ParseResult("zip", emptyList(), listOf("压缩包里没有 csv / txt / xlsx 账单文件"))
        }

        for ((name, data) in billEntries) {
            val lower = name.lowercase()
            val parsed = if (lower.endsWith(".xlsx")) {
                parseXlsx(data, "$filename $name")
            } else {
                parseText(data, "$filename $name")
            }
            rows.addAll(parsed.rows)
            warnings.addAll(parsed.warnings)
            if (parsed.rows.isNotEmpty()) source = parsed.source
        }
        return ParseResult(source, rows, warnings.distinct())
    }

    // ---------------------------------------------------------------- 文本

    fun decode(bytes: ByteArray): Pair<String, String> {
        // UTF-8 BOM
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8) to "utf-8(bom)"
        }
        // 先按 UTF-8 严格解码，失败再退回 GBK
        return try {
            val decoder = Charsets.UTF_8.newDecoder()
            decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString() to "utf-8"
        } catch (e: Exception) {
            String(bytes, charset("GBK")) to "gbk"
        }
    }

    private fun parseText(bytes: ByteArray, filename: String): ParseResult {
        val (text, encoding) = decode(bytes)
        val source = guessSource(filename, text.take(400))
        val rows = splitCsv(text)
        val warnings = ArrayList<String>()

        val headIdx = findHeader(rows)
        if (headIdx < 0) {
            return ParseResult(
                source, emptyList(),
                listOf("没找到表头行（需要同时含「交易时间」和「金额」列），这可能不是微信/支付宝导出的账单")
            )
        }
        val cols = mapColumns(rows[headIdx])
        if (!cols.containsKey("ts") || !cols.containsKey("amount")) {
            return ParseResult(source, emptyList(), listOf("表头缺少交易时间或金额列"))
        }
        val parsed = rowsToTxns(rows.drop(headIdx + 1), cols, source)
        if (parsed.size < rows.size - headIdx - 1) {
            // 有跳过，属于正常（汇总行/空行）
        }
        warnings.add("识别 ${parsed.size} 笔交易 · 来源 ${sourceLabel(source)} · 编码 $encoding")
        return ParseResult(source, parsed, warnings)
    }

    private fun sourceLabel(s: String) = when (s) {
        "wechat" -> "微信"
        "alipay" -> "支付宝"
        else -> "账单"
    }

    private fun guessSource(filename: String, head: String): String {
        val probe = "$filename $head".lowercase()
        return when {
            probe.contains("微信") || probe.contains("wechat") || probe.contains("wxpay") -> "wechat"
            probe.contains("支付宝") || probe.contains("alipay") -> "alipay"
            else -> "csv"
        }
    }

    /** 支持引号包裹、逗号内嵌的简易 CSV 拆分 */
    private fun splitCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            cell.append('"'); i++
                        } else inQuotes = false
                    } else cell.append(c)
                }
                c == '"' -> inQuotes = true
                c == ',' -> {
                    row.add(cell.toString()); cell.setLength(0)
                }
                c == '\r' -> { /* skip */ }
                c == '\n' -> {
                    row.add(cell.toString()); cell.setLength(0)
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = ArrayList()
                }
                else -> cell.append(c)
            }
            i++
        }
        row.add(cell.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    private fun findHeader(rows: List<List<String>>): Int {
        val amountSet = normAliases.getValue("amount").toSet()
        val tsSet = normAliases.getValue("ts").toSet()
        for (idx in 0 until minOf(rows.size, 40)) {
            val cells = rows[idx].map { normalize(it) }.toSet()
            if (cells.any { it in amountSet } && cells.any { it in tsSet }) return idx
        }
        return -1
    }

    private fun mapColumns(header: List<String>): Map<String, Int> {
        val normed = header.map { normalize(it) }
        val mapped = HashMap<String, Int>()
        for ((field, aliases) in normAliases) {
            for (alias in aliases) {
                val idx = normed.indexOf(alias)
                if (idx >= 0) {
                    mapped[field] = idx
                    break
                }
            }
        }
        if (!mapped.containsKey("amount")) {
            normed.forEachIndexed { i, cell -> if (!mapped.containsKey("amount") && cell.startsWith("金额")) mapped["amount"] = i }
        }
        return mapped
    }

    private fun cell(row: List<String>, cols: Map<String, Int>, field: String): String {
        val idx = cols[field] ?: return ""
        if (idx < 0 || idx >= row.size) return ""
        return row[idx].trim().trim('"')
    }

    private fun cleanAmount(value: String): Double? {
        var s = value.trim().trim('"')
        if (s.isEmpty() || s == "-" || s == "--" || s == "/") return null
        s = s.replace("¥", "").replace("￥", "").replace("元", "")
            .replace(",", "").replace("，", "").replace(" ", "")
        val negative = s.startsWith("-")
        s = s.trimStart('-', '+')
        val digits = s.filter { it.isDigit() || it == '.' }
        if (digits.isEmpty()) return null
        val v = digits.toDoubleOrNull() ?: return null
        return if (negative) -v else v
    }

    private fun cleanTs(value: String): String? {
        val s = value.trim().trim('"')
        val dm = DATE_RE.find(s) ?: return null
        val (y, mo, d) = dm.destructured
        val year = y.toIntOrNull() ?: return null
        val month = mo.toIntOrNull() ?: return null
        val day = d.toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        val rest = s.substring(dm.range.last + 1)
        val tm = TIME_RE.find(rest)
        val hh = tm?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val mm = tm?.groupValues?.get(2)?.toIntOrNull() ?: 0
        val ss = tm?.groupValues?.get(3)?.toIntOrNull() ?: 0
        return String.format("%04d-%02d-%02d %02d:%02d:%02d", year, month, day, hh, mm, ss)
    }

    private fun directionOf(value: String): String {
        val s = value.trim().trim('"')
        return when {
            s.contains("支出") || s.startsWith("支") -> DIR_OUT
            s.contains("收入") || s.startsWith("收") -> DIR_IN
            else -> DIR_NEUTRAL
        }
    }

    private fun rowsToTxns(
        rows: List<List<String>>,
        cols: Map<String, Int>,
        source: String
    ): List<ParsedTxn> {
        val out = ArrayList<ParsedTxn>()
        for (row in rows) {
            val ts = cleanTs(cell(row, cols, "ts")) ?: continue
            val rawAmount = cleanAmount(cell(row, cols, "amount")) ?: continue
            if (abs(rawAmount) < 1e-9) continue

            var direction = directionOf(cell(row, cols, "direction"))
            if (direction == DIR_NEUTRAL && cell(row, cols, "direction").isBlank()) {
                direction = if (rawAmount < 0) DIR_IN else DIR_OUT
            }
            val tx = ParsedTxn(
                ts = ts,
                date = ts.substring(0, 10),
                month = ts.substring(0, 7),
                amount = Math.round(abs(rawAmount) * 100.0) / 100.0,
                direction = direction,
                counterparty = cell(row, cols, "counterparty"),
                item = cell(row, cols, "item"),
                tradeType = cell(row, cols, "tradeType"),
                payMethod = cell(row, cols, "payMethod"),
                status = cell(row, cols, "status"),
                source = source,
                externalId = cell(row, cols, "txId").ifBlank { cell(row, cols, "merchantId") },
                note = cell(row, cols, "note"),
                fingerprint = ""
            )
            out.add(tx.copy(fingerprint = fingerprint(tx)))
        }
        return out
    }

    /**
     * 指纹用于去重。
     * 故意只用「时间+金额+方向+对方+商品+单号」这些稳定字段，
     * 不含来源和文件，这样同一笔交易从 xlsx 导一次、csv 再导一次也只算一笔。
     */
    fun fingerprint(tx: ParsedTxn): String {
        val key = listOf(
            tx.externalId,
            tx.ts,
            String.format("%.2f", tx.amount),
            tx.direction,
            tx.counterparty,
            tx.item
        ).joinToString("|")
        return sha1(key)
    }

    private fun sha1(s: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        val digest = md.digest(s.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    // ---------------------------------------------------------------- xlsx

    private fun parseXlsx(bytes: ByteArray, filename: String): ParseResult {
        val grid = try {
            XlsxReader.read(bytes)
        } catch (e: Exception) {
            return ParseResult("xlsx", emptyList(), listOf("${shortName(filename)} 解析失败：${e.message}"))
        }
        val source = guessSource(filename, "")
        val headIdx = findHeader(grid)
        if (headIdx < 0) {
            return ParseResult(source, emptyList(), listOf("${shortName(filename)} 里没找到表头行"))
        }
        val cols = mapColumns(grid[headIdx])
        if (!cols.containsKey("ts") || !cols.containsKey("amount")) {
            return ParseResult(source, emptyList(), listOf("${shortName(filename)} 表头缺少交易时间或金额列"))
        }
        val txns = rowsToTxns(grid.drop(headIdx + 1), cols, source)
        return ParseResult(
            source, txns,
            listOf("${shortName(filename)} 解析出 ${txns.size} 笔")
        )
    }

    private fun shortName(name: String): String =
        if (name.length > 32) name.take(14) + "…" + name.takeLast(12) else name
}
