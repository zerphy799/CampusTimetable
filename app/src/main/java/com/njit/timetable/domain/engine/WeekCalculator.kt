package com.njit.timetable.domain.engine

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Week & date calc: semesterStart (Monday) is week 1 */
object WeekCalculator {

    private val monthDay = DateTimeFormatter.ofPattern("MM/dd")

    /** 1-based week number of date; returns 1 if before semester start */
    fun weekOfDate(semesterStart: LocalDate, date: LocalDate): Int {
        val diff = date.toEpochDay() - semesterStart.toEpochDay()
        return ((diff / 7).toInt() + 1).coerceAtLeast(1)
    }

    /** Monday date of the given 1-based week */
    fun mondayOfWeek(semesterStart: LocalDate, week: Int): LocalDate {
        return semesterStart.plusWeeks((week - 1).toLong())
    }

    /** Monday..Sunday dates of the given week */
    fun weekDays(semesterStart: LocalDate, week: Int): List<LocalDate> {
        val monday = mondayOfWeek(semesterStart, week)
        return (0..6).map { monday.plusDays(it.toLong()) }
    }

    fun mmdd(date: LocalDate): String = date.format(monthDay)

    /** Monday of the week containing date */
    fun startOfWeek(date: LocalDate): LocalDate = date.with(DayOfWeek.MONDAY)
}
