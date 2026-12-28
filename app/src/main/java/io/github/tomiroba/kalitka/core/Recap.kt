package io.github.tomiroba.kalitka.core

import java.time.DayOfWeek
import java.time.LocalDate

/** Time of one day, in ms: in the apps with limits and on the phone in total. */
data class DayTotal(val date: LocalDate, val counted: Long, val phone: Long)

/** The past week in a few numbers. [reason] is null when nothing was said twice. */
data class Recap(
    val phone: Long,
    val perDay: Long,
    val best: DayTotal,
    val requests: Int,
    val reason: String?,
    val times: Int,
)

/** The card appears on Sundays, until it is closed. */
fun recapDue(day: LocalDate, closedOn: Long) = day.dayOfWeek == DayOfWeek.SUNDAY && closedOn != day.toEpochDay()

/**
 * [days] end with today, which is not over yet: it counts in the total only.
 * Days without any use were not recorded or not lived with this phone, so they cannot be the best one.
 */
fun recap(days: List<DayTotal>, log: List<LogEntry>): Recap? {
    val finished = days.dropLast(1).filter { it.phone > 0 }
    if (finished.size < 2) return null
    val said = log.map { Gatekeeper.words(it.text) }
    // How often each reason came up, in any wording. Of equals the latest wins.
    val times = said.map { a -> said.count { Gatekeeper.similar(a, it) } }
    val most = times.maxOrNull() ?: 0
    return Recap(
        phone = days.sumOf { it.phone },
        perDay = finished.sumOf { it.phone } / finished.size,
        best = finished.minWith(compareBy({ it.counted }, { it.phone })),
        requests = log.size,
        reason = if (most > 1) log[times.lastIndexOf(most)].text else null,
        times = most,
    )
}
