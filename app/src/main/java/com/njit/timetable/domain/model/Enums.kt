package com.njit.timetable.domain.model

/** 课程来源 */
enum class CourseSource {
    /** 正方教务系统抓取 */
    ZHENG_FANG,

    /** 手动添加 */
    MANUAL,

    /** CSV/Excel通用导入 */
    IMPORT,

    /** 奥卢课表专用导入 */
    OULU_IMPORT
}

/** 课程类型（奥卢课表解析用） */
enum class CourseType {
    /** 讲座/理论课 */
    LECTURE,

    /** 练习/实验课 */
    EXERCISE,

    /** 自习/自主学习（可被开关过滤） */
    SELF_STUDY,

    /** 其他/未识别 */
    OTHER
}

/** 周次模式 */
enum class WeekPattern {
    /** 每周 */
    ALL,

    /** 单周 */
    ODD,

    /** 双周 */
    EVEN
}
