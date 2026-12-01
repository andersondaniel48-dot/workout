package dev.anderson.switchback.plan

import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.RecoverySnapshot
import dev.anderson.switchback.data.FamilyProgress
import dev.anderson.switchback.data.Goal
import dev.anderson.switchback.data.MoveLog
import dev.anderson.switchback.data.Rating
import dev.anderson.switchback.data.Settings
import dev.anderson.switchback.data.SlotRecord
import dev.anderson.switchback.data.Status
import dev.anderson.switchback.data.slotKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import kotlin.math.max
import kotlin.math.roundToInt

enum class SessionType(val title: String, val blocks: List<List<String>>) {
    A("Push + core", listOf(listOf("push"), listOf("shoulders", "triceps"), listOf("core"))),
    B("Pull + arms", listOf(listOf("pull"), listOf("biceps"), listOf("triceps", "row"))),
    C("Ski legs", listOf(listOf("squat"), listOf("lateral"), listOf("side"))),
}

enum class Phase(val label: String, val blurb: String, val rotation: List<SessionType>, val doseFactor: Float) {
    BASE("Base camp", "Building the foundation: upper body first, legs every third session.",
        listOf(SessionType.A, SessionType.B, SessionType.C), 1f),
    BUILD("Build", "Leg work picks up to every other session.",
        listOf(SessionType.A, SessionType.C, SessionType.B, SessionType.C), 1f),
    PEAK("Ski block", "Half your sessions are ski legs now. Hold the low positions longer.",
        listOf(SessionType.C, SessionType.A, SessionType.C, SessionType.B), 1f),
    TAPER("Taper", "Lighter doses so your legs are fresh for first chair.",
        listOf(SessionType.C, SessionType.A, SessionType.B), 0.8f),
    AFTER("Maintenance", "Holding what you built: every exercise keeps climbing, legs every third session.",
        listOf(SessionType.A, SessionType.B, SessionType.C), 1f),
    STRENGTH("Strength block", "Upper body, arms and core lead; legs every fifth session to hold your base.",
        listOf(SessionType.A, SessionType.B, SessionType.A, SessionType.B, SessionType.C), 1f),
    DELOAD("Lighter week", "Doses drop 15% so the next block starts fresh.",
        listOf(SessionType.A, SessionType.B, SessionType.C), 0.85f),
}

/** A stretch of the calendar in one phase. */
data class PhaseSpan(val phase: Phase, val from: LocalDate, val to: LocalDate)

enum class Grade { GREEN, BLUE, BLACK, DOUBLE }

data class PlannedMove(
    val familyId: String,
    val variant: Variant,
    val level: Int,
    val dose: Int,
    /** The no-equipment stand-in for this rung, used in travel mode. */
    val travel: Boolean = false,
) {
    val sides: Int get() = if (variant.perSide) 2 else 1
    val workSeconds: Int get() = Timing.moveWorkSeconds(this)
    val doseLabel: String
        get() {
            val unit = if (variant.dose == Dose.HOLD) "s" else ""
            val amount = if (variant.dose == Dose.HOLD) "$dose$unit" else "$dose"
            return if (variant.perSide) "$amount each ${variant.sideWord}" else if (variant.dose == Dose.HOLD) "${dose}s hold" else "$dose reps"
        }
    val grade: Grade get() = Planner.grade(familyId, level)
}

data class Session(
    val date: LocalDate,
    val slot: Int,
    val type: SessionType,
    val moves: List<PlannedMove>,
    val rounds: Int,
    val mini: Boolean = false,
) {
    val seconds: Int get() = Timing.totalSeconds(moves, rounds)
    val title: String get() = if (mini) "60-second version" else type.title
    val grade: Grade get() = moves.maxOf { it.grade }
}

data class Climb(
    val progress: Float,
    val expected: Float,
    val weeks: Int,
    val daysLeft: Long,
    val done: Int,
    val total: Int,
)

enum class AdviceAction { EASE, PUSH, REST }

data class Advice(val id: String, val text: String, val accept: String, val action: AdviceAction)

