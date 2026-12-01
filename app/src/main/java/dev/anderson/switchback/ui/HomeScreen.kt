package dev.anderson.switchback.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.Status
import dev.anderson.switchback.data.Store
import dev.anderson.switchback.data.slotKey
import dev.anderson.switchback.notify.ActionReceiver
import dev.anderson.switchback.notify.Reminders
import dev.anderson.switchback.plan.AdviceAction
import dev.anderson.switchback.plan.Planner
import dev.anderson.switchback.plan.Session
import dev.anderson.switchback.plan.SlotState
import dev.anderson.switchback.plan.SlotView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

private val clockFmt = DateTimeFormatter.ofPattern("h:mm")
private val clockAmPm = DateTimeFormatter.ofPattern("h:mm a")
private val monthDay = DateTimeFormatter.ofPattern("MMMM d")
private val shortMonthDay = DateTimeFormatter.ofPattern("MMM d")

fun formatDuration(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return if (s == 0) "$m min" else "$m:${s.toString().padStart(2, '0')}"
}

@Composable
fun rememberNow(): LocalDateTime {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val now by produceState(LocalDateTime.now(), lifecycle) {
        // Refresh right away when the app comes back (it may be a new day), then every 30 seconds while visible.
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                value = LocalDateTime.now()
                delay(30_000)
            }
        }
    }
    return now
}

