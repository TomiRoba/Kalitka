package io.github.tomiroba.kalitka

import io.github.tomiroba.kalitka.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class RulesTest {
    // 2026-12-25 is a Friday (5).
    private fun ms(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun check(state: AppState, now: Long, usedMin: Int = 0) =
        evaluate(state, "a", now, ZoneOffset.UTC) { usedMin * 60_000L }

    private val limit = Rule("1", apps = setOf("a", "b"), minutes = 30)
    private val friday = LocalDate.of(2026, 12, 25)
    private val night = Rule("2", apps = setOf("a"), kind = RuleKind.SCHEDULE, days = setOf(5))

    @Test fun limits() {
        val s = AppState(rules = listOf(limit))
        assertEquals(Verdict.Allow(10 * 60_000L), check(s, ms(25, 12), 20))
        assertEquals(Verdict.Block(Reason.LIMIT), check(s, ms(25, 12), 30))
        assertEquals(Verdict.Allow(null), check(AppState(rules = listOf(limit.copy(enabled = false))), ms(25, 12), 30))
        assertTrue(check(AppState(rules = listOf(limit.copy(days = setOf(1)))), ms(25, 12), 30) is Verdict.Allow)
    }

    @Test fun `overnight window belongs to the day it starts`() {
        val s = AppState(rules = listOf(night))
        assertTrue(check(s, ms(25, 6)) is Verdict.Allow)
        assertEquals(Verdict.Block(Reason.SCHEDULE), check(s, ms(25, 23)))
        assertEquals(Verdict.Block(Reason.SCHEDULE), check(s, ms(26, 6, 59)))
        assertTrue(check(s, ms(26, 7)) is Verdict.Allow)
        assertTrue(check(s, ms(26, 23)) is Verdict.Allow)
    }

    @Test fun `pass opens and expires`() {
        val now = ms(25, 12)
        val s = AppState(rules = listOf(limit), passes = listOf(Pass("a", now + 60_000)))
        assertEquals(Verdict.Allow(60_000), check(s, now, 99))
        assertEquals(Verdict.Block(Reason.LIMIT), check(s, now + 60_000, 99))
    }

    @Test fun `pomodoro opens on breaks`() {
        val t = ms(25, 12)
        val s = AppState(session = Session(t, SessionSetup(setOf("a"), 25, 5, 2)))
        assertEquals(Verdict.Block(Reason.SESSION), check(s, t))
        assertEquals(Verdict.Allow(5 * 60_000L), check(s, t + 25 * 60_000L))
        assertEquals(Verdict.Block(Reason.SESSION), check(s, t + 30 * 60_000L))
        assertEquals(Verdict.Allow(null), check(s, t + 55 * 60_000L))
    }

    @Test fun `budget follows the tightest limit`() {
        val s = AppState(rules = listOf(limit, limit.copy(id = "3", apps = setOf("c"), minutes = 100), night))
        assertEquals(Budget(0f, null), budget(AppState(rules = listOf(night)), DayUse(), friday))
        assertEquals(Budget(0.5f, 15), budget(s, DayUse(mapOf("a" to 10 * 60_000L, "b" to 5 * 60_000L, "c" to 20 * 60_000L)), friday))
        assertEquals(1, budget(s, DayUse(mapOf("a" to 30 * 60_000L - 1)), friday).left)
        assertEquals(Budget(1f, 0), budget(s, DayUse(mapOf("a" to 99 * 60_000L)), friday))
    }

    @Test fun `a limit says what is left and what went over`() {
        fun use(ms: Long) = limits(listOf(limit, night), DayUse(mapOf("a" to ms, "c" to 1)), 5).single()
        assertEquals(listOf(20, 0), use(10 * 60_000L).run { listOf(left, over) })
        assertEquals(listOf(0, 0), use(30 * 60_000L).run { listOf(left, over) })
        assertEquals(listOf(0, 12), use(42 * 60_000L).run { listOf(left, over) })
        assertTrue(limits(listOf(limit.copy(days = setOf(1)), limit.copy(enabled = false)), DayUse(), 5).isEmpty())
    }

    @Test fun `past days keep their rules`() {
        fun AppState.change(day: Long, minutes: Int) = rememberRules(this, copy(rules = listOf(limit.copy(minutes = minutes))), day)
        fun AppState.minutesOn(day: Long) = rulesOn(day).firstOrNull()?.minutes
        // Two changes on day 100, one on day 103.
        val s = AppState().change(100, 30).change(100, 45).change(103, 60)
        assertEquals(listOf(null, 45, 45, 60, 60), listOf(99L, 100, 102, 103, 104).map { s.minutesOn(it) })
        assertEquals(s, rememberRules(s, s, 110))
        assertEquals(listOf(119L), s.change(120, 5).pastRules.map { it.until })
    }

    @Test fun `the week in a few numbers`() {
        val sunday = LocalDate.of(2026, 12, 27)
        // Monday has no data, today is nearly untouched: neither may win.
        val days = listOf(0 to 0, 50 to 90, 20 to 200, 20 to 100, 30 to 60, 40 to 70, 0 to 5)
            .mapIndexed { i, (c, p) -> DayTotal(sunday.minusDays(6L - i), c * 60_000L, p * 60_000L) }
        fun said(vararg texts: String) = texts.map { LogEntry(0, "a", it, 5, 5) }
        val r = recap(days, said("Ответить маме", "посмотреть адрес кафе", "маме ответить на сообщение", "оплатить счёт"))!!
        assertEquals(LocalDate.of(2026, 12, 24), r.best.date)
        assertEquals(listOf(525L, 104L), listOf(r.phone, r.perDay).map { it / 60_000 })
        assertEquals("маме ответить на сообщение" to 2, r.reason to r.times)
        assertNull(recap(days, said("оплатить счёт", "посмотреть адрес"))!!.reason)
        assertEquals(0, recap(days, emptyList())!!.requests)
        assertNull(recap(days.takeLast(2), emptyList()))
        assertTrue(recapDue(sunday, 0) && !recapDue(sunday, sunday.toEpochDay()) && !recapDue(sunday.plusDays(1), 0))
    }

    @Test fun `quick session`() {
        val s = AppState(rules = listOf(limit))
        assertEquals(setOf("a", "b"), quickSession(s, 0)!!.setup.apps)
        assertEquals(setOf("x"), quickSession(s.copy(setup = SessionSetup(setOf("x"), 90, 5, 4)), 0)!!.setup.apps)
        assertEquals(25 * 60_000L, quickSession(s, 0)!!.endsAt)
        assertNull(quickSession(AppState(), 0))
        val running = s.copy(session = quickSession(s, 0))
        assertNull(quickSession(running, 24 * 60_000L))
        assertNotNull(quickSession(running, 25 * 60_000L))
        assertEquals(115 * 60_000L, Session(0, SessionSetup(setOf("x"), 25, 5, 4)).endsAt)
    }

    @Test fun openings() {
        val s = AppState(rules = listOf(limit.copy(kind = RuleKind.OPENS, opens = 5)))
        fun at(opened: Int) = evaluate(s, "a", ms(25, 12), ZoneOffset.UTC, { opened }) { 999 * 60_000L }
        assertTrue(at(5) is Verdict.Allow)
        assertEquals(Verdict.Block(Reason.OPENS), at(6))
        assertEquals(Budget(0.6f, 2, true), budget(s, DayUse(opens = mapOf("a" to 2, "b" to 1)), friday))
    }

    @Test fun `what counts as an opening`() {
        fun i(from: Int, to: Int) = Interval("a", from * 1000L, to * 1000L)
        fun count(vararg all: Interval) = all.toList().opens(0, 1_000_000)["a"] ?: 0
        assertEquals(2, count(i(0, 60), i(100, 160)))
        assertEquals("back within half a minute", 1, count(i(0, 60), i(80, 160)))
        assertEquals("the gate closed at once", 1, count(i(0, 60), i(100, 101)))
        assertEquals("open right now", 2, count(i(0, 60), i(999, 1000)))
    }

    @Test fun `one planned day off a month`() {
        val today = LocalDate.of(2026, 12, 20)
        val s = AppState(rules = listOf(limit, night))
        assertEquals("not today", s, s.planDayOff(today, today))
        assertEquals("not that far", s, s.planDayOff(LocalDate.of(2027, 2, 1), today))
        val planned = s.planDayOff(LocalDate.of(2026, 12, 24), today).planDayOff(friday, today).planDayOff(LocalDate.of(2027, 1, 5), today)
        assertEquals(listOf(friday, LocalDate.of(2027, 1, 5)).map { it.toEpochDay() }, planned.daysOff)
        // Friday comes: everything is open, and December has no other day to give.
        assertTrue(check(planned, ms(25, 23), 99) is Verdict.Allow)
        assertEquals(Verdict.Block(Reason.LIMIT), check(planned, ms(26, 12), 99))
        assertEquals(Budget(0f, null), budget(planned, DayUse(mapOf("a" to 99 * 60_000L)), friday))
        assertEquals(planned, planned.planDayOff(LocalDate.of(2026, 12, 30), friday))
        assertEquals(planned, planned.cancelDayOff(friday.toEpochDay(), friday))
        assertEquals(1, planned.cancelDayOff(LocalDate.of(2027, 1, 5).toEpochDay(), friday).daysOff.size)
        // A session still holds.
        val busy = planned.copy(session = Session(ms(25, 12), SessionSetup(setOf("a"))))
        assertEquals(Verdict.Block(Reason.SESSION), check(busy, ms(25, 12, 10)))
    }

    @Test fun usage() {
        val ev = listOf(
            UseEvent(100, UseType.PAUSED, "a", "1"),
            UseEvent(200, UseType.RESUMED, "b", "1"),
            UseEvent(250, UseType.PAUSED, "b", "1"),
            UseEvent(251, UseType.RESUMED, "b", "2"),
            UseEvent(300, UseType.SCREEN_OFF),
            UseEvent(400, UseType.RESUMED, "a", "1"),
        )
        val list = intervals(ev, 0, 500)
        assertEquals(mapOf("a" to 200L, "b" to 99L), list.totals(0, 500))
        assertEquals(mapOf("a" to 50L), list.totals(450, 500))
    }
}
