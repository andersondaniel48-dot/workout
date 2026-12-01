package dev.anderson.switchback

import dev.anderson.switchback.plan.Catalog
import dev.anderson.switchback.plan.Planner
import dev.anderson.switchback.voice.VoiceLines
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoiceLinesTest {
    /** Writes every coach line to build/voice/lines.json for the "Generate voice" workflow. */
    @Test
    fun exportLines() {
        val lines = VoiceLines.all()
        val keys = lines.map { VoiceLines.key(it) }
        assertTrue("Voice keys collide", keys.toSet().size == keys.size)
        val json = lines.joinToString(",\n", "[\n", "\n]") { t ->
            val esc = t.replace("\\", "\\\\").replace("\"", "\\\"")
            """  {"key": "${VoiceLines.key(t)}", "text": "$esc"}"""
        }
        File("build/voice").mkdirs()
        File("build/voice/lines.json").writeText(json)
        println("Voice lines: ${lines.size}, characters: ${lines.sumOf { it.length }}")
    }

    /** Everything a real session can say is in the exported set, so the studio voice never falls back mid-session. */
    @Test
    fun sessionsOnlyUseExportedLines() {
        val all = VoiceLines.all().toSet()
        val base = dev.anderson.switchback.data.AppState(
            onboarded = true,
            settings = dev.anderson.switchback.data.Settings(startDate = "2026-12-01"),
        )
        var d = java.time.LocalDate.of(2026, 12, 1)
        repeat(50) {
            Planner.slotsFor(d, base.settings).indices.forEach { i ->
                for (dial in listOf(0.8f, 1f, 1.15f)) {
                    listOf(Planner.buildSession(base.copy(dial = dial), d, i), Planner.miniSession(base, d, i)).forEach { s ->
                        s.moves.forEach { m ->
                            assertTrue(VoiceLines.dose(m), VoiceLines.dose(m) in all)
                            assertTrue(VoiceLines.name(m.variant) in all)
                        }
                    }
                }
            }
            d = d.plusDays(1)
        }
        Catalog.all.forEach { f -> (f.ladder + f.travel).forEach { v -> assertTrue(VoiceLines.cue(v) in all) } }
    }
}