@Composable
fun HomeScreen(
    state: AppState,
    store: Store,
    onStart: (LocalDate, Int, Boolean) -> Unit,
    onSettings: () -> Unit,
    onPath: () -> Unit = {},
    onStats: () -> Unit = {},
) {
    val now = rememberNow()
    val today = now.toLocalDate()
    val s = state.settings
    val climb = remember(state, now) { Planner.climb(state, now) }
    val chain = remember(state, today) { Planner.chain(state, today) }
    val phase = Planner.phase(today, s)
    val slots = remember(state, now) { Planner.day(state, today, now) }
    var skipTarget by remember { mutableStateOf<SlotView?>(null) }
    var demo by remember { mutableStateOf<RungRef?>(null) }
    var expandedSlot by remember(today) { mutableStateOf<Int?>(null) }
    var pickingTravel by remember { mutableStateOf(false) }
    val appContext = LocalContext.current.applicationContext

    Column(
        Modifier
            .fillMaxSize()
            .background(Sb.Snow)
            .verticalScroll(rememberScrollState())
    ) {
        Box(Modifier.fillMaxWidth().height(380.dp)) {
            TopoMap(
                progress = climb.progress,
                expected = climb.expected,
                weeks = climb.weeks,
                summitLabel = Planner.summitLabel(s),
                modifier = Modifier.fillMaxSize(),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 24.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(phase.label, style = Type.smallBold, color = Sb.Glacier, modifier = Modifier.weight(1f))
                IconButton(onClick = onSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Settings", tint = Sb.Ink)
                }
            }
        }

        Column(Modifier.padding(horizontal = 24.dp)) {
            Text(statusLine(state, chain, today), style = Type.lead, color = Sb.Ink)
            Spacer(Modifier.height(8.dp))
            Text(
                if (Planner.goalOver(s, today)) "Finished that climb with ${climb.done} of ${climb.total} sessions done."
                else paceLine(climb),
                style = Type.small,
                color = Sb.InkSoft,
            )
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                QuietButton("Your path", onPath)
                QuietButton("Stats", onStats)
                if (!Planner.traveling(state, today)) QuietButton("Traveling?", { pickingTravel = true })
            }
            if (Planner.traveling(state, today)) {
                Spacer(Modifier.height(24.dp))
                TravelNotice(state, store)
            }

            Planner.advice(state, today)?.let { advice ->
                Spacer(Modifier.height(24.dp))
                Notice(
                    text = advice.text,
                    accept = advice.accept,
                    onAccept = {
                        store.update { st ->
                            when (advice.action) {
                                AdviceAction.EASE -> st.copy(easeUntil = Planner.nextMonday(today).toString())
                                AdviceAction.PUSH -> st.copy(dial = 1.15f)
                                AdviceAction.REST -> st.copy(easeUntil = maxOf(st.easeUntil ?: "", today.toString()))
                            }.copy(dismissedAdvice = st.dismissedAdvice + advice.id)
                        }
                    },
                    onDismiss = { store.update { it.copy(dismissedAdvice = it.dismissedAdvice + advice.id) } },
                )
            }

            if (Planner.goalOver(s, today) && state.goalHandled != s.tripDate) {
                Spacer(Modifier.height(24.dp))
                WhatsNext(state, store, today)
            }

            if (!Reminders.canPost(appContext)) {
                Spacer(Modifier.height(24.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Sb.Ice)
                        .padding(20.dp)
                ) {
                    Text("Reminders are off, so sessions can't find you.", style = Type.bodyBold, color = Sb.Ink)
                    Spacer(Modifier.height(14.dp))
                    NotificationPermissionButton()
                }
            }

            UpdateNotice()

            if (Planner.needsCheckIn(state, today)) {
                Spacer(Modifier.height(24.dp))
                CheckIn(state, store, today)
            }

            Spacer(Modifier.height(36.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                    style = Type.title,
                    color = Sb.Ink,
                )
                Spacer(Modifier.width(12.dp))
                Text(today.format(monthDay), style = Type.small, color = Sb.InkSoft, modifier = Modifier.padding(bottom = 6.dp))
            }
            Spacer(Modifier.height(12.dp))

            if (slots.isEmpty()) {
                ClosedDay(state, today)
            } else {
                slots.forEach { slot ->
                    val pending = slot.record == null && slot.date == today
                    SlotRow(
                        state = state,
                        view = slot,
                        now = now,
                        expanded = pending && (expandedSlot?.let { it == slot.slot } ?: (slot.state == SlotState.OPEN)),
                        onExpand = { if (pending) expandedSlot = slot.slot },
                        onStart = { mini -> onStart(slot.date, slot.slot, mini) },
                        onSnooze = { ActionReceiver.snooze(appContext, slot.date, slot.slot) },
                        onSkip = { skipTarget = slot },
                        onDemo = { demo = it },
                    )
                }
            }

            Spacer(Modifier.height(40.dp))
            WeekStrip(state, today)
            Spacer(Modifier.height(40.dp))
            LoadDial(state, store, today)
            Spacer(Modifier.height(48.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    demo?.let { ref -> ExerciseSheet(state, ref) { demo = null } }

    if (pickingTravel) {
        DateDialog(today.plusDays(7), onDismiss = { pickingTravel = false }, title = "When are you back with your equipment?") { picked ->
            pickingTravel = false
            if (!picked.isBefore(today)) store.update { it.copy(travelUntil = picked.minusDays(1).coerceAtLeast(today).toString()) }
        }
    }

    skipTarget?.let { target ->
        SkipSheet(
            state = state,
            view = target,
            chain = chain,
            onDismiss = { skipTarget = null },
            onSnooze = {
                ActionReceiver.snooze(appContext, target.date, target.slot)
                skipTarget = null
            },
            onMini = {
                skipTarget = null
                onStart(target.date, target.slot, true)
            },
            onSkip = { reason ->
                store.update { st ->
                    Planner.logSession(st, Planner.buildSession(st, target.date, target.slot), Status.SKIPPED, reason = reason)
                }
                Reminders.cancel(appContext, target.date, target.slot)
                skipTarget = null
            },
            onFreezeDay = {
                store.update { st ->
                    var next = st
                    Planner.day(st, target.date).filter { it.record == null }.forEach { v ->
                        next = Planner.logSession(next, Planner.buildSession(next, v.date, v.slot), Status.FROZEN, reason = "Sick or away")
                    }
                    next
                }
                Planner.day(state, target.date).forEach { Reminders.cancel(appContext, it.date, it.slot) }
                skipTarget = null
            },
        )
    }
}

private fun statusLine(state: AppState, chain: Int, today: LocalDate): String {
    val chainText = when {
        chain == 0 -> "Start a chain today."
        chain == 1 -> "Chain of 1."
        else -> "Chain of $chain."
    }
    val goal = Planner.countdown(state.settings, today)
        ?: if (state.settings.goal == dev.anderson.switchback.data.Goal.SKI) "Back from the mountain." else "Block complete."
    return "$chainText $goal"
}

private fun paceLine(climb: dev.anderson.switchback.plan.Climb): String {
    val diff = climb.done - (climb.expected * climb.total).roundToInt()
    val pace = when {
        diff > 0 -> "$diff ahead of the calendar"
        diff < 0 -> "${-diff} behind the calendar"
        else -> "right on the calendar"
    }
    return "${climb.done} of ${climb.total} sessions done, $pace. The hollow ring on the map marks where the calendar is."
}

@Composable
private fun Notice(text: String, accept: String, onAccept: () -> Unit, onDismiss: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Sb.Ice)
            .padding(20.dp)
    ) {
        Text(text, style = Type.body, color = Sb.Ink)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BeaconButton(accept, onAccept)
            QuietButton("Not now", onDismiss, modifier = Modifier.align(Alignment.CenterVertically))
        }
    }
}

