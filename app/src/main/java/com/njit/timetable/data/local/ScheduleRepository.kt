package com.njit.timetable.data.local

import androidx.room.withTransaction
import com.njit.timetable.data.local.entity.*
import com.njit.timetable.domain.engine.ScheduleDiff
import com.njit.timetable.data.remote.ZhengFangParser.ParseIssue
import com.njit.timetable.domain.model.Course
import com.njit.timetable.domain.model.CourseSource
import org.json.JSONObject
import java.util.UUID

data class SchedulePreview(
    val semester: Semester, val source: String, val rows: List<CourseEntity>,
    val issues: List<ParseIssue>, val compatible: Int, val diff: ScheduleDiff
) {
    val academic get() = source=="ZHENG_FANG"
    val sourceName get() = if(academic) "教务" else "奥卢"
    val risk get() = issues.isNotEmpty() || diff.removedWeeks.isNotEmpty() || diff.reduced
    fun canConfirm(acknowledged: Boolean) = rows.isNotEmpty() && (!risk || acknowledged)
    val beyond get() = rows.flatMap { it.weeks.split(",") }.mapNotNull(String::toIntOrNull).maxOrNull() ?: 0
}

class ScheduleRepository(private val db: AppDatabase) {
    private val dao = db.courseDao()
    private val cache = db.cacheDao()
    suspend fun preview(term: Semester, source: CourseSource, courses: List<Course>,
        issues: List<ParseIssue> = emptyList(), compatible: Int = 0): SchedulePreview {
        check(term.active && db.semesters().current(term.userId)==term)
        require(source==CourseSource.ZHENG_FANG || source==CourseSource.OULU_IMPORT)
        require(courses.all { it.source==source && it.userId==term.userId })
        val old = dao.getCourses(term.userId,term.id).filter { it.source==source.name }
        val next = courses.map { it.toEntity().copy(termId=term.id,id=0) }.distinct()
        return SchedulePreview(term,source.name,next,issues,compatible,ScheduleDiff.compare(old,next))
    }

    private suspend fun checkCurrent(term: Semester) {
        check(term.id>0 && db.semesters().current(term.userId)==term) { "课表或学期已变更，请重新预览" }
    }

    suspend fun apply(plan: SchedulePreview) = db.withTransaction {
        val term = plan.semester
        val uid = term.userId
        val id = term.id
        checkCurrent(term)
        require(plan.rows.isNotEmpty()) { "没有有效课程，保留原课表" }
        val source = plan.source
        val undo = "undo:$id:$source"
        val sync = "sync:$id"
        val pending = "pending:$id"
        val old = dao.getCourses(uid,id).filter { it.source==source }
        val resolved = dao.getCourses(uid,id).filter { it.source=="MANUAL" }.mapNotNull { it.importBatch }.toSet()
        val unresolved = plan.issues.mapNotNull { issue ->
            val key = "review:" + UUID.nameUUIDFromBytes(issue.fields.toByteArray()) + ":" + issue.row
            if (key in resolved) null else key to JSONObject(issue.fields).put("reason",issue.message).toString()
        }.toMap()
        if (plan.diff.changes.isEmpty() && old.toSetWithoutIds()==plan.rows.toSetWithoutIds() &&
            (!plan.academic || cache.list(uid,pending).associate { it.selection to it.content }==unresolved))
            return@withTransaction
        dao.replace(uid,id,source,plan.rows)
        cache.put(AcademicRecord(uid,undo,"last",term.revision.toString()))
        if (plan.academic) {
            for (kind in listOf(sync,pending)) {
                cache.clearKind(uid,"old:$kind")
                cache.move(uid,kind,"old:$kind")
            }
            for ((key,data) in unresolved) cache.put(AcademicRecord(uid,pending,key,data))
            val summary = JSONObject().put("count",plan.rows.size).put("compatible",plan.compatible)
            cache.put(AcademicRecord(uid,sync,"latest",summary.toString()))
        }
        db.semesters().update(term.copy(revision=term.revision+1))
    }

    private fun List<CourseEntity>.toSetWithoutIds() = map { it.copy(id=0) }.toSet()

    suspend fun undo(term: Semester, source: String) = db.withTransaction {
        checkCurrent(term)
        require(source=="ZHENG_FANG" || source=="OULU_IMPORT")
        val id = term.id
        val uid = term.userId
        val undo = "undo:$id:$source"
        check(cache.record(uid,undo,"last")!=null) { "没有可撤销的更新" }
        dao.removeVersion(uid,id,source,false)
        dao.markVersion(uid,id,source,false)
        cache.clearKind(uid,undo)
        if (source=="ZHENG_FANG") {
            for (kind in listOf("sync:$id","pending:$id")) {
                cache.clearKind(uid,kind)
                cache.move(uid,"old:$kind",kind)
            }
            for (manual in dao.getCourses(uid,id).filter { it.source=="MANUAL" }) {
                manual.importBatch?.let { cache.resolve(uid,"pending:$id",it) }
            }
        }
        db.semesters().update(term.copy(revision=term.revision+1))
    }
}
