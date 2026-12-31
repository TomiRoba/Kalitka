package io.github.tomiroba.kalitka.core

import java.time.LocalDate
import java.time.YearMonth

/*
 * One day a month without limits. It has to be planned at least a day ahead,
 * so it cannot be used as a way out in the moment.
 */

private fun month(day: Long) = YearMonth.from(LocalDate.ofEpochDay(day))

fun AppState.isDayOff(day: LocalDate) = day.toEpochDay() in daysOff

/** Whether [day] may become the day off of its month: this month or the next, and none has been taken there yet. */
fun AppState.canPlan(day: LocalDate, today: LocalDate): Boolean =
    day > today && YearMonth.from(day) <= YearMonth.from(today).plusMonths(1) &&
        daysOff.none { month(it) == YearMonth.from(day) && it <= today.toEpochDay() }

/** Plans [day], instead of the one planned for the same month before. */
fun AppState.planDayOff(day: LocalDate, today: LocalDate): AppState {
    if (!canPlan(day, today)) return this
    val kept = daysOff.filter { month(it) != YearMonth.from(day) && it >= today.toEpochDay() - 40 }
    return copy(daysOff = (kept + day.toEpochDay()).sorted())
}

/** Only a day that has not begun can be given up; a used one stays used. */
fun AppState.cancelDayOff(day: Long, today: LocalDate): AppState = if (day > today.toEpochDay()) copy(daysOff = daysOff - day) else this
