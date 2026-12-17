package com.njit.timetable.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.njit.timetable.data.local.entity.CourseEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CourseDao {
    @Query("SELECT * FROM courses WHERE userId = :userId AND previous=0 AND termId=:termId ORDER BY dayOfWeek, startPeriod")
    fun observeCourses(userId: Long, termId: Long): Flow<List<CourseEntity>>

    @Query("SELECT * FROM courses WHERE userId = :userId AND previous=0 AND termId=:termId")
    suspend fun getCourses(userId: Long, termId: Long = 0): List<CourseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(courses: List<CourseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(course: CourseEntity): Long

    @Query("DELETE FROM courses WHERE userId=:uid AND termId=:termId AND source=:source AND previous=:previous")
    suspend fun removeVersion(uid: Long, termId: Long, source: String, previous: Boolean)

    @Query("UPDATE courses SET previous=:previous WHERE userId=:uid AND termId=:termId AND source=:source")
    suspend fun markVersion(uid: Long, termId: Long, source: String, previous: Boolean)

    @Transaction
    suspend fun replace(uid: Long, termId: Long, source: String, rows: List<CourseEntity>) {
        require(source in setOf("ZHENG_FANG","OULU_IMPORT"))
        require(rows.isNotEmpty() && rows.all { it.userId==uid && it.source==source && it.termId==termId && !it.previous })
        removeVersion(uid,termId,source,true)
        markVersion(uid,termId,source,true)
        insertAll(rows.map { it.copy(id=0) })
    }

    @Query("DELETE FROM courses WHERE id = :id AND userId = :userId AND termId=:termId AND source = 'MANUAL'")
    suspend fun deleteManual(id: Long, userId: Long, termId: Long = 0)

    /** 清除某用户全部课程 */
    @Query("DELETE FROM courses WHERE userId = :userId")
    suspend fun clearAll(userId: Long)

}
