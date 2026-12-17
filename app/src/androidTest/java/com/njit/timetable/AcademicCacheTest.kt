package com.njit.timetable

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.njit.timetable.data.AcademicRepository
import com.njit.timetable.data.local.AppDatabase
import com.njit.timetable.data.local.entity.UserEntity
import com.njit.timetable.data.remote.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate

class AcademicCacheTest {
    @Test fun limitsOnlyRoomHistoryAndPreservesLatestOnTies() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val cache = db.cacheDao()
            val now = 2 * 86_400_000L
            val row = com.njit.timetable.data.local.entity.AcademicRecord(1, "room", "0", "[]", now)
            repeat(80) { cache.put(row.copy(selection = it.toString())) }
            cache.put(row.copy(selection = "0", content = "[{}]"))
            cache.put(row.copy(userId = 2))
            cache.put(row.copy(userId = 2, selection = "old", updatedAt = now / 2))
            for (kind in listOf("exam", "pending", "sync")) cache.put(row.copy(kind = kind, updatedAt = 0))
            repeat(2) { com.njit.timetable.data.local.CacheMaintenance.pruneQueries(db, now) }
            assertEquals(32, (0..79).count { cache.record(1, "room", it.toString()) != null })
            assertEquals("[{}]", cache.record(1, "room", "0")!!.content)
            assertNotNull(cache.record(2, "room", "0"))
            assertNull(cache.record(2, "room", "old"))
            for (kind in listOf("exam", "pending", "sync")) assertNotNull(cache.record(1, kind, "0"))
        } finally { db.close() }
    }

    @Test fun restartIsolationAndInterruptedRefresh() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "isolated-academic-${System.nanoTime()}.db"
        fun open() = Room.databaseBuilder(context,AppDatabase::class.java,name).build()
        var db = open()
        try {
            val gate = SessionGate()
            val uid = db.userDao().insert(UserEntity(studentId="fixture"))
            gate.activate(uid,gate.invalidate())
            var invalid = false
            val repo = AcademicRepository(db,gate) { _,path,form,_ ->
                if(invalid) gate.invalidate()
                if(path.startsWith("kwgl/kscx_cxXsksxxIndex.html")) listOf(JSONObject().put("kcmc","期末").put("zwh","22"))
                else if(form["jcd"]=="1") listOf(JSONObject().put("cdmc","A101"),JSONObject().put("cdmc","A102"))
                else listOf(JSONObject().put("cdmc","A102"))
            }
            val term = AcademicTerm(2026,1)
            val before = repo.exams(uid,"fixture",term)
            assertNull(db.cacheDao().record(uid+1,"exam",term.key))
            val start = LocalDate.parse("2026-08-31")
            val rooms = repo.rooms(uid,"fixture",RoomRequest(start,start,1,2,term))
            assertEquals("A102",AcademicQuery.items(rooms.content).single().getString("cdmc"))
            invalid = true
            assertTrue(runCatching { repo.exams(uid,"fixture",term) }.isFailure)
            db.close()
            db=open()
            assertEquals(before,db.cacheDao().record(uid,"exam",term.key))
            assertEquals(rooms,db.cacheDao().record(uid,"room",rooms.selection))
            db.cacheDao().clearRecords(uid)
            assertNull(db.cacheDao().record(uid,"exam",term.key))
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
