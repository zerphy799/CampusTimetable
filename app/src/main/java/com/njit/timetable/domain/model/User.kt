package com.njit.timetable.domain.model

/** 用户 */
data class User(
    val id: Long = 0L,
    val studentId: String,
    val name: String = "",
    val isDefault: Boolean = false
)

/** 教务账号凭据（加密存储） */
data class AuthCredential(
    val userId: Long,
    val studentId: String,
    val encryptedPassword: String? = null,
    val cookie: String? = null,
    val rememberPassword: Boolean = false,
    val lastLoginAt: Long = 0L
)

/** 成绩 */
data class Grade(
    val userId: Long,
    val semester: String,
    val courseName: String,
    val credit: String = "",
    val score: String = "",
    val gpa: String = ""
)

/** 考试安排 */
data class Exam(
    val userId: Long,
    val semester: String,
    val courseName: String,
    val time: String = "",
    val location: String = "",
    val seatNo: String = ""
)

/** 空教室 */
data class EmptyRoom(
    val userId: Long,
    val date: String,
    val period: String,
    val building: String = "",
    val roomNo: String = ""
)
