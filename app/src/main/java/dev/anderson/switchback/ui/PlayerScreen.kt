package dev.anderson.switchback.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anderson.switchback.MainActivity
import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.FamilyProgress
import dev.anderson.switchback.data.Rating
import dev.anderson.switchback.data.Status
import dev.anderson.switchback.data.Store
import dev.anderson.switchback.notify.Reminders
import dev.anderson.switchback.plan.Dose
import dev.anderson.switchback.plan.Planner
import dev.anderson.switchback.plan.PlannedMove
import dev.anderson.switchback.plan.Session
import dev.anderson.switchback.plan.SegKind
import dev.anderson.switchback.plan.Segment
import dev.anderson.switchback.plan.Timing
import dev.anderson.switchback.voice.Coach
import dev.anderson.switchback.voice.VoiceLines
import kotlinx.coroutines.delay
import java.time.LocalDate

private class Buzzer(ctx: Context, private val enabled: Boolean) {
    private val vibrator: Vibrator? = ctx.getSystemService(Vibrator::class.java)

    fun tick() = fire(if (Build.VERSION.SDK_INT >= 29) VibrationEffect.EFFECT_TICK else -1, 12)
    fun click() = fire(if (Build.VERSION.SDK_INT >= 29) VibrationEffect.EFFECT_HEAVY_CLICK else -1, 40)