enum class SlotState { DONE, MINI, SKIPPED, FROZEN, MISSED, OPEN, UPCOMING }

data class SlotView(
    val date: LocalDate,
    val slot: Int,
    val time: LocalTime,
    val state: SlotState,
    val record: SlotRecord?,
)

object Planner {
    const val CAP_SECONDS = Timing.CAP_SECONDS
    const val MINI_SECONDS = 60

    // ---------- Calendar ----------

    fun times(s: Settings): List<LocalTime> =
        s.times.mapNotNull { runCatching { LocalTime.parse(it) }.getOrNull() }.sorted()

    fun slotsFor(date: LocalDate, s: Settings): List<LocalTime> {
        val dow = date.dayOfWeek
        if (dow == DayOfWeek.SUNDAY || dow.value !in s.weekdays) return emptyList()
        if (onTrip(date, s)) return emptyList()
        val t = times(s)
        return if (dow == DayOfWeek.SATURDAY) t.take(s.saturdaySnacks.coerceIn(0, t.size)) else t
    }

    /** The ski week itself: no sessions scheduled, no reminders, nothing to miss. */
    fun onTrip(date: LocalDate, s: Settings): Boolean {
        if (s.goal != Goal.SKI) return false
        val trip = trip(s)
        return !date.isBefore(trip) && date.isBefore(trip.plusDays(7))
    }

    fun start(s: Settings): LocalDate =
        s.startDate.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: LocalDate.now()

    fun trip(s: Settings): LocalDate =
        runCatching { LocalDate.parse(s.tripDate) }.getOrDefault(LocalDate.of(2027, 1, 25))

    /** First day ever trained; chains and stats count from here. */
    fun origin(s: Settings): LocalDate =
        s.originDate.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.let { minOf(it, start(s)) } ?: start(s)

    fun goalOver(s: Settings, today: LocalDate = LocalDate.now()): Boolean = !today.isBefore(trip(s).plusDays(if (s.goal == Goal.SKI) 7 else 0))

    fun phase(date: LocalDate, s: Settings): Phase {
        val d = ChronoUnit.DAYS.between(date, trip(s))
        if (s.goal == Goal.STRENGTH) {
            return when {
                d < 0 -> Phase.AFTER
                d <= 7 -> Phase.DELOAD
                else -> Phase.STRENGTH
            }
        }
        return when {
            d < 0 -> Phase.AFTER
            d <= 7 -> Phase.TAPER
            d <= 21 -> Phase.PEAK
            d <= 35 -> Phase.BUILD
            else -> Phase.BASE
        }
    }

    /** The phases between the start of this block and its end date, for the timeline. */
    fun phases(s: Settings): List<PhaseSpan> {
        val start = start(s)
        val end = trip(s).minusDays(1)
        if (end.isBefore(start)) return emptyList()
        val out = mutableListOf<PhaseSpan>()
        var d = start
        var cur = phase(d, s)
        var from = d
        while (!d.isAfter(end)) {
            val p = phase(d, s)
            if (p != cur) {
                out += PhaseSpan(cur, from, d.minusDays(1))
                cur = p
                from = d
            }
            d = d.plusDays(1)
        }
        out += PhaseSpan(cur, from, end)
        return out
    }

    /** Words for the end of the current goal. */
    fun summitLabel(s: Settings): String {
        val date = trip(s).format(java.time.format.DateTimeFormatter.ofPattern("MMM d"))
        return if (s.goal == Goal.SKI) "First chair, $date" else "Block ends, $date"
    }

    fun countdown(s: Settings, today: LocalDate = LocalDate.now()): String? {
        val days = ChronoUnit.DAYS.between(today, trip(s))
        return when (s.goal) {
            Goal.SKI -> when {
                days > 1 -> "$days days to first chair."
                days == 1L -> "First chair is tomorrow."
                days == 0L -> "First chair is today. Go ski."
                days > -7 -> "On the mountain this week. Sessions are optional; ski hard."
                else -> null
            }
            Goal.STRENGTH -> when {
                days > 1 -> "$days days left in this block."
                days == 1L -> "Last day of this block."
                else -> null
            }
        }
    }

