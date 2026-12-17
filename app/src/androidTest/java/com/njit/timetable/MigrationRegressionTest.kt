package com.njit.timetable

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.njit.timetable.data.local.AppDatabase
import com.njit.timetable.data.local.entity.CourseEntity
import com.njit.timetable.data.local.entity.UserEntity
import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationRegressionTest {
    @Test fun versionOneDatabaseMigratesWithoutLosingRecords() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TimetableApplication>()
        val name = "migration-${System.nanoTime()}.db"
        val file = app.getDatabasePath(name)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL("CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, studentId TEXT NOT NULL, name TEXT NOT NULL, isDefault INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE auth_credentials (userId INTEGER NOT NULL PRIMARY KEY, studentId TEXT NOT NULL, encryptedPassword TEXT, cookie TEXT, rememberPassword INTEGER NOT NULL, lastLoginAt INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE courses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, userId INTEGER NOT NULL, name TEXT NOT NULL, teacher TEXT NOT NULL, location TEXT NOT NULL, dayOfWeek INTEGER NOT NULL, startPeriod INTEGER NOT NULL, endPeriod INTEGER NOT NULL, weeks TEXT NOT NULL, weekPattern TEXT NOT NULL, colorIndex INTEGER NOT NULL, source TEXT NOT NULL, type TEXT NOT NULL, importBatch TEXT, isHiddenByConflict INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE grade_cache (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, userId INTEGER NOT NULL, semester TEXT NOT NULL, courseName TEXT NOT NULL, credit TEXT NOT NULL, score TEXT NOT NULL, gpa TEXT NOT NULL, fetchedAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE exam_cache (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, userId INTEGER NOT NULL, semester TEXT NOT NULL, courseName TEXT NOT NULL, time TEXT NOT NULL, location TEXT NOT NULL, seatNo TEXT NOT NULL, fetchedAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE room_cache (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, userId INTEGER NOT NULL, date TEXT NOT NULL, period TEXT NOT NULL, building TEXT NOT NULL, roomNo TEXT NOT NULL, fetchedAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL)")
            old.execSQL("INSERT INTO users VALUES (1,'legacy','Legacy',1)")
            old.execSQL("INSERT INTO grade_cache VALUES (1,1,'2024-2025-1','Math','3','85','4.5',1000,0)")
            for (owner in 1..2) for (source in listOf("MANUAL","ZHENG_FANG","OULU_IMPORT"))
                old.execSQL("INSERT INTO courses VALUES(NULL,$owner,'legacy','','',1,1,2,'1,3','ALL',0,'$source','OTHER',NULL,0)")
            old.version = 1
        }
        val migrated = Room.databaseBuilder(app, AppDatabase::class.java, name).addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4).build()
        try {
            assertEquals("Legacy", migrated.userDao().getById(1)?.name)
            val row = migrated.cacheDao().getGrades(1, "2024-2025-1").single()
            assertEquals("85", row.score)
            assertEquals("", row.attempt)
            assertEquals(4, migrated.openHelper.readableDatabase.version)
            val term=migrated.semesters().select(com.njit.timetable.data.local.Semester(userId=1,year=2025,half=2,start="2026-01-19",weeks=17))
            assertEquals(3,migrated.courseDao().getCourses(1,term.id).size)
            assertEquals(3,migrated.semesters().legacyCount(2))
            assertTrue(migrated.courseDao().getCourses(1,term.id).all { it.weeks=="1,3" })
        } finally { migrated.close(); app.deleteDatabase(name) }
    }
}
