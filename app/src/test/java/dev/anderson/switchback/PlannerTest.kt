package dev.anderson.switchback

import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.FamilyProgress
import dev.anderson.switchback.data.Rating
import dev.anderson.switchback.data.Settings
import dev.anderson.switchback.data.Status
import dev.anderson.switchback.plan.Catalog
import dev.anderson.switchback.plan.Phase
import dev.anderson.switchback.plan.Planner
import dev.anderson.switchback.plan.SessionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.random.Random

class PlannerTest {
    private val start = LocalDate.of(2026, 12, 1)
    private val settings = Settings(tripDate = "2027-01-25", startDate = start.toString())
    private val base = AppState(onboarded = true, settings = settings)

    @Test
    fun sundaysAreAlwaysOff() {
        var d = start
        repeat(120) {
            if (d.dayOfWeek == DayOfWeek.SUNDAY) assertTrue(Planner.slotsFor(d, settings).isEmpty())
            d = d.plusDays(1)
        }
        val allDays = settings.copy(weekdays = (1..7).toSet())
        assertTrue(Planner.slotsFor(LocalDate.of(2026, 12, 6), allDays).isEmpty())
    }

    @Test
    fun everySessionFitsUnderFiveMinutes() {
        val rnd = Random(7)
        var worst = 0
        repeat(400) {
            val families = Catalog.all.associate { f ->
                val level = rnd.nextInt(f.ladder.size)
                f.id to FamilyProgress(level, rnd.nextInt(f.ladder[level].steps + 1))
            }
            val dial = listOf(0.8f, 1f, 1.15f).random(rnd)
            val state = base.copy(families = families, dial = dial)
            val date = start.plusDays(rnd.nextLong(0, 60))
            val slots = Planner.slotsFor(date, settings)
            if (slots.isEmpty()) return@repeat
            val s = Planner.buildSession(state, date, rnd.nextInt(slots.size))
            worst = maxOf(worst, s.seconds)
            assertTrue("Session ran ${s.seconds}s: $s", s.seconds <= 300)
            assertTrue("Mini ran ${Planner.miniSession(state, date, 0).seconds}s", Planner.miniSession(state, date, 0).seconds <= 75)
            // No single set of work runs past the per-set cap.
            dev.anderson.switchback.plan.Timing.segments(s.moves, s.rounds)
                .filter { it.kind == dev.anderson.switchback.plan.SegKind.WORK }
                .forEach { seg -> assertTrue("${seg.move.variant.name} set ran ${seg.seconds}s", seg.seconds <= 60) }
        }
        println("Longest generated session: ${worst}s")
    }

    @Test
    fun legsRampUpTowardTheTrip() {
        fun legShare(from: LocalDate, days: Int): Float {
            var legs = 0
            var all = 0
            for (i in 0 until days) {
                val d = from.plusDays(i.toLong())
                Planner.slotsFor(d, settings).indices.forEach { slot ->
                    all++
                    if (Planner.sessionType(d, slot, settings) == SessionType.C) legs++
                }
            }
            return legs.toFloat() / all
        }
        val early = legShare(start, 14)
        val late = legShare(LocalDate.of(2027, 1, 5), 12)
        assertTrue("early $early late $late", late > early + 0.1f)
        assertEquals(Phase.BASE, Planner.phase(start, settings))
        assertEquals(Phase.TAPER, Planner.phase(LocalDate.of(2027, 1, 20), settings))
        assertEquals(Phase.AFTER, Planner.phase(LocalDate.of(2027, 2, 1), settings))
    }

    @Test
    fun ratingsMoveTheLadder() {
        var fp = FamilyProgress(level = 1)
        repeat(40) { fp = Planner.adjust(fp, "push", Rating.EASY) }
        assertEquals(Catalog.push.ladder.lastIndex, fp.level)

        var low = FamilyProgress(level = 0, step = 0)
        low = Planner.adjust(low, "pull", Rating.BRUTAL)
        assertEquals(FamilyProgress(0, 0), low)

        val mid = Planner.adjust(FamilyProgress(level = 2, step = 0), "push", Rating.BRUTAL)
        assertEquals(1, mid.level)
    }

    @Test
    fun loggingAppliesRatingsOnceAndChainCounts() {
        var state = base
        val d = LocalDate.of(2026, 12, 1)
        val s0 = Planner.buildSession(state, d, 0)
        val before = s0.moves.associate { it.familyId to Planner.progressFor(state, it.familyId) }
        state = Planner.logSession(state, s0, Status.DONE, mapOf(s0.moves[0].familyId to Rating.EASY))
        val after = Planner.progressFor(state, s0.moves[0].familyId)
        assertEquals(before.getValue(s0.moves[0].familyId).step + 2, after.step)

        val s1 = Planner.buildSession(state, d, 1)
        state = Planner.logSession(state, s1, Status.MINI)
        assertEquals(2, Planner.chain(state, d))

        val d2 = d.plusDays(1)
        state = Planner.logSession(state, Planner.buildSession(state, d2, 0), Status.SKIPPED, reason = "Sore")
        assertEquals(0, Planner.chain(state, d2))
    }

