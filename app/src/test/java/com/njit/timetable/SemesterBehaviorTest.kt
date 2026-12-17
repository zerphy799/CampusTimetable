package com.njit.timetable

import com.njit.timetable.data.local.*
import com.njit.timetable.data.local.entity.*
import com.njit.timetable.data.GradeSnapshot
import com.njit.timetable.data.remote.*
import com.njit.timetable.data.remote.Exam
import com.njit.timetable.domain.engine.*
import com.njit.timetable.domain.model.*
import com.njit.timetable.localui.*
import com.njit.timetable.ui.timetable.ExamEntry
import com.njit.timetable.ui.timetable.scheduleOf
import com.njit.timetable.ui.login.*
import com.njit.timetable.ui.query.periods
import androidx.datastore.preferences.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.io.ByteArrayOutputStream
import java.util.zip.*

class SemesterBehaviorTest {
    private val term=Semester(1,1,2026,2,"2027-01-06",16)
    private val first=CourseEntity(userId=1,name="离散数学",dayOfWeek=5,startPeriod=1,endPeriod=2,
        weeks="1,2,3,4",location="A",source="ZHENG_FANG",importBatch="班一")
    private val monday=LocalDate.parse("2027-01-04")
    private val friday=monday.plusDays(4)

    @Test fun januaryCanBeSecondSemesterAndEndsOnChosenWeek() {
        term.validate()
        assertEquals("2026-2",term.term.key)
        assertEquals(monday,term.monday)
        assertFalse(term.contains(monday))
        assertTrue(term.contains(term.end))
        assertFalse(term.contains(term.end.plusDays(1)))
        assertThrows(IllegalArgumentException::class.java){ term.copy(weeks=0).validate() }
        val query=RoomRequest(monday,friday,1,2,term.term,term.weeks)
        assertEquals("12",query.form(1)["xqm"])
        assertFalse(query.copy(date=monday.plusWeeks(16)).valid)
        assertNotEquals(query.key,query.copy(term=term.term.copy(term=1)).key)
    }

    @Test fun weeksFollowAllSourcesEvenWhenOldLimitWasShorterOrLonger() {
        val rows=listOf(first.copy(weeks="1,4,17"),first.copy(source="OULU_IMPORT",weeks="2,19"),
            first.copy(source="MANUAL",weeks="23"),first.copy(userId=2,weeks="30")).map { it.toDomain() }
        fun length(size:Int)=scheduleOf(term,rows.take(size),emptyList()).lastWeek
        assertNull(length(0))
        assertEquals(17,length(1))
        assertEquals(19,length(2))
        assertEquals(23,length(4))
        assertEquals(19,scheduleOf(term.copy(weeks=30),rows.take(2),emptyList()).displayTerm.weeks)
        assertEquals(1,scheduleOf(term,emptyList(),emptyList()).displayTerm.weeks)
        assertEquals(16,term.weeks)
    }

    @Test fun laterExamExtendsScheduleAndKeepsReminderWithoutOtherTerms() {
        val day=friday.plusWeeks(19)
        fun entry(date:LocalDate)=ExamEntry(1,term.term.key,Exam("fixture","$date 09:00-11:00","","","",""))
        val exams=listOf(entry(day),entry(day.plusWeeks(1)).copy(term="2026-1"),
            entry(day.plusWeeks(2)).copy(owner=2),entry(monday),entry(friday.plusWeeks(30)))
        val data=scheduleOf(term,listOf(first.toDomain()),exams)
        assertEquals(20,data.lastWeek)
        assertEquals(listOf(entry(day)),data.exams)
        assertEquals(day.atTime(8,0),LocalPlanner.alerts(term,exams,day.atTime(7,0),null).upcoming)
        assertEquals(4,scheduleOf(term,data.courses,exams.drop(1)).lastWeek)
    }

    @Test fun splitOddEvenAndDuplicatesAreEquivalent() {
        val changes=ScheduleDiff.compare(listOf(first),listOf(first.copy(weeks="1,3"),first.copy(weeks="2,4"),first.copy(weeks="1")))
        assertTrue(changes.changes.isEmpty())
        assertEquals(4,changes.newCount)
    }

