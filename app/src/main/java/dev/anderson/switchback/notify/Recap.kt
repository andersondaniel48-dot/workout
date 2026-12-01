package dev.anderson.switchback.notify

import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.Status
import dev.anderson.switchback.plan.Catalog
import dev.anderson.switchback.plan.Planner
import dev.anderson.switchback.plan.Stats
import java.time.LocalDate
import kotlin.math.roundToInt

/** The Saturday summary: how the week went, what moved up, and what changes next week. */
object Recap {
    data class Summary(val title: String, val lines: List<String>, val showedUp: Int, val counted: Int)

    fun build(state: AppState, saturday: LocalDate): Summary {
        val s = state.settings
        val monday = saturday.minusDays((saturday.dayOfWeek.value - 1).toLong())
        val now = saturday.plusDays(1).atStartOfDay().minusSeconds(1)
        val week = Stats.past(state, now).filter { !it.date.isBefore(monday) && !it.date.isAfter(saturday) && !it.paused }
        val showed = week.count { it.showedUp }
        val counted = week.size
        val lines = mutableListOf<String>()

        val title = when {
            counted == 0 -> "Week recap"
            showed == counted -> "Week recap: all $counted sessions"
            else -> "Week recap: $showed of $counted sessions"
        }

        val chain = Planner.chain(state, saturday)
        lines += when {
            counted == 0 -> "No sessions were scheduled this week."
            showed == counted -> "Every session done. Chain of $chain."
            showed.toFloat() / counted >= 0.75f -> "${(showed * 100f / counted).roundToInt()}% this week. Chain of $chain."
            else -> "${(showed * 100f / counted).roundToInt()}% this week. Monday is a clean start."
        }

        // What moved up a rung this week.
        val weekLogs = state.log.filter {
            it.status == Status.DONE && runCatching { LocalDate.parse(it.date) }.getOrNull()?.let { d -> !d.isBefore(monday) && !d.isAfter(saturday) } == true
        }
        val ups = Catalog.all.mapNotNull { fam ->
            val earliest = weekLogs.flatMap { r -> r.moves.filter { it.f == fam.id && !it.travel } }.minOfOrNull { it.l } ?: return@mapNotNull null
            val now2 = Planner.progressFor(state, fam.id).level
            if (now2 > earliest) fam.ladder.getOrNull(now2)?.name else null
        }
        if (ups.isNotEmpty()) {
            lines += "Moved up: " + ups.joinToString(", ") { it.lowercase() }.replaceFirstChar { it.uppercase() } + "."
        }

        val nextMonday = saturday.plusDays(2)
        val thisPhase = Planner.phase(saturday, s)
        val nextPhase = Planner.phase(nextMonday, s)
        when {
            Planner.onTrip(nextMonday, s) -> lines += "Next week is the trip. No sessions; go ski."
            nextPhase != thisPhase -> lines += "Next week: ${nextPhase.label}. ${nextPhase.blurb}"
        }
        Planner.countdown(s, saturday)?.let { lines += it }
        if (Planner.traveling(state, nextMonday)) lines += "Travel mode is still on for Monday."
        return Summary(title, lines, showed, counted)
    }
}
