package com.njit.timetable.ui

import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import com.njit.timetable.ui.query.scoreBands
import com.njit.timetable.ui.timetable.nextClass
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class PresentationTest {
    private val first = Course(userId = 1, name = "早课", dayOfWeek = 2, startPeriod = 1, endPeriod = 2,
        weeks = setOf(1), source = CourseSource.MANUAL)
    private val afternoon = first.copy(name = "下午", startPeriod = 5, endPeriod = 6)
    private val rows = listOf(afternoon, first, first.copy(dayOfWeek = 3))

    @Test fun upcomingAndOngoing() {
        listOf("07:00", "08:00", "08:50", "09:39").forEach {
            assertEquals(first, nextClass(rows, 2, LocalTime.parse(it)))
        }
        assertEquals(afternoon, nextClass(rows, 2, LocalTime.parse("09:40")))
        assertNull(nextClass(rows, 2, LocalTime.parse("15:20")))
    }

    @Test fun noWrongWeekOrDay() {
        assertNull(nextClass(rows, 0, LocalTime.MIN))
        assertNull(nextClass(rows, 1, LocalTime.MIN))
        assertNull(nextClass(listOf(first.copy(endPeriod = 12)), 2, LocalTime.MIN))
    }

    @Test fun numericDistributionKeepsOtherGradesSeparate() {
        val scores = listOf("0", "59.9", "60", "69.9", "70", "80", "89.99", "90", "100", "通过", "", "NaN", "-1", "101")
        assertEquals(listOf(2, 2, 1, 2, 2, 5), scoreBands(scores))
        assertEquals(scores.size, scoreBands(scores).sum())
        assertEquals(0, scoreBands(emptyList()).sum())
    }
}
