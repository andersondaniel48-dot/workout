package dev.anderson.switchback

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.anderson.switchback.notify.Reminders
import dev.anderson.switchback.ui.HomeScreen
import dev.anderson.switchback.ui.OnboardingScreen
import dev.anderson.switchback.ui.PathScreen
import dev.anderson.switchback.ui.StatsScreen
import dev.anderson.switchback.ui.PlayerScreen
import dev.anderson.switchback.ui.SettingsScreen
import dev.anderson.switchback.ui.SwitchbackTheme
import dev.anderson.switchback.update.Updater
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    data object Path : Screen
    data object Stats : Screen
    data class Player(val date: LocalDate, val slot: Int, val mini: Boolean) : Screen
}

class MainActivity : ComponentActivity() {
    private var pending by mutableStateOf<Screen?>(null)
    private var lastUpdateCheck = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            SwitchbackTheme {
                Root(pending) { pending = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        visible = true
        val app = SwitchbackApp.of(this)
        Reminders.scheduleNext(this, app.store.state.value)
        // Watch heart rate and sleep can only be read while the app is open.
        if (app.store.state.value.healthRead && !inWorkout) {
            lifecycleScope.launch { runCatching { dev.anderson.switchback.cloud.Health.refresh(applicationContext, app.store) } }
        }
        val now = System.currentTimeMillis()
        if (now - lastUpdateCheck > 60 * 60 * 1000L && !inWorkout) {
            lastUpdateCheck = now
            lifecycleScope.launch { Updater.checkAndInstall(applicationContext, fromUser = false) }
        }
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // A downloaded update installs once the app is out of the way.
        if (!inWorkout && !isChangingConfigurations) Updater.installIfReady(applicationContext)
    }

    private fun handle(intent: Intent?) {
        when {
            intent?.getStringExtra(Reminders.EXTRA_SCREEN) == "stats" -> {
                intent.removeExtra(Reminders.EXTRA_SCREEN)
                pending = Screen.Stats
                return
            }
            // Health Connect opens the app to show what it does with data; that lives in Settings.
            intent?.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
                intent?.action == "android.intent.action.VIEW_PERMISSION_USAGE" -> {
                pending = Screen.Settings
                return
            }
        }
        val date = intent?.getStringExtra(Reminders.EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val slot = intent.getIntExtra(Reminders.EXTRA_SLOT, -1)
        if (slot < 0) return
        Reminders.cancel(this, date, slot)
        pending = when (intent.getStringExtra(Reminders.EXTRA_MODE)) {
            "start" -> Screen.Player(date, slot, mini = false)
            "mini" -> Screen.Player(date, slot, mini = true)
            else -> Screen.Home
        }
        intent.removeExtra(Reminders.EXTRA_DATE)
    }

    companion object {
        @Volatile
        var visible: Boolean = false

        @Volatile
        var inWorkout: Boolean = false
    }
}

@Composable
private fun Root(pending: Screen?, consumed: () -> Unit) {
    val app = SwitchbackApp.of(androidx.compose.ui.platform.LocalContext.current)
    val state by app.store.state.collectAsStateWithLifecycle()
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }

    LaunchedEffect(pending, state.onboarded) {
        if (pending != null && state.onboarded) {
            val alreadyLogged = (pending as? Screen.Player)?.let { state.record(it.date.toString(), it.slot) != null } ?: false
            screen = if (alreadyLogged) Screen.Home else pending
            consumed()
        }
    }

    if (!state.onboarded) {
        OnboardingScreen(state = state, store = app.store)
        return
    }

    BackHandler(enabled = screen == Screen.Settings || screen == Screen.Path || screen == Screen.Stats) { screen = Screen.Home }

    when (val s = screen) {
        Screen.Home -> HomeScreen(
            state = state,
            store = app.store,
            onStart = { date, slot, mini -> screen = Screen.Player(date, slot, mini) },
            onSettings = { screen = Screen.Settings },
            onPath = { screen = Screen.Path },
            onStats = { screen = Screen.Stats },
        )
        Screen.Stats -> StatsScreen(state = state, onBack = { screen = Screen.Home })
        Screen.Path -> PathScreen(state = state, onBack = { screen = Screen.Home })
        Screen.Settings -> SettingsScreen(state = state, store = app.store, onBack = { screen = Screen.Home })
        is Screen.Player -> PlayerScreen(
            state = state,
            store = app.store,
            date = s.date,
            slot = s.slot,
            mini = s.mini,
            onExit = { screen = Screen.Home },
        )
    }
}