@Composable
private fun CheckIn(state: AppState, store: Store, today: LocalDate) {
    val week = Planner.weekKey(today)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Sb.Ice)
            .padding(20.dp)
    ) {
        Text("How's the schedule going this week?", style = Type.bodyBold, color = Sb.Ink)
        Spacer(Modifier.height(4.dp))
        Text("Your answer sets next week's load.", style = Type.small, color = Sb.InkSoft)
        Spacer(Modifier.height(16.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            QuietButton("Too much", {
                store.update { st ->
                    st.copy(
                        dial = (st.dial - 0.1f).coerceAtLeast(0.8f),
                        settings = if (st.settings.times.size > 2) setSessionCount(st.settings, 2) else st.settings,
                        checkIns = st.checkIns + week,
                    )
                }
            })
            QuietButton("About right", { store.update { it.copy(checkIns = it.checkIns + week) } })
            QuietButton("I want more", {
                store.update { st ->
                    val three = st.settings.times.size >= 3
                    st.copy(
                        dial = if (three) (st.dial + 0.1f).coerceAtMost(1.2f) else st.dial,
                        settings = if (three) st.settings else setSessionCount(st.settings, 3),
                        checkIns = st.checkIns + week,
                    )
                }
            })
        }
    }
}

@Composable
private fun ClosedDay(state: AppState, today: LocalDate) {
    var d = today.plusDays(1)
    var guard = 0
    while (Planner.slotsFor(d, state.settings).isEmpty() && guard < 14) {
        d = d.plusDays(1)
        guard++
    }
    val first = Planner.slotsFor(d, state.settings).firstOrNull()
    val type = if (first != null) Planner.sessionType(d, 0, state.settings).title else null
    val reason = when {
        Planner.onTrip(today, state.settings) -> "You're on the mountain. No sessions this week."
        today.dayOfWeek == DayOfWeek.SUNDAY -> "Lifts are closed on Sundays."
        else -> "No sessions today."
    }
    Text(reason, style = Type.lead, color = Sb.Ink)
    if (first != null && type != null) {
        Spacer(Modifier.height(6.dp))
        Text(
            "Rest is part of the plan. Next up: ${type.lowercase()} on ${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())} at ${first.format(clockAmPm)}.",
            style = Type.body,
            color = Sb.InkSoft,
        )
    }
}

