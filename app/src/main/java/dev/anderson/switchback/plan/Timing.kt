package dev.anderson.switchback.plan

import kotlin.math.roundToLong

enum class SegKind { READY, WORK, SWITCH }

/** One stretch of a session: getting ready for a move, doing it, or changing sides. */
data class Segment(
    val kind: SegKind,
    val move: PlannedMove,
    val moveIndex: Int,
    val round: Int,
    val side: Int,
    val ms: Long,
    /** Reps in this WORK stretch (both sides for alternating moves). */
    val reps: Int = 0,
) {
    val seconds: Int get() = ((ms + 999) / 1000).toInt()
    val repMs: Long get() = Timing.repMs(move.variant)
}

/**
 * The one place session timing is worked out, so the five-minute estimate,
 * the player's clock and the voice coach all agree.
 */
object Timing {
    /** Extra breather before the first move of round two and three. */
    const val ROUND_REST_SECONDS = 8
    const val CAP_SECONDS = 290

    fun repMs(v: Variant): Long = (v.pace * 1000).roundToLong().coerceAtLeast(1000)

    /** Work stretches per round for a move: two for one-side-at-a-time moves, one otherwise. */
    fun sides(m: PlannedMove): Int = if (m.variant.perSide && !m.variant.alternating) 2 else 1

    fun repsPerStretch(m: PlannedMove): Int = if (m.variant.alternating) m.dose * 2 else m.dose

    fun workMs(m: PlannedMove): Long =
        if (m.variant.dose == Dose.HOLD) m.dose * 1000L else repsPerStretch(m) * repMs(m.variant)

    private fun readyMs(m: PlannedMove, first: Boolean, newRound: Boolean): Long =
        (m.variant.setup + (if (first) 3 else 4) + (if (newRound) ROUND_REST_SECONDS else 0)) * 1000L

    fun segments(moves: List<PlannedMove>, rounds: Int): List<Segment> {
        val out = mutableListOf<Segment>()
        for (round in 1..rounds) {
            moves.forEachIndexed { mi, m ->
                out += Segment(SegKind.READY, m, mi, round, 1, readyMs(m, out.isEmpty(), round > 1 && mi == 0))
                for (side in 1..sides(m)) {
                    if (side > 1) out += Segment(SegKind.SWITCH, m, mi, round, side, m.variant.switchSecs * 1000L)
                    out += Segment(SegKind.WORK, m, mi, round, side, workMs(m), repsPerStretch(m))
                }
            }
        }
        return out
    }

    fun totalSeconds(moves: List<PlannedMove>, rounds: Int): Int =
        ((segments(moves, rounds).sumOf { it.ms } + 999) / 1000).toInt()

    /** Seconds of actual work for one move per round, including side switches. */
    fun moveWorkSeconds(m: PlannedMove): Int =
        ((workMs(m) * sides(m) + (sides(m) - 1) * m.variant.switchSecs * 1000L) / 1000).toInt()
}
