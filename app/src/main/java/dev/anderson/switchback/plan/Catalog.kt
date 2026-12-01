package dev.anderson.switchback.plan

enum class Dose { REPS, HOLD }

/**
 * One rung on a movement's ladder. Dose climbs from [base] to [top] in small
 * steps; at the top the next rung unlocks. Everything is slow tempo or an
 * isometric hold so it builds strength without getting you sweaty at your desk.
 */
data class Variant(
    val name: String,
    val cue: String,
    val dose: Dose,
    val base: Int,
    val top: Int,
    val perSide: Boolean = false,
    /** Seconds per rep, used for pacing and time estimates. */
    val tempo: Int = 3,
    val gear: String? = null,
) {
    val increment: Int get() = if (dose == Dose.HOLD) 5 else 1
    val steps: Int get() = ((top - base) / increment).coerceAtLeast(1)
}

data class Family(
    val id: String,
    val name: String,
    val ladder: List<Variant>,
    val startLevel: Int = 0,
)

object Catalog {
    private const val DB = "20 lb dumbbell"
    private const val BAR = "Pull-up bar"

    val push = Family(
        "push", "Push-up", startLevel = 1, ladder = listOf(
            Variant("Wall push-up", "Hands on the wall at shoulder height. Lower your chest slowly, then press away.", Dose.REPS, 8, 15, gear = "Wall"),
            Variant("Desk push-up", "Hands on the desk edge, body in one straight line. Three seconds down, press up.", Dose.REPS, 6, 12, gear = "Desk"),
            Variant("Kneeling push-up", "Knees down, hips in line with your shoulders. Lower until your chest is a fist from the floor.", Dose.REPS, 5, 10),
            Variant("Push-up", "Full plank, elbows at 45 degrees. Lower under control, press the floor away.", Dose.REPS, 4, 10),
            Variant("Slow push-up", "Four seconds down, a one-second pause at the bottom, then press up.", Dose.REPS, 4, 8, tempo = 6),
            Variant("Feet-up push-up", "Feet on a chair, hands on the floor. Keep your ribs tucked.", Dose.REPS, 4, 10, gear = "Chair"),
        )
    )

    val pull = Family(
        "pull", "Pull-up", ladder = listOf(
            Variant("Dead hang", "Hang from the bar with shoulders gently pulled down. Breathe slowly.", Dose.HOLD, 15, 40, gear = BAR),
            Variant("Scap pull", "Hang with straight arms. Squeeze your shoulder blades down to rise an inch, then lower.", Dose.REPS, 5, 10, gear = BAR),
            Variant("Top hold", "Step up from a chair so your chin is over the bar. Hold there, then step down.", Dose.HOLD, 5, 20, gear = BAR),
            Variant("Slow negative", "Step up to chin over bar, then lower yourself for five seconds. Step up again.", Dose.REPS, 2, 5, tempo = 7, gear = BAR),
            Variant("Pull-up plus negative", "One pull-up, then lower slowly. Use the chair when you need it.", Dose.REPS, 1, 4, tempo = 7, gear = BAR),
            Variant("Pull-up", "From a full hang to chin over the bar. No swinging.", Dose.REPS, 3, 8, gear = BAR),
        )
    )

    val row = Family(
        "row", "Row", ladder = listOf(
            Variant("One-arm row", "One hand on the desk, back flat. Pull the weight to your hip, squeeze, lower slowly.", Dose.REPS, 6, 12, perSide = true, gear = DB),
            Variant("Paused row", "Same row with a two-second squeeze at the top.", Dose.REPS, 6, 10, perSide = true, tempo = 4, gear = DB),
            Variant("Slow row", "Pull in one second, lower for four.", Dose.REPS, 6, 10, perSide = true, tempo = 5, gear = DB),
        )
    )

    val biceps = Family(
        "biceps", "Curl", ladder = listOf(
            Variant("Hammer curl", "Palms facing in, elbows pinned to your sides. Alternate arms and lower for three seconds.", Dose.REPS, 6, 12, gear = DB),
            Variant("Curl", "Palms up, elbows still, no swinging. Alternate arms.", Dose.REPS, 6, 12, gear = DB),
            Variant("Slow curl", "Curl up in one second, lower for four. Alternate arms.", Dose.REPS, 5, 10, tempo = 5, gear = DB),
            Variant("Curl with a pause", "Stop for two seconds with your elbow at 90 degrees, then finish and lower.", Dose.REPS, 4, 8, tempo = 6, gear = DB),
        )
    )

