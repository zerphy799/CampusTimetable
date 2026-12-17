package com.njit.timetable.domain.model

import org.junit.Assert.*
import org.junit.Test

class ManualCourseDraftTest {
    @Test fun manualCourseKeepsOwnerAndScheduleAndTrimsText() {
        val course = ManualCourseDraft(name = "  物理 ", teacher = " 老师 ", location = " A101 ",
            dayOfWeek = 7, startPeriod = 10, endPeriod = 11, weeksText = "1-8,10-16",
            weekPattern = WeekPattern.EVEN).toCourse(42)
        assertEquals(42L, course.userId)
        assertEquals(CourseSource.MANUAL, course.source)
        assertEquals("物理", course.name)
        assertEquals("老师", course.teacher)
        assertEquals("A101", course.location)
        assertEquals(setOf(2, 4, 6, 8, 10, 12, 14, 16), course.weeks)
        assertEquals(7, course.dayOfWeek)
        assertEquals(10, course.startPeriod)
        assertEquals(11, course.endPeriod)
    }

    @Test fun guestCanCreateLocalCourse() {
        assertEquals(0L, ManualCourseDraft(name = "课程").toCourse(0).userId)
    }

    @Test fun invalidDraftsAreRejectedBeforePersistence() {
        val valid = ManualCourseDraft(name = "课程")
        listOf(valid.copy(name = " "), valid.copy(dayOfWeek = 8), valid.copy(startPeriod = 0),
            valid.copy(startPeriod = 5, endPeriod = 2), valid.copy(endPeriod = 12),
            valid.copy(weeksText = "待定"), valid.copy(weeksText = "0-16"),
            valid.copy(weeksText = "1", weekPattern = WeekPattern.EVEN)).forEach { draft ->
            assertThrows(IllegalArgumentException::class.java) { draft.toCourse(1) }
        }
    }
}
