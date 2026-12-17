package com.njit.timetable.data.parser

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * 轻量 XLSX 读取器（自研，无 Apache POI 依赖）。
 *
 * XLSX 本质是 zip 包，内部为 XML：
 *  - xl/workbook.xml            -> 工作表名
 *  - xl/_rels/workbook.xml.rels -> sheet rId -> 文件路径
 *  - xl/sharedStrings.xml       -> 共享字符串表
 *  - xl/worksheets/sheetN.xml   -> 单元格数据
 *  - <mergeCells>               -> 合并区域
 *
 * 仅支持读取单元格文本（含共享字符串、inlineStr、数字），
 * 足够覆盖奥卢课表（校园课表助手导入场景）。
 */
object XlsxReader {

    /** 一个工作表的数据 */
    data class SheetData(
        val name: String,
        /** 行 -> (列下标0起始 -> 文本)，不含合并填充 */
        val rows: List<List<String?>>,
        /** 合并区域，如 A1:B3 */
        val mergedRanges: List<String>
    )

    fun read(input: InputStream): List<SheetData> {
        val zipEntries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(input.buffered()).use { zip ->
            val sheet=Regex("""xl/worksheets/[^/]+\.xml""")
            val buffer=ByteArray(8192)
            var total=0
            var count=0
            while(true) {
                val entry=zip.nextEntry ?: break
                require(++count<=1024) { "文件条目过多" }
                val keep=entry.name in setOf("xl/sharedStrings.xml","xl/workbook.xml","xl/_rels/workbook.xml.rels") || sheet.matches(entry.name)
                val output=if(keep) java.io.ByteArrayOutputStream() else null
                while(true) {
                    val size=zip.read(buffer)
                    if(size<0) break
                    total+=size
                    require(total<=24*1024*1024 && (output?.size() ?: 0)+size<=6*1024*1024) { "课表文件过大，请重新导出" }
                    output?.write(buffer,0,size)
                }
                if(output!=null) {
                    require(entry.name !in zipEntries && zipEntries.size<35) { "工作表过多或重复" }
                    zipEntries[entry.name]=output.toByteArray()
                }
                zip.closeEntry()
            }
        }

        // 1. 共享字符串表
        val sharedStrings = zipEntries["xl/sharedStrings.xml"]
            ?.let { parseSharedStrings(it.inputStream()) }
            ?: emptyList()

        // 2. 工作簿：sheet 名称与路径
        val sheets = parseWorkbook(zipEntries)

        return sheets.mapNotNull { (name, path) ->
            val xml = zipEntries[path] ?: return@mapNotNull null
            parseSheet(name, xml.inputStream(), sharedStrings)
        }
    }

    private fun parseSharedStrings(input: InputStream): List<String> {
        val parser = newParser(input)
        val result = mutableListOf<String>()
        val text = StringBuilder()
        var inSi = false
        var inT = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> {
                        inSi = true
                        text.setLength(0)
                    }
                    "t" -> inT = true
                }
                XmlPullParser.TEXT -> if (inT) text.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inT = false
                    "si" -> if (inSi) {
                        require(result.size<50000 && text.length<=32768) { "共享字符串超限" }
                        result.add(text.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    /** 解析 workbook.xml + rels，返回 (sheetName -> 内部xml路径) */
    private fun parseWorkbook(entries: Map<String, ByteArray>): List<Pair<String, String>> {
        val workbookXml = entries["xl/workbook.xml"] ?: return emptyList()
        val relsXml = entries["xl/_rels/workbook.xml.rels"] ?: return emptyList()

        // sheet name <-> rId
        val sheetByRid = LinkedHashMap<String, String>()
        val parser = newParser(workbookXml.inputStream())
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val rid = parser.getAttributeValue(null, "id")
                    ?: parser.getAttributeValue(null, "r:id")
                    ?: parser.getAttributeValue(
                        "http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                val name = parser.getAttributeValue(null, "name") ?: ""
                if (rid != null) sheetByRid[rid] = name
            }
            event = parser.next()
        }

        // rId -> target 路径
        val ridToTarget = HashMap<String, String>()
        parser.setInput(relsXml.inputStream(), "UTF-8")
        event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (id != null && target != null) ridToTarget[id] = normalizePath(target)
            }
            event = parser.next()
        }

        return sheetByRid.mapNotNull { (rid, name) ->
            val target = ridToTarget[rid] ?: return@mapNotNull null
            name to target
        }
    }

    private fun normalizePath(target: String): String {
        val path = if (target.startsWith("/")) target.drop(1) else "xl/$target"
        val parts = mutableListOf<String>()
        for (part in path.split('/')) when (part) {
            "", "." -> Unit
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
            else -> parts.add(part)
        }
        return parts.joinToString("/")
    }

    private fun parseSheet(name: String, input: InputStream, sharedStrings: List<String>): SheetData {
        val parser = newParser(input)
        val rows = mutableListOf<MutableList<String?>>()
        val merged = mutableListOf<String>()
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        val rowIndex = parser.getAttributeValue(null, "r")?.toIntOrNull() ?: (rows.size + 1)
                        require(rowIndex in 1..4096) { "工作表行号超限" }
                        // 补齐行
                        while (rows.size < rowIndex) rows.add(mutableListOf())
                    }
                    "mergeCell" -> parser.getAttributeValue(null, "ref")?.let {
                        require(merged.size < 8192 && it.split(":").all { ref ->
                            ref.length<=10 && rowFromRef(ref) in 1..4096 && columnFromRef(ref) in 0..127
                        }) { "合并范围超限" }
                        merged.add(it)
                    }
                    "c" -> parseCell(parser, rows, sharedStrings)
                }
            }
            event = parser.next()
        }
        return SheetData(name, rows, merged)
    }

    /** 解析单个 <c> 单元格，写回到 rows */
    private fun parseCell(parser: XmlPullParser, rows: MutableList<MutableList<String?>>, sharedStrings: List<String>) {
        val ref = parser.getAttributeValue(null, "r") ?: return
        val col = columnFromRef(ref)
        val row = rowFromRef(ref)
        val type = parser.getAttributeValue(null, "t") ?: "n"

        // 读取 <c> 内文本
        val text = StringBuilder()
        var textTag: String? = null
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.START_TAG -> {
                    depth++
                    if (parser.name == "v" || (type == "inlineStr" && parser.name == "t")) {
                        textTag = parser.name
                    }
                }
                XmlPullParser.TEXT -> if (textTag != null) text.append(parser.text)
                XmlPullParser.END_TAG -> {
                    if (parser.name == textTag) textTag = null
                    depth--
                }
            }
        }
        // 返回时停在 </c>，由外层推进；否则紧接着的下一个 <c> 会被跳过。
        val raw = text.toString()
        val value = if (type == "s") raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } else raw
        require(row in 1..4096 && col in 0..127 && ref.length<=10) { "工作表行列超限" }

        // 写入 rows
        while (rows.size < row) rows.add(mutableListOf())
        val r = rows[row - 1]
        while (r.size <= col) r.add(null)
        r[col] = value
    }

    /** A1 -> 列下标（0起始） */
    fun columnFromRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') col = col * 26 + (ch - 'A' + 1)
            else if (ch in '0'..'9') break
        }
        return col - 1
    }

    /** A1 -> 行号（1起始） */
    fun rowFromRef(ref: String): Int {
        val digits = ref.filter { it in '0'..'9' }
        return digits.toIntOrNull() ?: 0
    }

    private fun newParser(input: InputStream): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        parser.setInput(input, "UTF-8")
        return parser
    }
}
