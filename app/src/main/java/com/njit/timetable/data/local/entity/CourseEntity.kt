package com.njit.timetable.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import com.njit.timetable.domain.model.CourseType
import com.njit.timetable.domain.model.WeekPattern

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val name: String,
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: String,                  // 逗号分隔: "1,2,3,4"
    val weekPattern: String = WeekPattern.ALL.name,
    val colorIndex: Int = 0,
    val source: String = CourseSource.MANUAL.name,
    val type: String = CourseType.OTHER.name,
    val importBatch: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val termId: Long = 0,
    @androidx.room.ColumnInfo(defaultValue = "0") val previous: Boolean = false,
    val isHiddenByConflict: Boolean = false
)

fun CourseEntity.toDomain(): Course = Course(
    id = id,
    userId = userId,
    name = name,
    teacher = teacher,
    location = location,
    dayOfWeek = dayOfWeek,
    startPeriod = startPeriod,
    endPeriod = endPeriod,
    weeks = weeks.split(",").mapNotNull { it.toIntOrNull() }.toSet(),
    weekPattern = runCatching { WeekPattern.valueOf(weekPattern) }.getOrDefault(WeekPattern.ALL),
    colorIndex = colorIndex,
    source = runCatching { CourseSource.valueOf(source) }.getOrDefault(CourseSource.MANUAL),
    type = runCatching { CourseType.valueOf(type) }.getOrDefault(CourseType.OTHER),
    importBatch = importBatch,
    isHiddenByConflict = isHiddenByConflict
)

fun Course.toEntity(): CourseEntity = CourseEntity(
    id = id,
    userId = userId,
    name = name,
    teacher = teacher,
    location = location,
    dayOfWeek = dayOfWeek,
    startPeriod = startPeriod,
    endPeriod = endPeriod,
    weeks = weeks.sorted().joinToString(","),
    weekPattern = weekPattern.name,
    colorIndex = colorIndex,
    source = source.name,
    type = type.name,
    importBatch = importBatch,
    isHiddenByConflict = isHiddenByConflict
)