    /** Running count of scheduled sessions since the program began; drives the rotation. */
    fun slotIndex(date: LocalDate, slot: Int, s: Settings): Int {
        var d = minOf(start(s), date)
        var n = 0
        while (d.isBefore(date)) {
            n += slotsFor(d, s).size
            d = d.plusDays(1)
        }
        return n + slot
    }

    fun sessionType(date: LocalDate, slot: Int, s: Settings): SessionType {
        val rot = phase(date, s).rotation
        return rot[slotIndex(date, slot, s) % rot.size]
    }

    fun weekKey(date: LocalDate): String =
        "${date.get(IsoFields.WEEK_BASED_YEAR)}-W${date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"

    // ---------- Sessions ----------

    fun progressFor(state: AppState, familyId: String): FamilyProgress =
        state.families[familyId] ?: FamilyProgress(level = Catalog[familyId].startLevel)

    fun traveling(state: AppState, date: LocalDate = LocalDate.now()): Boolean =
        state.travelUntil?.let { runCatching { !date.isAfter(LocalDate.parse(it)) }.getOrDefault(false) } ?: false

    fun effectiveDial(state: AppState, date: LocalDate): Float {
        val easing = state.easeUntil?.let { runCatching { !date.isAfter(LocalDate.parse(it)) }.getOrDefault(false) } ?: false
        return if (easing) minOf(state.dial, 0.8f) else state.dial
    }

    fun grade(familyId: String, level: Int): Grade {
        val size = Catalog[familyId].ladder.size
        if (level >= size - 1) return Grade.DOUBLE
        val f = level.toFloat() / (size - 1)
        return when {
            f < 0.34f -> Grade.GREEN
            f < 0.67f -> Grade.BLUE
            else -> Grade.BLACK
        }
    }

    private fun dose(v: Variant, fp: FamilyProgress, scale: Float, date: LocalDate): Int {
        var step = fp.step.coerceIn(0, v.steps)
        fp.last?.let { last ->
            val gap = runCatching { ChronoUnit.DAYS.between(LocalDate.parse(last), date) }.getOrDefault(0)
            if (gap > 10) step = (step - 2).coerceAtLeast(0)
        }
        val raw = v.base + step * v.increment
        val scaled = (raw * scale).roundToInt()
        val floor = max(1, (v.base * 0.6f).roundToInt())
        // Even with the load dial turned up, a single set stays under the per-set cap.
        val cap = if (v.dose == Dose.HOLD) {
            if (v.perSide) Catalog.SET_CAP_SECONDS else 60
        } else {
            (Catalog.SET_CAP_SECONDS / (v.pace * if (v.alternating) 2 else 1)).toInt().coerceAtLeast(v.base)
        }
        val value = scaled.coerceAtLeast(floor).coerceAtMost(cap)
        return if (v.dose == Dose.HOLD) max(5, ((value + 2) / 5) * 5) else value
    }

    fun buildSession(state: AppState, date: LocalDate, slot: Int): Session {
        val s = state.settings
        val type = sessionType(date, slot, s)
        val n = slotIndex(date, slot, s)
        val rotationSize = phase(date, s).rotation.size
        val alt = (n / rotationSize) % 2
        val familyIds = type.blocks.map { options -> options[alt % options.size] }

        val baseScale = effectiveDial(state, date) * phase(date, s).doseFactor

        val away = traveling(state, date)
        fun plan(id: String, scale: Float): PlannedMove {
            val fp = progressFor(state, id)
            val fam = Catalog[id]
            val level = fp.level.coerceIn(0, fam.ladder.lastIndex)
            val v = fam.ladder[level]
            if (away && v.needsGear && fam.travel.isNotEmpty()) {
                // Same relative spot on the travel ladder, same share of the way through its range.
                val idx = if (fam.ladder.size <= 1) 0 else ((level.toFloat() / fam.ladder.lastIndex) * fam.travel.lastIndex).roundToInt()
                val tv = fam.travel[idx.coerceIn(0, fam.travel.lastIndex)]
                val share = fp.step.coerceIn(0, v.steps).toFloat() / v.steps
                val tfp = FamilyProgress(level = 0, step = (share * tv.steps).roundToInt(), last = fp.last)
                return PlannedMove(id, tv, level, dose(tv, tfp, scale, date), travel = true)
            }
            return PlannedMove(id, v, level, dose(v, fp, scale, date))
        }

        fun total(ms: List<PlannedMove>, r: Int) = Timing.totalSeconds(ms, r)

        // Over the five-minute cap? Trim the longest move first so the short ones keep progressing.
        val scales = MutableList(familyIds.size) { baseScale }
        val moves = familyIds.mapIndexed { i, id -> plan(id, scales[i]) }.toMutableList()
        var rounds = 2
        repeat(24) {
            if (total(moves, rounds) > CAP_SECONDS) {
                val longest = moves.indices.maxBy { moves[it].workSeconds }
                scales[longest] *= 0.9f
                moves[longest] = plan(familyIds[longest], scales[longest])
            }
        }
        if (total(moves, rounds) > CAP_SECONDS) rounds = 1
        if (baseScale >= 1.1f && total(moves, 3) <= CAP_SECONDS) rounds = 3

        return Session(date, slot, type, moves, rounds)
    }

