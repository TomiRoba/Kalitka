package io.github.tomiroba.kalitka.core

enum class UseType { RESUMED, PAUSED, SCREEN_OFF }

data class UseEvent(val at: Long, val type: UseType, val pkg: String = "", val cls: String = "")

data class Interval(val pkg: String, val from: Long, val to: Long)

/** Turns raw foreground events between [start] and [end] into the stretches each app was in front. */
fun intervals(events: List<UseEvent>, start: Long, end: Long): List<Interval> {
    val out = mutableListOf<Interval>()
    var open: UseEvent? = null
    var seenForeground = false
    fun close(at: Long) {
        open?.let { if (at > it.at) out += Interval(it.pkg, it.at, at) }
        open = null
    }
    for (e in events) when (e.type) {
        UseType.RESUMED -> { close(e.at); open = e; seenForeground = true }
        UseType.PAUSED -> {
            // Already in front when the period began, e.g. a video running over midnight.
            if (!seenForeground && e.at > start) out += Interval(e.pkg, start, e.at)
            seenForeground = true
            if (open?.pkg == e.pkg && open?.cls == e.cls) close(e.at)
        }
        UseType.SCREEN_OFF -> close(e.at)
    }
    close(end)
    return out
}

/** What was used on one day: time in ms and the number of openings, per app. */
data class DayUse(val time: Map<String, Long> = emptyMap(), val opens: Map<String, Int> = emptyMap())

fun List<Interval>.use(from: Long, to: Long) = DayUse(totals(from, to), opens(from, to))

/** Coming back this soon continues the same opening. */
private const val SAME_OPENING = 30_000L

/** Anything shorter is a slip of the finger, or the gate closing at once. */
private const val REAL_OPENING = 3_000L

/** Openings per app inside [from, to). The one still going on at [to] counts from its first moment. */
fun List<Interval>.opens(from: Long, to: Long): Map<String, Int> = buildMap {
    for ((pkg, all) in this@opens.filter { it.to > from && it.from < to }.groupBy { it.pkg }) {
        var count = 0
        var spent = 0L
        var last: Interval? = null
        fun finish() { if (spent >= REAL_OPENING || (last != null && last!!.to >= to)) count++ }
        for (i in all) {
            val before = last
            if (before != null && i.from - before.to >= SAME_OPENING) { finish(); spent = 0 }
            spent += minOf(i.to, to) - maxOf(i.from, from)
            last = i
        }
        finish()
        if (count > 0) put(pkg, count)
    }
}

/** Time per app inside [from, to). */
fun List<Interval>.totals(from: Long, to: Long): Map<String, Long> = buildMap {
    for (i in this@totals) {
        val ms = minOf(i.to, to) - maxOf(i.from, from)
        if (ms > 0) merge(i.pkg, ms, Long::plus)
    }
}
