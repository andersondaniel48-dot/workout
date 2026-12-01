package dev.anderson.switchback

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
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
import dev.anderson.switchback.ui.SegKind
import dev.anderson.switchback.ui.SettingsScreen
import dev.anderson.switchback.ui.SwitchbackTheme
import dev.anderson.switchback.ui.segments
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
        val segs = segments(session)
        rule.setContent { SwitchbackTheme { PlayerBody(session, segs, 0, 2_000, false, {}, {}, {}) } }
        snap("player-ready")
    }

    @Test
    fun playerWork() {
        rule.mainClock.autoAdvance = false
        val state = sampleState()
        val session = Planner.buildSession(state, LocalDate.now().plusDays(1), 0)
        val segs = segments(session)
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
        val segs = segments(session)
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

    @Suppress("unused")
    private val stamp = LocalDateTime.now()
}
