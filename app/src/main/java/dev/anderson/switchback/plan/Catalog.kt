package dev.anderson.switchback.plan

enum class Dose { REPS, HOLD }

/**
 * One rung on an exercise ladder. The dose climbs from [base] to [top] one step
 * at a time (one rep, or five seconds for holds). Reaching [top] unlocks the
 * next rung, which starts back at its own [base].
 */
data class Variant(
    val name: String,
    /** One line shown during the set. */
    val cue: String,
    /** How to do it well: setup, the movement, the thing people get wrong. */
    val form: List<String>,
    /** Animation id in assets/moves.json. */
    val art: String,
    val dose: Dose,
    val base: Int,
    val top: Int,
    val perSide: Boolean = false,
    /** Tempo the demo clip is rendered at (whole seconds per rep). */
    val tempo: Int = 3,
    val gear: String? = null,
    /** Real seconds per rep during a set (the clip is sped up or slowed to match). */
    val pace: Float = tempo.toFloat(),
    /** Seconds to get into position before the set. */
    val setup: Int = 6,
    /** Seconds to change sides on one-side-at-a-time moves. */
    val switchSecs: Int = 5,
    /** Sides alternate rep by rep (dead bug, lateral lunge): no pause to switch. */
    val alternating: Boolean = false,
    /** What a "side" is called for this move: "side" or "arm". */
    val sideWord: String = "side",
) {
    val increment: Int get() = if (dose == Dose.HOLD) 5 else 1
    val steps: Int get() = ((top - base) / increment).coerceAtLeast(1)
    val unit: String get() = if (dose == Dose.HOLD) "seconds" else "reps"
    val range: String
        get() {
            val r = if (dose == Dose.HOLD) "$base–${top}s" else "$base–$top reps"
            return if (perSide) "$r each $sideWord" else r
        }
    /** Needs the pull-up bar or dumbbells (a chair is assumed to be anywhere). */
    val needsGear: Boolean get() = gear?.let { "Dumbbell" in it || "Pull-up bar" in it } ?: false
    val tempoNote: String?
        get() = when {
            dose == Dose.HOLD -> null
            alternating -> if (sideWord == "arm") "Alternate arms" else "Alternate sides each rep"
            pace >= 6.5f -> "Lower for 5 seconds"
            pace >= 4.5f -> "Lower for 3 to 4 seconds"
            pace >= 3.5f -> "Lower for 2 to 3 seconds"
            else -> "Lower for about 2 seconds"
        }
}

data class Family(
    val id: String,
    val name: String,
    val ladder: List<Variant>,
    val startLevel: Int = 0,
    /** No-equipment substitutes, easiest first, used in travel mode. */
    val travel: List<Variant> = emptyList(),
)

object Catalog {
    private const val DB = "Dumbbells"
    private const val BAR = "Pull-up bar"
    private const val CHAIR = "Sturdy chair"

    val push = Family(
        "push", "Push-up", startLevel = 1, ladder = listOf(
            Variant(
                "Knee push-up", "Body straight from knees to head. Chest to a fist from the floor.",
                listOf(
                    "Hands just wider than your shoulders, knees on the floor.",
                    "Keep a straight line from knees to head as you lower.",
                    "Stop when your chest is a fist's height from the floor, then press up.",
                ), "push_knee", Dose.REPS, 6, 15,
            ),
            Variant(
                "Push-up", "One straight line, head to heels. Chest to a fist from the floor.",
                listOf(
                    "Hands just wider than your shoulders, fingers forward.",
                    "Squeeze your glutes so your hips don't sag or pike.",
                    "Elbows angle back about 45 degrees, not straight out to the sides.",
                ), "push", Dose.REPS, 4, 12,
            ),
            Variant(
                "Slow push-up", "Four seconds down, then press up.",
                listOf(
                    "Same setup as a push-up.",
                    "Count four seconds on the way down; the slow part builds the strength.",
                    "Press up in one second without your hips lagging behind.",
                ), "push", Dose.REPS, 4, 10, tempo = 5,
            ),
            Variant(
                "Decline push-up", "Feet on a chair, hands on the floor. Keep your ribs tucked.",
                listOf(
                    "Feet on the chair seat, hands on the floor under your shoulders.",
                    "Brace your core so your lower back doesn't arch.",
                    "Lower until your nose nearly touches the floor.",
                ), "push_decline", Dose.REPS, 4, 10, gear = CHAIR,
            ),
        )
    )

