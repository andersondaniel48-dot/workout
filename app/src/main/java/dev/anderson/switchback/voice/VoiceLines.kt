package dev.anderson.switchback.voice

import dev.anderson.switchback.plan.Catalog
import dev.anderson.switchback.plan.Dose
import dev.anderson.switchback.plan.PlannedMove
import dev.anderson.switchback.plan.Variant
import java.security.MessageDigest

/**
 * Everything the coach can say. Each line is a short, self-contained sentence so a
 * pre-recorded clip can exist for it; the bundled voice pack is keyed by [key].
 */
object VoiceLines {
    const val FIRST = "First up."
    const val NEXT = "Next up."
    const val GO = "Go."
    const val SWITCH = "Switch sides."
    const val LAST = "Last one."
    const val HALF = "Halfway."
    const val TEN = "Ten seconds."
    const val HOLD_IT = "Hold it there."
    const val FINISH = "Nice work. That's the session."
    const val FINISH_MINI = "Done. That keeps the chain."
    const val MINI_START = "Sixty seconds. Let's go."
    const val ALTERNATE = "Alternate sides each rep."
    const val ALTERNATE_ARMS = "Alternate arms, right then left."
    val COUNTDOWN = listOf("Three.", "Two.", "One.")
    val ROUNDS = mapOf(2 to "Round two.", 3 to "Round three.")

    private val words = listOf(
        "Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten",
        "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen", "Twenty",
        "Twenty-one", "Twenty-two", "Twenty-three", "Twenty-four", "Twenty-five", "Twenty-six", "Twenty-seven",
        "Twenty-eight", "Twenty-nine", "Thirty", "Thirty-one", "Thirty-two", "Thirty-three", "Thirty-four",
        "Thirty-five", "Thirty-six", "Thirty-seven", "Thirty-eight", "Thirty-nine", "Forty",
    )
    const val MAX_COUNT = 40

    fun count(n: Int): String = (words.getOrNull(n) ?: "$n") + "."

    fun name(v: Variant): String = v.name + "."

    fun dose(n: Int, hold: Boolean, eachSide: Boolean, sideWord: String = "side"): String = when {
        hold && eachSide -> "$n seconds each $sideWord."
        hold -> "$n second hold."
        eachSide -> "$n each $sideWord."
        n == 1 -> "1 rep."
        else -> "$n reps."
    }

    fun dose(m: PlannedMove): String =
        dose(m.dose, m.variant.dose == Dose.HOLD, m.variant.perSide, m.variant.sideWord)

    fun alternate(v: Variant): String = if (v.sideWord == "arm") ALTERNATE_ARMS else ALTERNATE

    fun cue(v: Variant): String = v.cue.trim().let { if (it.endsWith(".")) it else "$it." }

    fun key(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.trim().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    /** Every line the app can say, for building the voice pack. */
    fun all(): List<String> {
        val out = linkedSetOf<String>()
        out += listOf(FIRST, NEXT, GO, SWITCH, LAST, HALF, TEN, HOLD_IT, FINISH, FINISH_MINI, MINI_START, ALTERNATE, ALTERNATE_ARMS)
        out += COUNTDOWN
        out += ROUNDS.values
        (1..MAX_COUNT).forEach { out += count(it) }
        Catalog.all.flatMap { it.ladder + it.travel }.forEach { v ->
            out += name(v)
            out += cue(v)
        }
        (1..30).forEach { n ->
            out += dose(n, hold = false, eachSide = false)
            out += dose(n, hold = false, eachSide = true)
            out += dose(n, hold = false, eachSide = true, sideWord = "arm")
        }
        (5..60 step 5).forEach { n -> out += dose(n, hold = true, eachSide = false); out += dose(n, hold = true, eachSide = true) }
        return out.toList()
    }
}
