package dev.anderson.switchback.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.plan.Catalog
import dev.anderson.switchback.plan.Dose
import dev.anderson.switchback.plan.Family
import dev.anderson.switchback.plan.Grade
import dev.anderson.switchback.plan.Phase
import dev.anderson.switchback.plan.Planner
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val shortDate = DateTimeFormatter.ofPattern("MMM d")

/** A rung someone tapped: which exercise, and where it sits on its ladder. */
data class RungRef(val familyId: String, val level: Int, val variant: dev.anderson.switchback.plan.Variant? = null)

@Composable
fun PathScreen(state: AppState, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var open by remember { mutableStateOf<RungRef?>(null) }
    Column(
        Modifier
            .fillMaxSize()
            .background(Sb.Snow)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        Row(Modifier.padding(start = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Sb.Ink)
            }
            Text("Your path", style = Type.title, color = Sb.Ink)
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Every exercise sits on a ladder of variations, easiest first. You climb it one rating at a time.",
                style = Type.lead,
                color = Sb.Ink,
            )

            Spacer(Modifier.height(36.dp))
            Text("How you move up", style = Type.heading, color = Sb.Ink)
            Spacer(Modifier.height(14.dp))
            RuleRow(Grade.GREEN, "Easy", "Two steps up")
            RuleRow(Grade.BLUE, "Solid", "One step up")
            RuleRow(Grade.BLACK, "Brutal", "Two steps back")
            Spacer(Modifier.height(14.dp))
            Text(
                "A step is one more rep, or five more seconds on a hold. When you reach the top of the range, the next variation unlocks and starts at its easiest dose. If it's too much, a brutal rating drops you back down.",
                style = Type.body,
                color = Sb.Ink,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Go more than 10 days without an exercise and it restarts two steps lower. The load dial on the home screen scales every dose on top of all this.",
                style = Type.small,
                color = Sb.InkSoft,
            )

            Spacer(Modifier.height(36.dp))
            Text("Phases", style = Type.heading, color = Sb.Ink)
            Spacer(Modifier.height(14.dp))
            if (Planner.goalOver(state.settings)) {
                Text(Phase.AFTER.blurb, style = Type.body, color = Sb.Ink)
            } else {
                PhaseTimeline(state)
            }

            Catalog.groups.forEach { (group, families) ->
                Spacer(Modifier.height(40.dp))
                Text(group, style = Type.heading, color = Sb.Ink)
                families.forEach { fam ->
                    Spacer(Modifier.height(20.dp))
                    Ladder(state, fam) { level -> open = RungRef(fam.id, level) }
                }
            }
            Spacer(Modifier.height(48.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
    open?.let { ref -> ExerciseSheet(state, ref) { open = null } }
}

@Composable
private fun RuleRow(grade: Grade, label: String, effect: String) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(32.dp)) { PisteMark(grade, size = 14.dp) }
        Text(label, style = Type.bodyBold, color = Sb.Ink, modifier = Modifier.width(80.dp))
        Text(effect, style = Type.body, color = Sb.Ink)
    }
}

@Composable
private fun PhaseTimeline(state: AppState) {
    val s = state.settings
    val start = Planner.start(s)
    val trip = Planner.trip(s)
    val today = LocalDate.now()
    val bounds = Planner.phases(s).map { it.phase to (it.from to it.to) }
    val total = bounds.sumOf { (_, r) -> ChronoUnit.DAYS.between(r.first, r.second) + 1 }.coerceAtLeast(1)
    val current = Planner.phase(today, s)

    Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
        bounds.forEach { (p, r) ->
            val days = ChronoUnit.DAYS.between(r.first, r.second) + 1
            Box(
                Modifier
                    .weight(days.toFloat().coerceAtLeast(1f))
                    .fillMaxHeight()
                    .padding(end = 2.dp)
                    .background(if (p == current) Sb.Beacon else Sb.Ice)
            )
        }
    }
    val elapsed = ChronoUnit.DAYS.between(start, today).coerceIn(0, total)
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth()) {
        if (elapsed > 0) Spacer(Modifier.weight(elapsed.toFloat()))
        Text("Today", style = Type.smallBold, color = Sb.Ink)
        Spacer(Modifier.weight((total - elapsed).toFloat().coerceAtLeast(0.01f)))
    }
    Spacer(Modifier.height(14.dp))
    bounds.forEach { (p, r) ->
        val now = p == current
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (now) Sb.Beacon else Sb.Ice)
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    "${p.label}, ${r.first.format(shortDate)} to ${r.second.format(shortDate)}",
                    style = if (now) Type.bodyBold else Type.body,
                    color = Sb.Ink,
                )
                Text(p.blurb, style = Type.small, color = Sb.InkSoft)
            }
        }
    }
}

