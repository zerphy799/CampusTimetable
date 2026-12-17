package com.njit.timetable.data.local.entity

import androidx.room.Entity

/** A successful empty result also has a timestamp. */
@Entity(tableName = "academic_records", primaryKeys = ["userId", "kind", "selection"])
data class AcademicRecord(
    val userId: Long,
    val kind: String,
    val selection: String,
    val content: String,
    val updatedAt: Long = System.currentTimeMillis()
)
