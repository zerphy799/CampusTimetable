package com.njit.timetable.ui.profile

import androidx.lifecycle.ViewModel
import com.njit.timetable.BuildConfig
import androidx.lifecycle.viewModelScope
import com.njit.timetable.TimetableApplication
import com.njit.timetable.domain.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import com.njit.timetable.data.GradeSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel(private val app: TimetableApplication) : ViewModel() {

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    val grades = app.settingsStore.currentUserId.distinctUntilChanged().flatMapLatest { userId ->
        app.grades.observe(userId.coerceAtLeast(0)).onStart { emit(GradeSnapshot()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GradeSnapshot())
    private val _updating = MutableStateFlow(false)
    val updating = _updating.asStateFlow()
    private val _updateError = MutableStateFlow<String?>(null)
    val updateError = _updateError.asStateFlow()

    fun refreshGrades() {
        if (_updating.value) return
        _updating.value = true
        _updateError.value = null
        viewModelScope.launch {
            try {
                val userId = app.settingsStore.currentUserId.first()
                require(userId > 0) { "请先登录教务系统" }
                val base = requireNotNull(app.settingsStore.jwglxtBase.first()) { "请先登录教务系统" }
                val selected=app.semesters.current() ?: run { _updateError.value="请先设置当前学期";return@launch }
                check(userId==selected.userId)
                app.grades.refreshAll(userId, base, com.njit.timetable.data.remote.AcademicTerm.FIRST_YEAR..selected.year,selected.half)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _updateError.value = if (BuildConfig.DEBUG)
                    "更新失败，已保留本地成绩与绩点：${e.message.orEmpty()}"
                    else "更新失败，已保留本地成绩与绩点。请检查网络或重新登录后重试。"
            } finally {
                _updating.value = false
            }
        }
    }

    init {
        viewModelScope.launch {
            app.settingsStore.currentUserId.distinctUntilChanged().collectLatest { uid ->
                _currentUser.value = null
                app.database.userDao().observeById(uid).collect { row ->
                    _currentUser.value = row?.let { User(it.id, it.studentId, it.name, it.isDefault) }
                }
            }
        }
    }
}
