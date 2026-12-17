package com.njit.timetable.ui.query

internal fun scoreBands(scores: List<String>): List<Int> {
    val counts = MutableList(6) { 0 }
    for (score in scores) {
        val n = score.trim().toDoubleOrNull()
        counts[when {
            n == null || n !in 0.0..100.0 -> 5
            n < 60 -> 0
            n < 70 -> 1
            n < 80 -> 2
            n < 90 -> 3
            else -> 4
        }]++
    }
    return counts
}