    private fun fire(predefined: Int, fallbackMs: Long) {
        val v = vibrator ?: return
        if (!enabled || !v.hasVibrator()) return
        runCatching {
            if (predefined >= 0 && Build.VERSION.SDK_INT >= 29) {
                v.vibrate(VibrationEffect.createPredefined(predefined))
            } else {
                v.vibrate(VibrationEffect.createOneShot(fallbackMs, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }
}

@Composable
fun PlayerScreen(
    state: AppState,
    store: Store,
    date: LocalDate,
    slot: Int,
    mini: Boolean,
    onExit: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val session = remember(date, slot, mini) {
        if (mini) Planner.miniSession(state, date, slot) else Planner.buildSession(state, date, slot)
    }
    val segs = remember(session) { Timing.segments(session.moves, session.rounds) }
    val buzzer = remember { Buzzer(ctx, state.settings.haptics) }

    var index by remember { mutableIntStateOf(0) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var totalMs by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    var finishedFamilies by remember { mutableStateOf<Map<String, FamilyProgress>?>(null) }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        MainActivity.inWorkout = true
        Reminders.cancel(ctx, date, slot)
        onDispose {
            view.keepScreenOn = false
            MainActivity.inWorkout = false
        }
    }

    // Leaving the app mid-set pauses the clock instead of letting it run out.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) paused = true
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val done = index >= segs.size

    val cues = remember { Cues(ctx.applicationContext) }
    DisposableEffect(cues) { onDispose { cues.release() } }
    val coach = remember { Coach(ctx.applicationContext) }
    DisposableEffect(coach) { onDispose { coach.release() } }
    val soundOn by androidx.compose.runtime.rememberUpdatedState(state.settings.sound)
    val voiceOn by androidx.compose.runtime.rememberUpdatedState(state.settings.voice)
    val tipsOn by androidx.compose.runtime.rememberUpdatedState(state.settings.voiceTips)
    LaunchedEffect(voiceOn) { if (voiceOn) coach.prepare() else coach.stop() }
    // When the coach is talking, it covers the count and the go; only the drive cue and finish chime stay.
    fun sound(c: Cue) {
        if (!soundOn) return
        if (voiceOn && c != Cue.DRIVE && c != Cue.FINISH) return
        cues.play(c)
    }
    fun speak(vararg lines: String, interrupt: Boolean = true) { if (voiceOn) coach.say(*lines, interrupt = interrupt) }

    /** What the coach says as a stretch of the session begins. */
    fun announce(i: Int) {
        val seg = segs[i]
        val v = seg.move.variant
        when (seg.kind) {
            SegKind.READY -> {
                val lines = mutableListOf<String>()
                if (session.mini && i == 0) lines += VoiceLines.MINI_START
                if (seg.moveIndex == 0) VoiceLines.ROUNDS[seg.round]?.let { lines += it }
                lines += if (i == 0) VoiceLines.FIRST else VoiceLines.NEXT
                lines += VoiceLines.name(v)
                lines += VoiceLines.dose(seg.move)
                if (v.alternating) lines += VoiceLines.alternate(v)
                // Only read the tip when there's time for it before the countdown.
                val spokenSoFar = lines.sumOf { it.length }
                if (tipsOn && seg.round == 1 && (spokenSoFar + v.cue.length) / 14f + 1.5f < seg.ms / 1000f - 3.5f) {
                    lines += VoiceLines.cue(v)
                }
                speak(*lines.toTypedArray())
            }
            SegKind.WORK -> speak(VoiceLines.GO)
            SegKind.SWITCH -> speak(VoiceLines.SWITCH)
        }
    }

    fun finish() {
        if (finishedFamilies != null) return
        val before = store.state.value.families
        finishedFamilies = before
        store.update { st ->
            Planner.logSession(st, session, if (mini) Status.MINI else Status.DONE, seconds = (totalMs / 1000).toInt())
        }
        buzzer.click()
        sound(Cue.FINISH)
        speak(if (mini) VoiceLines.FINISH_MINI else VoiceLines.FINISH)
    }

    LaunchedEffect(index, paused) {
        if (paused || index >= segs.size) return@LaunchedEffect
        val seg = segs[index]
        val v = seg.move.variant
        val limit = seg.ms
        val reps = seg.kind == SegKind.WORK && v.dose == Dose.REPS
        val tempoMs = seg.repMs
        val art = Art.moves(ctx)[v.art]
        val driveFirst = art?.let { Art.driveFirst(it) } ?: false
        val driveShare = (1f / v.tempo).coerceIn(0.2f, 0.5f)
        if (elapsedMs == 0L) {
            if (seg.kind == SegKind.WORK) sound(Cue.GO)
            announce(index)
        }
        val hold = seg.kind == SegKind.WORK && v.dose == Dose.HOLD
        val holdSecs = seg.seconds
        var last = System.nanoTime()
        var lastWhole = (elapsedMs / 1000).toInt()
        var lastRep = (elapsedMs / tempoMs).toInt()
        var wasDrive = true
        while (elapsedMs < limit) {
            delay(30)
            val now = System.nanoTime()
            val step = (now - last) / 1_000_000
            last = now
            elapsedMs += step
            totalMs += step
            if (reps) {
                // A tick at the start of each rep; for lower-first moves a lighter cue when it's time to drive up.
                val rep = (elapsedMs / tempoMs).toInt()
                if (rep != lastRep && elapsedMs < limit) {
                    lastRep = rep
                    buzzer.tick()
                    sound(Cue.TICK)
                    // Count each finished rep out loud; flag the final one as it starts.
                    when {
                        rep == seg.reps - 1 -> speak(VoiceLines.LAST)
                        rep in 1 until seg.reps && rep <= VoiceLines.MAX_COUNT -> speak(VoiceLines.count(rep))
                    }
                }
                val within = (elapsedMs % tempoMs).toFloat() / tempoMs
                val inDrive = !driveFirst && within >= 1f - driveShare
                if (inDrive && !wasDrive) sound(Cue.DRIVE)
                wasDrive = inDrive
            } else {
                val whole = (elapsedMs / 1000).toInt()
                if (whole != lastWhole) {
                    lastWhole = whole
                    val left = seg.seconds - whole
                    if (left in 1..3) {
                        buzzer.tick()
                        sound(Cue.COUNT)
                        speak(VoiceLines.COUNTDOWN[3 - left])
                    } else if (hold && holdSecs >= 20 && whole == holdSecs / 2 && left > 10) {
                        speak(VoiceLines.HALF)
                    } else if (hold && holdSecs >= 25 && left == 10) {
                        speak(VoiceLines.TEN)
                    }
                }
            }
        }
        if (seg.kind == SegKind.WORK) {
            buzzer.click()
            if (index < segs.lastIndex) sound(Cue.DONE)
        }
        elapsedMs = 0
        index += 1
    }

    LaunchedEffect(paused) { if (paused) coach.stop() }

    LaunchedEffect(done) { if (done) finish() }

    BackHandler(enabled = !done) { confirmExit = true }

    if (done) {
        FinishScreen(
            state = state,
            session = session,
            onSave = { ratings ->
                val before = finishedFamilies
                if (!mini && before != null) {
                    store.update { st ->
                        Planner.logSession(st.copy(families = before), session, Status.DONE, ratings, (totalMs / 1000).toInt())
                    }
                }
                onExit()
            },
        )
        return
    }

    PlayerBody(
        voiceOn = state.settings.voice,
        onToggleVoice = { store.update { it.copy(settings = it.settings.copy(voice = !it.settings.voice)) } },
        soundOn = state.settings.sound,
        onToggleSound = { store.update { it.copy(settings = it.settings.copy(sound = !it.settings.sound)) } },
        session = session,
        segs = segs,
        index = index,
        elapsedMs = elapsedMs,
        paused = paused,
        onPause = { paused = !paused },
        onNext = {
            elapsedMs = 0
            index += 1
        },
        onClose = { confirmExit = true },
    )

    if (confirmExit) {
        val enough = totalMs >= 45_000
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            containerColor = Sb.Snow,
            title = { Text("End this session?", style = Type.heading, color = Sb.Ink) },
            text = {
                Text(
                    if (enough) "You've done ${totalMs / 1000} seconds. That's enough to log it as the 60-second version and keep your chain."
                    else "Nothing is logged yet. The session stays open on today's list.",
                    style = Type.body,
                    color = Sb.Ink,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmExit = false }) { Text("Keep going", style = Type.bodyBold, color = Sb.Ink) }
            },
            dismissButton = {
                Row {
                    if (enough) {
                        TextButton(onClick = {
                            store.update { st -> Planner.logSession(st, session.copy(mini = true), Status.MINI, seconds = (totalMs / 1000).toInt()) }
                            onExit()
                        }) { Text("Log 60 seconds", style = Type.body, color = Sb.Ink) }
                    }
                    TextButton(onClick = onExit) { Text("End", style = Type.body, color = Sb.InkSoft) }
                }
            },
        )
    }
}

@Composable
private fun SegmentView(seg: Segment, elapsedMs: Long, next: Segment?, paused: Boolean = false, segIndex: Int = 0) {
    val v = seg.move.variant
    val art = Art.moves(LocalContext.current)[v.art]
    val remaining = (seg.seconds - (elapsedMs / 1000).toInt()).coerceAtLeast(0)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        when (seg.kind) {
            SegKind.READY -> {
                DemoVideo(v, Modifier.height(240.dp), paused = paused, speed = if (v.dose == Dose.REPS) v.tempo / v.pace else 1f)
                Spacer(Modifier.height(12.dp))
                Text("Next up", style = Type.smallBold, color = Sb.Glacier)
                Spacer(Modifier.height(4.dp))
                Text(v.name, style = Type.title, color = Sb.Snow, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PisteMark(seg.move.grade, size = 14.dp, onDark = true)
                    Spacer(Modifier.width(10.dp))
                    Text(seg.move.doseLabel, style = Type.lead, color = Sb.Snow)
                }
                Spacer(Modifier.height(16.dp))
                Text(v.cue, style = Type.body, color = Sb.Ice)
                v.gear?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("Grab: $it", style = Type.small, color = Sb.GlacierFaint)
                }
                Spacer(Modifier.height(32.dp))
                Text("$remaining", style = Type.hero, color = Sb.Beacon)
            }
            SegKind.SWITCH -> {
                Text("Switch sides", style = Type.hero, color = Sb.Snow)
                Spacer(Modifier.height(16.dp))
                Text("$remaining", style = Type.giant, color = Sb.Beacon)
            }
            SegKind.WORK -> {
                val tempoMsArt = seg.repMs
                val withinArt = (elapsedMs % tempoMsArt).toFloat() / tempoMsArt
                // Alternating clips hold two reps (one per side), so they restart every other rep.
                val repIndex = if (v.dose == Dose.REPS) (elapsedMs / tempoMsArt).toInt() / (if (v.alternating) 2 else 1) else 0
                if (Demos.has(LocalContext.current, v)) {
                    DemoVideo(v, Modifier.height(220.dp), repKey = "$segIndex-$repIndex", paused = paused, speed = v.tempo * 1000f / seg.repMs)
                } else {
                    MoveArt(
                        v,
                        Modifier.fillMaxWidth().height(180.dp),
                        night = true,
                        time = if (v.dose == Dose.REPS && art != null) Art.repTime(art, withinArt, v.tempo) else null,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(v.name, style = Type.title, color = Sb.Snow, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (v.alternating) {
                    Text(
                        if (v.sideWord == "arm") "Alternate arms, ${seg.move.dose} each" else "Alternate sides, ${seg.move.dose} each",
                        style = Type.body,
                        color = Sb.GlacierFaint,
                    )
                } else if (seg.move.sides > 1) {
                    Text(if (seg.side == 1) "First side" else "Second side", style = Type.body, color = Sb.GlacierFaint)
                }
                Spacer(Modifier.height(12.dp))
                if (v.dose == Dose.HOLD) {
                    Text("$remaining", style = Type.giant, color = Sb.Snow)
                    Text("seconds left", style = Type.body, color = Sb.GlacierFaint)
                } else {
                    val tempoMs = seg.repMs
                    val rep = ((elapsedMs / tempoMs) + 1).toInt().coerceAtMost(seg.reps)
                    val within = (elapsedMs % tempoMs).toFloat() / tempoMs
                    val drive = (1f / v.tempo).coerceIn(0.2f, 0.5f)
                    val driveFirst = art?.let { Art.driveFirst(it) } ?: false
                    val inDrive = if (driveFirst) within < drive else within >= 1f - drive
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$rep", style = Type.giant, color = Sb.Snow)
                        Text(" of ${seg.reps}", style = Type.lead, color = Sb.GlacierFaint, modifier = Modifier.padding(bottom = 22.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    TempoBar(within)
                    Spacer(Modifier.height(8.dp))
                    Text(if (inDrive) "Drive" else "Control", style = Type.bodyBold, color = Sb.Snow)
                }
                Spacer(Modifier.height(20.dp))
                Text(v.cue, style = Type.body, color = Sb.Ice)
                next?.takeIf { it.kind == SegKind.READY }?.let {
                    Spacer(Modifier.height(16.dp))
                    Text("Then: ${it.move.variant.name}", style = Type.small, color = Sb.GlacierFaint)
                }
            }
        }
    }
}

@Composable
private fun TempoBar(fraction: Float) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Sb.Glacier.copy(alpha = 0.3f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0.001f, 1f))
                .height(6.dp)
                .background(Sb.Beacon)
        )
    }
}

@Composable
internal fun FinishScreen(state: AppState, session: Session, onSave: (Map<String, Rating>) -> Unit) {
    val ratings = remember { mutableStateMapOf<String, Rating>() }
    val chain = Planner.chain(state, session.date)
    val daysLeft = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), Planner.trip(state.settings))

    Column(
        Modifier
            .fillMaxSize()
            .background(Sb.Snow)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        Text(if (session.mini) "Chain kept." else "Logged.", style = Type.hero, color = Sb.Ink)
        Spacer(Modifier.height(12.dp))
        Text(
            buildString {
                append(if (chain == 1) "Chain of 1." else "Chain of $chain.")
                Planner.countdown(state.settings)?.let { append(" $it") }
            },
            style = Type.lead,
            color = Sb.Ink,
        )

        if (!session.mini) {
            Spacer(Modifier.height(36.dp))
            Text("How did each one feel?", style = Type.heading, color = Sb.Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                if (session.moves.any { it.travel }) "Easy moves you up faster, brutal steps you back. Travel versions don't move your ladders."
                else "Easy moves you up faster, brutal steps you back. Leave it on solid if it felt about right.",
                style = Type.small,
                color = Sb.InkSoft,
            )
            Spacer(Modifier.height(20.dp))
            session.moves.forEach { m ->
                val current = ratings[m.familyId] ?: Rating.SOLID
                Text(m.variant.name, style = Type.bodyBold, color = Sb.Ink)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Rating.entries.forEach { r ->
                        val selected = r == current
                        Row(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(22.dp))
                                .background(if (selected) Sb.Ice else Color.Transparent)
                                .border(if (selected) 2.dp else 1.dp, if (selected) Sb.Ink else Sb.GlacierFaint, RoundedCornerShape(22.dp))
                                .clickable(role = Role.RadioButton) { ratings[m.familyId] = r }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PisteMark(r.grade(), size = 12.dp, filled = selected)
                            Spacer(Modifier.width(8.dp))
                            Text(r.label(), style = if (selected) Type.smallBold else Type.small, color = Sb.Ink)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
        Spacer(Modifier.height(20.dp))
        BeaconButton("Save", { onSave(ratings.toMap()) }, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun PlayerBody(
    session: Session,
    segs: List<Segment>,
    index: Int,
    elapsedMs: Long,
    paused: Boolean,
    onPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    soundOn: Boolean = false,
    onToggleSound: () -> Unit = {},
    voiceOn: Boolean = false,
    onToggleVoice: () -> Unit = {},
) {
    val seg = segs[index]
    val progress = (index + elapsedMs / seg.ms.coerceAtLeast(1).toFloat()) / segs.size

    Box(
        Modifier
            .fillMaxSize()
            .background(Sb.Night)
    ) {
        ClimbRings(progress, Modifier.fillMaxSize())
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (session.mini) "60-second version" else "Round ${seg.round} of ${session.rounds}, move ${seg.moveIndex + 1} of ${session.moves.size}",
                    style = Type.small,
                    color = Sb.GlacierFaint,
                    modifier = Modifier.weight(1f),
                )
                ToggleChip(if (voiceOn) "Voice on" else "Voice off", voiceOn, onToggleVoice)
                Spacer(Modifier.width(8.dp))
                ToggleChip(if (soundOn) "Sound on" else "Sound off", soundOn, onToggleSound)
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "End session", tint = Sb.Snow)
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    targetState = index,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "segment",
                ) { i ->
                    val sg = segs.getOrNull(i) ?: return@AnimatedContent
                    SegmentView(sg, if (i == index) elapsedMs else 0L, segs.getOrNull(i + 1), paused, i)
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuietButton(
                    if (paused) "Resume" else "Pause",
                    onPause,
                    modifier = Modifier.weight(1f),
                    color = Sb.Snow,
                    outline = Sb.Glacier,
                )
                BeaconButton(
                    text = when (seg.kind) {
                        SegKind.READY -> "Go"
                        SegKind.SWITCH -> "Go"
                        SegKind.WORK -> if (index == segs.lastIndex) "Finish" else "Done"
                    },
                    onClick = onNext,
                    modifier = Modifier.weight(1.4f),
                )
            }
        }
    }

}

@Composable
private fun ToggleChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (on) Sb.Glacier.copy(alpha = 0.35f) else Color.Transparent)
            .border(1.dp, Sb.Glacier, RoundedCornerShape(16.dp))
            .clickable(role = Role.Switch, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, style = Type.smallBold, color = if (on) Sb.Snow else Sb.GlacierFaint, maxLines = 1)
    }
}
