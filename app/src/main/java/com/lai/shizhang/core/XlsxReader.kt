package com.lai.shizhang.core

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlin.math.roundToLong

/**
 * 纯框架实现的 xlsx 读取器。
 *
 * 为什么不用 Apache POI：一个 POI 会往 APK 里塞十几 MB，还要处理大量依赖冲突。
 * 而 xlsx 本质就是一个 zip 包 + 几个 xml，Android 自带的 XmlPullParser 足够。
 *
 * 三个必须处理的坑：
 * - 字符串可能在 sharedStrings 里，单元格只存索引（t="s"）
 * - 日期是「序列号 + 数字格式」，得查 styles.xml 才知道某列是不是日期
 * - Excel 的日期基准是 1899-12-30，而且它有 1900 闰年 bug
 */
object XlsxReader {

    private val DATE_FMT_IDS = setOf(
        14, 15, 16, 17, 18, 19, 20, 21, 22, 27, 30, 36, 45, 46, 47, 50, 57
    )
    private val DATE_CHARS = Regex("[ymdhs]", RegexOption.IGNORE_CASE)

    class XlsxException(message: String) : Exception(message)

    /** 把 xlsx 字节读成二维字符串表（第一个工作表） */
    fun read(bytes: ByteArray): List<List<String>> {
        val entries = unzip(bytes)
        val shared = readSharedStrings(entries)
        val dateStyles = readDateStyles(entries)
        val targets = sheetTargets(entries)
        val sheetPath = targets.firstOrNull()
            ?: entries.keys.firstOrNull { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
            ?: throw XlsxException("xlsx 里找不到工作表")
        val sheetBytes = entries[sheetPath] ?: throw XlsxException("工作表 $sheetPath 读取失败")
        return readSheet(sheetBytes, shared, dateStyles)
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        // 大文件读一半就够了，但这里账单一般很小，整体读完最稳
                        out[entry.name] = zis.readBytes()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            throw XlsxException("不是有效的 xlsx 文件")
        }
        if (out.isEmpty()) throw XlsxException("xlsx 内容为空")
        return out
    }