    val pull = Family(
        "pull", "Pull-up", ladder = listOf(
            Variant(
                "Dead hang", "Hang with straight arms. Breathe slowly.",
                listOf(
                    "Grip the bar a little wider than your shoulders, palms facing away.",
                    "Let your body hang straight with your feet off the floor.",
                    "Keep your shoulders slightly pulled down, away from your ears.",
                ), "hang", Dose.HOLD, 15, 45, gear = BAR,
            ),
            Variant(
                "Scapular pull-up", "Arms stay straight. Pull your shoulders down to rise an inch.",
                listOf(
                    "Start from a dead hang.",
                    "Without bending your elbows, pull your shoulder blades down and together.",
                    "Your body rises an inch or two. Pause, then lower slowly.",
                ), "scap", Dose.REPS, 5, 10, gear = BAR,
            ),
            Variant(
                "Negative pull-up", "Start with your chin over the bar, lower for five seconds.",
                listOf(
                    "Step up on a chair so your chin is above the bar.",
                    "Lift your feet and lower yourself as slowly as you can, about five seconds.",
                    "At the bottom, step back up. Don't jump; that's where shoulders get tweaked.",
                ), "negative", Dose.REPS, 2, 6, tempo = 7, gear = BAR,
            ),
            Variant(
                "Chin-up", "Palms facing you. Pull until your chin clears the bar.",
                listOf(
                    "Grip shoulder-width with palms facing you. This is the easier grip.",
                    "Pull your elbows down toward your ribs until your chin is over the bar.",
                    "Lower all the way to straight arms before the next rep.",
                ), "pullup", Dose.REPS, 1, 6, gear = BAR,
            ),
            Variant(
                "Pull-up", "Palms facing away. No swinging.",
                listOf(
                    "Grip a little wider than your shoulders, palms facing away.",
                    "Pull your chest toward the bar until your chin clears it.",
                    "Lower under control to a full hang. No kicking or swinging.",
                ), "pullup", Dose.REPS, 2, 8, gear = BAR,
            ),
        )
    )

    val row = Family(
        "row", "Row", ladder = listOf(
            Variant(
                "Dumbbell row", "Pull the weight to your hip, squeeze, lower slowly.",
                listOf(
                    "One hand on a chair seat, back flat, the weight hanging under your shoulder.",
                    "Pull your elbow back toward your hip, not up toward your ear.",
                    "Squeeze your shoulder blade for a second at the top.",
                ), "row", Dose.REPS, 6, 12, perSide = true, gear = "$DB, $CHAIR",
            ),
            Variant(
                "Slow dumbbell row", "Pull in one second, lower for four.",
                listOf(
                    "Same setup as the dumbbell row.",
                    "Pause two seconds at the top with the elbow back.",
                    "Lower for four seconds until your arm is straight.",
                ), "row", Dose.REPS, 6, 10, perSide = true, tempo = 5, gear = "$DB, $CHAIR",
            ),
        )
    )

    val biceps = Family(
        "biceps", "Curl", ladder = listOf(
            Variant(
                "Hammer curl", "Palms facing in, elbows pinned. Alternate arms: right, then left.",
                listOf(
                    "Stand tall with a dumbbell in each hand, palms facing your thighs.",
                    "Curl the right arm up and lower it, then the left. Each arm gets the full count.",
                    "Keep your elbows against your sides; no swinging from your back.",
                ), "curl", Dose.REPS, 5, 10, perSide = true, sideWord = "arm", gear = DB,
            ),
            Variant(
                "Dumbbell curl", "Palms up, elbows still. Alternate arms: right, then left.",
                listOf(
                    "Palms face forward with your elbows against your sides.",
                    "Curl one arm to shoulder height and lower it, then the other. Each arm gets the full count.",
                    "If you have to lean back to lift it, slow down instead.",
                ), "curl", Dose.REPS, 5, 10, perSide = true, sideWord = "arm", gear = DB,
            ),
            Variant(
                "Slow dumbbell curl", "Both arms together. Curl up in one second, lower for three.",
                listOf(
                    "Both arms curl at the same time, palms up, elbows against your sides.",
                    "Lift in one second, then lower for a slow three.",
                    "Keep your wrists straight and stop before your elbows drift forward.",
                ), "curl_both", Dose.REPS, 5, 10, tempo = 5, gear = DB,
            ),
        )
    )

