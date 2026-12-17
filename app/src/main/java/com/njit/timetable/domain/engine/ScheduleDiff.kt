package com.njit.timetable.domain.engine

import com.njit.timetable.data.local.entity.CourseEntity

data class Meeting(val name:String, val teacher:String, val group:String, val week:Int,
    val day:Int, val from:Int, val to:Int, val place:String, val type:String) {
    val whenText get() = "第${week}周 周${"一二三四五六日"[day-1]} $from–${to}节 $place"
    val title get() = listOf(name,teacher,group.takeIf { it.length<=24 }.orEmpty()).filter(String::isNotBlank).joinToString(" · ")
}

data class ScheduleDiff(val changes: List<String>, val removedWeeks: Set<Int>, val reduced: Boolean,
    val oldCount: Int, val newCount: Int) {
    companion object {
        private fun meetings(rows: List<CourseEntity>) = rows.flatMap { row ->
            row.weeks.split(",").mapNotNull(String::toIntOrNull).distinct().map {
                Meeting(row.name,row.teacher,if(row.source=="ZHENG_FANG") row.importBatch.orEmpty() else "",
                    it,row.dayOfWeek,row.startPeriod,row.endPeriod,row.location,row.type)
            }
        }.distinct().sortedWith(compareBy({ it.week },{ it.day },{ it.from },{ it.name }))
        fun compare(previous: List<CourseEntity>, next: List<CourseEntity>): ScheduleDiff {
            val old = meetings(previous)
            val fresh = meetings(next)
            val added = (fresh - old.toSet()).toMutableList()
            // 旧版课程没有教学班标识。只在其他字段完全相同且唯一时补配，避免把升级误报为调课。
            val removed = (old - fresh.toSet()).filterNot { prior ->
                if (prior.group.isNotEmpty()) false else {
                    val same=added.singleOrNull { it.copy(group="")==prior }
                    same!=null && added.remove(same)
                }
            }
            val lines = mutableListOf<String>()
            for (item in removed) {
                val candidates = added.filter { it.name==item.name && it.group==item.group &&
                    it.type==item.type && it.teacher==item.teacher && it.week==item.week }
                val match = candidates.singleOrNull { it.day==item.day && it.from==item.from && it.to==item.to }
                    ?: candidates.singleOrNull()
                if (match == null) lines += "减少  ${item.title}\n${item.whenText}"
                else {
                    added.remove(match)
                    val label = if (match.copy(place=item.place)==item) "换教室" else "调课"
                    lines += "$label  ${item.title}\n${item.whenText} → ${match.whenText}"
                }
            }
            for (item in added) lines += "新增  ${item.title}\n${item.whenText}"
            return ScheduleDiff(lines,old.map { it.week }.toSet() - fresh.map { it.week }.toSet(),
                old.isNotEmpty() && fresh.size*4 <= old.size*3,old.size,fresh.size)
        }
    }
}
