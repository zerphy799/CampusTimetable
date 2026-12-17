package com.njit.timetable.data.remote

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

data class GradePart(val name: String, val score: String, val weight: String = "")

/** 只抽取已发布的分项，不执行教务页脚本、不保存网页或以总评推算分数。 */
object GradeDetails {
    private val known = linkedMapOf(
        "平时" to listOf("pscj", "pscjmc"),
        "期中" to listOf("qzcj", "qzcjmc"),
        "期末" to listOf("qmcj", "qmcjmc"),
        "实验" to listOf("sycj"),
        "上机" to listOf("shangjicj"),
        "实践" to listOf("sjcj"),
        "考勤" to listOf("kqcj"),
        "作业" to listOf("zycj"),
        "卷面" to listOf("jmcj"),
        "过程性" to listOf("gcxcj")
    )
    private val totals = setOf("总", "总评", "总成绩", "总分", "最终", "综合", "合计", "总计", "成绩")
    private val missing = setOf("", "null", "undefined", "-", "--", "—", "未录入", "未公布", "暂无")
    private fun clean(value: String) = value.replace('\u00a0',' ').trim().takeUnless { it.lowercase() in missing }.orEmpty()
    private fun JSONObject.field(vararg names: String) = names.firstNotNullOfOrNull { name ->
        val raw = opt(name) ?: opt(name.uppercase())
        if (raw is Number || raw is String) clean(raw.toString()).ifBlank { null } else null
    }.orEmpty()

    private val percent = Regex("""\d{1,3}(?:\.\d+)?\s*[%％]""")
    private val grade = Regex("""(?:\d{1,3}(?:\.\d+)?|[A-F][+-]?|优[秀]?|良[好]?|中[等]?|[不未]?(?:及格|合格|通过)|缺考|缓考|免考|作弊)""")
    private fun label(raw: String) = percent.replace(raw, "").replace(Regex("""[\s:：()（）【】\[\]]"""), "")
        .removeSuffix("成绩").removeSuffix("分数").removeSuffix("分")
    private fun part(name: String, value: String, weight: String = ""): GradePart? {
        val key = label(name)
        val mark = clean(value).removeSuffix("分").trim()
        if (key.isEmpty() || key in totals || key.startsWith("总评") || key.length > 28 ||
            key in setOf("学分","学","绩点","序号","比例","占比","权重","百分比","学号","学年","学期","课程名称","排名") ||
            !grade.matches(mark)) return null
        val ratio = clean(weight).ifEmpty { percent.find(name)?.value.orEmpty() }
        return GradePart(key, mark, ratio.takeIf { it.matches(Regex("""\d{1,3}(?:\.\d+)?\s*[%％]?""")) }.orEmpty())
    }

    fun row(o: JSONObject): JwglxtApi.GradeRow {
        val score = o.field("cj", "zcj", "zpcj")
        return JwglxtApi.GradeRow(
            course = o.field("kcmc"), credit = o.field("xf"), score = score, gpa = o.field("jd"),
            type = o.field("kcxzmc"), term = (o.field("xnmc","xnmmc") + " " + o.field("xqmc","xqmmc")).trim(),
            teacher = o.field("jsxm","jsmc"), detail = "",
            classId = o.field("jxb_id","jxbid","jxbId"),
            courseCode = o.field("kch","kch_id"), attempt = o.field("ksxzdm","ksxz"),
            parts = inline(o).distinctBy { it.name }
        )
    }

    private fun inline(o: JSONObject) = known.mapNotNull { (name, fields) ->
        part(name, o.field(*fields.toTypedArray()))
    }

    fun legacy(text: String) = text.split('　','｜','|').mapNotNull { token ->
        val fields = token.trim().split(Regex("""[\s:：]+"""), limit = 2)
        if (fields.size == 2 && label(fields[0]) in known) part(fields[0],fields[1]) else null
    }

    private fun jsonParts(o: JSONObject, classId: String): List<GradePart> {
        if (o.optString("success") == "false" || o.optString("status") == "error")
            throw QueryUnavailable("教务未返回明细")
        if (o.field("jxb_id","jxbid","jxbId").let { it.isNotEmpty() && it != classId }) return emptyList()
        val result = inline(o).toMutableList()
        part(o.field("xmblmc","xmmc","cjxmmc"), o.field("xmcj","cj"), o.field("xmbl","bl","cjbl"))?.let(result::add)
        for (field in listOf("items","rows","data","list")) {
            when (val nested = o.opt(field)) {
                is JSONArray -> for (i in 0 until nested.length()) {
                    nested.optJSONObject(i)?.let { result.addAll(jsonParts(it, classId)) }
                }
                is JSONObject -> result.addAll(jsonParts(nested, classId))
            }
        }
        return result
    }

