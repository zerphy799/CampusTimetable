package com.njit.timetable.data.remote

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class AcademicQueryTest {
    private val start = LocalDate.parse("2026-08-31")
    private val request = RoomRequest(start,LocalDate.parse("2026-12-18"),1,2,AcademicTerm(2026,1))
    private val example = Classroom("A101","校区一","A","40","普通","1")

    @Test fun termBoundaryAndMasks() {
        assertEquals(AcademicTerm(2026,1), request.term)
        assertEquals("12", request.copy(term=AcademicTerm(2026,2)).term.form["xqm"])
        assertEquals(16,request.week)
        assertEquals("32768",request.form(1)["zcd"])
        assertEquals("5",request.form(1)["xqj"])
        assertEquals("2",request.form(2)["jcd"])
        assertEquals("1024",request.copy(last=11).form(11)["jcd"])
    }
    @Test fun bounds() {
        assertFalse(request.copy(date=start.minusDays(1)).valid)
        assertFalse(request.copy(date=start.plusWeeks(30)).valid)
        assertFalse(request.copy(first=3).valid)
        assertFalse(request.copy(last=12).valid)
    }
    @Test fun intersectAcrossPeriodsAndCampuses() = runBlocking {
        val other = example.copy(campus="校区二",id="2")
        val result = AcademicQuery.available(request) { if(it==1) listOf(example,other) else listOf(other) }
        assertEquals(listOf(other),result)
        assertEquals(emptyList<Classroom>(), AcademicQuery.available(request) { if(it==1) listOf(example) else listOf(other) })
    }
    @Test fun parseRoomFields() {
        assertEquals(example, Classroom.read(example.json()))
        assertEquals("东", Classroom.read(JSONObject().put("cdmc","101").put("cdxqmc","东")).campus)
    }
    @Test fun parseExamAndCountdown() {
        val exam = Exam.read(JSONObject().put("kcmc","离散数学").put("ksrq","2026年12月18日")
            .put("kssj","08:00-10:00").put("ksdd","东A").put("zwh","12").put("ksxzmc","期末"))
        assertEquals(exam, Exam.read(exam.json()))
        assertEquals("还有 3 天",exam.status(LocalDateTime.parse("2026-12-15T23:58")))
        assertEquals("进行中",exam.status(LocalDateTime.parse("2026-12-18T09:00")))
        assertEquals("已结束",exam.status(LocalDateTime.parse("2026-12-18T10:00")))
        assertEquals("时间待定",exam.copy(time="另行通知").status(LocalDateTime.now()))
    }
    @Test fun responseErrorsAreNotEmptyResults() = runBlocking {
        for (text in listOf("<html>authserver</html>", "{}", """{"success":false,"items":[]}""",
            """{"items":[],"totalResult":1}""","""{"items":[{}],"totalPage":2}""")) {
            assertTrue(runCatching { AcademicQuery.pages { text } }.isFailure)
        }
        assertTrue(AcademicQuery.pages { """{"items":[],"totalResult":0}""" }.isEmpty())
    }
    @Test fun completePagination() = runBlocking {
        val items = AcademicQuery.pages { """{"items":[{"cdmc":"A$it"}],"totalPage":2,"totalResult":2}""" }
        assertEquals(listOf("A1","A2"), items.map { it.getString("cdmc") })
    }
}
