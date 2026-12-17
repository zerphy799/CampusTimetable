package com.njit.timetable

import android.app.Application
import com.njit.timetable.data.local.AppDatabase
import com.njit.timetable.data.local.SettingsStore
import com.njit.timetable.data.GradeRepository
import com.njit.timetable.data.local.PersistentGradeSnapshotStore
import com.njit.timetable.data.remote.JwglxtApi

/**
 * 应用容器：手动管理全局单例（第一版不引入 Hilt，保持简单可维护）。
 * 各 Repository 在构造时从本容器取依赖。
 */
class TimetableApplication : Application() {
    internal val localSchedule by lazy { com.njit.timetable.localui.LocalSchedule(this) }
    val schedules by lazy { com.njit.timetable.data.local.ScheduleRepository(database) }
    val semesters by lazy { com.njit.timetable.data.local.SemesterRepository(database, settingsStore) }
    val sessionGate = com.njit.timetable.data.remote.SessionGate()
    val academic by lazy { com.njit.timetable.data.AcademicRepository(database, sessionGate) }
    val accounts by lazy { com.njit.timetable.data.local.AccountRepository(this) }


    val database by lazy { AppDatabase.build(this) }
    val settingsStore by lazy { SettingsStore(this) }
    val grades by lazy {
        GradeRepository(PersistentGradeSnapshotStore(this), JwglxtApi::grades).apply {
            authorize = { userId ->
                val token = sessionGate.requireUser(userId)
                val verify: () -> Unit = { check(sessionGate.isCurrent(token)) { "账号已切换，请重新登录后更新" } }
                verify
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
    }
}
