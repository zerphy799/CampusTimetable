package com.njit.timetable.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.njit.timetable.data.local.entity.AuthCredentialEntity
import com.njit.timetable.data.local.entity.UserEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users ORDER BY id")
    fun observeAll(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users ORDER BY id")
    suspend fun getAll(): List<UserEntity>

    @Query("SELECT * FROM users WHERE id = :id")
    fun observeById(id: Long): Flow<UserEntity?>

    @Query("SELECT * FROM users WHERE id = :id")
    suspend fun getById(id: Long): UserEntity?

    @Query("SELECT * FROM users WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultUser(): UserEntity?

    @Query("SELECT * FROM users WHERE studentId = :studentId LIMIT 1")
    suspend fun getByStudentId(studentId: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserEntity): Long

    @Query("UPDATE users SET isDefault = 0")
    suspend fun clearDefaultFlag()

    @Query("UPDATE users SET isDefault = 1 WHERE id = :id")
    suspend fun setDefault(id: Long)

    @Query("UPDATE users SET name = :name WHERE id = :id")
    suspend fun updateName(id: Long, name: String)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun deleteById(id: Long)

    // ---- 凭据 ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCredential(cred: AuthCredentialEntity)

    @Query("SELECT * FROM auth_credentials WHERE userId = :userId")
    suspend fun getCredential(userId: Long): AuthCredentialEntity?

    @Query("DELETE FROM auth_credentials WHERE userId = :userId")
    suspend fun deleteCredential(userId: Long)
}
