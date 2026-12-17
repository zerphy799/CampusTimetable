package com.njit.timetable.ui.timetable

import androidx.lifecycle.ViewModel
import androidx.room.withTransaction
import com.njit.timetable.data.local.entity.AcademicRecord
import androidx.lifecycle.viewModelScope
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.local.entity.toDomain
import com.njit.timetable.data.local.entity.toEntity
import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import com.njit.timetable.domain.model.ManualCourseDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ManualCoursesViewModel(private val app: TimetableApplication) : ViewModel() {
    private val _courses = MutableStateFlow<List<Course>>(emptyList())
    val courses = _courses.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    init {
        viewModelScope.launch {
            app.semesters.active.collectLatest { term ->
                _courses.value=emptyList()
                if(term==null) return@collectLatest
                app.database.courseDao().observeCourses(term.userId,term.id).collect { rows ->
                    _courses.value = rows.filter { it.source == CourseSource.MANUAL.name }.map { it.toDomain() }
                }
            }
        }
    }

    fun clearError() { _error.value = null }

    fun save(term: com.njit.timetable.data.local.Semester, draft: ManualCourseDraft, pending: AcademicRecord?, onSaved: () -> Unit) = mutate {
        val userId = term.userId
        check(app.semesters.current()==term) { "学期已切换，请重试" }
        app.database.withTransaction {
            if (pending != null) {
                require(pending.userId == userId && pending.kind=="pending:${term.id}" && app.database.cacheDao().record(userId, pending.kind, pending.selection) == pending) { "记录已变更，请返回后重试" }
                app.database.cacheDao().resolve(userId, pending.kind, pending.selection)
            }
            val course=draft.toCourse(userId)
            app.database.courseDao().insert(course.toEntity().copy(termId=term.id,importBatch=pending?.selection))
        }
        // 新添加后应立即可见，用户之后仍可在设置里隐藏。
        app.settingsStore.setShowManual(true)
        onSaved()
    }

    fun delete(term: com.njit.timetable.data.local.Semester, course: Course) = mutate {
        val userId = term.userId
        check(app.semesters.current()==term) { "学期已切换，请重试" }
        require(course.userId == userId) { "当前用户已切换，请重新选择课程" }
        app.database.courseDao().deleteManual(course.id, userId,term.id)
    }

    private fun mutate(action: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.message ?: "操作失败，请重试"
            } finally {
                _busy.value = false
            }
        }
    }
}
