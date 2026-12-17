package com.njit.timetable.ui.timetable

import com.njit.timetable.data.local.entity.AcademicRecord
import com.njit.timetable.data.remote.AcademicTerm
import com.njit.timetable.data.remote.Exam
import com.njit.timetable.domain.engine.PeriodTimes
import com.njit.timetable.domain.engine.WeekCalculator
import com.njit.timetable.domain.engine.courseSlots
import com.njit.timetable.domain.model.Course
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.json.JSONArray

internal data class ExamEntry(val owner: Long, val term: String, val exam: Exam) {
    val place = listOf(exam.location, exam.room).filter(String::isNotBlank).distinct()
        .joinToString(" · ").ifBlank { "考场待定" }

    // 只占用实际相交的节次。课间、午休和未定时考试独立显示。
    val periods: IntRange? = run {
        val from = exam.startTime ?: return@run null
        val to = exam.endTime ?: return@run null
        val hits = PeriodTimes.ALL.indices.filter { i ->
            val period = PeriodTimes.ALL[i]
            from < LocalTime.parse(period.end) && to > LocalTime.parse(period.start)
        }
        if (hits.isEmpty()) null else (hits.first() + 1)..(hits.last() + 1)
    }

    fun week(start: LocalDate): Int? {
        val date = exam.date ?: return null
        if (date < start || date >= start.plusWeeks(TimetableViewModel.MAX_WEEK.toLong())) return null
        return WeekCalculator.weekOfDate(start, date)
    }
}

internal fun readExamCache(uid: Long, records: List<AcademicRecord>): List<ExamEntry> {
    if (uid <= 0) return emptyList()
    return records.filter { it.userId == uid && it.kind == "exam" }.flatMap { record ->
        val array = runCatching { JSONArray(record.content) }.getOrNull() ?: return@flatMap emptyList()
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val exam = runCatching { Exam.read(item) }.getOrNull() ?: return@mapNotNull null
            ExamEntry(uid, record.selection, exam)
        }
    }.distinct().sortedBy { it.exam.start ?: LocalDateTime.MAX }
}

internal fun List<ExamEntry>.semesterExams(term: AcademicTerm): List<ExamEntry> {
    return filter { it.term == term.key }
}

internal fun List<ExamEntry>.forWeek(start: LocalDate, week: Int): List<ExamEntry> =
    filter { it.week(start) == week }

// 只在所查看的周内选取提示，不跨周预告。
internal fun List<ExamEntry>.weekNotice(now: LocalDateTime): ExamEntry? =
    firstOrNull { it.exam.status(now) != "已结束" } ?: firstOrNull()

internal data class ScheduleSlot(
    val day: Int, val start: Int, val end: Int, val courses: List<Course>, val exams: List<ExamEntry>
)

/** Split at every start/end boundary so the original items are accessible even on partial overlap. */
internal fun scheduleSlots(courses: List<Course>, exams: List<ExamEntry>): List<ScheduleSlot> {
    val lessons = courseSlots(courses)
    return (1..7).flatMap { day ->
        val dayLessons = lessons.filter { it.day == day }
        val timed = exams.filter { it.exam.date?.dayOfWeek?.value == day && it.periods != null }
        val cuts = (dayLessons.flatMap { listOf(it.start, it.end + 1) } +
            timed.flatMap { val range = requireNotNull(it.periods); listOf(range.first, range.last + 1) })
            .distinct().sorted()
        cuts.zipWithNext().mapNotNull { (from, until) ->
            val classes = dayLessons.firstOrNull { from in it.start..it.end }?.courses.orEmpty()
            val tests = timed.filter { it.periods?.contains(from) == true }
            if (classes.isEmpty() && tests.isEmpty()) null else ScheduleSlot(day, from, until - 1, classes, tests)
        }
    }
}

internal sealed interface AgendaItem {
    val time: LocalTime

    data class Lesson(val course: Course) : AgendaItem {
        override val time = PeriodTimes.ALL.getOrNull(course.startPeriod - 1)?.let { LocalTime.parse(it.start) } ?: LocalTime.MAX
    }

    data class Test(val entry: ExamEntry) : AgendaItem {
        override val time = entry.exam.startTime ?: LocalTime.MAX
    }
}

internal fun agendaFor(day: LocalDate, courses: List<Course>, exams: List<ExamEntry>): List<AgendaItem> =
    (exams.filter { it.exam.date == day }.map { AgendaItem.Test(it) } +
        courses.filter { it.dayOfWeek == day.dayOfWeek.value }.map { AgendaItem.Lesson(it) })
        .sortedBy { it.time }
