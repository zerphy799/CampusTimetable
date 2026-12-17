package com.njit.timetable

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.njit.timetable.domain.model.*
import com.njit.timetable.data.local.entity.toEntity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountFlowTest {
    @Test fun distinctLoginsSwitchAndDeletePreserveOtherAccounts() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TimetableApplication
        check(app.packageName.endsWith(".sandbox"))
        app.accounts.recoverCurrentAccount()
        val original = app.settingsStore.currentUserId.first()
        assertTrue(original>=0)
        val before = app.database.courseDao().getCourses(original)
        val stamp = System.nanoTime()
        var a = 0L
        var b = 0L
        try {
            val first = app.sessionGate.invalidate()
            val course = ManualCourseDraft(name = "account-A-test").toCourse(0).copy(source = CourseSource.ZHENG_FANG)
            a = app.accounts.authenticate("audit-A-$stamp", "Test A", first,null)
            app.database.courseDao().insert(course.toEntity().copy(userId=a))
            val second = app.sessionGate.invalidate()
            b = app.accounts.authenticate("audit-B-$stamp", "Test B", second,null)
            app.database.courseDao().insert(course.toEntity().copy(userId=b,name="account-B-test"))
            assertEquals("account-A-test", app.database.courseDao().getCourses(a).single().name)
            assertEquals("account-B-test", app.database.courseDao().getCourses(b).single().name)
            app.accounts.switchUser(a)
            assertNull(app.sessionGate.active.value)
            try { app.sessionGate.requireUser(a); fail("switch must require verified login") } catch (_: IllegalStateException) { }
            app.accounts.deleteUser(b)
            assertTrue(app.database.courseDao().getCourses(b).isEmpty())
            assertEquals("account-A-test", app.database.courseDao().getCourses(a).single().name)
            assertEquals(before, app.database.courseDao().getCourses(original))
        } finally {
            if (a > 0) app.accounts.deleteUser(a)
            if (b > 0) app.accounts.deleteUser(b)
            app.accounts.switchUser(original)
        }
    }
}
