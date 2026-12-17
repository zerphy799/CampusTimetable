package com.njit.timetable.data.remote

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ZhengFangParserTest {
    private fun course(name: String = "数学", period: String = "1-2", weeks: String = "1-16周") =
        JSONObject().put("kcmc", name).put("xqj", "1").put("jcor", period).put("zcd", weeks)

    private fun payload(vararg items: Any): String = JSONObject().put("kbList", JSONArray(items.toList())).toString()

    @Test fun invalidCourseBetweenValidCoursesDoesNotAbortBatch() {
        // 旧版在 toInt() 处抛出异常，导致前后两门有效课程一起丢失。
        val result = ZhengFangParser.parseJsonResult(payload(
            course("数学"), course("异常课程", "999999999999999999999-2"), course("英语", "3-4")
        ), 42)
        assertEquals(listOf("数学", "英语"), result.courses.map { it.name })
        assertTrue(result.courses.all { it.userId == 42L })
        assertEquals(1, result.issues.size)
        assertEquals(2, result.issues.single().row)
        assertEquals("异常课程", result.issues.single().name)
    }

    @Test fun overflowingWeekAndEndPeriodAreReportedAndSkipped() {
        val result = ZhengFangParser.parseJsonResult(payload(
            course("坏周次", weeks = "1-99999999999999999999周"),
            course("坏结束节次", period = "1-99999999999999999999"), course()
        ), 1)
        assertEquals(1, result.courses.size)
        assertEquals(2, result.issues.size)
    }

    @Test fun twoDigitSinglePeriodIsNotTruncated() {
        val course = ZhengFangParser.parseJson(payload(course(period = "10")), 1).single()
        assertEquals(10, course.startPeriod)
        assertEquals(10, course.endPeriod)
    }

    @Test fun legacyPeriodFieldsAndNullOptionalFieldsAreSupported() {
        val item = course().put("jcor", JSONObject.NULL).put("ksjc", "9").put("jsjc", "11")
            .put("xm", JSONObject.NULL).put("cdmc", JSONObject.NULL)
        val parsed = ZhengFangParser.parseJson(payload(item), 3).single()
        assertEquals(9, parsed.startPeriod)
        assertEquals(11, parsed.endPeriod)
        assertEquals("", parsed.teacher)
        assertEquals("", parsed.location)
    }

    @Test fun malformedRowsAreReportedWithoutInventingTimes() {
        val result = ZhengFangParser.parseJsonResult(payload(
            "not an object", course(name = ""), course().put("xqj", 9),
            course(period = "4-2"), course(period = "12"), course(period = "1,3"),
            course(weeks = "待安排"), course()
        ), 1)
        assertEquals(1, result.courses.size)
        assertEquals(7, result.issues.size)
    }

    @Test fun allInvalidRowsReturnIssuesAndNoCourses() {
        val result = ZhengFangParser.parseJsonResult(payload(course(weeks = "待安排")), 1)
        assertTrue(result.courses.isEmpty())
        assertEquals(1, result.issues.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingTimetableListIsNotASuccessfulEmptyImport() {
        ZhengFangParser.parseJsonResult("{}", 1)
    }

    @Test fun weekFormatsAndSegmentParityAreSupported() {
        assertEquals((1..16).toSet(), ZhengFangParser.parseZcd("1 - 16周"))
        assertEquals(setOf(1, 2, 4, 5, 6), ZhengFangParser.parseZcd("1,2，4-6周"))
        assertEquals(setOf(1, 3, 5, 10, 12), ZhengFangParser.parseZcd("1-6周(单),10-12周(双)"))
        assertEquals(setOf(1, 3, 7, 9), ZhengFangParser.parseZcd("1-4,7-10周（单）"))
        assertEquals(setOf(1, 3), ZhengFangParser.parseZcd("第1周 第3周"))
    }

    @Test fun invalidWeekRangesDoNotOverflowOrCreateHugeSets() {
        listOf("1-999999999999999999周", "0-16周", "16-1周", "1-31周", "1,未知", "").forEach {
            assertTrue(it, ZhengFangParser.parseZcd(it).isEmpty())
        }
    }

    @Test fun htmlFallbackRetainsValidCourseAfterInvalidCell() {
        val html = """<table><tr><th>节次</th><th>周一</th><th>周二</th></tr>
            <tr><td>1-2节</td><td><div>坏课</div><div>1-99999999999999999周</div></td>
            <td><div>英语</div><div>1-16周</div><div>@A101</div></td></tr></table>"""
        val result = ZhengFangParser.parseHtmlResult(html, 7)
        assertEquals("英语", result.courses.single().name)
        assertEquals(7L, result.courses.single().userId)
        assertEquals(1, result.issues.size)
    }

    @Test fun mixedParityDoesNotDiscardFridays() {
        val item = course("离散数学", "1-2", "9-13周(单),14-17周,19周").put("xqj", 5)
        assertEquals(setOf(9,11,13,14,15,16,17,19), ZhengFangParser.parseJson(payload(item),1).single().weeks)
        assertEquals(setOf(14,15,16,17,19), ZhengFangParser.parseZcd("14-17周,18-19周（单）"))
        assertEquals(setOf(2,4,5,6), ZhengFangParser.parseZcd("1-4周(双),5-6周"))
    }

    @Test fun fallbackOnlyAcceptsUnambiguousTimes() {
        val result = ZhengFangParser.parseJsonResult(payload(
            course(period="异常").put("jcs","第１至２节").put("xqj","周五"),
            course(period="9,10,11"), course(period="1,4").put("xh","private")
        ),4)
        assertEquals(listOf(2,11),result.courses.map { it.endPeriod })
        assertEquals(5,result.courses.first().dayOfWeek)
        assertEquals(2,result.compatible)
        assertFalse(result.issues.single().fields.contains("private"))
    }

    @Test fun academicBridgeChecksHostAndPath() {
        assertNull(AccessMode.academicBase("https://bad.org/?x=/jwglxt/index"))
        assertNull(AccessMode.academicBase("https://ehall.njit.edu.cn/login?service=/jwglxt/ok"))
        assertNull(AccessMode.academicBase("https://ensdp.njit.edu.cn/jwglxt/ok"))
        assertEquals("https://ensdp.njit.edu.cn/http/webvpn123/jwglxt", AccessMode.academicBase("https://ensdp.njit.edu.cn/http/webvpn123/jwglxt/xtgl/a"))
        assertEquals("https://jw.njit.edu.cn/jwglxt", AccessMode.academicBase("https://jw.njit.edu.cn/jwglxt/xtgl/index"))
    }

    @Test fun networkChoiceOnlyUsesTwoRoutes() {
        val local = java.net.InetAddress.getByName("10.2.0.10")
        val publicAddress = java.net.InetAddress.getByName("203.0.113.7")
        assertEquals(AccessMode.CAMPUS,AccessMode.select(listOf(local)))
        assertEquals(AccessMode.PORTAL,AccessMode.select(listOf(publicAddress)))
        assertEquals(AccessMode.PORTAL,AccessMode.select(listOf(local,publicAddress)))
        assertEquals(AccessMode.PORTAL,AccessMode.select(emptyList()))
        assertEquals(Config.PORTAL_INDEX_URL,AccessMode.PORTAL.entry)
        assertEquals(2,AccessMode.entries.size)
    }
}