@Composable
private fun SlotRow(
    state: AppState,
    view: SlotView,
    now: LocalDateTime,
    onStart: (Boolean) -> Unit,
    onSnooze: () -> Unit,
    onSkip: () -> Unit,
    onDemo: (RungRef) -> Unit,
    expanded: Boolean,
    onExpand: () -> Unit,
) {
    val session = remember(state, view.date, view.slot) { Planner.buildSession(state, view.date, view.slot) }
    val open = expanded
    val snoozeEnd = state.snoozes[slotKey(view.date.toString(), view.slot)]
        ?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }
        ?.takeIf { it.isAfter(now) }

    val statusText = when (view.state) {
        SlotState.DONE -> "Done"
        SlotState.MINI -> "60 seconds"
        SlotState.SKIPPED -> "Skipped"
        SlotState.FROZEN -> "Paused"
        SlotState.MISSED -> "Missed"
        SlotState.OPEN, SlotState.UPCOMING -> when {
            snoozeEnd != null -> "Snoozed to ${snoozeEnd.toLocalTime().format(clockFmt)}"
            view.date.isAfter(now.toLocalDate()) -> "Later"
            !now.toLocalTime().isBefore(view.time) -> "Due now"
            view.state == SlotState.OPEN -> "Up next"
            else -> "Later"
        }
    }
    val finished = view.state == SlotState.DONE || view.state == SlotState.MINI
    val dim = view.state == SlotState.SKIPPED || view.state == SlotState.FROZEN || view.state == SlotState.MISSED

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (open) Sb.Ice else Color.Transparent)
            .clickable(enabled = !open && view.record == null, role = Role.Button, onClick = onExpand)
            .padding(horizontal = if (open) 18.dp else 0.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                view.time.format(clockFmt),
                style = Type.numeral,
                color = if (dim) Sb.GlacierFaint else Sb.Ink,
                modifier = Modifier.width(92.dp),
            )
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(session.type.title, style = Type.bodyBold, color = if (dim) Sb.InkSoft else Sb.Ink)
                    Spacer(Modifier.width(8.dp))
                    PisteMark(session.grade, size = 12.dp)
                }
                Text(
                    "${session.moves.size} moves, ${formatDuration(session.seconds)}",
                    style = Type.small,
                    color = Sb.InkSoft,
                )
                view.record?.takeIf { it.hrAvg > 0 }?.let { r ->
                    Text(
                        "Heart rate ${r.hrAvg} average, ${r.hrMax} peak",
                        style = Type.small,
                        color = Sb.InkSoft,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (finished) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Sb.Beacon))
                    Spacer(Modifier.width(6.dp))
                }
                Text(statusText, style = Type.smallBold, color = if (open) Sb.Ink else Sb.InkSoft)
            }
        }

        if (open) {
            Spacer(Modifier.height(16.dp))
            session.moves.forEach { m ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { onDemo(RungRef(m.familyId, m.level, if (m.travel) m.variant else null)) }
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(92.dp)) { PisteMark(m.grade, size = 12.dp) }
                    Column(Modifier.weight(1f)) {
                        Text(m.variant.name, style = Type.body, color = Sb.Ink)
                        Text(if (m.travel) "Travel version. See how" else "See how", style = Type.smallBold, color = Sb.PisteBlue)
                    }
                    Text(m.doseLabel, style = Type.small, color = Sb.InkSoft)
                }
            }
            if (session.rounds > 1) {
                Text(
                    "Twice through" + if (session.rounds == 3) ", then once more" else "",
                    style = Type.small,
                    color = Sb.InkSoft,
                    modifier = Modifier.padding(start = 92.dp, top = 4.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            BeaconButton(
                if (now.toLocalTime().isBefore(view.time)) "Start early" else "Start",
                { onStart(false) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                QuietButton("60 sec", { onStart(true) })
                QuietButton("Snooze", onSnooze)
                QuietButton("Skip", onSkip, color = Sb.InkSoft)
            }
        }
    }
}

@Composable
private fun WeekStrip(state: AppState, today: LocalDate) {
    val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
    Text("This week", style = Type.heading, color = Sb.Ink)
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (i in 0..6) {
            val d = monday.plusDays(i.toLong())
            val views = Planner.day(state, d)
            val isToday = d == today
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(40.dp)) {
                Text(
                    d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2),
                    style = if (isToday) Type.smallBold else Type.small,
                    color = if (isToday) Sb.Ink else Sb.InkSoft,
                )
                Spacer(Modifier.height(8.dp))
                if (views.isEmpty()) {
                    Box(Modifier.width(16.dp).height(2.dp).background(Sb.GlacierFaint))
                    Spacer(Modifier.height(4.dp))
                    Text("Rest", style = Type.small, color = Sb.GlacierFaint)
                } else {
                    views.forEach { v ->
                        val (fill, ring) = when (v.state) {
                            SlotState.DONE -> Sb.Beacon to Sb.Beacon
                            SlotState.MINI, SlotState.FROZEN -> Sb.Glacier to Sb.Glacier
                            SlotState.MISSED, SlotState.SKIPPED -> Color.Transparent to Sb.InkSoft
                            else -> Color.Transparent to Sb.GlacierFaint
                        }
                        Box(
                            Modifier
                                .padding(vertical = 3.dp)
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(fill)
                                .border(1.5.dp, ring, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (v.state == SlotState.MISSED || v.state == SlotState.SKIPPED) {
                                Box(Modifier.size(width = 10.dp, height = 1.5.dp).background(Sb.InkSoft))
                            }
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(
        "Orange is done, blue is the 60-second version or a paused day, a slash is missed or skipped.",
        style = Type.small,
        color = Sb.InkSoft,
    )
}

@Composable
private fun LoadDial(state: AppState, store: Store, today: LocalDate) {
    val easing = state.easeUntil?.let { runCatching { !today.isAfter(LocalDate.parse(it)) }.getOrDefault(false) } ?: false
    val options = listOf(0.8f to "Ease off", 1f to "Steady", 1.15f to "Push me")
    val current = options.minByOrNull { kotlin.math.abs(it.first - state.dial) }!!.first
    Text("Load", style = Type.heading, color = Sb.Ink)
    Spacer(Modifier.height(6.dp))
    Text(
        "Your ratings move each exercise up or down on its own. This dial scales everything on top of that.",
        style = Type.small,
        color = Sb.InkSoft,
    )
    Spacer(Modifier.height(16.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .border(1.5.dp, Sb.Ink, RoundedCornerShape(28.dp))
    ) {
        options.forEach { (value, label) ->
            val selected = value == current
            Box(
                Modifier
                    .weight(1f)
                    .background(if (selected) Sb.Ink else Color.Transparent)
                    .clickable(role = Role.RadioButton) {
                        store.update { it.copy(dial = value, easeUntil = if (value > 0.8f) null else it.easeUntil) }
                    }
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Type.smallBold, color = if (selected) Sb.Snow else Sb.Ink, textAlign = TextAlign.Center)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    val caption = when {
        easing -> "Lightened until ${LocalDate.parse(state.easeUntil!!).format(monthDay)}. Every session is about 20% shorter."
        current < 1f -> "About 20% less per exercise. Good for busy or sore weeks."
        current > 1f -> "About 15% more per exercise, and a third round when it still fits in five minutes."
        else -> "Doses follow your ratings."
    }
    Text(caption, style = Type.small, color = Sb.InkSoft)
}

@Composable
private fun SkipSheet(
    state: AppState,
    view: SlotView,
    chain: Int,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit,
    onMini: () -> Unit,
    onSkip: (String) -> Unit,
    onFreezeDay: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var reason by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Sb.Snow) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp).navigationBarsPadding()) {
            Text("Skip the ${view.time.format(clockFmt)} session?", style = Type.heading, color = Sb.Ink)
            Spacer(Modifier.height(8.dp))
            Text(
                if (chain > 0) "Skipping ends your chain of $chain." else "Skips count against your week.",
                style = Type.body,
                color = Sb.InkSoft,
            )
            Spacer(Modifier.height(20.dp))
            Text("What's going on?", style = Type.bodyBold, color = Sb.Ink)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("In a meeting", "Sore", "Sick or away", "Not feeling it").forEach { r ->
                    val selected = reason == r
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selected) Sb.Ink else Color.Transparent)
                            .border(1.5.dp, if (selected) Sb.Ink else Sb.GlacierFaint, RoundedCornerShape(20.dp))
                            .clickable(role = Role.RadioButton) { reason = r }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(r, style = Type.smallBold, color = if (selected) Sb.Snow else Sb.Ink)
                    }
                }
            }
            val r = reason
            if (r != null) {
                Spacer(Modifier.height(24.dp))
                when (r) {
                    "In a meeting" -> {
                        Text("Snoozing keeps the session open and nudges you again in 15 minutes.", style = Type.body, color = Sb.Ink)
                        Spacer(Modifier.height(14.dp))
                        BeaconButton("Snooze 15 minutes", onSnooze, Modifier.fillMaxWidth())
                    }
                    "Sick or away" -> {
                        Text("Pausing marks the rest of today as a rest day. Your chain stays intact.", style = Type.body, color = Sb.Ink)
                        Spacer(Modifier.height(14.dp))
                        BeaconButton("Pause today", onFreezeDay, Modifier.fillMaxWidth())
                    }
                    else -> {
                        Text(
                            if (r == "Sore") "One easy minute helps soreness more than sitting still, and it keeps the chain."
                            else "Do one minute. It counts for the chain, and most days one minute turns into the whole thing.",
                            style = Type.body,
                            color = Sb.Ink,
                        )
                        Spacer(Modifier.height(14.dp))
                        BeaconButton("Do 60 seconds instead", onMini, Modifier.fillMaxWidth())
                    }
                }
                if (r != "Sick or away") {
                    Spacer(Modifier.height(12.dp))
                    HoldToConfirm("Hold to skip anyway", onConfirmed = { onSkip(r) })
                }
            }
        }
    }
}

