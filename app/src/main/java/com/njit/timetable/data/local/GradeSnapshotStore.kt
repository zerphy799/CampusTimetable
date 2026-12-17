package com.njit.timetable.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.njit.timetable.data.GradeSnapshot
import com.njit.timetable.data.GradeSnapshotStore
import com.njit.timetable.data.remote.JwglxtApi.GradeRow
import com.njit.timetable.data.remote.GradePart
import com.njit.timetable.data.remote.GradeDetails
import com.njit.timetable.domain.engine.GpaSummary
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject

private val Context.gradeSnapshots by preferencesDataStore(name = "grade_snapshots")

class PersistentGradeSnapshotStore(private val dataStore: DataStore<Preferences>) : GradeSnapshotStore {
    constructor(context: Context) : this(context.gradeSnapshots)
    override fun observe(userId: Long) = dataStore.data.map { GradePartitions.read(it,userId) }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
    override suspend fun save(userId: Long, snapshot: GradeSnapshot) {
        dataStore.edit { GradePartitions.write(it,userId,snapshot) }
    }
}

/** 同一文件内分键，保留多学期刷新时的原子性。旧单键记录在首次成功写入后拆分。 */
internal object GradePartitions {
    fun read(p: Preferences, uid: Long): GradeSnapshot {
        val prefix="grade_${uid}_"
        val legacy=p[stringPreferencesKey("user_$uid")]
        if(legacy!=null) return runCatching { GradeSnapshotCodec.decode(legacy) }.getOrElse { GradeSnapshot() }
        val rows=mutableMapOf<String,List<GradeRow>>()
        var timestamp=p[longPreferencesKey("refresh_$uid")] ?: 0L
        val summaries=mutableListOf<GpaSummary>()
        for((key,value) in p.asMap()) {
            if(!key.name.startsWith(prefix) || value !is String) continue
            val term=key.name.removePrefix(prefix)
            val single=runCatching { GradeSnapshotCodec.decode(value) }.getOrNull() ?: continue
            val data=single.terms[term] ?: continue
            rows[term]=data
            summaries+=single.summary
            timestamp=maxOf(timestamp,single.updatedAt)
        }
        return GradeSnapshot(rows,GpaSummary(summaries.sumOf { it.points },summaries.sumOf { it.credits }),timestamp)
    }

    fun write(p: androidx.datastore.preferences.core.MutablePreferences, uid:Long, snapshot: GradeSnapshot) {
        val prefix="grade_${uid}_"
        val earlier=read(p,uid)
        p.remove(stringPreferencesKey("user_$uid"))
        if(snapshot==GradeSnapshot()) {
            p.remove(longPreferencesKey("refresh_$uid"))
            p.asMap().keys.map { it.name }.filter { it.startsWith(prefix) }.forEach { p.remove(stringPreferencesKey(it)) }
            return
        }
        val changed=snapshot.terms.filter { (term,rows) ->
            p[stringPreferencesKey(prefix+term)]==null || earlier.terms[term]!=rows
        }
        p[longPreferencesKey("refresh_$uid")]=snapshot.updatedAt
        for((term,rows) in changed) {
            val summary=com.njit.timetable.domain.engine.GpaCalculator.summarize(rows.map { it.score to it.credit })
            val value=GradeSnapshotCodec.encode(GradeSnapshot(mapOf(term to rows),summary,snapshot.updatedAt))
            p[stringPreferencesKey(prefix+term)]=value
        }
    }
}

object GradeSnapshotCodec {
    fun encode(snapshot: GradeSnapshot): String {
        val terms = JSONObject()
        snapshot.terms.forEach { (term, rows) ->
            terms.put(term, JSONArray().apply {
                rows.forEach { row -> put(JSONObject().apply {
                    put("course", row.course); put("credit", row.credit); put("score", row.score)
                    put("gpa", row.gpa); put("type", row.type); put("term", row.term)
                    put("teacher", row.teacher); put("detail", row.detail)
                    put("classId", row.classId); put("detailsAt", row.detailsAt)
                    put("courseCode", row.courseCode); put("attempt", row.attempt)
                    put("detailStale", row.detailStale)
                    put("parts", JSONArray().apply {
                        row.parts.forEach { part ->
                            put(JSONObject().put("name", part.name).put("score", part.score).put("weight", part.weight))
                        }
                    })
                }) }
            })
        }
        return JSONObject().put("terms", terms).put("points", snapshot.summary.points)
            .put("credits", snapshot.summary.credits).put("updatedAt", snapshot.updatedAt).toString()
    }

    fun decode(value: String): GradeSnapshot {
        val root = JSONObject(value)
        val terms = root.getJSONObject("terms")
        val rows = mutableMapOf<String,List<GradeRow>>()
        val keys = terms.keys().asSequence().toList()
        for(term in keys) try {
            val list = terms.getJSONArray(term)
            rows[term]=(0 until list.length()).map { i ->
                val row = list.getJSONObject(i)
                val legacy = row.optString("detail")
                val parts = row.optJSONArray("parts")?.let { array ->
                    List(array.length()) { j ->
                        val part = array.getJSONObject(j)
                        GradePart(part.getString("name"), part.getString("score"), part.optString("weight"))
                    }
                } ?: GradeDetails.legacy(legacy)
                GradeRow(row.getString("course"), row.getString("credit"), row.getString("score"),
                    row.getString("gpa"), row.getString("type"), row.getString("term"),
                    row.getString("teacher"), legacy, row.optString("classId"), parts, row.optLong("detailsAt", 0L),
                    row.optString("courseCode"), row.optString("attempt"), row.optBoolean("detailStale",false))
            }
        } catch (_: org.json.JSONException) { /* 仅忽略损坏的学期 */ }
        if(rows.size!=keys.size) return GradeSnapshot(rows,
            com.njit.timetable.domain.engine.GpaCalculator.summarize(rows.values.flatten().map { it.score to it.credit }),
            root.optLong("updatedAt"))
        return GradeSnapshot(rows, GpaSummary(root.getDouble("points"), root.getDouble("credits")), root.getLong("updatedAt"))
    }
}
