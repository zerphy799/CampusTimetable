package com.njit.timetable

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.njit.timetable.data.*
import com.njit.timetable.data.local.*
import com.njit.timetable.data.local.entity.toEntity
import com.njit.timetable.data.remote.JwglxtApi.GradeRow
import com.njit.timetable.domain.model.*
import com.njit.timetable.data.parser.XlsxReader
import com.njit.timetable.data.parser.OuluTimetableParser
import com.njit.timetable.data.local.entity.toDomain
import com.njit.timetable.domain.engine.visibleCourses
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class StorageRegressionTest {
    @Test fun exampleWorkbookRetainsAllPeriodsAfterDatabaseImportAndDisplayFiltering() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val db = Room.inMemoryDatabaseBuilder(instrumentation.targetContext, AppDatabase::class.java).build()
        try {
            val sheets = instrumentation.context.assets.open("demo-b.xlsx").use { XlsxReader.read(it) }
            val parsed = OuluTimetableParser.parse(sheets.single { it.name.startsWith("2nd") }, 1).courses
            val manual = ManualCourseDraft(name = "manual").toCourse(1)
            db.courseDao().insertAll(listOf(manual, manual.copy(source = CourseSource.ZHENG_FANG)).map { it.toEntity() })
            db.courseDao().replace(1,0,"OULU_IMPORT", parsed.map { it.toEntity() })
            val stored = db.courseDao().getCourses(1).map { it.toDomain() }
            fun periods(rows: List<Course>) = rows.sumOf { it.weeks.size * (it.endPeriod - it.startPeriod + 1) }
            val normal = visibleCourses(stored, false, true, false).filter { it.source == CourseSource.OULU_IMPORT }
            val all = visibleCourses(stored, true, true, true).filter { it.source == CourseSource.OULU_IMPORT }
            assertEquals(152, periods(normal))
            assertEquals(380, periods(all))
            assertEquals(2, visibleCourses(stored, true, false, true).size)
            assertEquals(1, visibleCourses(stored, false, false, false).size)
            assertEquals(380, periods(visibleCourses(stored, true, true, true).filter { it.source == CourseSource.OULU_IMPORT }))
        } finally { db.close() }
    }

    @Test fun courseTransactionsIsolateSourcesUsersAndRollbackFailures() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val base = ManualCourseDraft(name = "manual").toCourse(1)
            val dao = db.courseDao()
            dao.insertAll(listOf(base, base.copy(name = "academic", source = CourseSource.ZHENG_FANG),
                base.copy(name = "oulu", source = CourseSource.OULU_IMPORT), base.copy(userId = 2)).map { it.toEntity() })
            val prior = dao.getCourses(1)
            val otherId = dao.getCourses(2).single().id
            val imported = base.copy(name = "new", source = CourseSource.OULU_IMPORT).toEntity()
            assertTrue(runCatching { dao.replace(1,0,"OULU_IMPORT", listOf(imported.copy(userId = 999))) }.isFailure)
            assertTrue(runCatching { dao.replace(1,0,"OULU_IMPORT", listOf(imported, base.toEntity())) }.isFailure)
            assertTrue(runCatching { dao.replace(1,0,"ZHENG_FANG", listOf(imported)) }.isFailure)
            assertEquals(prior, dao.getCourses(1))
            repeat(10) {
                dao.replace(1,0,"ZHENG_FANG", listOf(base.copy(name = "academic", source = CourseSource.ZHENG_FANG).toEntity().copy(id = otherId)))
            }
            assertEquals(prior.filter { it.source != "ZHENG_FANG" }, dao.getCourses(1).filter { it.source != "ZHENG_FANG" })
            assertEquals(3, dao.getCourses(1).size)
            repeat(10) { dao.replace(1,0,"OULU_IMPORT", listOf(imported.copy(id = otherId))) }
            assertEquals(3, dao.getCourses(1).size)
            assertEquals("manual", dao.getCourses(2).single().name)
            assertEquals(setOf("manual", "academic", "new"), dao.getCourses(1).map { it.name }.toSet())
            assertEquals(1, dao.getCourses(2).size)
            val before = dao.getCourses(1)
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_test BEFORE INSERT ON courses WHEN NEW.name = 'FAIL' BEGIN SELECT RAISE(ABORT, 'test'); END")
            try {
                dao.replace(1,0,"OULU_IMPORT", listOf(base.copy(name = "FAIL", source = CourseSource.OULU_IMPORT).toEntity()))
                fail("transaction must fail")
            } catch (_: android.database.sqlite.SQLiteException) { }
            assertEquals(before, dao.getCourses(1))
            try { dao.replace(1,0,"OULU_IMPORT", emptyList()); fail("empty import must fail") } catch (_: IllegalArgumentException) { }
            assertEquals(before, dao.getCourses(1))
            val manual = before.single { it.source == CourseSource.MANUAL.name }
            dao.deleteManual(manual.id, 2)
            assertEquals(before, dao.getCourses(1))
            dao.deleteManual(manual.id, 1)
            assertEquals(setOf("academic", "new"), dao.getCourses(1).map { it.name }.toSet())
        } finally { db.close() }
    }

    @Test fun gradesPersistAcrossStoreRestartWithoutAnyNetworkRequest() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "grade-regression-${System.nanoTime()}.preferences_pb")
        val firstScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val secondScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = firstScope, produceFile = { file })
            val repo = GradeRepository(PersistentGradeSnapshotStore(dataStore)) { _, _, _ ->
                listOf(GradeRow("数学", "2", "90", "5", "必修", "2026-1", "老师", "",
                    classId = "test", parts = listOf(com.njit.timetable.data.remote.GradePart("上机", "80", "30%"))))
            }
            repo.refreshTerm(123, "unused", "2026", "1")
            val expected = repo.observe(123).first()
            firstScope.coroutineContext[Job]!!.cancelAndJoin()
            val reopened = PreferenceDataStoreFactory.create(scope = secondScope, produceFile = { file })
            val offline = GradeRepository(PersistentGradeSnapshotStore(reopened)) { _, _, _ -> error("must not access network") }
            assertEquals(expected, offline.observe(123).first())
            assertTrue(offline.observe(456).first().terms.isEmpty())
        } finally {
            firstScope.coroutineContext[Job]!!.cancelAndJoin()
            secondScope.coroutineContext[Job]!!.cancelAndJoin()
            file.delete()
        }
    }
}
