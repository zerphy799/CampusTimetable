package com.njit.timetable.domain.engine

import com.njit.timetable.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class GlobalBehaviorTest {
    @Test fun failingTextGradesDoNotMatchPassingSubstrings() {
        listOf("不及格", "不通过", "不合格", "未通过", "缺考", "作弊").forEach {
            assertEquals(it, 0.0, GpaCalculator.scoreToPoint(it)!!, 0.0)
        }
        assertEquals(2.0, GpaCalculator.scoreToPoint("及格")!!, 0.0)
        assertEquals(2.0, GpaCalculator.scoreToPoint("通过")!!, 0.0)
    }

    @Test fun weightedSummaryIncludesFailuresAndExcludesInvalidCredits() {
        val summary = GpaCalculator.summarize(listOf("90" to "2", "不及格" to "1", "待定" to "3", "100" to "NaN"))
        assertEquals(3.0, summary.credits, 0.0)
        assertEquals(10.0 / 3, summary.average!!, 1e-10)
        assertNull(GpaCalculator.scoreToPoint("NaN"))
        assertNull(GpaCalculator.scoreToPoint("200"))
    }

    @Test fun displayTogglesNeverLoseCoursesOrHideAcademicCourses() {
        val base = ManualCourseDraft(name = "课程").toCourse(1)
        val courses = listOf(base, base.copy(source = CourseSource.ZHENG_FANG),
            base.copy(source = CourseSource.OULU_IMPORT), base.copy(source = CourseSource.IMPORT),
            base.copy(source = CourseSource.OULU_IMPORT, type = CourseType.SELF_STUDY))
        assertEquals(1, visibleCourses(courses, false, false, false).size)
        assertEquals(2, visibleCourses(courses, false, true, false).count { it.source != CourseSource.ZHENG_FANG })
        assertEquals(5, visibleCourses(courses, true, true, true).size)
        assertEquals(4, visibleCourses(courses, false, true, true).size)
        assertEquals(5, courses.size)
    }

    @Test fun overlappingClassesRemainAccessibleAndDoNotExpandRanges() {
        val a = com.njit.timetable.domain.model.ManualCourseDraft(name="A",startPeriod=1,endPeriod=3).toCourse(1)
        val b = a.copy(name="B",startPeriod=2,endPeriod=4)
        val slots = courseSlots(listOf(a,b))
        assertEquals(listOf(1,2,4),slots.map { it.start })
        assertEquals(listOf(1,3,4),slots.map { it.end })
        assertEquals(listOf(a,b),slots[1].courses)
    }
}
