package io.github.tomiroba.kalitka.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

enum class Reason { LIMIT, SCHEDULE, SESSION, OPENS }

sealed interface Verdict {
    data class Block(val reason: Reason) : Verdict

    /** [recheckIn] is how long this stays true, in ms; null when no rule concerns the app. */
    data class Allow(val recheckIn: Long?) : Verdict
}

data class Phase(val focus: Boolean, val round: Int, val endsAt: Long)

private const val MIN = 60_000L

/** Current phase of the session, or null once it is over. There is no break after the last round. */
fun Session.phase(now: Long): Phase? {
    var t = startedAt
    for (round in 1..setup.rounds) {
        t += setup.focusMin * MIN
        if (now < t) return Phase(true, round, t)
        if (round < setup.rounds && setup.breakMin > 0) {
            t += setup.breakMin * MIN
            if (now < t) return Phase(false, round, t)
        }
    }
    return null
}

/** When the whole session is over, breaks included. */
val Session.endsAt get() = startedAt + (setup.focusMin * setup.rounds + setup.breakMin * (setup.rounds - 1)) * MIN

const val QUICK_MIN = 25

/** A session for one tap: the apps picked for sessions or, failing that, those with limits. Null if one is running or there is nothing to close. */
fun quickSession(state: AppState, now: Long): Session? {
    if (state.session?.phase(now) != null) return null
    val apps = state.setup.apps.ifEmpty { state.rules.filter { it.enabled }.flatMap { it.apps }.toSet() }
    return if (apps.isEmpty()) null else Session(now, SessionSetup(apps, focusMin = QUICK_MIN))
}

/** The moment the window covering [at] closes, or null if [at] is outside of it. */
fun Rule.windowEnd(at: ZonedDateTime): ZonedDateTime? {
    val midnight = at.toLocalDate().atStartOfDay(at.zone)
    val minute = at.hour * 60 + at.minute
    val today = at.dayOfWeek.value
    val yesterday = at.minusDays(1).dayOfWeek.value
    val overnight = from >= to
    return when {
        !overnight -> if (today in days && minute in from until to) midnight.plusMinutes(to.toLong()) else null
        today in days && minute >= from -> midnight.plusDays(1).plusMinutes(to.toLong())
        yesterday in days && minute < to -> midnight.plusMinutes(to.toLong())
        else -> null
    }
}

/** How a daily limit was used: [used] is in ms or, for [RuleKind.OPENS], a number of openings. */
data class LimitUse(val rule: Rule, val used: Long) {
    private val unit get() = if (rule.kind == RuleKind.OPENS) 1 else MIN
    private val whole get() = if (rule.kind == RuleKind.OPENS) rule.opens.toLong() else rule.minutes * MIN

    /** From 0 to 1. */
    val spent get() = (used / whole.toFloat()).coerceIn(0f, 1f)

    /** Minutes or openings. Minutes are rounded up: 0 appears only when the gate is really closed. */
    val left get() = (((whole - used).coerceAtLeast(0) + unit - 1) / unit).toInt()

    /** Full minutes or openings beyond the limit, spent on passes. */
    val over get() = ((used - whole).coerceAtLeast(0) / unit).toInt()
}

/** The daily limits that hold on [weekday] and what was used from them. */
fun limits(rules: List<Rule>, use: DayUse, weekday: Int): List<LimitUse> =
    rules.filter { it.enabled && it.kind != RuleKind.SCHEDULE && weekday in it.days }.map { r ->
        LimitUse(r, if (r.kind == RuleKind.OPENS) r.apps.sumOf { use.opens[it] ?: 0 }.toLong() else r.apps.sumOf { use.time[it] ?: 0L })
    }

/** [spent] goes from 0 to 1. [left] is in minutes or, with [opens], in openings; null when there is no limit today. */
data class Budget(val spent: Float, val left: Int?, val opens: Boolean = false)

/** The state of the most used-up limit of [day]. */
fun budget(state: AppState, use: DayUse, day: LocalDate): Budget =
    limits(state.rulesOn(day.toEpochDay()), use, day.dayOfWeek.value).maxByOrNull { it.spent }
        ?.let { Budget(it.spent, it.left, it.rule.kind == RuleKind.OPENS) } ?: Budget(0f, null)

/** The rules as they stood at the end of [day], so that changing a limit does not rewrite the week. None hold on a day off. */
fun AppState.rulesOn(day: Long): List<Rule> = if (day in daysOff) emptyList() else pastRules.filter { it.until >= day }.minByOrNull { it.until }?.rules ?: rules

/** Keeps the rules of the days before [today] when [next] changes them. A week is all the main screen shows. */
fun rememberRules(before: AppState, next: AppState, today: Long): AppState {
    if (next.rules == before.rules || before.pastRules.any { it.until == today - 1 }) return next
    return next.copy(pastRules = before.pastRules.filter { it.until >= today - 7 } + PastRules(today - 1, before.rules))
}

/** [usedToday] returns the time spent today across the given apps, in ms, and [openedToday] how often they were opened, now included. */
fun evaluate(
    state: AppState,
    pkg: String,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    openedToday: (Set<String>) -> Int = { 0 },
    usedToday: (Set<String>) -> Long,
): Verdict {
    state.passes.filter { it.pkg == pkg && it.until > now }.maxOfOrNull { it.until }
        ?.let { return Verdict.Allow(it - now) }

    val at = Instant.ofEpochMilli(now).atZone(zone)
    var recheck: Long? = null
    fun soonest(ms: Long) { recheck = minOf(recheck ?: ms, ms) }

    state.session?.takeIf { pkg in it.setup.apps }?.phase(now)?.let {
        if (it.focus) return Verdict.Block(Reason.SESSION)
        soonest(it.endsAt - now)
    }

    val rules = state.rules.filter { it.enabled && pkg in it.apps }
    // A session is a decision of its own and holds on a day off too.
    if (rules.isNotEmpty() && state.isDayOff(at.toLocalDate())) { soonest(MIN); return Verdict.Allow(recheck) }
    for (rule in rules.filter { it.kind == RuleKind.SCHEDULE }) {
        if (rule.windowEnd(at) != null) return Verdict.Block(Reason.SCHEDULE)
        soonest(MIN)
    }
    for (rule in rules.filter { it.kind == RuleKind.LIMIT }) {
        if (at.dayOfWeek.value !in rule.days) { soonest(MIN); continue }
        val left = rule.minutes * MIN - usedToday(rule.apps)
        if (left <= 0) return Verdict.Block(Reason.LIMIT)
        soonest(left)
    }
    for (rule in rules.filter { it.kind == RuleKind.OPENS }) {
        if (at.dayOfWeek.value in rule.days && openedToday(rule.apps) > rule.opens) return Verdict.Block(Reason.OPENS)
        soonest(MIN)
    }
    return Verdict.Allow(recheck)
}