    @Test fun classAndTimeChangesRemainDistinct() {
        val changes=ScheduleDiff.compare(listOf(first),listOf(first.copy(weeks="1",location="B"),
            first.copy(weeks="2",dayOfWeek=3),first.copy(weeks="3",importBatch="班二")))
        assertEquals(setOf(4),changes.removedWeeks)
        assertTrue(changes.reduced)
        // 第三周换班应为原班减少、新班新增，第四周整周取消另计一次减少。
        assertTrue(changes.changes[2].contains("班一") && changes.changes[2].contains("第3周"))
        assertTrue(changes.changes[3].contains("第4周"))
        assertTrue(changes.changes.last().contains("班二"))
        assertEquals(listOf("换教室","调课","减少","减少","新增"),changes.changes.map { it.substringBefore(" ") })
    }

    @Test fun weekendPreviewAndEmptyReplacementRequireReview() {
        val saturday=first.copy(dayOfWeek=6)
        val sunday=saturday.copy(dayOfWeek=7)
        val diff=ScheduleDiff.compare(listOf(saturday),listOf(sunday))
        assertEquals(4,diff.changes.size)
        assertTrue(diff.changes.all { "周六" in it && "周日" in it })
        val empty=SchedulePreview(term,first.source,emptyList(),emptyList(),0,ScheduleDiff.compare(listOf(first),emptyList()))
        assertTrue(empty.risk)
        assertFalse(empty.canConfirm(true))
        val reduced=empty.copy(rows=listOf(sunday.copy(weeks="1")),
            diff=ScheduleDiff.compare(listOf(saturday),listOf(sunday.copy(weeks="1"))))
        assertFalse(reduced.canConfirm(false))
        assertTrue(reduced.canConfirm(true))
        val healthy=empty.copy(rows=listOf(sunday),diff=diff)
        assertTrue(healthy.canConfirm(false))
        assertFalse(healthy.copy(issues=listOf(ZhengFangParser.ParseIssue(3,"test","format"))).canConfirm(false))
    }

    @Test fun alertsExcludeOtherUsersTermsUnknownTimesAndCancelledExams() {
        val exam=ExamEntry(1,"2026-2",Exam("测试","2027-01-08 09:00-11:00","","","",""))
        val early=friday.atTime(7,50)
        val entry=listOf(exam.copy(owner=2),exam.copy(term="2026-1"),exam.copy(exam=exam.exam.copy(time="2027-01-08")))
        assertEquals(AlertPlan(null,null),LocalPlanner.alerts(term,entry,early,null))
        val plans=entry+exam+exam
        assertEquals(friday.atTime(8,0),LocalPlanner.alerts(term,plans,early,null).upcoming)
        val due=LocalPlanner.alerts(term,plans,early.plusMinutes(15),null).due
        assertEquals(friday.atTime(9,0),due)
        assertNull(LocalPlanner.alerts(term,plans,early.plusMinutes(15),due).due)
        assertNull(LocalPlanner.alerts(term,plans,early.plusHours(2),null).due)
    }

    @Test fun authenticationIsIndependentFromEmptyOrMissingSchedules() {
        val raw="""{"xsxx":{"xh":"sample"}}"""
        assertNull(LoginPayload.read(raw,false).parsed)
        assertNull(LoginPayload.read(raw,true).parsed)
        assertEquals(0,LoginPayload.read("""{"xsxx":{"xh":"sample"},"kbList":[]}""",true).parsed!!.courses.size)
        assertThrows(IllegalArgumentException::class.java) { LoginPayload.read("""{"xsxx":{}}""",false) }
    }

    @Test fun loginRejectsLateAndDuplicateSubmissions() {
        val flow=LoginFlow()
        assertFalse(flow.move(LoginStep.SAVE))
        for(step in listOf(LoginStep.WEB,LoginStep.FETCH,LoginStep.CHECK,LoginStep.PREVIEW,LoginStep.SAVE))
            assertTrue(flow.move(step))
        assertFalse(flow.move(LoginStep.SAVE))
        assertTrue(flow.move(LoginStep.CANCELLED))
        assertFalse(flow.move(LoginStep.CHECK))
        assertFalse(flow.move(LoginStep.DONE))
    }