    /** The one-minute fallback that still keeps the chain. */
    fun miniSession(state: AppState, date: LocalDate, slot: Int): Session {
        val full = buildSession(state, date, slot)
        val first = full.moves.first()
        val v = first.variant
        val work = MINI_SECONDS - v.setup - 3 - (Timing.sides(first) - 1) * v.switchSecs
        val dose = if (v.dose == Dose.HOLD) {
            ((work / Timing.sides(first)) / 5 * 5).coerceIn(10, 45)
        } else {
            (work / (v.pace * Timing.sides(first) * (if (v.alternating) 2 else 1))).toInt().coerceIn(3, 15)
        }
        return full.copy(moves = listOf(first.copy(dose = dose)), rounds = 1, mini = true)
    }

    // ---------- Logging and adaptation ----------

    private fun advance(fp: FamilyProgress, fam: Family, by: Int): FamilyProgress {
        val level = fp.level.coerceIn(0, fam.ladder.lastIndex)
        val v = fam.ladder[level]
        val step = fp.step + by
        return when {
            step <= v.steps -> fp.copy(level = level, step = step)
            level < fam.ladder.lastIndex -> fp.copy(level = level + 1, step = 0)
            else -> fp.copy(level = level, step = v.steps)
        }
    }

    private fun retreat(fp: FamilyProgress, fam: Family, by: Int): FamilyProgress {
        val level = fp.level.coerceIn(0, fam.ladder.lastIndex)
        val step = fp.step - by
        return when {
            step >= 0 -> fp.copy(level = level, step = step)
            level > 0 -> fp.copy(level = level - 1, step = fam.ladder[level - 1].steps / 2)
            else -> fp.copy(level = 0, step = 0)
        }
    }

    fun adjust(fp: FamilyProgress, familyId: String, rating: Rating): FamilyProgress {
        val fam = Catalog[familyId]
        return when (rating) {
            Rating.EASY -> advance(fp, fam, 2)
            Rating.SOLID -> advance(fp, fam, 1)
            Rating.BRUTAL -> retreat(fp, fam, 2)
        }
    }

    /** Manual ladder move from settings: whole rungs. */
    fun shiftLevel(state: AppState, familyId: String, delta: Int): AppState {
        val fam = Catalog[familyId]
        val fp = progressFor(state, familyId)
        val level = (fp.level + delta).coerceIn(0, fam.ladder.lastIndex)
        return state.copy(families = state.families + (familyId to fp.copy(level = level, step = 0)))
    }

