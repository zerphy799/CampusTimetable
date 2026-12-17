package com.njit.timetable.data.remote

import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 正方教务系统课表解析器。
 *
 * 兼容两种数据源：
 *  1. 课表 JSON 接口（老系统 /jsxsd/xskbcx/xskbcx_cxXsKb.html、新系统 /jwglxt/kbcx/xskbcx_cxXsKb.html）
 *     POST 返回 { kbList: [ { kcmc, xm, cdmc, xqj, ksjc, jsjc, zcd, ... } ] }
 *  2. 老系统课表 HTML 表格页（WebView 中用户手动导航后抓取 DOM）
 */
object ZhengFangParser {

    data class ParseIssue(val row: Int, val name: String, val reason: String, val fields: String = "{}") {
        val message: String get() = "第${row}条${if (name.isBlank()) "" else "「$name」"}：$reason"
    }

    data class ParseResult(val courses: List<Course>, val issues: List<ParseIssue>, val compatible: Int = 0)

    /** 解析课表 JSON（kbList） */
    fun parseJson(json: String, userId: Long): List<Course> = parseJsonResult(json, userId).courses

    fun parseJsonResult(json: String, userId: Long): ParseResult {
        val root = JSONObject(json)
        val list = requireNotNull(root.optJSONArray("kbList")) { "返回数据中没有课表列表" }
        val courses = mutableListOf<Course>()
        val issues = mutableListOf<ParseIssue>()
        var compatible = 0
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i)
            try {
                requireNotNull(item) { "课程条目不是对象" }
                val name = item.text("kcmc")
                require(name.isNotEmpty()) { "缺少课程名称" }
                val day = listOf("xqj", "xqjmc").firstNotNullOfOrNull { key ->
                    val value = normalize(item.text(key)).removePrefix("星期").removePrefix("周")
                    value.toIntOrNull()?.takeIf { it in 1..7 }
                        ?: listOf("一","二","三","四","五","六","日","天").indexOf(value)
                            .takeIf { it >= 0 }?.let { (it + 1).coerceAtMost(7) }
                } ?: errorField("星期格式无法识别")
                val first = item.text("ksjc")
                val last = item.text("jsjc")
                val candidates = listOf(item.text("jcor"), item.text("jcs"),
                    if (first.isNotEmpty() && last.isNotEmpty()) "$first-$last" else if (item.text("jcor").isEmpty() && item.text("jcs").isEmpty()) first else "")
                val (start, end) = candidates.firstNotNullOfOrNull { periods(it) }
                    ?: errorField("节次格式无法识别或超出1至11节")
                val weeks = parseZcd(item.text("zcd"))
                require(weeks.isNotEmpty()) { "周次格式无法识别" }
                if (periods(candidates.first()) == null || item.text("xqj").toIntOrNull() != day ||
                    normalize(item.text("zcd")) != item.text("zcd") || !candidates.first().matches(Regex("""\d+(-\d+)?节?"""))) compatible++
                courses += Course(
                    userId = userId, name = name,
                    teacher = item.text("xm"), location = item.text("cdmc"),
                    dayOfWeek = day, startPeriod = start, endPeriod = end,
                    weeks = weeks, importBatch = item.text("jxb_id").ifEmpty { item.text("jxbmc") }.ifBlank { null }, source = CourseSource.ZHENG_FANG
                )
            } catch (e: IllegalArgumentException) {
                val fields = JSONObject()
                if (item != null) for (key in listOf("kcmc","xm","cdmc","xqj","xqjmc","jcor","jcs","ksjc","jsjc","zcd")) {
                    item.text(key).takeIf { it.isNotEmpty() }?.let { fields.put(key, it) }
                }
                issues += ParseIssue(i + 1, item?.text("kcmc").orEmpty(), e.message ?: "课程格式无法识别", fields.toString())
            }
        }
        return ParseResult(courses, issues, compatible)
    }

    private fun errorField(reason: String): Nothing = throw IllegalArgumentException(reason)

    private fun normalize(input: String) = java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFKC)
        .replace(Regex("[至到~～—–−－]"), "-").replace('\u00a0',' ').trim()

    private fun periods(raw: String): Pair<Int, Int>? {
        val text = normalize(raw).removePrefix("第").removeSuffix("节").trim()
        val pair = Regex("""(\d+)(?:\s*-\s*(\d+))?""").matchEntire(text)
        if (pair == null) {
            val parts = text.split(Regex("""\s*[,、]\s*""")).map { it.toIntOrNull() ?: return null }
            if (parts.size !in 2..11 || parts.any { it !in 1..11 } || parts.zipWithNext().any { it.second != it.first + 1 }) return null
            return parts.first() to parts.last()
        }
        val a = pair.groupValues[1].toIntOrNull() ?: return null
        val b = pair.groupValues[2].ifEmpty { pair.groupValues[1] }.toIntOrNull() ?: return null
        return if (a in 1..11 && b in a..11) a to b else null
    }

    private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key).trim()

    /** 解析老正方课表 HTML 表格（兜底：用户导航到课表页后抓 DOM） */
    fun parseHtml(html: String, userId: Long): List<Course> = parseHtmlResult(html, userId).courses

    fun parseHtmlResult(html: String, userId: Long): ParseResult {
        val doc = Jsoup.parse(html)
        val table = doc.selectFirst("table") ?: return ParseResult(emptyList(), emptyList())
        val rows = table.select("tr")
        if (rows.isEmpty()) return ParseResult(emptyList(), emptyList())

        // 定位表头行（含 星期/节次）
        var headerIdx = 0
        for ((i, tr) in rows.withIndex()) {
            val t = tr.text()
            if (t.contains("星期") || t.contains("周一") || t.contains("星期一")) {
                headerIdx = i
                break
            }
        }

        val courses = mutableListOf<Course>()
        val issues = mutableListOf<ParseIssue>()
        for ((index, tr) in rows.drop(headerIdx + 1).withIndex()) {
            val tds = tr.select("td")
            if (tds.isEmpty()) continue
            val first = tds.firstOrNull()?.text()?.trim() ?: ""
            val period = extractPeriod(first) ?: continue
            // 第一个 td 是节次/时间，后续 td 对应 周一..周日
            for (d in 1..7) {
                val td = tds.getOrNull(d) ?: break
                if (td.text().isBlank()) continue
                val parsed = parseCell(td, d, period, userId)
                if (parsed == null) {
                    issues += ParseIssue(headerIdx + index + 2, "", "周${d}第${period}节的课程格式无法识别")
                } else {
                    courses.addAll(parsed)
                }
            }
        }
        return ParseResult(courses, issues)
    }

    /** "1-2节" / "第1节" / "1" -> 节次 */
    private fun extractPeriod(text: String): Int? {
        val m = Regex("(\\d+)\\s*-\\s*(\\d+)").find(text)
        return if (m != null) m.groupValues[1].toIntOrNull()?.takeIf { it in 1..11 }
        else text.filter { it.isDigit() }.take(2).toIntOrNull()?.takeIf { it in 1..11 }
    }

    /** 解析课程单元格（div 分段 或 <br> 分段） */
    private fun parseCell(td: Element, day: Int, period: Int, userId: Long): List<Course>? {
        val lines = mutableListOf<String>()
        td.select("div").forEach { lines.add(it.text().trim()) }
        if (lines.isEmpty()) {
            val own = td.ownText().trim()
            if (own.isNotBlank()) lines.add(own)
        }
        if (lines.isEmpty()) return null

        val name = lines.first()
        if (name.isEmpty() || name == "&nbsp;") return null

        var weeks: Set<Int>? = null
        var teacher = ""
        var location = ""
        for (line in lines.drop(1)) {
            when {
                weeks == null && line.contains("周") -> weeks = parseZcd(line)
                line.contains("@") -> location = line.removePrefix("@").trim()
                location.isEmpty() && (line.contains("楼") || line.contains("室") ||
                    line.contains("馆") || line.contains("教") || line.contains("C") || line.contains("B")) ->
                    location = line.trim()
                teacher.isEmpty() -> teacher = line.trim()
            }
        }

        val ws = weeks?.takeIf { it.isNotEmpty() } ?: return null
        return listOf(
            Course(
                userId = userId, name = name, teacher = teacher, location = location,
                dayOfWeek = day, startPeriod = period, endPeriod = period,
                weeks = ws, source = CourseSource.ZHENG_FANG
            )
        )
    }

    /**
     * 周次解析："1-16周" -> {1..16}；"1-8周,10-16周" 同理；
     * 含"单"只取奇数、含"双"只取偶数。
     */
    fun parseZcd(zcd: String): Set<Int> {
        val s = normalize(zcd).replace("周", "").replace("第", "").trim()
        if (s.isEmpty()) return emptySet()
        val parts = s.split(Regex("[,，、;；]+|(?<=\\d)\\s+(?=\\d)"))
        val weeks = mutableSetOf<Int>()
        val range = Regex("^(\\d+)(?:\\s*[-~—－]\\s*(\\d+))?\\s*(?:[（(]?([单双])[）)]?)?$")
        // “1-4,7-10周(单)”共用一个周标记。“1-4周,7-10周(单)”按各段独立解释。
        val shared = zcd.count { it == '周' } <= 1 && zcd.count { it == '单' || it == '双' } == 1 &&
            s.trimEnd(')', ' ').lastOrNull() in listOf('单','双')
        val globalPattern = if (shared) s.trimEnd(')', ' ').last().toString() else ""
        for (p in parts) {
            val m = range.matchEntire(p.trim()) ?: return emptySet()
            val a = m.groupValues[1].toIntOrNull() ?: return emptySet()
            val b = m.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull()
                ?: if (m.groupValues[2].isEmpty()) a else return emptySet()
            if (a !in 1..30 || b !in a..30) return emptySet()
            val pattern = m.groupValues[3].ifEmpty { globalPattern }
            for (w in a..b) {
                if (pattern == "单" && w % 2 == 0) continue
                if (pattern == "双" && w % 2 != 0) continue
                weeks.add(w)
            }
        }
        return weeks
    }
}