    val triceps = Family(
        "triceps", "Triceps", ladder = listOf(
            Variant(
                "Chair dip", "Hands on the chair behind you. Lower to 90 degrees at the elbow.",
                listOf(
                    "Sit on the edge of a sturdy chair, hands beside your hips, then slide forward off it.",
                    "Knees bent, feet flat. Lower until your elbows are at 90 degrees.",
                    "Keep your back close to the chair and your shoulders down.",
                ), "dip", Dose.REPS, 5, 12, gear = CHAIR,
            ),
            Variant(
                "Overhead triceps extension", "One weight, both hands, elbows pointing forward.",
                listOf(
                    "Hold one dumbbell overhead with both hands under the top plate.",
                    "Lower it behind your head by bending only at the elbows.",
                    "Keep your elbows pointing forward, not flaring out.",
                ), "overhead_ext", Dose.REPS, 6, 12, gear = DB,
            ),
            Variant(
                "Diamond push-up", "Hands close together under your chest.",
                listOf(
                    "Touch your thumbs and index fingers to make a diamond under your chest.",
                    "Keep your body in one straight line.",
                    "Elbows brush your ribs on the way down. Drop to your knees if needed.",
                ), "push", Dose.REPS, 3, 10,
            ),
        )
    )

    val shoulders = Family(
        "shoulders", "Overhead press", ladder = listOf(
            Variant(
                "Seated dumbbell press", "Sit tall, press overhead, lower to your shoulder.",
                listOf(
                    "Sit upright on a chair, dumbbell at shoulder height, palm facing forward.",
                    "Press straight up until your arm is fully extended beside your ear.",
                    "Lower slowly back to your shoulder. Don't arch your lower back.",
                ), "seated_press", Dose.REPS, 5, 10, perSide = true, gear = "$DB, $CHAIR",
            ),
            Variant(
                "Standing dumbbell press", "Squeeze your glutes, press without leaning back.",
                listOf(
                    "Stand with feet hip-width apart, weight at your shoulder.",
                    "Squeeze your glutes and brace your stomach.",
                    "Press overhead, finishing with your bicep next to your ear.",
                ), "standing_press", Dose.REPS, 6, 10, perSide = true, gear = DB,
            ),
            Variant(
                "Pike push-up", "Hips high, lower the top of your head toward the floor.",
                listOf(
                    "Start in a push-up, then walk your feet in so your hips point up.",
                    "Bend your elbows to bring the top of your head toward the floor between your hands.",
                    "Press back up. Keep your hips high the whole time.",
                ), "pike", Dose.REPS, 4, 10,
            ),
        )
    )

    val core = Family(
        "core", "Core", ladder = listOf(
            Variant(
                "Dead bug", "Low back pressed down. Reach opposite arm and leg away.",
                listOf(
                    "Lie on your back, arms up, knees bent at 90 degrees above your hips.",
                    "Slowly straighten one leg and reach the opposite arm overhead.",
                    "Keep your lower back pressed into the floor the whole time.",
                ), "dead_bug", Dose.REPS, 5, 10, perSide = true,
            ),
            Variant(
                "Plank", "Forearms down, squeeze your glutes, breathe.",
                listOf(
                    "Elbows under your shoulders, forearms flat.",
                    "Make one straight line from head to heels.",
                    "Squeeze your glutes and pull your belly button in.",
                ), "plank", Dose.HOLD, 20, 60,
            ),
            Variant(
                "Hollow hold", "Low back pinned, shoulders and legs off the floor.",
                listOf(
                    "Lie on your back, arms overhead, legs straight.",
                    "Lift your shoulders and legs a few inches off the floor.",
                    "Press your lower back into the floor. Bend your knees to make it easier.",
                ), "hollow", Dose.HOLD, 15, 40,
            ),
            Variant(
                "Hanging knee raise", "Hang, then bring your knees to hip height.",
                listOf(
                    "Hang from the bar with straight arms.",
                    "Bring your knees up to hip height without swinging.",
                    "Lower slowly so your legs don't swing back.",
                ), "knee_raise", Dose.REPS, 5, 12, gear = BAR,
            ),
            Variant(
                "Hanging leg raise", "Straight legs up to hip height.",
                listOf(
                    "Hang from the bar with straight arms.",
                    "Keep your legs straight and raise them to hip height.",
                    "Lower for two seconds. Stop if you start swinging.",
                ), "leg_raise", Dose.REPS, 4, 10, gear = BAR,
            ),
        )
    )

