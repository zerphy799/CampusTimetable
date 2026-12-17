package com.njit.timetable.data

import androidx.room.withTransaction
import com.njit.timetable.data.local.AppDatabase
import com.njit.timetable.data.local.CacheMaintenance
import com.njit.timetable.data.local.entity.AcademicRecord
import com.njit.timetable.data.remote.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

class AcademicRepository(
    private val db: AppDatabase,
    private val gate: SessionGate,
    private val query: suspend (String,String,Map<String,String>,()->Unit) -> List<JSONObject> = JwglxtApi::query
) {
    private val lock = Mutex()
    private val cache = db.cacheDao()

    suspend fun exams(uid:Long, base:String, term:AcademicTerm) =
        refresh(uid,base,"exam",term.key) { load ->
            load(term.form + mapOf("ksmcdmb_id" to "", "kch" to "", "kc" to "", "ksrq" to ""))
                .map { Exam.read(it).json() }
        }

    suspend fun rooms(uid:Long, base:String, request:RoomRequest) =
        refresh(uid,base,"room",request.key) { load ->
            AcademicQuery.available(request) { period ->
                load(request.form(period)).map(Classroom::read)
            }.map { it.json() }
        }

    private suspend fun refresh(uid:Long, base:String, kind:String, selection:String,
        fetch:suspend (suspend (Map<String,String>) -> List<JSONObject>) -> List<JSONObject>
    ) = lock.withLock {
        val token = gate.requireUser(uid)
        val verify: () -> Unit = {
            if (!gate.isCurrent(token)) throw SessionExpiredException("会话已变更，请重新登录")
        }
        val report = JSONObject(cache.record(uid,"menu","latest")?.content ?: "{}")
        val menu = report.optJSONArray("menu") ?: JSONArray()
        val exam = kind == "exam"
        val prefix = if (exam) "kwgl/kscx_" else "cdjy/"
        val path = if (exam) "kwgl/kscx_cxXsksxxIndex.html" else "cdjy/cdjy_cxKxcdlb.html"
        val matches = (0 until menu.length()).mapNotNull { menu.optJSONObject(it) }.filter {
            it.optString("path").removePrefix("/jwglxt/").removePrefix("/").startsWith(prefix)
        }
        val code = matches.map { it.optString("code") }.distinct().singleOrNull()?.takeIf {
            it.matches(Regex("N[0-9]{3,10}"))
        } ?: if (exam) "N358105" else "N2155"
        val rows = fetch { form ->
            verify()
            query(base, "$path?gnmkdm=$code", form, verify)
        }
        verify()
        val record = AcademicRecord(uid,kind,selection,JSONArray(rows).toString())
        db.withTransaction {
            verify()
            check(db.userDao().getById(uid) != null)
            cache.put(record)
            if (!exam) CacheMaintenance.trimRooms(cache, uid, record.updatedAt)
            verify()
        }
        record
    }
}
