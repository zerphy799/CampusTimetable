package com.njit.timetable.domain.model

/** 课程（合并展示的统一定义） */
data class Course(
    val id: Long = 0L,
    val userId: Long,
    val name: String,
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int,                 // 1=周一 ... 7=周日
    val startPeriod: Int,               // 开始节次 1..12
    val endPeriod: Int,                 // 结束节次
    val weeks: Set<Int>,                // 具体周次集合，如 {1,2,3,...}
    val weekPattern: WeekPattern = WeekPattern.ALL,
    val colorIndex: Int = 0,            // 卡片颜色索引
    val source: CourseSource,           // 来源
    val type: CourseType = CourseType.OTHER, // 课程类型（奥卢自习标记等）
    val importBatch: String? = null,    // 导入批次标识
    val isHiddenByConflict: Boolean = false // 是否因冲突被教务课程覆盖
)
