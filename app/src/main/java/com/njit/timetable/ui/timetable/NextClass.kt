package com.njit.timetable.ui.timetable

import com.njit.timetable.domain.engine.PeriodTimes
import com.njit.timetable.domain.model.Course
import java.time.LocalTime

/** 仅在当前周显示今天尚未结束的第一门课。 */
internal fun nextClass(rows: List<Course>, today: Int, time: LocalTime): Course? {
    if (today !in 1..7) return null
    return rows.filter {
        it.dayOfWeek == today && it.startPeriod in 1..it.endPeriod &&
            it.endPeriod <= PeriodTimes.COUNT && time < LocalTime.parse(PeriodTimes.ALL[it.endPeriod - 1].end)
    }.minByOrNull { it.startPeriod }
}
