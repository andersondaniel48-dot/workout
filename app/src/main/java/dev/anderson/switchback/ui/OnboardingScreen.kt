package dev.anderson.switchback.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.Store
import dev.anderson.switchback.plan.Planner
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Composable
fun OnboardingScreen(state: AppState, store: Store) {
    val today = LocalDate.now()
    val trip = Planner.trip(state.settings)
    val weeks = ((ChronoUnit.DAYS.between(today, trip) + 3) / 7).coerceAtLeast(1)
    var pickingTrip by remember { mutableStateOf(false) }
    val weekWord = listOf("Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve")
        .getOrNull(weeks.toInt()) ?: "$weeks"

    Column(
        Modifier
            .fillMaxSize()
            .background(Sb.Snow)
            .verticalScroll(rememberScrollState())
    ) {
        Box(Modifier.fillMaxWidth().height(300.dp)) {
            TopoMap(
                progress = 0f,
                expected = 0f,
                weeks = weeks.toInt().coerceAtLeast(2),
                summitLabel = "First chair",
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text(
                "$weekWord ${if (weeks == 1L) "week" else "weeks"} to first chair.",
                style = Type.hero,
                color = Sb.Ink,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Short strength sessions between meetings. Under five minutes, slow enough that you won't sweat, built around your 20 lb dumbbells and pull-up bar.",
                style = Type.lead,
                color = Sb.Ink,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Upper body, arms and core all the way through, with leg work ramping up for the trip. Every exercise starts gentle and climbs as you rate it.",
                style = Type.body,
                color = Sb.InkSoft,
            )

            Step(1, "When's the trip?") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(trip.format(DateTimeFormatter.ofPattern("EEEE, MMMM d")), style = Type.bodyBold, color = Sb.Ink, modifier = Modifier.weight(1f))
                    QuietButton("Change", { pickingTrip = true })
                }
            }
            Step(2, "When should sessions land?") {
                Text("Pick times when you're usually at your desk. Saturdays get one session, Sundays none.", style = Type.small, color = Sb.InkSoft)
                Spacer(Modifier.height(10.dp))
                Segmented(listOf("Two a day" to (state.settings.times.size <= 2), "Three a day" to (state.settings.times.size >= 3))) { i ->
                    store.update { it.copy(settings = setSessionCount(it.settings, i + 2)) }
                }
                Spacer(Modifier.height(6.dp))
                SessionTimes(state, store)
            }
            Step(3, "Let reminders through") {
                Text(
                    "Each session gets a reminder, a follow-up 20 minutes later if it's still open, and a last call at 50.",
                    style = Type.small,
                    color = Sb.InkSoft,
                )
                Spacer(Modifier.height(12.dp))
                NotificationPermissionButton()
            }
            Step(4, "Back up with Google") {
                AccountBlock(store)
            }

            Spacer(Modifier.height(40.dp))
            BeaconButton("Start climbing", {
                store.update { st ->
                    var next = st.copy(
                        onboarded = true,
                        settings = st.settings.copy(
                            startDate = st.settings.startDate.ifBlank { today.toString() },
                            originDate = st.settings.originDate.ifBlank { st.settings.startDate.ifBlank { today.toString() } },
                        ),
                    )
                    // Sessions that were already over before you started don't count against you.
                    val now = java.time.LocalTime.now()
                    Planner.slotsFor(today, next.settings).forEachIndexed { i, t ->
                        if (t.isBefore(now.minusMinutes(50)) && next.record(today.toString(), i) == null) {
                            next = Planner.logSession(
                                next, Planner.buildSession(next, today, i), dev.anderson.switchback.data.Status.FROZEN,
                                reason = "Before you started",
                            )
                        }
                    }
                    next
                }
            }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(40.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    if (pickingTrip) {
        DateDialog(trip, onDismiss = { pickingTrip = false }) { picked ->
            store.update { it.copy(settings = it.settings.copy(tripDate = picked.toString())) }
            pickingTrip = false
        }
    }
}

@Composable
private fun Step(n: Int, title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(36.dp))
    Row(verticalAlignment = Alignment.Top) {
        Text("$n", style = Type.heading, color = Sb.Glacier, modifier = Modifier.width(36.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.bodyBold, color = Sb.Ink, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
