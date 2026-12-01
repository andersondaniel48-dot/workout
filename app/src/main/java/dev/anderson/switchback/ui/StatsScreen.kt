package dev.anderson.switchback.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.Rating
import dev.anderson.switchback.plan.Best
import dev.anderson.switchback.plan.DayMark
import dev.anderson.switchback.plan.DayStat
import dev.anderson.switchback.plan.Dose
import dev.anderson.switchback.plan.Planner
import dev.anderson.switchback.plan.Stats
import dev.anderson.switchback.plan.TimeStat
import dev.anderson.switchback.plan.Trend
import dev.anderson.switchback.plan.WeekStat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val md = DateTimeFormatter.ofPattern("MMM d")
private val tick = DateTimeFormatter.ofPattern("M/d")
private val clock = DateTimeFormatter.ofPattern("h:mm a")

/** Light step of the beacon hue, for partial days and 60-second sessions. */
private val BeaconLight = Color(0xFFFFB896)

private fun Int.grouped(): String = String.format(Locale.US, "%,d", this)

@Composable
fun StatsScreen(state: AppState, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val now = rememberNow()
    val today = now.toLocalDate()
    val past = remember(state, now) { Stats.past(state, now) }
    val anyLogged = state.log.any { it.status == dev.anderson.switchback.data.Status.DONE || it.status == dev.anderson.switchback.data.Status.MINI }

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
            Text("Stats", style = Type.title, color = Sb.Ink)
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            if (!anyLogged) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Your stats fill in as you log sessions. Finish your first one and the trail log starts here.",
                    style = Type.lead,
                    color = Sb.Ink,
                )
                Spacer(Modifier.height(48.dp))
                return@Column
            }
            Headline(state, past, today)
            Section("Weeks") { WeekColumns(Stats.weeks(state, past, today)) }
            Section("Trail log") { TrailLog(Stats.days(state, past, today), today) }
            val times = Stats.byTime(state, past)
            if (times.isNotEmpty()) Section("When you show up") { TimeBars(times) }
            Section("How it felt") { Effort(Stats.ratings(state)) }
            val trends = Stats.trends(state)
            if (trends.isNotEmpty()) Section("Strength") { trends.forEach { TrendRow(it) } }
            val bests = Stats.bests(state)
            if (bests.isNotEmpty()) Section("Personal bests") { bests.forEach { BestRow(it) } }
            val heart = Stats.heart(state)
            val night = state.recovery?.takeIf { it.date == today.toString() && (it.sleepMinutes > 0 || it.restingHr > 0) }
            if (heart != null || night != null) Section("Heart rate") { HeartBlock(heart, night) }
            Spacer(Modifier.height(48.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(40.dp))
    Text(title, style = Type.heading, color = Sb.Ink)
    Spacer(Modifier.height(14.dp))
    content()
}

@Composable
private fun Headline(state: AppState, past: List<dev.anderson.switchback.plan.PastSlot>, today: LocalDate) {
    val rate = Stats.showUpRate(past, today.minusDays(27))
    val totals = Stats.totals(state)
    val chain = Planner.chain(state, today)
    val longest = maxOf(Stats.longestChain(past, today), chain)
    Spacer(Modifier.height(8.dp))
    Text(
        if (rate != null) "You've shown up for ${(rate * 100).roundToInt()}% of your sessions over the last four weeks."
        else "You're just getting started.",
        style = Type.lead,
        color = Sb.Ink,
    )
    Spacer(Modifier.height(24.dp))
    Row(Modifier.fillMaxWidth()) {
        Figure("$chain", "Current chain", Modifier.weight(1f))
        Figure("$longest", "Longest chain", Modifier.weight(1f))
    }
    Spacer(Modifier.height(20.dp))
    Row(Modifier.fillMaxWidth()) {
        Figure("${totals.sessions}", if (totals.minis > 0) "Full sessions, plus ${totals.minis} at 60 seconds" else "Full sessions", Modifier.weight(1f))
        Figure("${totals.minutes}", "Minutes trained", Modifier.weight(1f))
    }
    if (totals.reps > 0 || totals.holdSeconds > 0) {
        Spacer(Modifier.height(18.dp))
        val holdMin = totals.holdSeconds / 60
        val holdText = if (holdMin >= 1) "$holdMin min ${totals.holdSeconds % 60} s" else "${totals.holdSeconds} s"
        Text(
            "${totals.reps.grouped()} reps and $holdText of holds so far.",
            style = Type.body,
            color = Sb.InkSoft,
        )
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = Type.title, color = Sb.Ink)
        Text(label, style = Type.small, color = Sb.InkSoft)
    }
}

