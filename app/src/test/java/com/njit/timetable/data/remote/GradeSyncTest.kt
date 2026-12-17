package com.njit.timetable.data.remote

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class GradeSyncTest {
    private val term = AcademicTerm(2025,1)
    private val first = """{"kcmc":"甲","jxb_id":"a","xnm":"2025","xqm":"3","xh_id":"owner","cj":"88"}"""
    private val second = """{"kcmc":"乙","jxb_id":"b","cj":"98"}"""
    private val detail = """<table><tr><th>成绩分项</th><th>成绩分项比例</th><th>成绩</th></tr>
        <tr><td>【上机成绩】</td><td>30%</td><td>88</td></tr><tr><td>【总评】</td><td></td><td>88</td></tr></table>"""

    @Test fun oneRefreshLoadsListAndDetailsInListOrder() = runBlocking {
        var lists = 0
        var details = 0
        val rows = GradeSync.fetch(term,{}) { path, form ->
            when (path) {
                "cjcx/cjcx_cxXsgrcj.html?doType=query&gnmkdm=N305005" -> {
                    lists++
                    assertEquals("3", form["xqm"])
                    """{"items":[$first,$second],"totalResult":2}"""
                }
                "cjcx/cjcx_cxCjxqGjh.html?gnmkdm=N305005" -> {
                    details++
                    if (form["jxb_id"] == "a") {
                        assertEquals(mapOf("jxb_id" to "a","xnm" to "2025","xqm" to "3","kcmc" to "甲","xh_id" to "owner"),form)
                        delay(10)
                        detail
                    } else {
                        assertEquals("",form["xh_id"])
                        detail.replace("上机","期中")
                    }
                }
                else -> error("unexpected request")
            }
        }
        assertEquals(1, lists)
        assertEquals(2, details)
        assertEquals(listOf("甲","乙"),rows.map { it.course })
        assertEquals(listOf("上机","期中"),rows.map { it.parts.single().name })
        assertTrue(rows.all { it.detailsAt > 0 && !it.detailStale })
    }

    @Test fun missingIdMalformedOrFailedDetailDoNotLoseOtherCourses() = runBlocking {
        val rows = GradeSync.fetch(term,{}) { path,form ->
            if(path == GradeSync.LIST)
                """{"items":[$first,$second,{"kcmc":"丙","cj":70},{"kcmc":"丁","jxb_id":"d","cj":90}]}"""
            else when (form["jxb_id"]) {
                "a" -> throw IOException("timeout")
                "b" -> detail
                "d" -> "<p>尚未公布</p>"
                else -> error("must not query missing id")
            }
        }
        assertEquals(listOf("88","98","70","90"), rows.map { it.score })
        assertEquals(listOf(0,1,0,0), rows.map { it.parts.size })
    }

    @Test fun expiredLoginAbortsUpdate() {
        assertThrows(SessionExpiredException::class.java) {
            runBlocking {
                GradeSync.fetch(term,{}) { path,_ ->
                    if(path == GradeSync.LIST) """{"items":[$first]}""" else "<input type=password>"
                }
            }
        }
    }

    @Test fun limitsParallelQueriesAndHandlesPagination() = runBlocking {
        var peak=0
        var active=0
        val rows = GradeSync.fetch(AcademicTerm(2025,2),{}) { path,form ->
            assertEquals("12",form["xqm"])
            if(path==GradeSync.LIST) {
                val page=form.getValue("queryModel.currentPage").toInt()
                val items=(1..3).joinToString { """{"kcmc":"M","jxb_id":"$page-$it","cj":"70"}""" }
                """{"items":[$items],"totalPage":2,"totalResult":6}"""
            } else {
                active++
                peak=maxOf(peak,active)
                delay(5)
                active--
                detail
            }
        }
        assertEquals(2,peak)
        assertEquals(6,rows.count { it.parts.isNotEmpty() })
    }
}
