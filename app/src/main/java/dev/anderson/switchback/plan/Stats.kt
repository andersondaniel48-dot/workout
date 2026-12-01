package dev.anderson.switchback.plan

import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.MoveLog
import dev.anderson.switchback.data.Rating
import dev.anderson.switchback.data.SlotRecord
import dev.anderson.switchback.data.Status
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** A scheduled session whose time has come, with what happened to it. */
data class PastSlot(val date: LocalDate, val slot: Int, val time: LocalTime, val record: SlotRecord?) {
    val showedUp: Boolean get() = record?.status == Status.DONE || record?.status == Status.MINI
    val paused: Boolean get() = record?.status == Status.FROZEN
}

data class WeekStat(val start: LocalDate, val planned: Int, val done: Int, val minis: Int)

enum class DayMark { REST, FUTURE, MISSED, PARTIAL, FULL }

data class DayStat(val date: LocalDate, val planned: Int, val showedUp: Int, val mark: DayMark)

data class TimeStat(val time: LocalTime, val planned: Int, val showedUp: Int) {
    val rate: Float get() = if (planned == 0) 0f else showedUp.toFloat() / planned
}

data class Trend(
    val family: Family,
    val first: MoveLog,
    val last: MoveLog,
    /** Position on the whole ladder over time, 0..1. */
    val points: List<Float>,
)

data class Best(val familyId: String, val variant: Variant, val dose: Int, val date: String)

data class Totals(
    val sessions: Int,
    val minis: Int,
    val minutes: Int,
    val reps: Int,
    val holdSeconds: Int,
)

/** Heart rate across sessions that have a reading. [points] are session averages, oldest first. */
data class HeartStat(val points: List<Int>, val typical: Int, val peak: Int, val peakDate: String, val sessions: Int)

object Stats {
    /** Full sessions with a heart-rate reading, most recent [limit]. 60-second versions are too short to compare. */
    fun heart(state: AppState, limit: Int = 24): HeartStat? {
        val rs = state.log.filter { it.status == Status.DONE && it.hrAvg > 0 }.sortedBy { it.at }
        if (rs.isEmpty()) return null
        val recent = rs.takeLast(limit)
        val sorted = recent.map { it.hrAvg }.sorted()
        val median = if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
        val top = rs.maxBy { it.hrMax }
        return HeartStat(recent.map { it.hrAvg }, median, top.hrMax, top.date, rs.size)
    }

    /** Every scheduled session from the start of the program up to now, oldest first. */
    fun past(state: AppState, now: LocalDateTime = LocalDateTime.now()): List<PastSlot> {
        val s = state.settings
        val today = now.toLocalDate()
        val out = mutableListOf<PastSlot>()
        var d = Planner.origin(s)
        while (!d.isAfter(today)) {
            Planner.slotsFor(d, s).forEachIndexed { i, t ->
                val rec = state.record(d.toString(), i)
                val due = d.isBefore(today) || !t.isAfter(now.toLocalTime())
                if (due || rec != null) out += PastSlot(d, i, t, rec)
            }
            d = d.plusDays(1)
        }
        return out
    }

    /** Share of sessions you showed up for (full or 60-second), paused days left out. */
    fun showUpRate(past: List<PastSlot>, since: LocalDate): Float? {
        val window = past.filter { !it.date.isBefore(since) && !it.paused }
        if (window.isEmpty()) return null
        return window.count { it.showedUp }.toFloat() / window.size
    }

    fun longestChain(past: List<PastSlot>, today: LocalDate): Int {
        var best = 0
        var run = 0
        past.forEach { p ->
            when {
                p.showedUp -> { run++; best = maxOf(best, run) }
                p.paused -> Unit
                p.record == null && p.date == today -> Unit
                else -> run = 0
            }
        }
        return best
    }

    fun weeks(state: AppState, past: List<PastSlot>, today: LocalDate, count: Int = 8): List<WeekStat> {
        val thisMonday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val start = Planner.origin(state.settings)
        return (count - 1 downTo 0).map { back ->
            val monday = thisMonday.minusWeeks(back.toLong())
            var planned = 0
            for (i in 0..6) {
                val d = monday.plusDays(i.toLong())
                if (!d.isBefore(start)) planned += Planner.slotsFor(d, state.settings).size
            }
            val inWeek = past.filter { !it.date.isBefore(monday) && it.date.isBefore(monday.plusWeeks(1)) }
            val paused = inWeek.count { it.paused }
            WeekStat(
                start = monday,
                planned = planned - paused,
                done = inWeek.count { it.record?.status == Status.DONE },
                minis = inWeek.count { it.record?.status == Status.MINI },
            )
        }.filter { !it.start.plusDays(6).isBefore(start) }
    }