/** Planned sessions as a pale track; full sessions and 60-second versions stacked on it. */
@Composable
private fun WeekColumns(weeks: List<WeekStat>) {
    if (weeks.isEmpty()) return
    var selected by remember(weeks) { mutableStateOf(weeks.lastIndex) }
    val measurer = rememberTextMeasurer()
    val tickStyle = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Sb.InkSoft)
    val valueStyle = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Sb.Ink)
    val max = weeks.maxOf { maxOf(it.planned, it.done + it.minis) }.coerceAtLeast(1)

    Legend(listOf(Sb.Beacon to "Full session", BeaconLight to "60-second", Sb.Ice to "Planned"))
    Spacer(Modifier.height(12.dp))
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .semantics {
                contentDescription = weeks.joinToString("; ") {
                    "Week of ${it.start.format(md)}: ${it.done} full, ${it.minis} at 60 seconds, of ${it.planned} planned"
                }
            }
            .pointerInput(weeks) {
                detectTapGestures { pos ->
                    val slot = size.width / weeks.size
                    selected = (pos.x / slot).toInt().coerceIn(0, weeks.lastIndex)
                }
            }
    ) {
        val labelH = 22.dp.toPx()
        val top = 20.dp.toPx()
        val plotH = size.height - labelH - top
        val slot = size.width / weeks.size
        val barW = minOf(24.dp.toPx(), slot * 0.56f)
        val gap = 2.dp.toPx()
        val r = 4.dp.toPx()
        val base = top + plotH
        drawLine(Sb.GlacierFaint, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())

        fun column(x: Float, y0: Float, h: Float, color: Color, roundTop: Boolean) {
            if (h <= 0f) return
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = x, top = y0 - h, right = x + barW, bottom = y0,
                        topLeftCornerRadius = if (roundTop) CornerRadius(r) else CornerRadius.Zero,
                        topRightCornerRadius = if (roundTop) CornerRadius(r) else CornerRadius.Zero,
                    )
                )
            }
            drawPath(path, color)
        }

        weeks.forEachIndexed { i, w ->
            val x = i * slot + (slot - barW) / 2
            val unit = plotH / max
            column(x, base, w.planned * unit, Sb.Ice, true)
            val doneH = w.done * unit
            val miniH = w.minis * unit
            column(x, base, doneH, Sb.Beacon, miniH <= 0f)
            if (miniH > 0f) column(x, base - doneH - if (doneH > 0f) gap else 0f, miniH - if (doneH > 0f) gap else 0f, BeaconLight, true)
            if (i == selected) {
                drawRoundRect(
                    Sb.Ink, topLeft = Offset(x - 4.dp.toPx(), top - 2.dp.toPx()),
                    size = Size(barW + 8.dp.toPx(), plotH + 4.dp.toPx()), cornerRadius = CornerRadius(6.dp.toPx()),
                    style = Stroke(1.5.dp.toPx()),
                )
                val v = measurer.measure("${w.done + w.minis}/${w.planned}", valueStyle)
                drawText(v, topLeft = Offset((x + barW / 2 - v.size.width / 2).coerceIn(0f, size.width - v.size.width), top - v.size.height - 4.dp.toPx()))
            }
            if (i % 2 == (weeks.lastIndex % 2) || weeks.size <= 5) {
                val t = measurer.measure(w.start.format(tick), tickStyle)
                drawText(t, topLeft = Offset(x + barW / 2 - t.size.width / 2, base + 6.dp.toPx()))
            }
        }
    }
    val w = weeks.getOrNull(selected)
    if (w != null) {
        Spacer(Modifier.height(8.dp))
        Text(
            "Week of ${w.start.format(md)}: ${w.done} full" +
                (if (w.minis > 0) " and ${w.minis} at 60 seconds" else "") +
                " out of ${w.planned} planned. Tap a week to see it.",
            style = Type.small,
            color = Sb.InkSoft,
        )
    }
}

@Composable
private fun Legend(items: List<Pair<Color, String>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (c, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(c))
                Spacer(Modifier.width(6.dp))
                Text(label, style = Type.small, color = Sb.InkSoft)
            }
        }
    }
}

