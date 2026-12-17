package com.njit.timetable.domain.engine

import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import com.njit.timetable.domain.model.CourseType

fun visibleCourses(courses: List<Course>, selfStudy: Boolean, imported: Boolean, manual: Boolean): List<Course> =
    courses.filter {
        (it.type != CourseType.SELF_STUDY || selfStudy) &&
            (it.source != CourseSource.MANUAL || manual) &&
            (it.source !in setOf(CourseSource.IMPORT, CourseSource.OULU_IMPORT) || imported)
    }

/** Split the day into intervals with the same set of active courses. */
data class CourseSlot(val day: Int, val start: Int, val end: Int, val courses: List<Course>)

fun courseSlots(courses: List<Course>): List<CourseSlot> = courses.groupBy { it.dayOfWeek }.flatMap { (day,rows) ->
    val cuts = rows.flatMap { listOf(it.startPeriod, it.endPeriod + 1) }.distinct().sorted()
    cuts.zipWithNext().mapNotNull { (start,next) ->
        val active = rows.filter { start in it.startPeriod..it.endPeriod }
        if (active.isEmpty()) null else CourseSlot(day,start,next-1,active)
    }
}