@Composable
private fun Ladder(state: AppState, fam: Family, onOpen: (Int) -> Unit) {
    val fp = Planner.progressFor(state, fam.id)
    val level = fp.level.coerceIn(0, fam.ladder.lastIndex)
    Text(fam.name, style = Type.bodyBold, color = Sb.Glacier)
    Spacer(Modifier.height(6.dp))
    fam.ladder.forEachIndexed { i, v ->
        val done = i < level
        val here = i == level
        val last = i == fam.ladder.lastIndex
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(16.dp))
                .background(if (here) Sb.Ice else Color.Transparent)
                .clickable(role = Role.Button) { onOpen(i) }
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            // The rail: rungs joined by a line, like a trail on the map.
            Column(Modifier.width(28.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                PisteMark(Planner.grade(fam.id, i), size = 12.dp, filled = done || here)
                if (!last) {
                    Box(
                        Modifier
                            .padding(top = 4.dp)
                            .width(2.dp)
                            .weight(1f)
                            .background(if (done) Sb.Beacon else Sb.GlacierFaint)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    v.name,
                    style = if (here) Type.bodyBold else Type.body,
                    color = if (i > level) Sb.InkSoft else Sb.Ink,
                )
                Text(
                    when {
                        done -> "Behind you. ${v.range}"
                        here -> v.range
                        else -> "Unlocks after ${fam.ladder[i - 1].name.lowercase()}. ${v.range}"
                    },
                    style = Type.small,
                    color = Sb.InkSoft,
                )
                if (here) {
                    Spacer(Modifier.height(10.dp))
                    StepMeter(v.steps, fp.step.coerceIn(0, v.steps))
                    Spacer(Modifier.height(6.dp))
                    val dose = v.base + fp.step.coerceIn(0, v.steps) * v.increment
                    val left = v.steps - fp.step.coerceIn(0, v.steps) + 1
                    val next = fam.ladder.getOrNull(i + 1)
                    Text(
                        buildString {
                            append("Now at $dose ${v.unit}. ")
                            append(
                                if (next != null) "About $left solid ${if (left == 1) "rating" else "ratings"} to unlock ${next.name.lowercase()}."
                                else "Top of the ladder. Doses keep rising with the load dial."
                            )
                        },
                        style = Type.small,
                        color = Sb.Ink,
                    )
                }
            }
            Text("Form", style = Type.smallBold, color = Sb.PisteBlue, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun StepMeter(steps: Int, at: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (i in 0..steps) {
            Box(
                Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (i <= at) Sb.Beacon else Sb.Snow)
                    .border(1.dp, if (i <= at) Sb.Beacon else Sb.GlacierFaint, RoundedCornerShape(3.dp))
            )
        }
    }
}

/** Form demo for one rung: looping animation, how-to points, and where it sits on the ladder. */
@Composable
fun ExerciseSheet(state: AppState, ref: RungRef, onDismiss: () -> Unit) {
    val fam = Catalog[ref.familyId]
    val v = ref.variant ?: fam.ladder[ref.level.coerceIn(0, fam.ladder.lastIndex)]
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Sb.Snow) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .navigationBarsPadding()
        ) {
            DemoVideo(v, Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
            ExerciseDetails(state, fam, ref.level, ref.variant)
        }
    }
}

@Composable
fun ExerciseDetails(state: AppState, fam: Family, level: Int, override: dev.anderson.switchback.plan.Variant? = null) {
    val v = override ?: fam.ladder[level.coerceIn(0, fam.ladder.lastIndex)]
    val travelVersion = override != null && override != fam.ladder.getOrNull(level)
    Row(verticalAlignment = Alignment.CenterVertically) {
        PisteMark(Planner.grade(fam.id, level), size = 14.dp)
        Spacer(Modifier.width(10.dp))
        Text(v.name, style = Type.heading, color = Sb.Ink)
    }
    Spacer(Modifier.height(6.dp))
    Text(
        listOfNotNull(v.range, v.tempoNote, v.gear).joinToString(". ") + ".",
        style = Type.small,
        color = Sb.InkSoft,
    )
    Spacer(Modifier.height(18.dp))
    v.form.forEach { line ->
        Row(Modifier.padding(vertical = 5.dp)) {
            Box(
                Modifier
                    .padding(top = 11.dp)
                    .width(14.dp)
                    .height(2.dp)
                    .background(Sb.Beacon)
            )
            Spacer(Modifier.width(12.dp))
            Text(line, style = Type.body, color = Sb.Ink)
        }
    }
    Spacer(Modifier.height(18.dp))
    if (travelVersion) {
        Text(
            "Travel stand-in for ${fam.ladder[level.coerceIn(0, fam.ladder.lastIndex)].name.lowercase()}. Ratings while you're away don't move your ladder.",
            style = Type.small,
            color = Sb.InkSoft,
        )
        return
    }
    val current = Planner.progressFor(state, fam.id).level
    val next = fam.ladder.getOrNull(level + 1)
    val prev = fam.ladder.getOrNull(level - 1)
    Text(
        buildString {
            append("Step ${level + 1} of ${fam.ladder.size} on the ${fam.name.lowercase()} ladder.")
            if (level == current) append(" This is where you are now.")
            if (level > current) append(" Unlocks after ${prev?.name?.lowercase() ?: "the step before"}.")
            if (next != null) append(" Next: ${next.name.lowercase()}.")
        },
        style = Type.small,
        color = Sb.InkSoft,
    )
    if (v.dose == Dose.HOLD) {
        Spacer(Modifier.height(4.dp))
        Text("Holds grow five seconds per step.", style = Type.small, color = Sb.InkSoft)
    }
}
