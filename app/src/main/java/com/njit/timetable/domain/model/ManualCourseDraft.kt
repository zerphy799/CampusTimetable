package com.njit.timetable.domain.model

import com.njit.timetable.data.remote.ZhengFangParser

/** 手动课程输入，保存前统一校验，避免非法时间进入课表网格。 */
data class ManualCourseDraft(
    val name: String = "",
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int = 1,
    val startPeriod: Int = 1,
    val endPeriod: Int = 2,
    val weeksText: String = "1-16",
    val weekPattern: WeekPattern = WeekPattern.ALL
) {
    fun toCourse(userId: Long): Course {
        require(name.isNotBlank()) { "请填写课程名称" }
        require(dayOfWeek in 1..7) { "请选择周一至周日" }
        require(startPeriod in 1..11 && endPeriod in startPeriod..11) { "结束节次不能早于开始节次" }
        val weeks = ZhengFangParser.parseZcd(weeksText).filter {
            when (weekPattern) {
                WeekPattern.ALL -> true
                WeekPattern.ODD -> it % 2 == 1
                WeekPattern.EVEN -> it % 2 == 0
            }
        }.toSet()
        require(weeks.isNotEmpty()) { "请填写1至30周内的有效周次，如1-16或1-8,10-16，并检查单双周选择" }
        return Course(
            userId = userId, name = name.trim(), teacher = teacher.trim(), location = location.trim(),
            dayOfWeek = dayOfWeek, startPeriod = startPeriod, endPeriod = endPeriod,
            weeks = weeks, weekPattern = weekPattern, source = CourseSource.MANUAL
        )
    }
}