    private val names = setOf("成绩项目","项目名称","分项名称","成绩分项","成绩组成","项目","成绩类型","成绩名称","成绩项","考核项目","分项","成绩类别","考核环节")
    private val scores = setOf("成绩","分数","得分","项目成绩","分项成绩","实际成绩","原始成绩","百分制成绩","成绩值")
    private val weights = setOf("比例","占比","权重","成绩占比","成绩比例","成绩分项比例","分项比例","百分比","项目比例","所占比例")
    private fun heading(value: String) = value.replace(Regex("""[\s()（）%％:：]"""),"")
    private fun table(rows: List<List<String>>): List<GradePart> {
        val result = mutableListOf<GradePart>()
        val headerIndex = rows.indexOfFirst { row -> row.any { heading(it) in names } && row.any { heading(it) in scores } }
        if (headerIndex >= 0) {
            val header = rows[headerIndex]
            val name = header.indexOfFirst { heading(it) in names }
            val score = header.indexOfFirst { heading(it) in scores }
            val weight = header.indexOfFirst { heading(it) in weights }
            for (cells in rows.drop(headerIndex + 1)) {
                val ratio = cells.getOrNull(weight).orEmpty()
                val unit = if (weight >= 0 && ratio.toDoubleOrNull() != null && percentUnit(header[weight])) "%" else ""
                part(cells.getOrNull(name).orEmpty(), cells.getOrNull(score).orEmpty(), ratio + unit)?.let(result::add)
            }
            return result
        }
        // 部分教务页用表头横排各项目，另有页面把项目名和成绩逐对放在同一行。
        for ((index, cells) in rows.withIndex()) {
            val columns = cells.indices.filter { label(cells[it]) in known }
            if (columns.isEmpty()) continue
            val next = rows.getOrNull(index + 1)
            val horizontal = next != null && next.size == cells.size &&
                (columns.size >= 2 || cells.any { label(it) == "总评" } || heading(next.first()) in scores) &&
                columns.none { grade.matches(cells.getOrNull(it + 1).orEmpty()) }
            if (horizontal) {
                val lines = rows.drop(index + 1).takeWhile { it.size == cells.size }
                val grades = lines.firstOrNull { heading(it.first()) in scores } ?: next!!
                val ratios = lines.firstOrNull { heading(it.first()) in weights }
                for (c in columns) part(cells[c], grades[c], ratios?.get(c).orEmpty())?.let(result::add)
            } else {
                for (c in columns) {
                    val adjacent = cells.getOrNull(c+1).orEmpty()
                    val after = cells.getOrNull(c+2).orEmpty()
                    val ratioFirst = percent.matches(adjacent)
                    part(cells[c], if (ratioFirst) after else adjacent,
                        if (ratioFirst) adjacent else after.takeIf { percent.matches(it) }.orEmpty())?.let(result::add)
                }
            }
        }
        return result
    }
    private fun percentUnit(header: String) = '%' in header || '％' in header

    fun parse(response: String, classId: String): List<GradePart> {
        val raw = response.trim().removePrefix("\uFEFF").trim()
        val parts = when {
            raw.startsWith("{") -> jsonParts(JSONObject(raw), classId)
            raw.startsWith("[") -> jsonParts(JSONObject().put("items",JSONArray(raw)), classId)
            else -> {
                val doc = Jsoup.parse(raw)
                if (doc.select("input[type=password]").isNotEmpty() || doc.text().contains("请先登录") ||
                    doc.title().contains("统一身份认证")) throw SessionExpiredException("请重新登录教务")
                doc.select("table").flatMap { table ->
                    val rows = table.select("tr").filter { it.closest("table") === table }.map { tr ->
                        tr.children().filter { it.tagName() in setOf("td","th") }.map { it.text().trim() }
                    }
                    table(rows)
                }
            }
        }
        return parts.distinctBy { it.name }
    }
}