@Composable
private fun UpdateNotice() {
    val ctx = LocalContext.current.applicationContext
    val st by dev.anderson.switchback.update.Updater.state.collectAsStateWithLifecycle()
    val text = when (val u = st) {
        is dev.anderson.switchback.update.UpdateState.Ready -> "Version 1.${u.build} is ready. It installs when you leave the app."
        is dev.anderson.switchback.update.UpdateState.NeedsPermission -> "Version 1.${u.build} is ready, but Switchback needs permission to install updates."
        else -> return
    }
    Spacer(Modifier.height(24.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Sb.Ice)
            .padding(20.dp)
    ) {
        Text(text, style = Type.body, color = Sb.Ink)
        Spacer(Modifier.height(14.dp))
        if (st is dev.anderson.switchback.update.UpdateState.Ready) {
            BeaconButton("Install now", { dev.anderson.switchback.update.Updater.installIfReady(ctx) })
        } else {
            BeaconButton("Allow app updates", {
                runCatching {
                    ctx.startActivity(
                        android.content.Intent(
                            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            android.net.Uri.parse("package:${ctx.packageName}"),
                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            })
        }
    }
}

/** After the trip (or a strength block): pick what comes next. */
@Composable
private fun WhatsNext(state: AppState, store: Store, today: LocalDate) {
    val s = state.settings
    var pickingTrip by remember { mutableStateOf(false) }
    val blockStart = Planner.start(s)
    val past = remember(state) { dev.anderson.switchback.plan.Stats.past(state) }
    val inBlock = past.filter { !it.date.isBefore(blockStart) && it.date.isBefore(Planner.trip(s)) }
    val showed = inBlock.count { it.showedUp }
    val counted = inBlock.count { !it.paused }
    val ski = s.goal == dev.anderson.switchback.data.Goal.SKI

    fun startBlock(goal: dev.anderson.switchback.data.Goal, end: LocalDate) {
        store.update { st ->
            st.copy(
                settings = st.settings.copy(
                    goal = goal,
                    startDate = today.toString(),
                    tripDate = end.toString(),
                    originDate = Planner.origin(st.settings).toString(),
                ),
                goalHandled = st.settings.tripDate,
            )
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Sb.Ice)
            .padding(20.dp)
    ) {
        Text(if (ski) "You made it to first chair." else "Block complete.", style = Type.heading, color = Sb.Ink)
        Spacer(Modifier.height(8.dp))
        Text(
            buildString {
                if (counted > 0) append("You showed up for $showed of $counted sessions. ")
                append("Every exercise keeps its level. What's next?")
            },
            style = Type.body,
            color = Sb.Ink,
        )
        Spacer(Modifier.height(16.dp))
        BeaconButton("Start an 8-week strength block", {
            startBlock(dev.anderson.switchback.data.Goal.STRENGTH, today.plusWeeks(8))
        }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            QuietButton("Plan another ski trip", { pickingTrip = true })
            QuietButton("Keep it steady", { store.update { it.copy(goalHandled = it.settings.tripDate) } })
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Keep it steady stays on maintenance: three kinds of session in rotation, no end date.",
            style = Type.small,
            color = Sb.InkSoft,
        )
    }
    if (pickingTrip) {
        DateDialog(today.plusWeeks(8), onDismiss = { pickingTrip = false }) { picked ->
            pickingTrip = false
            if (picked.isAfter(today)) startBlock(dev.anderson.switchback.data.Goal.SKI, picked)
        }
    }
}

@Composable
private fun TravelNotice(state: AppState, store: Store) {
    val until = state.travelUntil?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Sb.Ice)
            .padding(20.dp)
    ) {
        Text("Travel mode through ${until.format(monthDay)}.", style = Type.bodyBold, color = Sb.Ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "Anything that needs the bar or dumbbells swaps for a towel, door or bodyweight version. Your ladders hold where they are until you're back.",
            style = Type.small,
            color = Sb.InkSoft,
        )
        Spacer(Modifier.height(14.dp))
        QuietButton("I'm back home", { store.update { it.copy(travelUntil = null) } })
    }
}