/** Calendar of days: one row per week, Monday to Sunday. */
@Composable
private fun TrailLog(days: List<DayStat>, today: LocalDate) {
    var selected by remember(days) { mutableStateOf<DayStat?>(days.lastOrNull { !it.date.isAfter(today) }) }
    Row(Modifier.fillMaxWidth()) {
        listOf("M", "T", "W", "T", "F", "S", "S").forEach {
            Text(it, style = Type.small, color = Sb.InkSoft, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(6.dp))
    days.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            week.forEach { d ->
                val fill = when (d.mark) {
                    DayMark.FULL -> Sb.Beacon
                    DayMark.PARTIAL -> BeaconLight
                    DayMark.MISSED -> Sb.Ice
                    DayMark.REST, DayMark.FUTURE -> Color.Transparent
                }
                val isToday = d.date == today
                val isSel = selected?.date == d.date
                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(fill)
                        .border(
                            width = if (isSel || isToday) 2.dp else 1.dp,
                            color = when {
                                isSel -> Sb.Ink
                                isToday -> Sb.InkSoft
                                d.mark == DayMark.FUTURE -> Sb.GlacierFaint
                                else -> Color.Transparent
                            },
                            shape = RoundedCornerShape(8.dp),
                        )
                        .clickable(role = Role.Button) { selected = d },
                    contentAlignment = Alignment.Center,
                ) {
                    if (d.mark == DayMark.REST) {
                        Box(Modifier.width(10.dp).height(2.dp).background(Sb.GlacierFaint))
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Legend(listOf(Sb.Beacon to "All done", BeaconLight to "Some done", Sb.Ice to "Missed"))
    selected?.let { d ->
        Spacer(Modifier.height(8.dp))
        Text(
            "${d.date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d"))}: " + when (d.mark) {
                DayMark.REST -> "rest day."
                DayMark.FUTURE -> if (d.date.isAfter(today)) "${d.planned} planned." else "nothing logged yet."
                DayMark.MISSED -> "missed all ${d.planned}."
                DayMark.PARTIAL -> "${d.showedUp} of ${d.planned} done."
                DayMark.FULL -> "all ${d.planned} done."
            },
            style = Type.small,
            color = Sb.InkSoft,
        )
    }
}

/** Show-up rate for each session time. */
@Composable
private fun TimeBars(times: List<TimeStat>) {
    times.forEach { t ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t.time.format(clock), style = Type.body, color = Sb.Ink, modifier = Modifier.width(92.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Sb.Ice)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(t.rate.coerceIn(0.001f, 1f))
                        .height(14.dp)
                        .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                        .background(Sb.Beacon)
                )
            }
            Text(
                "${(t.rate * 100).roundToInt()}%",
                style = Type.bodyBold,
                color = Sb.Ink,
                textAlign = TextAlign.End,
                modifier = Modifier.width(56.dp),
            )
        }
    }
    val worst = times.minByOrNull { it.rate }
    val best = times.maxByOrNull { it.rate }
    if (worst != null && best != null && times.size > 1 && best.rate - worst.rate >= 0.2f) {
        Spacer(Modifier.height(6.dp))
        Text(
            "Your ${worst.time.format(clock)} session gets skipped most. If that slot keeps clashing with meetings, move it in Settings.",
            style = Type.small,
            color = Sb.InkSoft,
        )
    }
}

@Composable
private fun Effort(counts: Map<Rating, Int>) {
    val total = counts.values.sum()
    Row(Modifier.fillMaxWidth()) {
        Rating.entries.forEach { r ->
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PisteMark(r.grade(), size = 12.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(r.label(), style = Type.small, color = Sb.InkSoft)
                }
                Text("${counts[r] ?: 0}", style = Type.title, color = Sb.Ink)
            }
        }
    }
    if (total > 0) {
        val brutal = (counts[Rating.BRUTAL] ?: 0).toFloat() / total
        val easy = (counts[Rating.EASY] ?: 0).toFloat() / total
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                brutal > 0.3f -> "Lots of brutal ratings. The ladders step back on their own, or ease off the load dial for a week."
                easy > 0.6f -> "Mostly easy so far. The ladders are moving you up quickly; push the load dial if you want more."
                else -> "A good mix: mostly solid, which is where steady progress happens."
            },
            style = Type.small,
            color = Sb.InkSoft,
        )
    }
}

private fun doseText(v: dev.anderson.switchback.plan.Variant, d: Int) =
    if (v.dose == Dose.HOLD) "${d}s" else "$d ${if (d == 1) "rep" else "reps"}"

