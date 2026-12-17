package com.njit.timetable.data.local

import androidx.room.*
import com.njit.timetable.data.remote.AcademicTerm
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import java.time.DayOfWeek

@Entity(tableName = "semesters", indices = [Index(value = ["userId","year","half"], unique = true)])
data class Semester(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long, val year: Int, val half: Int, val start: String,
    // 兼容 v4 存量列。数据库值不再用作排课边界，展示时按实际课表生成副本。
    val weeks: Int = 1, val active: Boolean = true, val revision: Long = 0
) {
    companion object { const val MAX_WEEKS = 30 }
    val term get() = AcademicTerm(year, half)
    val monday get() = LocalDate.parse(start).with(DayOfWeek.MONDAY)
    val end get() = monday.plusWeeks(weeks.toLong()).minusDays(1)
    val label get() = "$year–${year+1} · 第${if (half==1) "一" else "二"}学期"
    fun contains(date: LocalDate) = date >= LocalDate.parse(start) && date <= end
    fun weekFor(date: LocalDate): Int? {
        if (date < LocalDate.parse(start)) return null
        return com.njit.timetable.domain.engine.WeekCalculator.weekOfDate(monday,date)
            .takeIf { it in 1..MAX_WEEKS }
    }
    fun validate() {
        require(year in AcademicTerm.selectableYears(LocalDate.now()) && half in 1..2 && weeks in 1..MAX_WEEKS)
        require(LocalDate.parse(start).year in year..year+1) { "开学日期应在所选学年的两个年份内" }
    }
}

@Dao
interface SemesterDao {
    @Query("SELECT * FROM semesters WHERE userId=:uid ORDER BY year DESC, half DESC")
    fun all(uid: Long): Flow<List<Semester>>
    @Query("SELECT * FROM semesters WHERE userId=:uid AND active=1")
    suspend fun current(uid: Long): Semester?
    @Query("SELECT * FROM semesters WHERE userId=:uid AND id=:id")
    suspend fun find(uid: Long, id: Long): Semester?
    @Query("UPDATE semesters SET active=0 WHERE userId=:uid")
    suspend fun unselect(uid: Long)
    @Insert suspend fun insert(term: Semester): Long
    @Update suspend fun update(term: Semester)
    @Query("DELETE FROM semesters WHERE userId=:uid")
    suspend fun deleteUser(uid: Long)
    @Query("UPDATE courses SET termId=:id WHERE userId=:uid AND termId=0")
    suspend fun adoptCourses(uid: Long, id: Long)
    @Query("UPDATE academic_records SET kind=kind || ':' || :id WHERE userId=:uid AND kind IN ('pending','sync')")
    suspend fun adoptRecords(uid: Long, id: Long)
    @Query("SELECT COUNT(*) FROM courses WHERE userId=:uid AND termId=0")
    suspend fun legacyCount(uid: Long): Int

    @Transaction
    suspend fun select(draft: Semester): Semester {
        draft.validate()
        val first = current(draft.userId) == null
        if (draft.id != 0L) check(find(draft.userId,draft.id) == draft) { "学期已变化，请重试" }
        unselect(draft.userId)
        val selected = draft.copy(active = true)
        val id = if (draft.id == 0L) insert(selected) else {
            update(selected)
            draft.id
        }
        if (first) {
            adoptCourses(draft.userId,id)
            adoptRecords(draft.userId,id)
        }
        return selected.copy(id=id)
    }

    @Transaction
    suspend fun editDates(before: Semester, after: Semester) {
        after.validate()
        check(current(before.userId) == before && before.copy(start=after.start,weeks=after.weeks,year=after.year,half=after.half)==after)
        update(after.copy(revision=before.revision+1))
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SemesterRepository(private val db: AppDatabase, private val settings: SettingsStore) {
    private val dao = db.semesters()
    val user = settings.currentUserId.map { it.coerceAtLeast(0) }.distinctUntilChanged()
    val active = user.flatMapLatest { uid ->
        dao.all(uid).map { list -> list.firstOrNull { it.active } }.onStart { emit(null) }
    }.distinctUntilChanged()
    suspend fun current(): Semester? = dao.current(user.first())
    suspend fun save(draft: Semester, editing: Semester?) = db.withTransaction {
        check(user.first()==draft.userId)
        if (editing != null) dao.editDates(editing,draft)
        else dao.select(draft)
    }
}