    val side = Family(
        "side", "Side core", ladder = listOf(
            Variant(
                "Bird dog", "Reach opposite arm and leg long. Hold two seconds.",
                listOf(
                    "On hands and knees, hands under shoulders, knees under hips.",
                    "Reach one arm forward and the opposite leg straight back.",
                    "Hold for two seconds without your hips tipping, then switch.",
                ), "bird_dog", Dose.REPS, 4, 8, perSide = true, tempo = 4,
            ),
            Variant(
                "Side plank on knees", "Elbow under shoulder, hips lifted.",
                listOf(
                    "Lie on your side with your elbow under your shoulder and knees bent.",
                    "Lift your hips so your body is straight from knees to head.",
                    "Don't let your hips sag toward the floor.",
                ), "side_plank_knee", Dose.HOLD, 15, 30, perSide = true,
            ),
            Variant(
                "Side plank", "Feet stacked, hips high, hold still.",
                listOf(
                    "Elbow under your shoulder, legs straight with feet stacked.",
                    "Lift your hips into one straight line from feet to head.",
                    "Reach your top arm to the ceiling if you want it harder.",
                ), "side_plank", Dose.HOLD, 15, 45, perSide = true,
            ),
        )
    )

    val squat = Family(
        "squat", "Squat", ladder = listOf(
            Variant(
                "Wall sit", "Back flat on the wall, thighs parallel to the floor.",
                listOf(
                    "Lean your back on a wall and walk your feet out.",
                    "Slide down until your thighs are parallel to the floor and knees are over your ankles.",
                    "Weight in your heels. This is the burn you feel on long runs.",
                ), "wall_sit", Dose.HOLD, 20, 60,
            ),
            Variant(
                "Goblet squat", "Weight at your chest. Sit down for three seconds.",
                listOf(
                    "Hold one dumbbell vertically against your chest, feet shoulder-width apart.",
                    "Sit your hips back and down until your thighs are parallel to the floor.",
                    "Keep your chest up and your knees pointing over your toes.",
                ), "goblet_squat", Dose.REPS, 6, 15, tempo = 4, gear = DB,
            ),
            Variant(
                "Split squat", "Long stride. Lower your back knee toward the floor.",
                listOf(
                    "Stand in a long stride, back heel lifted.",
                    "Drop straight down until your back knee is just above the floor.",
                    "Drive up through your front heel. Keep your torso upright.",
                ), "split_squat", Dose.REPS, 5, 10, perSide = true, tempo = 4,
            ),
            Variant(
                "Bulgarian split squat", "Back foot on a chair. Lower for three seconds.",
                listOf(
                    "Put the top of your back foot on a chair seat behind you.",
                    "Lower until your front thigh is parallel to the floor.",
                    "Front knee tracks over your toes. Push up through your front heel.",
                ), "bulgarian", Dose.REPS, 5, 10, perSide = true, tempo = 4, gear = CHAIR,
            ),
        )
    )

    val lateral = Family(
        "lateral", "Lateral and balance", ladder = listOf(
            Variant(
                "Lateral lunge", "Step wide, sit into one hip. Other leg straight.",
                listOf(
                    "Stand with your feet very wide.",
                    "Shift your weight to one side, bending that knee and sitting your hips back.",
                    "Keep the other leg straight and both feet flat. Push back to center.",
                ), "lateral_lunge", Dose.REPS, 4, 8, perSide = true,
            ),
            Variant(
                "Single-leg balance", "Stand on one leg, knee soft. Steady like a long carve.",
                listOf(
                    "Stand on one leg with the knee slightly bent.",
                    "Reach the other foot back and hold your arms out for balance.",
                    "Keep your hips level. Look at one spot to steady yourself.",
                ), "balance", Dose.HOLD, 20, 45, perSide = true,
            ),
            Variant(
                "Goblet lateral lunge", "Lateral lunge holding the weight at your chest.",
                listOf(
                    "Hold one dumbbell at your chest, feet wide.",
                    "Sit into one hip until that thigh is nearly parallel to the floor.",
                    "Keep your chest up and push back to center.",
                ), "lateral_lunge_db", Dose.REPS, 5, 10, perSide = true, gear = DB,
            ),
            Variant(
                "Single-leg Romanian deadlift", "Hinge on one leg, back flat, then stand tall.",
                listOf(
                    "Stand on one leg with a dumbbell in the opposite hand.",
                    "Hinge forward at the hip while your free leg reaches straight back.",
                    "Stop when your body is near parallel to the floor, then stand up tall.",
                ), "sl_rdl", Dose.REPS, 5, 10, perSide = true, tempo = 4, gear = DB,
            ),
        )
    )

