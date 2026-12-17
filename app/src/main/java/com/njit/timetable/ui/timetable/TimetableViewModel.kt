package com.njit.timetable.ui.timetable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.local.Semester
import com.njit.timetable.data.local.entity.toDomain
import com.njit.timetable.domain.engine.visibleCourses
import com.njit.timetable.domain.model.Course
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class WeekData(val term:Semester,val courses:List<Course>,val exams:List<ExamEntry>)

// 只用于展示，不能把带有动态周数的副本传回存储层作为版本凭据。
internal data class TermSchedule(val term: Semester,val courses:List<Course>,val exams:List<ExamEntry>,val lastWeek:Int?) {
    val displayTerm get() = term.copy(weeks=lastWeek ?: 1)
}

internal fun scheduleOf(term:Semester, courses:List<Course>, exams:List<ExamEntry>):TermSchedule {
    val own=courses.filter { it.userId==term.userId }
    val scheduled=exams.filter { it.owner==term.userId && it.term==term.term.key && it.exam.date?.let(term::weekFor)!=null }
    val courseWeek=own.asSequence().flatMap { it.weeks.asSequence() }.filter { it in 1..Semester.MAX_WEEKS }.maxOrNull()
    val examWeek=scheduled.mapNotNull { it.exam.date?.let(term::weekFor) }.maxOrNull()
    return TermSchedule(term,own,scheduled,listOfNotNull(courseWeek,examWeek).maxOrNull())
}

// DAO 排除历史版本并按账号和学期过滤。先算周数再应用显示开关，避免隐藏自习课等操作改变学期长度。
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TimetableApplication.observeSchedule() = semesters.active.flatMapLatest { term ->
    if(term==null) flowOf(null) else combine(
        database.courseDao().observeCourses(term.userId,term.id),
        database.cacheDao().observe(term.userId,"exam").distinctUntilChanged()
    ) { rows,records ->
        scheduleOf(term,rows.map { it.toDomain() },readExamCache(term.userId,records.filter { it.selection==term.term.key }))
    }
}.flowOn(Dispatchers.Default)

class TimetableViewModel(app: TimetableApplication) : ViewModel() {
    companion object {
        const val MIN_WEEK=1
        const val MAX_WEEK=Semester.MAX_WEEKS
    }
    private val settings=app.settingsStore
    internal val data = combine(app.observeSchedule(),settings.showSelfStudy,settings.showImported,settings.showManual) {
        schedule,self,imported,manual ->
        schedule?.let { WeekData(it.displayTerm,visibleCourses(it.courses,self,imported,manual),it.exams) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000,0),null)
}
