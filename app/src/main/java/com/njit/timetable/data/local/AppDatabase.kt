package com.njit.timetable.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.njit.timetable.data.local.dao.CacheDao
import com.njit.timetable.data.local.dao.CourseDao
import com.njit.timetable.data.local.dao.UserDao
import com.njit.timetable.data.local.entity.AuthCredentialEntity
import com.njit.timetable.data.local.entity.CourseEntity
import com.njit.timetable.data.local.entity.ExamCacheEntity
import com.njit.timetable.data.local.entity.GradeCacheEntity
import com.njit.timetable.data.local.entity.RoomCacheEntity
import com.njit.timetable.data.local.entity.UserEntity

@Database(
    entities = [
        Semester::class,
        UserEntity::class,
        AuthCredentialEntity::class,
        CourseEntity::class,
        GradeCacheEntity::class,
        ExamCacheEntity::class,
        com.njit.timetable.data.local.entity.AcademicRecord::class,
        RoomCacheEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun semesters(): SemesterDao
    abstract fun userDao(): UserDao
    abstract fun courseDao(): CourseDao
    abstract fun cacheDao(): CacheDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "campus_timetable.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()

        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE courses ADD COLUMN termId INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE courses ADD COLUMN previous INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE semesters (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, userId INTEGER NOT NULL, year INTEGER NOT NULL, half INTEGER NOT NULL, start TEXT NOT NULL, weeks INTEGER NOT NULL, active INTEGER NOT NULL, revision INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX index_semesters_userId_year_half ON semesters(userId,year,half)")
            }
        }

        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE academic_records (userId INTEGER NOT NULL, kind TEXT NOT NULL, selection TEXT NOT NULL, content TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(userId, kind, selection))")
            }
        }

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                for (column in listOf("courseId", "courseType", "teacher", "detail", "attempt", "examDate")) {
                    db.execSQL("ALTER TABLE grade_cache ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
                }
            }
        }
    }
}