    private const val TOWEL = "Towel and a sturdy door"
    private val towelRow = Variant(
        "Towel door row", "Lean back holding the towel, then pull your chest to the door.",
        listOf(
            "Loop a towel around the handle of a door that's shut tight, or around both handles of an open door, and hold one end in each hand.",
            "Feet near the door, lean back with straight arms and a straight body.",
            "Pull your chest toward the door, squeeze your shoulder blades, lower slowly. Walk your feet closer to make it harder.",
        ), "towel_row", Dose.REPS, 6, 12, gear = TOWEL,
    )
    private val towelRowSlow = towelRow.copy(
        name = "Slow towel door row", cue = "Pull in one second, lower for four.", tempo = 5, base = 5, top = 10,
    )

    private val travelPull = pull.copy(travel = listOf(
        Variant(
            "Prone Y raise", "Face down, arms in a Y. Lift your chest and arms, squeeze, lower.",
            listOf(
                "Lie face down with your arms overhead in a Y, thumbs up.",
                "Lift your chest and arms a few inches by squeezing your shoulder blades down and back.",
                "Pause for a second at the top. Keep your neck long, eyes on the floor.",
            ), "y_raise", Dose.REPS, 6, 12,
        ),
        towelRow,
        towelRowSlow,
    ))
    private val travelRow = row.copy(travel = listOf(towelRow, towelRowSlow))
    private val travelBiceps = biceps.copy(travel = listOf(
        Variant(
            "Towel curl hold", "Stand on the towel, pull up hard with your elbow at 90 degrees.",
            listOf(
                "Stand on the middle of a towel and hold an end in one hand, elbow at your side.",
                "Curl up against the towel as hard as you can with your elbow at 90 degrees. Nothing moves.",
                "Breathe through it. Switch hands for the second side.",
            ), "towel_curl", Dose.HOLD, 15, 40, perSide = true, gear = "Towel",
        ),
    ))
    private val travelTriceps = triceps.copy(travel = listOf(triceps.ladder[0], triceps.ladder[2]))
    private val travelShoulders = shoulders.copy(travel = listOf(
        Variant(
            "Incline pike push-up", "Hands on a chair, hips high. Lower your head toward the seat.",
            listOf(
                "Hands on the front edge of a sturdy chair, walk your feet in until your hips are high.",
                "Bend your elbows to lower the top of your head toward the seat.",
                "Press back up, keeping your hips stacked over your shoulders.",
            ), "incline_pike", Dose.REPS, 5, 10, gear = CHAIR,
        ),
        shoulders.ladder[2],
    ))
    private val travelCore = core.copy(travel = listOf(
        Variant(
            "Lying leg raise", "Low back down. Lift straight legs to vertical, lower slowly.",
            listOf(
                "Lie on your back, hands by your sides, legs straight.",
                "Press your lower back into the floor and raise your legs until they point at the ceiling.",
                "Lower for two seconds, stopping just before your heels touch.",
            ), "lying_leg_raise", Dose.REPS, 6, 12,
        ),
    ))
    private val travelSquat = squat.copy(travel = listOf(
        Variant(
            "Air squat", "Arms forward, sit down for three seconds, stand tall.",
            listOf(
                "Feet shoulder-width apart, toes slightly out.",
                "Reach your arms forward as you sit your hips back and down to parallel.",
                "Keep your heels down and chest up. Stand all the way tall.",
            ), "air_squat", Dose.REPS, 8, 20, tempo = 4,
        ),
    ))
    private val travelLateral = lateral.copy(travel = listOf(
        lateral.ladder[0],
        Variant(
            "Single-leg Romanian deadlift", "No weight: hinge on one leg, back flat, then stand tall.",
            listOf(
                "Stand on one leg with a soft knee.",
                "Hinge forward at the hip while your free leg reaches straight back.",
                "Reach your hands toward the floor, then stand up tall by squeezing your glute.",
            ), "sl_rdl_bw", Dose.REPS, 6, 12, perSide = true, tempo = 4,
        ),
    ))

