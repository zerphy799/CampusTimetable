package com.njit.timetable.ui

import com.njit.timetable.data.local.entity.AcademicRecord
import com.njit.timetable.data.remote.Exam
import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import com.njit.timetable.ui.timetable.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ExamScheduleTest {
    private val start = LocalDate.parse("2026-08-31")
    private val friday = LocalDate.parse("2026-12-18")
    private val course = Course(userId=1, name="课", dayOfWeek=5, startPeriod=1, endPeriod=2,
        weeks=setOf(16), source=CourseSource.MANUAL)
    private fun exam(time: String = "2026年12月18日 08:00-10:00", name: String = "考试科目") =
        ExamEntry(1L,"2026-1",Exam(name,time,"东A","101","8","期末"))

    @Test fun datesAcrossYearsAndWeeks() {
        assertEquals(16,exam().week(start))
        assertEquals(18,exam("2027-01-03 09:00-11:00").week(start))
        assertEquals(19,exam("2027-01-04").week(start))
        assertNull(exam("2026-08-30").week(start))
        assertNull(exam("2027-03-29").week(start))
        assertNull(exam("另行通知").week(start))
    }

    @Test fun cachedByAccountAndTerm() {
        val row = exam().exam.json().toString()
        val record = AcademicRecord(1,"exam","2026-1","[{}, null, $row, $row]")
        val rows = listOf(record,record.copy(userId=2),record.copy(kind="room"),
            record.copy(selection="2025-2"),record.copy(content="malformed"))
        assertTrue(readExamCache(0,rows).isEmpty())
        assertTrue(readExamCache(3,rows).isEmpty())
        assertEquals(2,readExamCache(1,rows).size)
        assertEquals(listOf(exam()),readExamCache(1,rows).semesterExams(com.njit.timetable.data.remote.AcademicTerm(2026,1)))
        assertTrue(readExamCache(1,listOf(record.copy(content="[]"))).isEmpty())
    }

    @Test fun relativeToSchoolHoursAndBreaks() {
        assertEquals(1..2,exam().periods)
        assertEquals(2..3,exam("2026/12/18 9：00至11：05").periods)
        assertEquals(9..11,exam("2026.12.18 18:30-21:05").periods)
        assertNull(exam("2026-12-18 11:50-13:40").periods)
        assertNull(exam("2026-12-18 22:00-23:00").periods)
        assertNull(exam("2026-12-18 09:00").periods)
        assertNull(exam("2026-12-18").periods)
    }

    @Test fun examsWithoutCourses() {
        val slot = scheduleSlots(emptyList(),listOf(exam())).single()
        assertEquals(5,slot.day)
        assertEquals(1,slot.start)
        assertEquals(2,slot.end)
        assertEquals("东A · 101",slot.exams.single().place)
        assertEquals("8",slot.exams.single().exam.seat)
        assertTrue(slot.courses.isEmpty())
    }

    @Test fun mixedScheduleKeepsBothOnPartialOverlap() {
        val test = exam("2026-12-18 09:00-11:00")
        val slots = scheduleSlots(listOf(course),listOf(test))
        assertEquals(listOf(1,2,3),slots.map { it.start })
        assertEquals(listOf(course),slots[1].courses)
        assertEquals(listOf(test),slots[1].exams)
        assertTrue(slots[0].exams.isEmpty())
        assertTrue(slots[2].courses.isEmpty())
    }

    @Test fun twoSimultaneousExamsAndOneCourse() {
        val tests = listOf(exam(),exam(name="科目二"))
        val slot = scheduleSlots(listOf(course),tests).single()
        assertEquals(tests,slot.exams)
        assertEquals(listOf(course),slot.courses)
    }

    @Test fun agendaChronologyIncludingUntimedAndMidday() {
        val early = exam("2026-12-18 07:30-09:00")
        val late = exam("2026-12-18 12:00-13:00")
        val unknown = exam("2026-12-18")
        val exams = listOf(unknown,late,early)
        assertEquals(listOf(AgendaItem.Test(early),AgendaItem.Lesson(course),AgendaItem.Test(late),AgendaItem.Test(unknown)),
            agendaFor(friday,listOf(course),exams))
        assertTrue(agendaFor(friday.plusDays(1),listOf(course),exams).isEmpty())
    }

    @Test fun noExamNoticeForOtherWeeksOrUndatedExams() {
        val future = exam("2027-01-03 09:00-11:00")
        val tests = listOf(future,exam("另行通知"))
        val now = LocalDateTime.parse("2026-12-15T09:00")
        assertNull(tests.forWeek(start,16).weekNotice(now))
        assertNull(tests.forWeek(start,17).weekNotice(now))
        assertEquals(future, tests.forWeek(start,18).weekNotice(now))
        assertNull(tests.forWeek(start,19).weekNotice(now))
    }

    @Test fun noticeUsesOnlyExamsOfViewedWeek() {
        val later = exam("2026-12-19 09:00-11:00")
        val tests = listOf(exam(),later,exam("2027-01-03 09:00-11:00")).forWeek(start,16)
        assertEquals(exam(),tests.weekNotice(LocalDateTime.parse("2026-12-18T09:59")))
        assertEquals(later,tests.weekNotice(LocalDateTime.parse("2026-12-18T10:00")))
        assertEquals(exam(),tests.weekNotice(LocalDateTime.parse("2027-01-02T09:00")))
    }
}
