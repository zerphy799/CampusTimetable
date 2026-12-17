package com.njit.timetable.data

import com.njit.timetable.data.local.GradeSnapshotCodec
import com.njit.timetable.data.remote.JwglxtApi.GradeRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import com.njit.timetable.data.remote.GradePart
import org.junit.Test

class GradeRepositoryTest {
    private class Store : GradeSnapshotStore {
        val state = MutableStateFlow<Map<Long, GradeSnapshot>>(emptyMap())
        override fun observe(userId: Long) = state.map { it[userId] ?: GradeSnapshot() }
        override suspend fun save(userId: Long, snapshot: GradeSnapshot) { state.value += userId to snapshot }
    }
    private fun row(score: String = "90", credit: String = "2") = GradeRow("数学", credit, score, "", "必修", "2026-2027 1", "教师", "总评 $score")

    @Test fun repeatedReadsAndReopeningRepositoryNeverFetchGrades() = runBlocking {
        val store = Store()
        var requests = 0
        val fetch: suspend (String, String, String) -> List<GradeRow> = { _, _, _ -> requests++; listOf(row()) }
        val repo = GradeRepository(store, fetch)
        assertNull(repo.observe(1).first().summary.average)
        assertEquals(0, requests)
        repo.refreshTerm(1, "base", "2026", "1")
        val cached = repo.observe(1).first()
        repeat(5) { assertEquals(cached, GradeRepository(store, fetch).observe(1).first()) }
        assertEquals(1, requests)
        assertEquals(5.0, cached.summary.average!!, 0.0)
    }

    @Test fun failedFullRefreshPreservesPreviouslyCachedRowsAndGpa() = runBlocking {
        val store = Store()
        val repo = GradeRepository(store) { _, year, term ->
            if (year == "2025" && term == "2") error("network failure")
            listOf(row())
        }
        repo.refreshTerm(1, "base", "2024", "1")
        val previous = store.observe(1).first()
        try { repo.refreshAll(1, "base", 2024..2026); fail("must fail") } catch (_: IllegalStateException) { }
        assertEquals(previous, store.observe(1).first())
    }

    @Test fun onlyExplicitFullRefreshFetchesEachTermOnce() = runBlocking {
        val store = Store()
        val requests = mutableListOf<String>()
        val repo = GradeRepository(store) { _, year, term -> requests += "$year-$term"; listOf(row()) }
        repo.refreshAll(1, "base", 2024..2027)
        assertEquals(8, requests.size)
        assertEquals(8, requests.toSet().size)
        assertEquals(16.0, repo.observe(1).first().summary.credits, 0.0)
        repeat(5) { repo.observe(1).first() }
        assertEquals(8, requests.size)
    }

    @Test fun successfulEmptyTermRefreshRemovesOnlyThatTermsOldGrades() = runBlocking {
        val store = Store()
        var results = listOf(row())
        val repo = GradeRepository(store) { _, _, _ -> results }
        repo.refreshTerm(1, "base", "2026", "1")
        repo.refreshTerm(1, "base", "2026", "2")
        results = emptyList()
        repo.refreshTerm(1, "base", "2026", "1")
        val cached = repo.observe(1).first()
        assertTrue(cached.terms.getValue("2026-1").isEmpty())
        assertEquals(1, cached.terms.getValue("2026-2").size)
        assertEquals(2.0, cached.summary.credits, 0.0)
    }

    @Test fun updatingOneTermKeepsOtherTermsAndUsersAndDoesNotDuplicateCredits() = runBlocking {
        val store = Store()
        var score = "90"
        val repo = GradeRepository(store) { _, _, _ -> listOf(row(score)) }
        repo.refreshTerm(1, "base", "2026", "1")
        repo.refreshTerm(1, "base", "2026", "2")
        score = "60"
        repo.refreshTerm(1, "base", "2026", "1")
        repo.refreshTerm(2, "base", "2026", "1")
        val first = store.observe(1).first()
        assertEquals(4.0, first.summary.credits, 0.0)
        assertEquals(3.5, first.summary.average!!, 0.0)
        assertEquals(2.0, store.observe(2).first().summary.average!!, 0.0)
        assertTrue(store.observe(3).first().terms.isEmpty())
        assertEquals(first, GradeSnapshotCodec.decode(GradeSnapshotCodec.encode(first)))
    }
    @Test fun combinedSyncKeepsDetailsAndGpaIsolated() = runBlocking {
        val store = Store()
        val parts = listOf(GradePart("上机","88","30%"))
        var returned = row().copy(classId="A",parts=parts,detailsAt=100L)
        val repo = GradeRepository(store) { _, _, _ -> listOf(returned, row().copy(classId="B")) }
        repo.refreshTerm(1,"base","2026","1")
        val saved=store.observe(1).first()
        assertEquals(5.0,saved.summary.average!!,0.0)
        assertEquals(saved, GradeSnapshotCodec.decode(GradeSnapshotCodec.encode(saved)))
        assertEquals(parts,saved.terms.getValue("2026-1").first().parts)
        assertTrue(saved.terms.getValue("2026-1").last().parts.isEmpty())
        returned = row().copy(classId="A")
        repo.refreshTerm(2,"base","2026","1")
        assertTrue(store.observe(2).first().terms.getValue("2026-1").first().parts.isEmpty())
        repo.refreshAll(1,"base",2026..2026)
        val cached = store.observe(1).first()
        val kept = cached.terms.getValue("2026-1").first()
        assertTrue(kept.detailStale)
        assertEquals(100L,kept.detailsAt)
        assertEquals(parts,kept.parts)
        assertTrue(cached.terms.getValue("2026-2").first().parts.isEmpty())
        assertEquals(cached,GradeSnapshotCodec.decode(GradeSnapshotCodec.encode(cached)))
        returned = returned.copy(score="65")
        repo.refreshTerm(1,"base","2026","1")
        assertTrue(store.observe(1).first().terms.getValue("2026-1").first().parts.isEmpty())
    }

    @Test fun sessionChangeDiscardsLateDetails() = runBlocking {
        val store = Store()
        var valid = true
        var switched = false
        val repo = GradeRepository(store) { _, _, _, check ->
            check()
            if (switched) valid = false
            listOf(row().copy(classId="A", parts=listOf(GradePart("期中","99"))))
        }
        repo.authorize = { { check(valid) } }
        repo.refreshTerm(1,"base","2026","1")
        val snapshot = store.observe(1).first()
        switched=true
        try {
            repo.refreshTerm(1,"base","2026","2")
            fail("session changed")
        } catch (_: IllegalStateException) { }
        assertEquals(snapshot,store.observe(1).first())
    }
}
