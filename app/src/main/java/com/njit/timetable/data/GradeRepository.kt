package com.njit.timetable.data

import com.njit.timetable.data.remote.JwglxtApi.GradeRow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.njit.timetable.domain.engine.GpaCalculator
import com.njit.timetable.domain.engine.GpaSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class GradeSnapshot(
    val terms: Map<String, List<GradeRow>> = emptyMap(),
    val summary: GpaSummary = GpaSummary(),
    val updatedAt: Long = 0
)

interface GradeSnapshotStore {
    fun observe(userId: Long): Flow<GradeSnapshot>
    suspend fun save(userId: Long, snapshot: GradeSnapshot)
}

/** 读取只访问本地快照；只有用户明确更新时才联网、计算和写入。 */
class GradeRepository(
    private val store: GradeSnapshotStore,
    private val fetch: suspend (String, String, String, () -> Unit) -> List<GradeRow>
) {
    constructor(store: GradeSnapshotStore, fetch: suspend (String, String, String) -> List<GradeRow>) :
        this(store, { base, year, term, _ -> fetch(base, year, term) })

    private val mutex = Mutex()

    // 只有同一学期、教学班、课程、考试类型及总评一致时，才允许沿用旧分项。
    private fun keepDetails(old: List<GradeRow>, new: List<GradeRow>) = new.map { row ->
        if (row.parts.isNotEmpty() || row.classId.isBlank()) return@map row
        val cached = old.singleOrNull { it.classId == row.classId && it.course == row.course &&
            it.score == row.score && it.courseCode == row.courseCode && it.attempt == row.attempt &&
            it.parts.isNotEmpty() }
        if (cached == null) row else row.copy(
            parts = cached.parts, detailsAt = cached.detailsAt, detailStale = true)
    }

    var authorize: (Long) -> (() -> Unit) = { { } }
    suspend fun deleteUser(userId: Long) = mutex.withLock { store.save(userId, GradeSnapshot()) }
    fun observe(userId: Long): Flow<GradeSnapshot> = store.observe(userId)

    suspend fun refreshTerm(userId: Long, base: String, year: String, term: String) = mutex.withLock {
        val verify = authorize(userId)
        require(year.matches(Regex("\\d{4}")) && term in listOf("1", "2")) { "无效学期" }
        val rows = fetch(base, year, term, verify)
        verify()
        val previous = store.observe(userId).first()
        val key = "$year-$term"
        verify()
        currentCoroutineContext().ensureActive()
        save(userId, previous.terms + (key to keepDetails(previous.terms[key].orEmpty(), rows)))
    }

    suspend fun refreshAll(userId: Long, base: String, years: IntRange, lastHalf:Int=2) = mutex.withLock {
        val verify = authorize(userId)
        val prior = store.observe(userId).first().terms
        val terms = prior.toMutableMap()
        for (year in years) for (term in 1..(if(year==years.last) lastHalf else 2)) {
            verify()
            val key = "$year-$term"
            terms[key] = keepDetails(prior[key].orEmpty(), fetch(base, year.toString(), term.toString(), verify))
            verify()
        }
        // 所有学期均成功后再原子替换，网络中途失败时保留原成绩和绩点。
        currentCoroutineContext().ensureActive()
        verify()
        save(userId, terms)
    }

    private suspend fun save(userId: Long, terms: Map<String, List<GradeRow>>) {
        val summary = GpaCalculator.summarize(terms.values.flatten().map { it.score to it.credit })
        store.save(userId, GradeSnapshot(terms, summary, System.currentTimeMillis()))
    }
}
