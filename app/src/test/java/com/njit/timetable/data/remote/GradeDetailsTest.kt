package com.njit.timetable.data.remote

import com.njit.timetable.data.local.GradeSnapshotCodec
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class GradeDetailsTest {
    private fun parts(html: String) = GradeDetails.parse("<table>$html</table>", "A")
    @Test fun selectableYearsIncludeTwoMoreAndKeepFirst() {
        val labels = AcademicTerm.yearLabels(LocalDate.of(2026,12,16))
        assertEquals(6, labels.size)
        assertEquals("2024-2025",labels.first())
        assertEquals(listOf("2028-2029","2029-2030"),labels.takeLast(2))
        assertEquals("2032-2033",AcademicTerm.yearLabels(LocalDate.of(2031,8,1)).last())
    }

    @Test fun summaryHasClassIdButNoInventedComponents() {
        val row = GradeDetails.row(JSONObject("""{"kcmc":"数学","cj":"通过","pscj":null,"JXB_ID":"A","qmcj":"--"}"""))
        assertEquals("A",row.classId)
        assertTrue(row.parts.isEmpty())
        assertEquals("通过",row.score)
    }

    @Test fun handlesInlineComponentsAndNumericZero() {
        val row = GradeDetails.row(JSONObject("""{"cj":null,"zcj":70,"pscj":0,"QZCJ":"82.5","qmcj":"良好","sycj":"90分"}"""))
        assertEquals("70",row.score)
        assertEquals(listOf("0","82.5","良好","90"),row.parts.map { it.score })
    }

    @Test fun verticalWithPercentagesAndTotal() {
        val result = parts("""<tr><th>序号</th><th>成绩项目</th><th>比例(%)</th><th>成绩</th></tr>
            <tr><td>1</td><td>平时成绩</td><td>20</td><td>94.13</td></tr>
            <tr><td>2</td><td>期中</td><td>20</td><td>0</td></tr>
            <tr><td>3</td><td>期末</td><td>60</td><td>88</td></tr>
            <tr><td>4</td><td>总评成绩</td><td>100</td><td>72</td></tr>""")
        assertEquals(listOf(GradePart("平时","94.13","20%"),GradePart("期中","0","20%"),GradePart("期末","88","60%")),result)
    }

    @Test fun horizontalAndMultiplePairs() {
        val horizontal = parts("""<tr><th>平时成绩（30%）</th><th>期末成绩（70%）</th><th>总评</th></tr>
            <tr><td>75</td><td>89</td><td>85</td></tr>""")
        assertEquals(listOf(GradePart("平时","75","30%"),GradePart("期末","89","70%")), horizontal)
        assertEquals(listOf(GradePart("平时","78"),GradePart("期末","缺考")),parts(
            "<tr><td>平时分</td><td>78</td><td>期末</td><td>缺考</td></tr>"))
    }

    @Test fun jsonRejectsOtherTeachingClassesAndTotals() {
        val result = GradeDetails.parse("""{"items":[{"jxb_id":"B","xmblmc":"期末","xmcj":"93"},
        {"jxb_id":"A","xmblmc":"总评","xmcj":"80"},{"jxb_id":"A","xmblmc":"实验","xmcj":"优秀"}]}""","A")
        assertEquals(listOf(GradePart("实验","优秀")),result)
    }

    @Test fun malformedAndLoginPagesNeverProduceScores() {
        assertTrue(parts("<tr><td>学号</td><td>123</td></tr><tr><td>总评</td><td>90</td></tr>").isEmpty())
        assertThrows(SessionExpiredException::class.java) { GradeDetails.parse("<input type='password'>","A") }
        assertThrows(QueryUnavailable::class.java) { GradeDetails.parse("""{"success":false}""","A") }
    }

    @Test fun oldSnapshotsRemainReadable() {
        val old = """{"terms":{"2025-1":[{"course":"数学","credit":"1","score":"90","gpa":"5","term":"1",
        "teacher":"","type":"","detail":"平时 86　期末 92　总评 90"}]},"points":5,"credits":1,"updatedAt":12}"""
        val snapshot = GradeSnapshotCodec.decode(old)
        val row = snapshot.terms.getValue("2025-1").single()
        assertEquals(listOf("平时","期末"),row.parts.map { it.name })
        assertEquals("",row.classId)
        assertEquals(snapshot,GradeSnapshotCodec.decode(GradeSnapshotCodec.encode(snapshot)))
    }
    @Test fun njitComponentTablePreservesWeightsAndSkipsDecoratedTotal() {
        val result = parts("""<tr><th>成绩分项</th><th>成绩分项<br>比例</th><th>成 绩</th></tr>
            <tr><td>【 平时成绩 】</td><td>20%</td><td>86</td></tr>
            <tr><td>【 上机成绩 】</td><td>30%</td><td>88</td></tr>
            <tr><td>【期末成绩】</td><td>50%</td><td>88</td></tr>
            <tr><td>【总评】</td><td></td><td>88</td></tr>""")
        assertEquals(listOf(GradePart("平时","86","20%"),GradePart("上机","88","30%"),
            GradePart("期末","88","50%")),result)
    }
    @Test fun decimalScoreAndTwoParts() {
        val result = parts("""<tr><th>成绩分项</th><th>成绩分项比例</th><th>成绩</th></tr>
            <tr><td>【平时成绩】</td><td>50%</td><td>98.41</td></tr>
            <tr><td>【期末成绩】</td><td>50%</td><td>98</td></tr>
            <tr><td>【总评】</td><td></td><td>98</td></tr>""")
        assertEquals(listOf(GradePart("平时","98.41","50%"),GradePart("期末","98","50%")),result)
    }
}