    fun logSession(
        state: AppState,
        session: Session,
        status: Status,
        ratings: Map<String, Rating> = emptyMap(),
        seconds: Int = 0,
        reason: String? = null,
    ): AppState {
        val date = session.date.toString()
        val worked = status == Status.DONE || status == Status.MINI
        val rec = SlotRecord(
            date = date,
            slot = session.slot,
            status = status,
            type = session.type.name,
            ratings = ratings,
            reason = reason,
            seconds = seconds,
            at = System.currentTimeMillis(),
            moves = if (worked) session.moves.map { m ->
                MoveLog(
                    f = m.familyId,
                    l = m.level,
                    s = progressFor(state, m.familyId).step,
                    d = m.dose,
                    sides = m.sides,
                    hold = m.variant.dose == Dose.HOLD,
                    travel = m.travel,
                )
            } else emptyList(),
            rounds = if (worked) session.rounds else 0,
        )
        var families = state.families
        if (status == Status.DONE) {
            session.moves.forEach { m ->
                val fp = progressFor(state, m.familyId)
                // Travel stand-ins keep the exercise fresh but don't move its ladder.
                val next = if (m.travel) fp else adjust(fp, m.familyId, ratings[m.familyId] ?: Rating.SOLID)
                families = families + (m.familyId to next.copy(last = date))
            }
        } else if (status == Status.MINI) {
            session.moves.forEach { m ->
                families = families + (m.familyId to progressFor(state, m.familyId).copy(last = date))
            }
        }
        return state.copy(
            log = state.log.filterNot { it.date == date && it.slot == session.slot } + rec,
            families = families,
            snoozes = state.snoozes - slotKey(date, session.slot),
        )
    }

    // ---------- Views ----------

    fun day(state: AppState, date: LocalDate, now: LocalDateTime = LocalDateTime.now()): List<SlotView> {
        val s = state.settings
        val times = slotsFor(date, s)
        val today = now.toLocalDate()
        val openIndex = if (date == today) times.indices.firstOrNull { state.record(date.toString(), it) == null } else null
        return times.mapIndexed { i, t ->
            val rec = state.record(date.toString(), i)
            val st = when {
                rec != null -> when (rec.status) {
                    Status.DONE -> SlotState.DONE
                    Status.MINI -> SlotState.MINI
                    Status.SKIPPED -> SlotState.SKIPPED
                    Status.FROZEN -> SlotState.FROZEN
                }
                date.isBefore(today) -> SlotState.MISSED
                date.isAfter(today) -> SlotState.UPCOMING
                i == openIndex -> SlotState.OPEN
                else -> SlotState.UPCOMING
            }
            SlotView(date, i, t, st, rec)
        }
    }

    fun chain(state: AppState, today: LocalDate = LocalDate.now()): Int {
        val s = state.settings
        val start = origin(s)
        var count = 0
        var d = today
        while (!d.isBefore(start)) {
            val slots = slotsFor(d, s)
            for (i in slots.indices.reversed()) {
                val r = state.record(d.toString(), i)
                if (r == null) {
                    if (d == today) continue
                    return count
                }
                when (r.status) {
                    Status.DONE, Status.MINI -> count++
                    Status.FROZEN -> Unit
                    Status.SKIPPED -> return count
                }
            }
            d = d.minusDays(1)
        }
        return count
    }

    fun climb(state: AppState, now: LocalDateTime = LocalDateTime.now()): Climb {
        val s = state.settings
        val start = start(s)
        val trip = trip(s)
        val today = now.toLocalDate()
        var total = 0
        var elapsed = 0
        var d = start
        while (d.isBefore(trip)) {
            val slots = slotsFor(d, s)
            total += slots.size
            elapsed += when {
                d.isBefore(today) -> slots.size
                d == today -> slots.count { !it.isAfter(now.toLocalTime()) }
                else -> 0
            }
            d = d.plusDays(1)
        }
        var done = 0f
        var paused = 0
        state.log.forEach { r ->
            val rd = runCatching { LocalDate.parse(r.date) }.getOrNull() ?: return@forEach
            if (rd.isBefore(start) || !rd.isBefore(trip)) return@forEach
            when (r.status) {
                Status.DONE -> done += 1f
                Status.MINI -> done += 0.5f
                // A paused (sick or away) session comes off the plan rather than counting as done.
                Status.FROZEN -> paused++
                Status.SKIPPED -> Unit
            }
        }
        total -= paused
        elapsed = (elapsed - paused).coerceAtLeast(0)
        val days = ChronoUnit.DAYS.between(start, trip).coerceAtLeast(7)
        val weeks = ((days + 6) / 7).toInt()
        val safeTotal = total.coerceAtLeast(1)
        val progress = if (today.isBefore(trip)) (done / safeTotal).coerceIn(0f, 1f) else 1f
        return Climb(
            progress = progress,
            expected = (elapsed.toFloat() / safeTotal).coerceIn(0f, 1f),
            weeks = weeks,
            daysLeft = ChronoUnit.DAYS.between(today, trip),
            done = done.roundToInt(),
            total = total,
        )
    }

