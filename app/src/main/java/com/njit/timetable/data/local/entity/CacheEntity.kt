package com.njit.timetable.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** 成绩缓存（24小时时效） */
@Entity(tableName = "grade_cache")
data class GradeCacheEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val semester: String,
    val courseName: String,
    val credit: String = "",
    val score: String = "",
    val gpa: String = "",
    val fetchedAt: Long = 0L,
    val expiresAt: Long = 0L,
    @androidx.room.ColumnInfo(defaultValue = "''") val courseId: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''") val courseType: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''") val teacher: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''") val detail: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''") val attempt: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''") val examDate: String = ""
)

/** 考试缓存（24小时时效） */
@Entity(tableName = "exam_cache")
data class ExamCacheEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val semester: String,
    val courseName: String,
    val time: String = "",
    val location: String = "",
    val seatNo: String = "",
    val fetchedAt: Long = 0L,
    val expiresAt: Long = 0L
)

/** 空教室缓存（24小时时效，按查询条件） */
@Entity(tableName = "room_cache")
data class RoomCacheEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val date: String,
    val period: String,
    val building: String = "",
    val roomNo: String = "",
    val fetchedAt: Long = 0L,
    val expiresAt: Long = 0L
)
