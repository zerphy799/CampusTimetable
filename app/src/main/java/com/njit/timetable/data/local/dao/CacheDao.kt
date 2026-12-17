package com.njit.timetable.data.local.dao

import androidx.room.Dao
import com.njit.timetable.data.local.entity.AcademicRecord
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.njit.timetable.data.local.entity.ExamCacheEntity
import com.njit.timetable.data.local.entity.GradeCacheEntity
import com.njit.timetable.data.local.entity.RoomCacheEntity

@Dao
interface CacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(record: AcademicRecord)

    @Query("SELECT * FROM academic_records WHERE userId=:userId AND kind=:kind AND selection=:selection")
    suspend fun record(userId: Long, kind: String, selection: String): AcademicRecord?

    @Query("SELECT * FROM academic_records WHERE userId=:userId AND kind=:kind ORDER BY updatedAt DESC")
    fun observe(userId: Long, kind: String): kotlinx.coroutines.flow.Flow<List<AcademicRecord>>

    @Query("DELETE FROM academic_records WHERE userId=:userId AND kind=:kind")
    suspend fun clearKind(userId: Long, kind: String)

    @Query("DELETE FROM academic_records WHERE userId=:userId")
    suspend fun clearRecords(userId: Long)

    @Query("SELECT DISTINCT userId FROM academic_records WHERE kind='room'")
    suspend fun roomOwners(): List<Long>

    @Query("""
        DELETE FROM academic_records WHERE userId=:userId AND kind='room'
        AND (updatedAt <= :cutoff OR selection NOT IN (
            SELECT selection FROM academic_records WHERE userId=:userId AND kind='room'
            ORDER BY updatedAt DESC, rowid DESC LIMIT :maxCount
        ))
    """)
    suspend fun purgeRooms(userId: Long, cutoff: Long, maxCount: Int)

    @Query("DELETE FROM academic_records WHERE userId=:userId AND kind=:kind AND selection=:selection")
    suspend fun resolve(userId: Long, kind: String, selection: String)
    @Query("UPDATE academic_records SET kind=:target WHERE userId=:uid AND kind=:kind")
    suspend fun move(uid: Long, kind: String, target: String)
    @Query("SELECT * FROM academic_records WHERE userId=:uid AND kind=:kind")
    suspend fun list(uid: Long, kind: String): List<AcademicRecord>

    // ---- 成绩 ----
    @Query("SELECT * FROM grade_cache WHERE userId = :userId AND semester = :semester")
    suspend fun getGrades(userId: Long, semester: String): List<GradeCacheEntity>

    @Query("DELETE FROM grade_cache WHERE userId = :userId AND semester = :semester")
    suspend fun clearGrades(userId: Long, semester: String)

    @Query("DELETE FROM grade_cache WHERE userId = :userId")
    suspend fun clearAllGrades(userId: Long)

    // ---- 考试 ----
    @Query("SELECT * FROM exam_cache WHERE userId = :userId AND semester = :semester")
    suspend fun getExams(userId: Long, semester: String): List<ExamCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExams(list: List<ExamCacheEntity>)

    @Query("DELETE FROM exam_cache WHERE userId = :userId AND semester = :semester")
    suspend fun clearExams(userId: Long, semester: String)

    @Query("DELETE FROM exam_cache WHERE userId = :userId")
    suspend fun clearAllExams(userId: Long)

    // ---- 空教室 ----
    @Query("SELECT * FROM room_cache WHERE userId = :userId AND date = :date AND period = :period")
    suspend fun getRooms(userId: Long, date: String, period: String): List<RoomCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRooms(list: List<RoomCacheEntity>)

    @Query("DELETE FROM room_cache WHERE userId = :userId")
    suspend fun clearAllRooms(userId: Long)

    // ---- 过期清理（App启动时调用） ----
    @Query("DELETE FROM grade_cache WHERE expiresAt > 0 AND expiresAt <= :now")
    suspend fun purgeExpiredGrades(now: Long)

    @Query("DELETE FROM exam_cache WHERE expiresAt > 0 AND expiresAt <= :now")
    suspend fun purgeExpiredExams(now: Long)

    @Query("DELETE FROM room_cache WHERE expiresAt > 0 AND expiresAt <= :now")
    suspend fun purgeExpiredRooms(now: Long)
}
