package com.njit.timetable.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val studentId: String,
    val name: String = "",
    val isDefault: Boolean = false
)

/** 教务账号与凭据（密码字段仅存加密密文，明文永不落盘） */
@Entity(tableName = "auth_credentials")
data class AuthCredentialEntity(
    @PrimaryKey val userId: Long,
    val studentId: String,
    val encryptedPassword: String? = null,
    val cookie: String? = null,
    val rememberPassword: Boolean = false,
    val lastLoginAt: Long = 0L
)
