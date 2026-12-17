package com.njit.timetable.domain.engine

data class GpaSummary(val points: Double = 0.0, val credits: Double = 0.0) {
    val average: Double? get() = if (credits > 0) points / credits else null
}

object GpaCalculator {
    fun scoreToPoint(score: String): Double? {
        val s = score.trim()
        s.toDoubleOrNull()?.let { v ->
            if (!v.isFinite() || v !in 0.0..100.0) return null
            return when {
                v >= 90 -> 5.0
                v >= 85 -> 4.5
                v >= 80 -> 4.0
                v >= 75 -> 3.5
                v >= 70 -> 3.0
                v >= 65 -> 2.5
                v >= 60 -> 2.0
                else -> 0.0
            }
        }
        return when {
            listOf("不及格", "不合格", "不通过", "未通过", "缺考", "作弊").any { s.contains(it) } -> 0.0
            s.contains("优") -> 5.0
            s.contains("良") -> 4.0
            s.contains("中") -> 3.0
            s.contains("及格") || s.contains("合格") -> 2.0
            s.contains("通过") -> 2.0
            else -> null
        }
    }

    fun summarize(grades: List<Pair<String, String>>): GpaSummary {
        var credits = 0.0
        var points = 0.0
        for ((score, credit) in grades) {
            val point = scoreToPoint(score) ?: continue
            val weight = credit.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: continue
            credits += weight
            points += point * weight
        }
        return GpaSummary(points, credits)
    }
}