    /** One cell per day from the Monday of the first week through this Sunday. */
    fun days(state: AppState, past: List<PastSlot>, today: LocalDate): List<DayStat> {
        val s = state.settings
        val start = Planner.origin(s)
        val first = start.minusDays((start.dayOfWeek.value - 1).toLong())
        val last = today.plusDays((7 - today.dayOfWeek.value).toLong())
        val byDate = past.groupBy { it.date }
        val out = mutableListOf<DayStat>()
        var d = first
        while (!d.isAfter(last)) {
            val planned = if (d.isBefore(start)) 0 else Planner.slotsFor(d, s).size
            val slots = byDate[d].orEmpty()
            val showed = slots.count { it.showedUp }
            val paused = slots.count { it.paused }
            val mark = when {
                planned == 0 || paused == planned -> DayMark.REST
                d.isAfter(today) -> DayMark.FUTURE
                showed == 0 && d == today -> DayMark.FUTURE
                showed == 0 -> DayMark.MISSED
                showed >= planned - paused -> DayMark.FULL
                else -> DayMark.PARTIAL
            }
            out += DayStat(d, planned, showed, mark)
            d = d.plusDays(1)
        }
        return out
    }

    fun byTime(state: AppState, past: List<PastSlot>): List<TimeStat> {
        val times = Planner.times(state.settings)
        return times.map { t ->
            val at = past.filter { it.time == t && !it.paused }
            TimeStat(t, at.size, at.count { it.showedUp })
        }.filter { it.planned > 0 }
    }

    fun ratings(state: AppState): Map<Rating, Int> {
        val counts = Rating.entries.associateWith { 0 }.toMutableMap()
        state.log.filter { it.status == Status.DONE }.forEach { r ->
            val families = if (r.moves.isNotEmpty()) r.moves.map { it.f } else r.ratings.keys.toList()
            families.forEach { f ->
                val rating = r.ratings[f] ?: Rating.SOLID
                counts[rating] = counts.getValue(rating) + 1
            }
        }
        return counts
    }

    private fun ladderPosition(fam: Family, m: MoveLog): Float {
        val total = fam.ladder.sumOf { it.steps + 1 }.coerceAtLeast(1)
        val level = m.l.coerceIn(0, fam.ladder.lastIndex)
        val before = fam.ladder.take(level).sumOf { it.steps + 1 }
        return (before + m.s.coerceIn(0, fam.ladder[level].steps)).toFloat() / (total - 1).coerceAtLeast(1)
    }

    fun trends(state: AppState): List<Trend> {
        val logs = state.log.filter { it.status == Status.DONE && it.moves.isNotEmpty() }.sortedBy { it.at }
        return Catalog.all.mapNotNull { fam ->
            val moves = logs.flatMap { r -> r.moves.filter { it.f == fam.id && !it.travel } }
            if (moves.isEmpty()) return@mapNotNull null
            Trend(fam, moves.first(), moves.last(), moves.map { ladderPosition(fam, it) })
        }
    }

    fun bests(state: AppState): List<Best> {
        val out = mutableMapOf<String, Best>()
        state.log.filter { it.status == Status.DONE }.forEach { r ->
            r.moves.filter { !it.travel }.forEach { m ->
                val fam = runCatching { Catalog[m.f] }.getOrNull() ?: return@forEach
                val v = fam.ladder.getOrNull(m.l) ?: return@forEach
                val key = "${m.f}:${m.l}"
                val cur = out[key]
                if (cur == null || m.d > cur.dose) out[key] = Best(m.f, v, m.d, r.date)
            }
        }
        // Hardest variation first within each exercise, in catalog order.
        val order = Catalog.all.map { it.id }
        return out.values.sortedWith(compareBy<Best>({ order.indexOf(it.familyId) }, { -Catalog[it.familyId].ladder.indexOf(it.variant) }))
            .distinctBy { it.familyId }
    }

    fun totals(state: AppState): Totals {
        var reps = 0
        var hold = 0
        var seconds = 0
        state.log.forEach { r ->
            if (r.status != Status.DONE && r.status != Status.MINI) return@forEach
            seconds += r.seconds
            val rounds = r.rounds.coerceAtLeast(1)
            r.moves.forEach { m ->
                val amount = m.d * m.sides * rounds
                if (m.hold) hold += amount else reps += amount
            }
        }
        return Totals(
            sessions = state.log.count { it.status == Status.DONE },
            minis = state.log.count { it.status == Status.MINI },
            minutes = (seconds + 30) / 60,
            reps = reps,
            holdSeconds = hold,
        )
    }

    fun isRestDay(state: AppState, d: LocalDate) =
        d.dayOfWeek == DayOfWeek.SUNDAY || Planner.slotsFor(d, state.settings).isEmpty()
}