    @Test
    fun tripWeekHasNoSessionsAndBlocksCarryOn() {
        // Trip starts Monday Jan 25: that week is off.
        assertTrue(Planner.slotsFor(LocalDate.of(2027, 1, 26), settings).isEmpty())
        assertTrue(Planner.slotsFor(LocalDate.of(2027, 2, 1), settings).isNotEmpty())
        assertTrue(Planner.goalOver(settings, LocalDate.of(2027, 2, 1)))

        // A strength block after the trip keeps the chain running from the first ever day.
        var state = base.copy(settings = settings.copy(originDate = start.toString()))
        val d = LocalDate.of(2026, 12, 1)
        state = Planner.logSession(state, Planner.buildSession(state, d, 0), Status.DONE, emptyMap())
        state = Planner.logSession(state, Planner.buildSession(state, d, 1), Status.DONE, emptyMap())
        state = state.copy(settings = state.settings.copy(goal = dev.anderson.switchback.data.Goal.STRENGTH, startDate = "2026-12-02", tripDate = "2027-01-27"))
        assertEquals(2, Planner.chain(state, LocalDate.of(2026, 12, 2)))
        assertEquals(Phase.STRENGTH, Planner.phase(LocalDate.of(2026, 12, 10), state.settings))
        assertEquals(Phase.DELOAD, Planner.phase(LocalDate.of(2027, 1, 22), state.settings))
        val spans = Planner.phases(state.settings)
        assertEquals(listOf(Phase.STRENGTH, Phase.DELOAD), spans.map { it.phase })
    }

