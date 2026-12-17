package com.njit.timetable.domain.engine

data class PeriodTime(val start: String, val end: String)

/**
 * 南工程节次时间表（用户确认版）：
 * 1节 08:00 | 2节 08:55 | 3节 10:10 | 4节 11:05 | 5节 13:40
 * 6节 14:35 | 7节 15:40 | 8节 16:35 | 9节 18:30 | 10节 19:25 | 11节 20:20
 */
object PeriodTimes {
    val ALL: List<PeriodTime> = listOf(
        PeriodTime("08:00", "08:45"),
        PeriodTime("08:55", "09:40"),
        PeriodTime("10:10", "10:55"),
        PeriodTime("11:05", "11:50"),
        PeriodTime("13:40", "14:25"),
        PeriodTime("14:35", "15:20"),
        PeriodTime("15:40", "16:25"),
        PeriodTime("16:35", "17:20"),
        PeriodTime("18:30", "19:15"),
        PeriodTime("19:25", "20:10"),
        PeriodTime("20:20", "21:05")
    )

    const val COUNT = 11

    /** 周课表每节高度（dp），课程块高度 = 节数 × 此值 */
    const val ROW_HEIGHT_DP = 62
}
