package com.njit.timetable.domain.engine

import com.njit.timetable.data.GradeSnapshot
import com.njit.timetable.data.remote.JwglxtApi.GradeRow

internal enum class ScoreBand(val label:String) {
    HIGH("90 分及以上"), GOOD("80 至不足 90"), MID("70 至不足 80"),
    PASS("60 至不足 70"), LOW("低于 60 分"), TEXT("文字成绩"), OTHER("未识别")
}

internal data class GradeItem(val term:String, val row:GradeRow) {
    val point=GpaCalculator.scoreToPoint(row.score)
    val credit=row.credit.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it>0 }
    val counted=credit!=null && point!=null
    val number=row.score.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..100.0 }
    val band=when {
        number==null -> if(point==null) ScoreBand.OTHER else ScoreBand.TEXT
        number>=90 -> ScoreBand.HIGH
        number>=80 -> ScoreBand.GOOD
        number>=70 -> ScoreBand.MID
        number>=60 -> ScoreBand.PASS
        else -> ScoreBand.LOW
    }
}

internal class GradeAnalysis(snapshot:GradeSnapshot, selected:String?=null) {
    val rows=snapshot.terms.toSortedMap().flatMap { (key,grades) ->
        if(selected==null || key==selected) grades.map { GradeItem(key,it) } else emptyList()
    }
    val byBand=rows.groupBy { it.band }
    val counted=rows.count { it.counted }
    val summary=if(selected==null) snapshot.summary
        else GpaCalculator.summarize(rows.map { it.row.score to it.row.credit })
    private val scores=rows.mapNotNull { it.number }.sorted()
    val numeric=scores.size
    val maximum=scores.lastOrNull()
    val minimum=scores.firstOrNull()
    val mean=if(numeric>0) scores.average() else null
    val median=if(numeric>0) (scores[(numeric-1)/2]+scores[numeric/2])/2 else null
    val passed=scores.count { it>=60 }
    val passRate=if(numeric>0) 100.0*passed/numeric else null
    fun count(band:ScoreBand)=byBand[band].orEmpty().size
}
