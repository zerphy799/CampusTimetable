package com.njit.timetable.data.local

import androidx.room.withTransaction
import com.njit.timetable.data.local.dao.CacheDao
import java.io.File

internal object CacheMaintenance {
    private const val DAY = 24 * 60 * 60 * 1000L
    private const val MAX_ROOMS = 32
    private val packageName = Regex("""CampusTimetable-\d+\.\d+\.\d+\.apk""")
    private val temporary = Regex("""share-?\d+\.tmp""")

    suspend fun trimRooms(cache: CacheDao, userId: Long, now: Long) {
        cache.purgeRooms(userId, now - DAY, MAX_ROOMS)
    }

    suspend fun pruneQueries(db: AppDatabase, now: Long) = db.withTransaction {
        val cache = db.cacheDao()
        for (user in cache.roomOwners()) trimRooms(cache, user, now)
        // 旧版本的独立缓存表只按其显式过期时间清理。
        cache.purgeExpiredRooms(now)
        cache.purgeExpiredGrades(now)
        cache.purgeExpiredExams(now)
    }

    fun pruneShares(cache: File, version: String, now: Long) {
        File(cache, "distribution").listFiles()?.forEach { file ->
            if (file.isFile && file.name.matches(packageName) && file.name != "CampusTimetable-$version.apk") {
                file.delete()
            }
        }
        // 避免删除仍在复制的安装包。临时文件只匹配分享逻辑生成的文件名。
        cache.listFiles()?.forEach { file ->
            if (file.isFile && file.name.matches(temporary) && file.lastModified() <= now - DAY) file.delete()
        }
    }
}
