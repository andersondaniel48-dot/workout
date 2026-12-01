package dev.anderson.switchback

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.anderson.switchback.plan.Catalog
import dev.anderson.switchback.ui.Art
import dev.anderson.switchback.ui.ExerciseDetails
import dev.anderson.switchback.ui.MoveArt
import dev.anderson.switchback.ui.PathScreen
import dev.anderson.switchback.ui.Sb
import dev.anderson.switchback.ui.Type
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.Rating
import dev.anderson.switchback.data.Settings
import dev.anderson.switchback.data.Status
import dev.anderson.switchback.data.Store
import dev.anderson.switchback.plan.Planner
import dev.anderson.switchback.ui.FinishScreen
import dev.anderson.switchback.ui.HomeScreen
import dev.anderson.switchback.ui.OnboardingScreen
import dev.anderson.switchback.ui.PlayerBody
import dev.anderson.switchback.plan.SegKind
import dev.anderson.switchback.ui.SettingsScreen
import dev.anderson.switchback.ui.SwitchbackTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    init {
        dev.anderson.switchback.ui.Demos.enabled = false
    }

    private fun sampleState(): AppState {
        val today = LocalDate.now()
        val settings = Settings(tripDate = "2027-01-25", startDate = today.minusDays(12).toString())
        var state = AppState(onboarded = true, settings = settings)
        var d = today.minusDays(12)
        var n = 0
        while (d.isBefore(today)) {
            Planner.slotsFor(d, settings).indices.forEach { i ->
                n++
                val s = Planner.buildSession(state, d, i)
                state = when {
                    n == 4 -> Planner.logSession(state, s, Status.SKIPPED, reason = "In a meeting")
                    n % 7 == 0 -> Planner.logSession(state, s, Status.MINI)
                    else -> Planner.logSession(state, s, Status.DONE, s.moves.associate { it.familyId to if (n % 3 == 0) Rating.EASY else Rating.SOLID })
                }
            }
            d = d.plusDays(1)
        }
        // Watch data: heart rate on most full sessions and a short night.
        state = state.copy(
            healthRead = true,
            log = state.log.mapIndexed { i, r ->
                if (r.status == Status.DONE && i % 4 != 1) r.copy(hrAvg = 104 - i / 2 + (i % 3) * 3, hrMax = 128 - i / 3 + (i % 4) * 4) else r
            },
            recovery = dev.anderson.switchback.data.RecoverySnapshot(today.toString(), sleepMinutes = 5 * 60 + 20, restingHr = 61, restingBase = 55),
        )
        return state
    }

    private fun snap(name: String) {
        rule.mainClock.advanceTimeBy(5_000)
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            val dir = File("build/screens")
            dir.mkdirs()
            FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun store(state: AppState): Store {
        val s = Store(ApplicationProvider.getApplicationContext())
        s.replace(state)
        return s
    }

    @Test
    @Config(qualifiers = "w411dp-h2300dp-xxhdpi")
    fun home() {
        rule.mainClock.autoAdvance = false
        val store = store(sampleState())
        rule.setContent { SwitchbackTheme { HomeScreen(store.state.value, store, { _, _, _ -> }, {}) } }
        snap("home-full")
    }

    @Test
    @Config(qualifiers = "w411dp-h1600dp-xxhdpi")
    fun homeAfterTrip() {
        rule.mainClock.autoAdvance = false
        val base = sampleState()
        val state = base.copy(settings = base.settings.copy(tripDate = LocalDate.now().minusDays(8).toString(), startDate = LocalDate.now().minusDays(60).toString()))
        val store = store(state)
        rule.setContent { SwitchbackTheme { HomeScreen(store.state.value, store, { _, _, _ -> }, {}) } }
        snap("home-after-trip")
    }

    @Test
    @Config(qualifiers = "w411dp-h2300dp-xxhdpi")
    fun homeTraveling() {
        rule.mainClock.autoAdvance = false
        val state = sampleState().copy(travelUntil = LocalDate.now().plusDays(6).toString())
        val store = store(state)
        rule.setContent { SwitchbackTheme { HomeScreen(store.state.value, store, { _, _, _ -> }, {}) } }
        snap("home-travel")
    }

    @Test
    fun homeFirstScreen() {
        rule.mainClock.autoAdvance = false
        val store = store(sampleState())
        rule.setContent { SwitchbackTheme { HomeScreen(store.state.value, store, { _, _, _ -> }, {}) } }
        snap("home")
    }

    @Test
    fun playerReady() {
        rule.mainClock.autoAdvance = false
        val state = sampleState()
        val session = Planner.buildSession(state, LocalDate.now().plusDays(1), 0)
        val segs = dev.anderson.switchback.plan.Timing.segments(session.moves, session.rounds)
        rule.setContent { SwitchbackTheme { PlayerBody(session, segs, 0, 2_000, false, {}, {}, {}) } }
        snap("player-ready")
    }

    @Test
    fun playerWork() {
        rule.mainClock.autoAdvance = false
        val state = sampleState()
        val session = Planner.buildSession(state, LocalDate.now().plusDays(1), 0)
        val segs = dev.anderson.switchback.plan.Timing.segments(session.moves, session.rounds)
        val i = segs.indexOfFirst { it.kind == SegKind.WORK }
        rule.setContent { SwitchbackTheme { PlayerBody(session, segs, i, 7_400, false, {}, {}, {}) } }
        snap("player-work")
    }

    @Test
    fun playerHold() {
        rule.mainClock.autoAdvance = false
        val state = sampleState()
        var d = LocalDate.now()
        var session = Planner.buildSession(state, d, 0)
        repeat(10) {
            if (session.moves.any { it.variant.dose == dev.anderson.switchback.plan.Dose.HOLD }) return@repeat
            d = d.plusDays(1)
            if (Planner.slotsFor(d, state.settings).isNotEmpty()) session = Planner.buildSession(state, d, 0)
        }
        val segs = dev.anderson.switchback.plan.Timing.segments(session.moves, session.rounds)
        val i = segs.indexOfFirst { it.kind == SegKind.WORK && it.move.variant.dose == dev.anderson.switchback.plan.Dose.HOLD }
            .takeIf { it >= 0 } ?: 1
        rule.setContent { SwitchbackTheme { PlayerBody(session, segs, i, 6_000, false, {}, {}, {}) } }
        snap("player-hold")
    }

    @Test
    @Config(qualifiers = "w411dp-h1100dp-xxhdpi")
    fun finish() {
        rule.mainClock.autoAdvance = false
        val state = sampleState()
        val session = Planner.buildSession(state, LocalDate.now(), 0)
        rule.setContent { SwitchbackTheme { FinishScreen(state, session) {} } }
        snap("finish")
    }

    @Test
    @Config(qualifiers = "w411dp-h1900dp-xxhdpi")
    fun onboarding() {
        rule.mainClock.autoAdvance = false
        val store = store(AppState())
        rule.setContent { SwitchbackTheme { OnboardingScreen(store.state.value, store) } }
        snap("onboarding")
    }

    @Test
    @Config(qualifiers = "w411dp-h2600dp-xxhdpi")
    fun settings() {
        rule.mainClock.autoAdvance = false
        val store = store(sampleState())
        rule.setContent { SwitchbackTheme { SettingsScreen(store.state.value, store) {} } }
        snap("settings")
    }

    @Test
    @Config(qualifiers = "w411dp-h3000dp-xxhdpi")
    fun stats() {
        rule.mainClock.autoAdvance = false
        val state = sampleState()
        rule.setContent { SwitchbackTheme { dev.anderson.switchback.ui.StatsScreen(state) {} } }
        snap("stats")
    }

    @Test
    @Config(qualifiers = "w411dp-h3200dp-xxhdpi")
    fun path() {
        rule.mainClock.autoAdvance = false
        val state = sampleState()
        rule.setContent { SwitchbackTheme { PathScreen(state) {} } }
        snap("path")
    }

    @Test
    @Config(qualifiers = "w411dp-h1100dp-xxhdpi")
    fun exerciseDetail() {
        rule.mainClock.autoAdvance = false
        val state = sampleState()
        val fam = Catalog["pull"]
        rule.setContent {
            SwitchbackTheme {
                Column(Modifier.fillMaxSize().background(Sb.Snow).padding(24.dp)) {
                    MoveArt(fam.ladder[2], Modifier.fillMaxWidth().height(260.dp))
                    ExerciseDetails(state, fam, 2)
                }
            }
        }
        snap("exercise-detail")
    }

    private fun artGrid(name: String, atTurn: Boolean) {
        rule.mainClock.autoAdvance = false
        val variants = Catalog.all.flatMap { it.ladder }
        rule.setContent {
            val moves = Art.moves(LocalContext.current)
            SwitchbackTheme {
                Column(Modifier.fillMaxSize().background(Sb.Snow)) {
                    variants.chunked(3).forEach { row ->
                        Row {
                            row.forEach { v ->
                                Column(Modifier.width(137.dp).padding(4.dp)) {
                                    MoveArt(v, Modifier.fillMaxWidth().height(110.dp), time = if (atTurn) moves[v.art]?.turn ?: 0f else 0f)
                                    Text(v.name, style = Type.small)
                                }
                            }
                        }
                    }
                }
            }
        }
        snap(name)
    }

    @Test
    @Config(qualifiers = "w411dp-h2200dp-xxhdpi")
    fun artStart() = artGrid("art-start", false)

    @Test
    @Config(qualifiers = "w411dp-h2200dp-xxhdpi")
    fun artTurn() = artGrid("art-turn", true)

    @Suppress("unused")
    private val stamp = LocalDateTime.now()
}

