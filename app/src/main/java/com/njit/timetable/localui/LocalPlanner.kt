package com.njit.timetable.localui

import com.njit.timetable.data.local.Semester
import com.njit.timetable.ui.timetable.ExamEntry
import java.time.*

internal data class AlertPlan(val due: LocalDateTime?, val upcoming: LocalDateTime?)

internal object LocalPlanner {
    fun alerts(term:Semester,entries:List<ExamEntry>,now:LocalDateTime,last:LocalDateTime?):AlertPlan {
        val starts=entries.filter { it.owner==term.userId && it.term==term.term.key }.mapNotNull {
            val time=it.exam.startTime ?: return@mapNotNull null
            val date=it.exam.date ?: return@mapNotNull null
            date.atTime(time).takeIf { start -> term.weekFor(date)!=null && start>now && (last==null || start>last) }
        }.distinct().sorted()
        val due=starts.lastOrNull { it.minusHours(1)<=now }
        val next=starts.firstOrNull { it.minusHours(1)>now }?.minusHours(1)
        return AlertPlan(due,next)
    }
}
