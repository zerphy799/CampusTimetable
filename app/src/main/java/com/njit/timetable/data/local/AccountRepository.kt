package com.njit.timetable.data.local

import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.room.withTransaction
import com.njit.timetable.data.local.entity.AcademicRecord
import com.njit.timetable.TimetableApplication
import com.njit.timetable.data.local.entity.UserEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

class AccountRepository(private val app: TimetableApplication) {
    private val lock = Mutex()

    /** 仅恢复当前指针和保留的真实身份能共同确认的账号，保留原课程归属ID。 */
    suspend fun recoverCurrentAccount() = lock.withLock {
        val id = app.settingsStore.currentUserId.first()
        val no = app.settingsStore.userNo.first().orEmpty()
        val name = app.settingsStore.userName.first().orEmpty()
        if (id <= 0 || no.isBlank() || no == "zhengfang" || app.database.userDao().getById(id) != null) return@withLock
        app.database.withTransaction {
            if (app.database.userDao().getByStudentId(no) == null) {
                app.database.userDao().insert(UserEntity(id = id, studentId = no, name = name.ifBlank { no }, isDefault = true))
            }
        }
    }

    suspend fun beginLogin(): Long = lock.withLock {
        val generation = app.sessionGate.invalidate()
        clearBrowserSession()
        generation
    }

    suspend fun withdrawConsent() = lock.withLock {
        app.sessionGate.invalidate()
        discardSession()
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            app.settingsStore.withdraw()
            app.localSchedule.refresh()
        }
    }

    // 本地管理操作在 WebView 不可用时仍可执行，登录前则必须清理成功。
    private suspend fun discardSession() {
        try { kotlinx.coroutines.withTimeoutOrNull(3000) { clearBrowserSession() } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { /* 下次登录会重试 */ }
    }

    private suspend fun clearBrowserSession() {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Unit> { cont ->
                CookieManager.getInstance().removeAllCookies { if (cont.isActive) cont.resume(Unit) }
            }
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
    }

    // 认证只写入身份与菜单。即使本学期尚未排课也可登录。
    suspend fun authenticate(studentId: String, name: String, generation: Long, base: String?,
        menu: String = "{}", target: Semester? = null): Long = lock.withLock {
        check(app.sessionGate.generation == generation)
        require(studentId.isNotBlank())
        val id = app.database.withTransaction {
            val users = app.database.userDao()
            val existing = users.getByStudentId(studentId)
            if (target != null && target.userId > 0) {
                check(existing?.id == target.userId && app.semesters.current()==target) {
                    "登录账号与当前课表不一致，请在用户管理中切换账号"
                }
            }
            val userId = existing?.id ?: users.insert(UserEntity(studentId=studentId,name=name.ifBlank { studentId }))
            if (name.isNotBlank()) users.updateName(userId,name)
            users.clearDefaultFlag()
            users.setDefault(userId)
            app.database.cacheDao().put(AcademicRecord(userId,"menu","latest",menu))
            if (target != null && target.userId==0L && existing==null) {
                app.database.semesters().select(target.copy(id=0,userId=userId,revision=0))
            }
            check(app.sessionGate.generation==generation)
            userId
        }
        app.settingsStore.setCurrentUser(id,base)
        app.sessionGate.activate(id,generation)
        id
    }

    suspend fun commit(plan: SchedulePreview) = lock.withLock {
        check(app.semesters.current()==plan.semester) { "当前账号或学期已变更，请重试" }
        if(plan.academic) app.sessionGate.requireUser(plan.semester.userId)
        app.schedules.apply(plan)
    }

    suspend fun undo(term: Semester, source: String) = lock.withLock {
        check(app.semesters.current()==term)
        app.schedules.undo(term,source)
    }

    suspend fun switchUser(id: Long) = lock.withLock {
        require(id == 0L || app.database.userDao().getById(id) != null) { "用户不存在" }
        app.sessionGate.invalidate()
        discardSession()
        app.database.withTransaction {
            app.database.userDao().clearDefaultFlag()
            if (id > 0) app.database.userDao().setDefault(id)
        }
        app.settingsStore.setCurrentUser(id)
        app.localSchedule.refresh()
    }

    suspend fun deleteUser(id: Long) = lock.withLock {
        val current = app.settingsStore.currentUserId.first()
        if (current == id) {
            app.sessionGate.invalidate()
            discardSession()
        }
        app.database.withTransaction {
            app.database.courseDao().clearAll(id)
            app.database.semesters().deleteUser(id)
            app.database.cacheDao().clearRecords(id)
            app.database.cacheDao().clearAllGrades(id)
            app.database.cacheDao().clearAllExams(id)
            app.database.cacheDao().clearAllRooms(id)
            app.database.userDao().deleteCredential(id)
            app.database.userDao().deleteById(id)
        }
        app.grades.deleteUser(id)
        app.settingsStore.clearOptions(id)
        if (current == id) {
            val replacement = app.database.userDao().getAll().firstOrNull()?.id ?: 0L
            app.database.withTransaction {
                app.database.userDao().clearDefaultFlag()
                if (replacement > 0) app.database.userDao().setDefault(replacement)
            }
            app.settingsStore.setCurrentUser(replacement)
            app.localSchedule.refresh()
        }
    }

}