    private inline fun <T> newParser(bytes: ByteArray, block: (XmlPullParser) -> T): T {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(bytes), null)
        return block(parser)
    }

    private fun readSharedStrings(entries: Map<String, ByteArray>): List<String> {
        val raw = entries["xl/sharedStrings.xml"] ?: return emptyList()
        val out = ArrayList<String>()
        return try {
            newParser(raw) { parser ->
                var event = parser.eventType
                var inSi = false
                val buf = StringBuilder()
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            // 富文本会把一段字符串拆成多个 t，要拼起来
                            if (parser.name == "si") {
                                inSi = true
                                buf.setLength(0)
                            } else if (parser.name == "t" && inSi) {
                                buf.append(parser.nextText())
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name == "si" && inSi) {
                                out.add(buf.toString())
                                inSi = false
                            }
                        }
                    }
                    event = parser.next()
                }
                out
            }
        } catch (e: Exception) {
            out
        }
    }

    /** 返回「哪些 cellXfs 下标是日期格式」 */
    private fun readDateStyles(entries: Map<String, ByteArray>): Set<Int> {
        val raw = entries["xl/styles.xml"] ?: return emptySet()
        val custom = HashMap<Int, String>()
        val xfFormats = ArrayList<Int>()
        try {
            newParser(raw) { parser ->
                var event = parser.eventType
                var inNumFmts = false
                var inCellXfs = false
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name) {
                            "numFmts" -> inNumFmts = true
                            "cellXfs" -> inCellXfs = true
                            "numFmt" -> if (inNumFmts) {
                                val id = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull()
                                val code = parser.getAttributeValue(null, "formatCode") ?: ""
                                if (id != null) custom[id] = code
                            }
                            "xf" -> if (inCellXfs) {
                                xfFormats.add(parser.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: 0)
                            }
                        }
                        XmlPullParser.END_TAG -> when (parser.name) {
                            "numFmts" -> inNumFmts = false
                            "cellXfs" -> inCellXfs = false
                        }
                    }
                    event = parser.next()
                }
            }
        } catch (e: Exception) {
            return emptySet()
        }

        val dateXf = HashSet<Int>()
        xfFormats.forEachIndexed { idx, numFmtId ->
            if (numFmtId in DATE_FMT_IDS) {
                dateXf.add(idx)
            } else {
                val code = custom[numFmtId]
                if (code != null && isDateFormat(code)) dateXf.add(idx)
            }
        }
        return dateXf
    }

    private fun isDateFormat(code: String): Boolean {
        var cleaned = code.replace(Regex("\"[^\"]*\""), "")
        cleaned = cleaned.replace(Regex("\\[[^\\]]*\\]"), "")
        return DATE_CHARS.containsMatchIn(cleaned)
    }

    /** 按 workbook.xml 里的顺序找到工作表文件路径 */
    private fun sheetTargets(entries: Map<String, ByteArray>): List<String> {
        val targets = ArrayList<String>()
        val relsRaw = entries["xl/_rels/workbook.xml.rels"]
        val wbRaw = entries["xl/workbook.xml"]
        if (relsRaw == null || wbRaw == null) return targets

        val ridToTarget = HashMap<String, String>()
        try {
            newParser(relsRaw) { parser ->
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                        val rid = parser.getAttributeValue(null, "Id")
                        var target = parser.getAttributeValue(null, "Target") ?: ""
                        if (target.startsWith("/")) target = target.trimStart('/')
                        else if (!target.startsWith("xl/")) target = "xl/$target"
                        if (rid != null) ridToTarget[rid] = target
                    }
                    event = parser.next()
                }
            }
        } catch (e: Exception) {
            return targets
        }

        try {
            newParser(wbRaw) { parser ->
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                        // 带命名空间时属性名可能是 r:id，两种都试
                        val rid = parser.getAttributeValue(null, "r:id")
                            ?: parser.getAttributeValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                        if (rid != null && ridToTarget.containsKey(rid)) targets.add(ridToTarget[rid]!!)
                    }
                    event = parser.next()
                }
            }
        } catch (e: Exception) {
            // ignore
        }
        return targets
    }

    private fun colIndex(ref: String): Int {
        var idx = 0
        for (ch in ref) {
            if (ch.isLetter()) idx = idx * 26 + (ch.uppercaseChar() - 'A' + 1) else break
        }
        return idx - 1
    }

    private fun serialToText(serial: Double): String {
        if (serial <= 0) return ""
        var s = serial
        if (s < 60) s += 1 // 1900 闰年 bug
        // 直接按天加会有亚秒误差，舍入到整秒才稳定
        val totalSeconds = (s * 86400.0).roundToLong()
        val base = java.time.LocalDateTime.of(1899, 12, 30, 0, 0, 0)
        val dt = base.plusSeconds(totalSeconds)
        return if (dt.hour == 0 && dt.minute == 0 && dt.second == 0)
            dt.toLocalDate().toString()
        else
            dt.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
    }

    /**
     * 线性扫一遍事件流。
     *
     * 不用嵌套循环去推进 parser——那样很容易和 nextText() 的自动前进打架，
     * 一步错位后面全乱。这里只在 v / t 上用 nextText() 取值，其余交给外层统一 next()。
     */
    private fun readSheet(
        bytes: ByteArray,
        shared: List<String>,
        dateStyles: Set<Int>
    ): List<List<String>> {
        val rows = ArrayList<List<String>>()

        newParser(bytes) { parser ->
            var event = parser.eventType
            var curRow: HashMap<Int, String>? = null
            var maxIdx = -1

            var cellIdx = -1
            var cellType = "n"
            var cellStyle: Int? = null
            var cellValue = StringBuilder()

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "row" -> {
                            curRow = HashMap()
                            maxIdx = -1
                        }
                        "c" -> {
                            val ref = parser.getAttributeValue(null, "r") ?: ""
                            cellIdx = if (ref.isNotEmpty()) colIndex(ref) else maxIdx + 1
                            cellType = parser.getAttributeValue(null, "t") ?: "n"
                            cellStyle = parser.getAttributeValue(null, "s")?.toIntOrNull()
                            cellValue = StringBuilder()
                            maxIdx = maxOf(maxIdx, cellIdx)
                        }
                        "v" -> {
                            val raw = parser.nextText()
                            cellValue.setLength(0)
                            cellValue.append(resolveValue(raw, cellType, cellStyle, shared, dateStyles))
                        }
                        "t" -> {
                            // 内联字符串：值直接写在 t 里，可能有多段
                            if (cellType == "inlineStr") cellValue.append(parser.nextText())
                        }
                    }

                    XmlPullParser.END_TAG -> when (parser.name) {
                        "c" -> {
                            if (cellIdx >= 0) curRow?.set(cellIdx, cellValue.toString())
                        }
                        "row" -> {
                            val map = curRow
                            if (map != null) {
                                rows.add(if (maxIdx >= 0) (0..maxIdx).map { map[it] ?: "" } else emptyList())
                            }
                            curRow = null
                        }
                    }
                }
                event = parser.next()
            }
        }
        return rows
    }

    private fun resolveValue(
        raw: String,
        type: String,
        style: Int?,
        shared: List<String>,
        dateStyles: Set<Int>
    ): String = when (type) {
        "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
        "b" -> if (raw == "1") "TRUE" else "FALSE"
        "str", "e" -> raw
        else -> if (style != null && style in dateStyles) {
            raw.toDoubleOrNull()?.let { serialToText(it) } ?: raw
        } else raw
    }
}