    @Test
    fun travelSwapsGearAndHoldsLadders() {
        val d = LocalDate.of(2026, 12, 2) // a pull + arms or legs day; check every slot type below
        val state = base.copy(travelUntil = "2026-12-31")
        var sawSwap = false
        for (offset in 0..6) {
            val day = d.plusDays(offset.toLong())
            Planner.slotsFor(day, settings).indices.forEach { i ->
                val sess = Planner.buildSession(state, day, i)
                sess.moves.forEach { m ->
                    assertTrue("${m.variant.name} still needs gear", !m.variant.needsGear)
                    if (m.travel) sawSwap = true
                }
                assertTrue(sess.seconds <= 300)
                val after = Planner.logSession(state, sess, Status.DONE, sess.moves.associate { it.familyId to Rating.EASY })
                sess.moves.filter { it.travel }.forEach { m ->
                    assertEquals(Planner.progressFor(state, m.familyId).level, Planner.progressFor(after, m.familyId).level)
                    assertEquals(Planner.progressFor(state, m.familyId).step, Planner.progressFor(after, m.familyId).step)
                }
            }
        }
        assertTrue(sawSwap)
        assertTrue(!Planner.traveling(state, LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun recapSummarizesTheWeek() {
        var state = base
        val sat = LocalDate.of(2026, 12, 5)
        var d = LocalDate.of(2026, 12, 1)
        while (!d.isAfter(sat)) {
            Planner.slotsFor(d, settings).indices.forEach { i ->
                state = Planner.logSession(state, Planner.buildSession(state, d, i), Status.DONE, emptyMap(), seconds = 200)
            }
            d = d.plusDays(1)
        }
        val r = dev.anderson.switchback.notify.Recap.build(state, sat)
        assertEquals(r.counted, r.showedUp)
        assertTrue(r.title, r.title.contains("all"))
        assertTrue(r.lines.isNotEmpty())
    }

    @Test
    fun statsAddUp() {
        var state = base
        val d = LocalDate.of(2026, 12, 1)
        state = Planner.logSession(state, Planner.buildSession(state, d, 0), Status.DONE, emptyMap(), seconds = 200)
        state = Planner.logSession(state, Planner.buildSession(state, d, 1), Status.MINI, seconds = 60)
        state = Planner.logSession(state, Planner.buildSession(state, d.plusDays(1), 0), Status.SKIPPED, reason = "Sore")
        state = Planner.logSession(state, Planner.buildSession(state, d.plusDays(1), 1), Status.DONE, emptyMap(), seconds = 220)
        val now = d.plusDays(1).atTime(23, 0)
        val past = dev.anderson.switchback.plan.Stats.past(state, now)
        assertEquals(4, past.size)
        assertEquals(2, dev.anderson.switchback.plan.Stats.longestChain(past, now.toLocalDate()))
        assertEquals(0.75f, dev.anderson.switchback.plan.Stats.showUpRate(past, d)!!, 0.001f)
        val totals = dev.anderson.switchback.plan.Stats.totals(state)
        assertEquals(2, totals.sessions)
        assertEquals(1, totals.minis)
        assertEquals(8, totals.minutes)
        assertTrue(totals.reps > 0)
        val trends = dev.anderson.switchback.plan.Stats.trends(state)
        assertTrue(trends.isNotEmpty())
    }

    @Test
    fun everyExerciseHasADemoClip() {
        val missing = Catalog.all.flatMap { it.ladder + it.travel }
            .map { dev.anderson.switchback.ui.Demos.clipId(it) }
            .filterNot { File("src/main/assets/demos/$it.mp4").exists() }
        assertTrue("Missing demo clips: $missing", missing.isEmpty())
    }

    @Test
    fun writeSamplePlan() {
        val out = StringBuilder()
        var state = base
        var d = start
        repeat(14) {
            val slots = Planner.slotsFor(d, settings)
            out.appendLine("${d.dayOfWeek} $d  ${Planner.phase(d, settings).label}")
            slots.indices.forEach { i ->
                val s = Planner.buildSession(state, d, i)
                out.appendLine("  ${slots[i]}  ${s.type.title}  ${s.rounds} rounds  ${s.seconds}s")
                s.moves.forEach { m -> out.appendLine("      ${m.variant.name}: ${m.doseLabel} @ ${m.variant.pace}s/rep") }
                out.appendLine("      timeline: " + dev.anderson.switchback.plan.Timing.segments(s.moves, s.rounds).joinToString(" | ") {
                    "${it.kind.name.lowercase()} ${it.seconds}s" + if (it.reps > 0) " (${it.reps})" else ""
                })
                state = Planner.logSession(state, s, Status.DONE, s.moves.associate { it.familyId to Rating.SOLID })
            }
            d = d.plusDays(1)
        }
        out.appendLine()
        out.appendLine("Ski block sample (Jan 12):")
        val peak = Planner.buildSession(state, LocalDate.of(2027, 1, 12), 0)
        peak.moves.forEach { m -> out.appendLine("      ${peak.type.title}: ${m.variant.name}: ${m.doseLabel}") }
        File("build/screens").mkdirs()
        File("build/screens/sample-plan.txt").writeText(out.toString())
    }

    @Test
    fun recoveryAdviceOnlyForShortNightsOrRaisedRestingHeartRate() {
        val today = LocalDate.of(2026, 12, 2)
        fun snap(sleep: Int, hr: Int, base: Int) =
            dev.anderson.switchback.data.RecoverySnapshot(today.toString(), sleep, hr, base)
        assertEquals(null, Planner.recoveryAdvice(snap(7 * 60, 55, 54), today))
        assertEquals(null, Planner.recoveryAdvice(snap(0, 0, 0), today))
        // Yesterday's snapshot never drives today's advice.
        assertEquals(null, Planner.recoveryAdvice(snap(4 * 60, 70, 54), today.plusDays(1)))
        val short = Planner.recoveryAdvice(snap(5 * 60 + 10, 55, 54), today)!!
        assertTrue(short.text.contains("5h 10m"))
        assertEquals(dev.anderson.switchback.plan.AdviceAction.REST, short.action)
        val raised = Planner.recoveryAdvice(snap(7 * 60, 62, 54), today)!!
        assertTrue(raised.text.contains("8 beats"))
        // No baseline yet: a high reading alone doesn't count.
        assertEquals(null, Planner.recoveryAdvice(snap(7 * 60, 70, 0), today))

        // Once lightened, the card goes away.
        val state = AppState(onboarded = true, settings = Settings(startDate = today.minusDays(3).toString()), recovery = snap(300, 0, 0))
        assertEquals("recover-$today", Planner.advice(state, today)?.id)
        assertEquals(null, Planner.advice(state.copy(easeUntil = today.toString()), today)?.id?.takeIf { it.startsWith("recover") })
    }

    @Test
    fun sleepSpansMergeAndBaselineNeedsHistory() {
        val h = 3_600_000L
        // Watch and phone both logged the same night, overlapping.
        assertEquals(8 * h, dev.anderson.switchback.cloud.Health.mergedMillis(listOf(0L to 7 * h, 1 * h to 8 * h)))
        assertEquals(5 * h, dev.anderson.switchback.cloud.Health.mergedMillis(listOf(0L to 3 * h, 10 * h to 12 * h)))
        assertEquals(0, dev.anderson.switchback.cloud.Health.typical(listOf(50, 52, 54)))
        assertEquals(53, dev.anderson.switchback.cloud.Health.typical(listOf(50, 52, 54, 60)))
    }

    @Test
    fun heartStatsUseFullSessionsOnly() {
        val today = LocalDate.now()
        val settings = Settings(startDate = today.minusDays(6).toString())
        var state = AppState(onboarded = true, settings = settings)
        assertEquals(null, dev.anderson.switchback.plan.Stats.heart(state))
        val s = Planner.buildSession(state, today.minusDays(1), 0)
        state = Planner.logSession(state, s, Status.DONE)
        state = Planner.logSession(state, Planner.buildSession(state, today.minusDays(1), 1), Status.MINI)
        state = state.copy(log = state.log.mapIndexed { i, r -> r.copy(hrAvg = 100 + i * 20, hrMax = 130 + i * 20, at = 1000L + i) })
        val heart = dev.anderson.switchback.plan.Stats.heart(state)!!
        assertEquals(1, heart.sessions)
        assertEquals(100, heart.typical)
        assertEquals(130, heart.peak)
    }
}
