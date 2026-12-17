package com.njit.timetable.data.remote

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

data class AcademicTerm(val year: Int, val term: Int) {
    init { require(term in 1..2 && year in 2000..2200) }
    val key get() = "$year-$term"
    val form get() = mapOf("xnm" to year.toString(), "xqm" to if (term == 1) "3" else "12")
    companion object {
        const val FIRST_YEAR = 2024
        fun selectableYears(date: LocalDate) = FIRST_YEAR..maxOf(2029, date.year + 1)
        fun yearLabels(date: LocalDate) = selectableYears(date).map { "$it-${it + 1}" }
    }
}

data class RoomRequest(val start: LocalDate, val date: LocalDate, val first: Int, val last: Int, val term: AcademicTerm, val weeks:Int=30, val firstDay:LocalDate=start) {
    val week = (ChronoUnit.DAYS.between(start,date).toInt() / 7) + 1
    val key get() = "${term.key}/$start/$date/$first-$last"
    val valid get() = !date.isBefore(firstDay) && week in 1..weeks && first in 1..11 && last in first..11
    fun form(period: Int): Map<String,String> {
        require(valid && period in first..last)
        return term.form + mapOf("fwzt" to "cx", "xqh_id" to "", "cdlb_id" to "", "cdejlb_id" to "",
            "qszws" to "", "jszws" to "", "cdmc" to "", "lh" to "", "jyfs" to "0", "cdjylx" to "",
            "sfbhkc" to "", "zcd" to (1 shl (week-1)).toString(), "xqj" to date.dayOfWeek.value.toString(),
            "jcd" to (1 shl (period-1)).toString())
    }
}

private fun JSONObject.field(vararg keys: String): String = keys.firstNotNullOfOrNull {
    optString(it).trim().takeUnless { v -> v.isEmpty() || v == "null" }
}.orEmpty()

data class Exam(val name: String, val time: String, val location: String, val room: String, val seat: String, val type: String) {
    val date = Regex("""(\d{4})[-年/.](\d{1,2})[-月/.](\d{1,2})""").find(time)?.destructured?.let { (y,m,d) ->
        runCatching { LocalDate.of(y.toInt(),m.toInt(),d.toInt()) }.getOrNull()
    }
    private val times = Regex("""(\d{1,2})[:：](\d{2})""").findAll(time).mapNotNull {
        runCatching { LocalTime.of(it.groupValues[1].toInt(),it.groupValues[2].toInt()) }.getOrNull()
    }.toList()
    val startTime get() = times.firstOrNull()
    val endTime get() = times.lastOrNull()?.takeIf { times.size >= 2 && it > times.first() }
    val start get() = date?.atTime(startTime ?: LocalTime.MAX)
    fun status(now: LocalDateTime): String {
        val day = date ?: return "时间待定"
        val n = ChronoUnit.DAYS.between(now.toLocalDate(),day)
        return when {
            n < 0 -> "已结束"
            n > 0 -> "还有 ${n} 天"
            times.size < 2 -> "今天"
            now.toLocalTime() >= times.last() -> "已结束"
            now.toLocalTime() >= times.first() -> "进行中"
            else -> "今天"
        }
    }
    fun json() = JSONObject().put("kcmc",name).put("kssj",time).put("cdmc",location).put("kcmc2",room)
        .put("zwh",seat).put("ksxz",type)
    companion object {
        fun read(o: JSONObject): Exam {
            val name = o.field("kcmc","kc_mc")
            require(name.isNotBlank()) { "考试信息缺少课程名" }
            val raw = o.field("kssj","kssjms","kssjd").ifBlank {
                listOf(o.field("kskssj"),o.field("ksjssj")).filter { it.isNotBlank() }.joinToString("-")
            }
            val date = o.field("ksrq","ksrqmc")
            val time = if (raw.contains(Regex("""\d{4}[-年/.]"""))) raw else "$date $raw".trim()
            return Exam(name,time,o.field("cdmc","ksdd","jsmc"),o.field("kcmc2","kchmc","kscmc","ksc","ksch"),
                o.field("zwh","zwhmc"),o.field("ksxzmc","ksxz","ksfsmc","ksfs"))
        }
    }
}

data class Classroom(val name:String, val campus:String, val building:String, val seats:String, val type:String, val id:String) {
    val identity get() = id.ifBlank { "$campus/$building/$name" }
    fun json() = JSONObject().put("cdmc",name).put("xqmc",campus).put("jxlmc",building).put("zws",seats)
        .put("cdlbmc",type).put("cd_id",id)
    companion object {
        fun read(o:JSONObject): Classroom {
            val name = o.field("cdmc","jsmc")
            require(name.isNotEmpty()) { "缺少教室名称" }
            return Classroom(name,o.field("xqmc","cdxqmc"),o.field("jxlmc","lhmc","lh"),o.field("zws","zws1","rl"),
                o.field("cdlbmc","jslxmc"),o.field("cd_id","cdbh"))
        }
    }
}

class QueryUnavailable(message:String): IllegalStateException(message)

object AcademicQuery {
    fun items(content:String):List<JSONObject> {
        val list = JSONArray(content)
        return List(list.length()) { list.getJSONObject(it) }
    }

    suspend fun pages(load:suspend (Int)->String):List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        var previous = ""
        for (page in 1..30) {
            val raw = load(page).trim()
            if (!raw.startsWith("{")) {
                if (raw.contains("authserver") || raw.contains("请先登录") || raw.contains("统一身份认证"))
                    throw SessionExpiredException("请重新登录教务系统")
                throw QueryUnavailable("学校未返回查询列表，请打开教务原页核对")
            }
            val obj = JSONObject(raw)
            if (obj.optString("success") == "false" || obj.optString("status") == "error" || obj.optString("error").isNotBlank())
                throw QueryUnavailable("学校未接受此次查询，请到教务原页核对")
            val rows = obj.optJSONArray("items") ?: throw QueryUnavailable("教务返回格式有变，请打开教务原页核对")
            val count = obj.optInt("totalResult",-1)
            val pages = obj.optInt("totalPage",-1)
            require(rows.toString() != previous && (rows.length() > 0 || page == 1)) { "分页返回异常" }
            previous = rows.toString()
            result.addAll(items(previous))
            if (count >= 0 && result.size > count) throw QueryUnavailable("学校返回数量异常")
            if (pages > page || count > result.size) continue
            if (pages < 0 && count < 0 && rows.length() >= 200) throw QueryUnavailable("无法确认分页完整性")
            return result
        }
        throw QueryUnavailable("查询结果页数异常")
    }

    suspend fun available(request:RoomRequest, load:suspend (Int)->List<Classroom>): List<Classroom> {
        require(request.valid)
        var matches: Map<String,Classroom>? = null
        for (period in request.first..request.last) {
            val rooms = load(period).associateBy { it.identity }
            matches = matches?.filterKeys { it in rooms } ?: rooms
            if (matches.isEmpty()) return emptyList()
        }
        return matches.orEmpty().values.sortedWith(compareBy({it.campus},{it.building},{it.name}))
    }
}