    val triceps = Family(
        "triceps", "Triceps", ladder = listOf(
            Variant("Chair dip, knees bent", "Hands on a sturdy chair behind you, knees bent. Lower until your elbows reach 90 degrees.", Dose.REPS, 5, 12, gear = "Chair"),
            Variant("Overhead extension", "Hold one weight overhead with both hands. Lower it behind your head, elbows pointing forward.", Dose.REPS, 6, 12, gear = DB),
            Variant("Close-grip desk push-up", "Hands narrow on the desk edge, elbows brushing your ribs.", Dose.REPS, 6, 12, gear = "Desk"),
            Variant("Chair dip, legs straight", "Legs straight out in front. Lower slowly, press back up.", Dose.REPS, 6, 12, gear = "Chair"),
        )
    )

    val shoulders = Family(
        "shoulders", "Press", ladder = listOf(
            Variant("Seated press", "Sit tall. Press the weight overhead, then lower to your shoulder for three seconds.", Dose.REPS, 5, 10, perSide = true, gear = DB),
            Variant("Standing press", "Stand, squeeze your glutes, press overhead without leaning back.", Dose.REPS, 6, 10, perSide = true, gear = DB),
            Variant("Pike push-up", "Hips high, hands on the floor. Lower the top of your head toward the floor between your hands.", Dose.REPS, 4, 10),
            Variant("Feet-up pike push-up", "Feet on a chair, hips stacked over your hands. Lower slowly.", Dose.REPS, 4, 8, gear = "Chair"),
        )
    )

    val core = Family(
        "core", "Core", ladder = listOf(
            Variant("Dead bug", "On your back, low back pressed down. Reach the opposite arm and leg out slowly.", Dose.REPS, 5, 10, perSide = true),
            Variant("Forearm plank", "Forearms down, squeeze your glutes, ribs down. Breathe.", Dose.HOLD, 15, 45),
            Variant("Hollow tuck", "On your back, knees tucked, shoulders off the floor, low back pinned.", Dose.HOLD, 15, 30),
            Variant("Hanging knee raise", "Hang, then bring your knees to hip height without swinging.", Dose.REPS, 5, 10, gear = BAR),
            Variant("Hanging leg raise", "Hang, then lift straight legs as high as you can control.", Dose.REPS, 4, 10, gear = BAR),
        )
    )

    val side = Family(
        "side", "Side core", ladder = listOf(
            Variant("Bird dog", "On all fours, reach the opposite arm and leg long. Hold two seconds.", Dose.REPS, 4, 8, perSide = true, tempo = 4),
            Variant("Side plank on knees", "Elbow under shoulder, knees bent, hips lifted in a straight line.", Dose.HOLD, 15, 30, perSide = true),
            Variant("Side plank", "Feet stacked, hips high. Hold still.", Dose.HOLD, 15, 35, perSide = true),
            Variant("Side plank reach-through", "From a side plank, thread your top arm under your body, then reach to the ceiling.", Dose.REPS, 5, 10, perSide = true),
        )
    )

    val squat = Family(
        "squat", "Ski legs", ladder = listOf(
            Variant("Wall sit", "Back flat on the wall, thighs toward parallel. Weight in your heels, like a low tuck.", Dose.HOLD, 20, 45, gear = "Wall"),
            Variant("Goblet squat", "Hold the weight at your chest. Sit down for three seconds, stand up.", Dose.REPS, 6, 12, tempo = 4, gear = DB),
            Variant("Goblet wall sit", "Wall sit holding the weight at your chest.", Dose.HOLD, 20, 50, gear = DB),
            Variant("Split squat hold", "Long stride, back knee just above the floor. Hold.", Dose.HOLD, 15, 30, perSide = true),
            Variant("Bulgarian split squat", "Back foot on a chair. Lower for three seconds, stand up.", Dose.REPS, 5, 10, perSide = true, tempo = 4, gear = "Chair"),
        )
    )

    val lateral = Family(
        "lateral", "Edges", ladder = listOf(
            Variant("Lateral lunge", "Step wide, sit back into one hip with the other leg straight. Push back to center.", Dose.REPS, 4, 8, perSide = true),
            Variant("Ski stance balance", "Stand on one leg, knee soft, reach the other foot back. Steady like a long carve.", Dose.HOLD, 20, 40, perSide = true),
            Variant("Weighted lateral lunge", "Lateral lunge holding the weight at your chest.", Dose.REPS, 5, 8, perSide = true, gear = DB),
            Variant("Slow skater", "Step, don't hop, diagonally back into a single-leg bend. Hold one second, switch.", Dose.REPS, 6, 12, perSide = true),
            Variant("Single-leg RDL", "Weight in the opposite hand. Hinge on one leg, back flat, then stand tall.", Dose.REPS, 5, 10, perSide = true, tempo = 4, gear = DB),
        )
    )

    val all: List<Family> = listOf(push, pull, row, biceps, triceps, shoulders, core, side, squat, lateral)
    private val byId = all.associateBy { it.id }

    operator fun get(id: String): Family = byId.getValue(id)
}