    /** Real-world timing for each exercise: seconds per rep, setup time, side switch, alternating. */
    private class T(val pace: Float, val setup: Int, val switchSecs: Int = 5, val alternating: Boolean = false)

    private val timing = mapOf(
        "Knee push-up" to T(2.5f, 7), "Push-up" to T(3f, 7), "Slow push-up" to T(5f, 7),
        "Decline push-up" to T(3f, 9), "Diamond push-up" to T(3f, 7),
        "Dead hang" to T(0f, 6), "Scapular pull-up" to T(2.5f, 6), "Negative pull-up" to T(7f, 7),
        "Chin-up" to T(3.5f, 6), "Pull-up" to T(3.5f, 6),
        "Dumbbell row" to T(2.5f, 7, switchSecs = 6), "Slow dumbbell row" to T(5f, 7, switchSecs = 6),
        "Hammer curl" to T(2.5f, 5, alternating = true), "Dumbbell curl" to T(2.5f, 5, alternating = true),
        "Slow dumbbell curl" to T(4f, 5),
        "Chair dip" to T(2.5f, 7), "Overhead triceps extension" to T(3f, 5),
        "Seated dumbbell press" to T(2.5f, 6, switchSecs = 4), "Standing dumbbell press" to T(2.5f, 5, switchSecs = 4),
        "Pike push-up" to T(3f, 7),
        "Dead bug" to T(3f, 8, alternating = true), "Plank" to T(0f, 7), "Hollow hold" to T(0f, 7),
        "Hanging knee raise" to T(3f, 6), "Hanging leg raise" to T(3.5f, 6),
        "Bird dog" to T(4f, 7, alternating = true), "Side plank on knees" to T(0f, 7, switchSecs = 8),
        "Side plank" to T(0f, 7, switchSecs = 8),
        "Wall sit" to T(0f, 6), "Goblet squat" to T(3.5f, 6), "Split squat" to T(3.5f, 5, switchSecs = 7),
        "Bulgarian split squat" to T(3.5f, 8, switchSecs = 9),
        "Lateral lunge" to T(3f, 5, alternating = true), "Single-leg balance" to T(0f, 5, switchSecs = 4),
        "Goblet lateral lunge" to T(3.5f, 6, alternating = true), "Single-leg Romanian deadlift" to T(3.5f, 6),
        "Towel door row" to T(3f, 9), "Slow towel door row" to T(5f, 9), "Prone Y raise" to T(3f, 7),
        "Towel curl hold" to T(0f, 7), "Incline pike push-up" to T(3f, 8), "Lying leg raise" to T(3f, 7),
        "Air squat" to T(3f, 5),
    )

    /** No set runs longer than this many seconds of work (per side). */
    const val SET_CAP_SECONDS = 45

    private fun tune(v: Variant): Variant {
        val t = timing[v.name] ?: return v
        val tuned = v.copy(pace = if (t.pace > 0f) t.pace else v.pace, setup = t.setup, switchSecs = t.switchSecs, alternating = t.alternating)
        val top = if (tuned.dose == Dose.HOLD) {
            minOf(tuned.top, if (tuned.perSide) SET_CAP_SECONDS else 60)
        } else {
            val cap = (SET_CAP_SECONDS / (tuned.pace * if (tuned.alternating) 2 else 1)).toInt()
            minOf(tuned.top, maxOf(tuned.base + 2, cap))
        }
        return tuned.copy(top = top)
    }

    private fun Family.tuned() = copy(ladder = ladder.map(::tune), travel = travel.map(::tune))

    val all: List<Family> = listOf(push, travelPull, travelRow, travelBiceps, travelTriceps, travelShoulders, travelCore, side, travelSquat, travelLateral)
        .map { it.tuned() }
    private val byId by lazy { all.associateBy { it.id } }

    /** Grouped for the path screen. */
    val groups: List<Pair<String, List<Family>>> by lazy {
        listOf(
            "Upper body" to listOf("push", "pull", "row", "shoulders"),
            "Arms" to listOf("biceps", "triceps"),
            "Core" to listOf("core", "side"),
            "Ski legs" to listOf("squat", "lateral"),
        ).map { (g, ids) -> g to ids.map { get(it) } }
    }

    operator fun get(id: String): Family = byId.getValue(id)

    /** Bump when ladders change so saved levels get reset to the new starting points. */
    const val VERSION = 2
}