@Composable
private fun TrendRow(t: Trend) {
    val fam = t.family
    val from = fam.ladder.getOrNull(t.first.l)
    val to = fam.ladder.getOrNull(t.last.l)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(fam.name, style = Type.bodyBold, color = Sb.Ink)
            if (from != null && to != null) {
                Text(
                    when {
                        t.first.l == t.last.l && t.first.d == t.last.d -> "${to.name}: ${doseText(to, t.last.d)}"
                        t.first.l == t.last.l -> "${to.name}: ${doseText(from, t.first.d)} → ${doseText(to, t.last.d)}"
                        else -> "${from.name}, ${doseText(from, t.first.d)} → ${to.name}, ${doseText(to, t.last.d)}"
                    },
                    style = Type.small,
                    color = Sb.InkSoft,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Sparkline(t.points, Modifier.width(96.dp).height(32.dp))
    }
}

@Composable
private fun HeartBlock(heart: dev.anderson.switchback.plan.HeartStat?, night: dev.anderson.switchback.data.RecoverySnapshot?) {
    if (heart != null) {
        Row(Modifier.fillMaxWidth()) {
            Figure("${heart.typical}", "Typical session average, bpm", Modifier.weight(1f))
            Figure("${heart.peak}", "Highest peak, bpm, ${runCatching { LocalDate.parse(heart.peakDate).format(md) }.getOrDefault(heart.peakDate)}", Modifier.weight(1f))
        }
        if (heart.points.size > 1) {
            Spacer(Modifier.height(18.dp))
            Text("Average heart rate, last ${heart.points.size} sessions", style = Type.small, color = Sb.InkSoft)
            Spacer(Modifier.height(6.dp))
            Sparkline(
                heart.points.map { it.toFloat() },
                Modifier.fillMaxWidth().height(64.dp),
                "Average heart rate over the last ${heart.points.size} sessions: ${heart.points.joinToString(", ")} beats per minute",
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "As you get stronger, the same work should sit a little lower on this line.",
                style = Type.small,
                color = Sb.InkSoft,
            )
        }
    } else {
        Text(
            "Session heart rate shows up here once your watch syncs a session's data to Health Connect.",
            style = Type.body,
            color = Sb.InkSoft,
        )
    }
    if (night != null) {
        Spacer(Modifier.height(20.dp))
        val parts = buildList {
            if (night.sleepMinutes > 0) add("${night.sleepMinutes / 60}h ${"%02d".format(night.sleepMinutes % 60)}m of sleep")
            if (night.restingHr > 0) {
                val word = if (night.restingEstimated) "overnight low" else "resting heart rate"
                add("$word ${night.restingHr}" + if (night.restingBase > 0) ", usually ${night.restingBase}" else "")
            }
        }
        Text("Last night: ${parts.joinToString("; ")}.", style = Type.body, color = Sb.Ink)
    }
}

/** A single line over sessions, with the latest point marked. */
@Composable
private fun Sparkline(points: List<Float>, modifier: Modifier, description: String = "Ladder progress over ${points.size} sessions") {
    Canvas(modifier.semantics { contentDescription = description }) {
        val pad = 6.dp.toPx()
        val w = size.width - pad * 2
        val h = size.height - pad * 2
        val lo = (points.minOrNull() ?: 0f).coerceAtMost(points.lastOrNull() ?: 0f)
        val hi = (points.maxOrNull() ?: 1f).coerceAtLeast(lo + 0.05f)
        fun p(i: Int): Offset {
            val x = if (points.size == 1) w else w * i / (points.size - 1)
            val y = h - (points[i] - lo) / (hi - lo) * h
            return Offset(pad + x, pad + y)
        }
        drawLine(Sb.GlacierFaint, Offset(pad, pad + h), Offset(pad + w, pad + h), 1.dp.toPx())
        if (points.size > 1) {
            val path = Path().apply {
                points.indices.forEach { i -> val o = p(i); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
            }
            drawPath(path, Sb.Beacon, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val end = p(points.lastIndex)
        drawCircle(Sb.Snow, radius = 6.dp.toPx(), center = end)
        drawCircle(Sb.Beacon, radius = 4.dp.toPx(), center = end)
    }
}

@Composable
private fun BestRow(b: Best) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(28.dp)) {
            PisteMark(Planner.grade(b.familyId, dev.anderson.switchback.plan.Catalog[b.familyId].ladder.indexOf(b.variant)), size = 12.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(b.variant.name, style = Type.body, color = Sb.Ink)
            Text(
                runCatching { LocalDate.parse(b.date).format(md) }.getOrDefault(b.date),
                style = Type.small,
                color = Sb.InkSoft,
            )
        }
        Text(
            doseText(b.variant, b.dose) + if (b.variant.perSide) " each ${b.variant.sideWord}" else "",
            style = Type.bodyBold,
            color = Sb.Ink,
        )
    }
}

@Suppress("unused")
private fun nowForPreview() = LocalDateTime.now()