    fun advice(state: AppState, today: LocalDate = LocalDate.now()): Advice? {
        val s = state.settings
        var missed = 0
        var d = today.minusDays(7)
        val start = start(s)
        while (d.isBefore(today)) {
            if (!d.isBefore(start)) {
                slotsFor(d, s).indices.forEach { i ->
                    val r = state.record(d.toString(), i)
                    if (r == null || r.status == Status.SKIPPED) missed++
                }
            }
            d = d.plusDays(1)
        }
        val easing = state.easeUntil?.let { !today.isAfter(LocalDate.parse(it)) } ?: false
        val week = weekKey(today)
        val candidates = mutableListOf<Advice>()
        if (!easing) recoveryAdvice(state.recovery, today)?.let { candidates += it }
        if (missed >= 3 && !easing && state.dial >= 1f) {
            candidates += Advice(
                "ease-$week",
                "$missed sessions missed in the last week. Lighten every session until Monday so it's easier to show up?",
                "Lighten until Monday",
                AdviceAction.EASE,
            )
        }
        val recentDone = state.log.filter { it.status == Status.DONE }.takeLast(6)
        if (recentDone.size == 6 && state.dial < 1.15f &&
            recentDone.all { r -> r.ratings.isNotEmpty() && r.ratings.values.all { it == Rating.EASY } }
        ) {
            candidates += Advice(
                "push-${recentDone.last().date}",
                "Your last six sessions were all easy. Turn the load up?",
                "Push me",
                AdviceAction.PUSH,
            )
        }
        return candidates.firstOrNull { it.id !in state.dismissedAdvice }
    }

    /** Short night or a raised resting heart rate: offer a lighter day. */
    fun recoveryAdvice(rec: RecoverySnapshot?, today: LocalDate): Advice? {
        if (rec == null || rec.date != today.toString()) return null
        val shortNight = rec.sleepMinutes in 1 until SHORT_NIGHT_MINUTES
        val raised = rec.restingHr > 0 && rec.restingBase > 0 && rec.restingHr - rec.restingBase >= RAISED_BPM
        if (!shortNight && !raised) return null
        val sleep = "${rec.sleepMinutes / 60}h ${"%02d".format(rec.sleepMinutes % 60)}m"
        val delta = rec.restingHr - rec.restingBase
        val hrWord = if (rec.restingEstimated) "overnight heart rate" else "resting heart rate"
        val text = when {
            shortNight && raised -> "You slept $sleep and your $hrWord is $delta above usual. Lighten today's sessions so you still show up?"
            shortNight -> "You slept $sleep last night. Lighten today's sessions so you still show up?"
            else -> "Your $hrWord is $delta beats above usual, which can mean you're run down. Lighten today's sessions?"
        }
        return Advice("recover-$today", text, "Lighten today", AdviceAction.REST)
    }

    const val SHORT_NIGHT_MINUTES = 6 * 60
    const val RAISED_BPM = 7

    fun nextMonday(today: LocalDate): LocalDate {
        var d = today.plusDays(1)
        while (d.dayOfWeek != DayOfWeek.MONDAY) d = d.plusDays(1)
        return d.minusDays(1)
    }

    fun needsCheckIn(state: AppState, today: LocalDate = LocalDate.now()): Boolean {
        val dow = today.dayOfWeek
        if (dow != DayOfWeek.FRIDAY && dow != DayOfWeek.SATURDAY) return false
        if (ChronoUnit.DAYS.between(start(state.settings), today) < 4) return false
        return weekKey(today) !in state.checkIns
    }
}