    @Test fun splitGradeStorageMigratesAndIsolatesCorruptTerm() {
        val p=mutablePreferencesOf()
        val row=JwglxtApi.GradeRow("test","2","通过","","","","","")
        val data=GradeSnapshot(mapOf("2025-1" to listOf(row),"2025-2" to listOf(row.copy(score="90",credit="1"))),GpaSummary(9.0,3.0),100)
        p[stringPreferencesKey("user_1")]=GradeSnapshotCodec.encode(data)
        assertEquals(data,GradePartitions.read(p,1))
        GradePartitions.write(p,1,data)
        GradePartitions.write(p,11,data)
        assertEquals(data,GradePartitions.read(p,1))
        assertEquals(2,periods(data).size)
        assertEquals(2.0,periods(data).first().summary.average!!,0.0)
        p[stringPreferencesKey("grade_1_2025-2")]="{"
        assertEquals(2.0,GradePartitions.read(p,1).summary.average!!,0.0)
        GradePartitions.write(p,1,GradeSnapshot())
        assertEquals(GradeSnapshot(),GradePartitions.read(p,1))
        assertEquals(data,GradePartitions.read(p,11))
    }

    @Test fun gpaDistributionKeepsDecimalBoundariesTextAndUnknownSeparate() {
        val scores=listOf("0","59.99","60","69.99","70","79.99","80","89.99","90","100","通过","不及格","缓考","101","NaN")
        val rows=scores.map { JwglxtApi.GradeRow("test","2",it,"","","","","") }
        val a=GradeAnalysis(GradeSnapshot(mapOf("2026-1" to rows)), "2026-1")
        assertEquals(listOf(2,2,2,2,2,2,3),ScoreBand.entries.map(a::count))
        assertEquals(12,a.counted)
        assertEquals(10,a.numeric)
        assertEquals(80.0,a.passRate!!,0.001)
        assertEquals(74.995,a.median!!,0.001)
        assertEquals(0.0,a.minimum!!,0.0)
        assertEquals(100.0,a.maximum!!,0.0)
        assertEquals(2.0,a.rows[10].point!!,0.0)
    }

    @Test fun gpaFiltersByTermAndKeepsCreditWeightIndependentOfNumericMean() {
        fun row(score:String,credit:String)=JwglxtApi.GradeRow("test",credit,score,"","","","","")
        val snap=GradeSnapshot(mapOf("2026-1" to listOf(row("90","1"),row("60","3"),row("30","0")),
            "2026-2" to listOf(row("良好","2"),row("暂缓","2"))),GpaSummary(19.0,6.0))
        val all=GradeAnalysis(snap)
        assertEquals(snap.summary,all.summary)
        assertEquals(5,all.rows.size)
        val a=GradeAnalysis(snap,"2026-1")
        assertEquals(2.75,a.summary.average!!,0.01)
        assertEquals(60.0,a.mean!!,0.01)
        assertEquals(60.0,a.median!!,0.01)
        assertEquals(2,a.counted)
        val b=GradeAnalysis(snap,"2026-2")
        assertNull(b.passRate)
        assertNull(b.median)
        assertEquals(1,b.counted)
        assertEquals(4.0,b.summary.average!!,0.01)
        assertNull(GradeAnalysis(GradeSnapshot()).mean)
    }

    @Test fun rejectOversizedOrDamagedWorkbooks() {
        val data=ByteArrayOutputStream()
        ZipOutputStream(data).use { zip ->
            zip.putNextEntry(ZipEntry("xl/workbook.xml"))
            repeat(98) { zip.write(ByteArray(65536)) }
            zip.closeEntry()
        }
        assertThrows(IllegalArgumentException::class.java) {
            com.njit.timetable.data.parser.XlsxReader.read(data.toByteArray().inputStream())
        }
        assertTrue(com.njit.timetable.data.parser.XlsxReader.read("broken".byteInputStream()).isEmpty())
        assertTrue(com.njit.timetable.data.parser.XlsxReader.read("".byteInputStream()).isEmpty())
    }
}
