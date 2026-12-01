package dev.anderson.switchback.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anderson.switchback.BuildConfig
import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.Settings as PlanSettings
import dev.anderson.switchback.data.Store
import dev.anderson.switchback.cloud.Cloud
import dev.anderson.switchback.plan.Catalog
import dev.anderson.switchback.plan.Planner
import dev.anderson.switchback.update.UpdateState
import dev.anderson.switchback.update.Updater
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val timeFmt = DateTimeFormatter.ofPattern("h:mm a")
private val dateFmt = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy")

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun SettingsScreen(state: AppState, store: Store, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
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
            Text("Settings", style = Type.title, color = Sb.Ink)
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            Section("Account") { AccountBlock(store) }
            Section("Goal") { TripBlock(state, store) }
            Section("Schedule") { ScheduleBlock(state, store) }
            Section("Reminders") { ReminderBlock(state, store) }
            Section("Travel") { TravelBlock(state, store) }
            Section("Health Connect") { HealthBlock(state, store) }
            Section("Exercise levels") { LadderBlock(state, store) }
            Section("Updates") { UpdateBlock() }
            Spacer(Modifier.height(48.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(36.dp))
    Text(title, style = Type.heading, color = Sb.Ink)
    Spacer(Modifier.height(12.dp))
    content()
}

@Composable
private fun SettingRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = Type.body, color = Sb.Ink, modifier = Modifier.weight(1f))
        Text(value, style = Type.bodyBold, color = if (onClick != null) Sb.PisteBlue else Sb.Ink)
    }
}

@Composable
fun Segmented(options: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .border(1.5.dp, Sb.Ink, RoundedCornerShape(24.dp))
    ) {
        options.forEachIndexed { i, (label, selected) ->
            Box(
                Modifier
                    .weight(1f)
                    .background(if (selected) Sb.Ink else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onPick(i) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Type.smallBold, color = if (selected) Sb.Snow else Sb.Ink, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun AccountBlock(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val user by Cloud.user.collectAsStateWithLifecycle()
    val lastSync by Cloud.lastSync.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    if (!Cloud.available(ctx)) {
        Text(
            "Google sign-in and cloud backup switch on once Firebase is connected. The README in your workout repo has the five-minute setup.",
            style = Type.body,
            color = Sb.InkSoft,
        )
        return
    }
    val u = user
    if (u == null) {
        Text("Sign in to back up your progress and restore it on a new phone.", style = Type.body, color = Sb.InkSoft)
        Spacer(Modifier.height(14.dp))
        BeaconButton(if (busy) "Signing in" else "Sign in with Google", {
            val activity = ctx.findActivity() ?: return@BeaconButton
            busy = true
            scope.launch {
                message = Cloud.signIn(activity, store)
                busy = false
            }
        }, Modifier.fillMaxWidth(), enabled = !busy)
    } else {
        Text("Signed in as ${u.email ?: u.name ?: "your Google account"}", style = Type.bodyBold, color = Sb.Ink)
        Spacer(Modifier.height(4.dp))
        Text(
            if (lastSync != null) "Progress is backed up after every change." else "Progress backs up after every change.",
            style = Type.small,
            color = Sb.InkSoft,
        )
        Spacer(Modifier.height(14.dp))
        QuietButton("Sign out", { scope.launch { Cloud.signOut(ctx) } })
    }
    message?.let {
        Spacer(Modifier.height(10.dp))
        Text(it, style = Type.small, color = Sb.Ink)
    }
}

@Composable
fun TripBlock(state: AppState, store: Store) {
    var picking by remember { mutableStateOf(false) }
    val s = state.settings
    val ski = s.goal == dev.anderson.switchback.data.Goal.SKI
    val trip = Planner.trip(s)
    Segmented(listOf("Ski trip" to ski, "Strength block" to !ski)) { i ->
        val goal = if (i == 0) dev.anderson.switchback.data.Goal.SKI else dev.anderson.switchback.data.Goal.STRENGTH
        store.update { it.copy(settings = it.settings.copy(goal = goal)) }
    }
    Spacer(Modifier.height(8.dp))
    SettingRow(if (ski) "First day on the mountain" else "Block ends", trip.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))) { picking = true }
    Text(
        if (ski) "The three weeks before this date shift toward ski legs, the final week tapers, and the trip week itself has no sessions."
        else "Upper body, arms and core lead the block, with a lighter final week.",
        style = Type.small,
        color = Sb.InkSoft,
    )
    if (picking) {
        DateDialog(trip, onDismiss = { picking = false }) { picked ->
            store.update { it.copy(settings = it.settings.copy(tripDate = picked.toString())) }
            picking = false
        }
    }
}

@Composable
fun DateDialog(initial: LocalDate, onDismiss: () -> Unit, title: String? = null, onPick: (LocalDate) -> Unit) {
    val dp = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                dp.selectedDateMillis?.let {
                    onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                } ?: onDismiss()
            }) { Text("Set date", color = Sb.Ink) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Sb.InkSoft) } },
    ) {
        DatePicker(
            state = dp,
            title = if (title != null) {
                { Text(title, style = Type.bodyBold, color = Sb.Ink, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) }
            } else {
                { androidx.compose.material3.DatePickerDefaults.DatePickerTitle(displayMode = dp.displayMode, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) }
            },
        )
    }
}

@Composable
fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val tp = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sb.Snow,
        confirmButton = {
            TextButton(onClick = { onPick(LocalTime.of(tp.hour, tp.minute)) }) { Text("Set time", color = Sb.Ink) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Sb.InkSoft) } },
        text = { TimePicker(state = tp) },
    )
}

fun setSessionCount(s: PlanSettings, count: Int): PlanSettings {
    val sorted = Planner.times(s).map { it.toString() }
    val times = when {
        count <= sorted.size -> sorted.take(count)
        count == 3 && sorted.size == 2 -> listOf("10:00", "13:30", "16:30")
        else -> (sorted + listOf("10:30", "15:00", "16:30")).distinct().take(count)
    }
    return s.copy(times = times, saturdaySnacks = s.saturdaySnacks.coerceAtMost(count))
}

@Composable
fun SessionTimes(state: AppState, store: Store) {
    var editing by remember { mutableIntStateOf(-1) }
    val times = Planner.times(state.settings)
    times.forEachIndexed { i, t ->
        SettingRow("Session ${i + 1}", t.format(timeFmt)) { editing = i }
    }
    if (editing >= 0 && editing < times.size) {
        val idx = editing
        TimeDialog(times[idx], onDismiss = { editing = -1 }) { picked ->
            store.update { st ->
                val list = Planner.times(st.settings).toMutableList()
                // Two sessions can't share a time; nudge a clash 15 minutes later.
                var t = picked
                while (list.withIndex().any { (i, x) -> i != idx && x == t }) t = t.plusMinutes(15)
                if (idx < list.size) list[idx] = t
                st.copy(settings = st.settings.copy(times = list.sorted().map { it.toString() }))
            }
            editing = -1
        }
    }
}

@Composable
fun ScheduleBlock(state: AppState, store: Store) {
    val s = state.settings
    Text("Sessions per weekday", style = Type.body, color = Sb.Ink)
    Spacer(Modifier.height(10.dp))
    Segmented(listOf("Two" to (s.times.size <= 2), "Three" to (s.times.size >= 3))) { i ->
        store.update { it.copy(settings = setSessionCount(it.settings, i + 2)) }
    }
    Spacer(Modifier.height(8.dp))
    SessionTimes(state, store)
    Spacer(Modifier.height(20.dp))
    Text("Saturday", style = Type.body, color = Sb.Ink)
    Spacer(Modifier.height(10.dp))
    Segmented((0..2).map { n -> (if (n == 0) "Off" else "$n") to (s.saturdaySnacks == n) }) { i ->
        store.update { it.copy(settings = it.settings.copy(saturdaySnacks = i.coerceAtMost(it.settings.times.size))) }
    }
    Spacer(Modifier.height(20.dp))
    Text("Training days", style = Type.body, color = Sb.Ink)
    Spacer(Modifier.height(10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat").forEach { (d, label) ->
            val on = d in s.weekdays
            Box(
                Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (on) Sb.Ink else Color.Transparent)
                    .border(1.5.dp, if (on) Sb.Ink else Sb.GlacierFaint, RoundedCornerShape(18.dp))
                    .clickable(role = Role.Checkbox) {
                        store.update { st ->
                            val days = if (on) st.settings.weekdays - d else st.settings.weekdays + d
                            st.copy(settings = st.settings.copy(weekdays = days))
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Text(label, style = Type.smallBold, color = if (on) Sb.Snow else Sb.Ink)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Text("Sunday is always a rest day.", style = Type.small, color = Sb.InkSoft)
}

@Composable
fun NotificationPermissionButton() {
    val ctx = LocalContext.current
    var checks by remember { mutableIntStateOf(0) }
    // Re-check whenever the screen comes back, e.g. after the system settings page.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) checks++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val allowed = remember(checks) { dev.anderson.switchback.notify.Reminders.canPost(ctx) }
    val openSettings = {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Unit
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        checks++
        if (!granted) openSettings()
    }
    if (allowed) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Sb.PisteGreen))
            Spacer(Modifier.width(10.dp))
            Text("Reminders are allowed.", style = Type.bodyBold, color = Sb.Ink)
        }
    } else {
        BeaconButton("Allow reminders", {
            val needsRuntime = Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (needsRuntime) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else openSettings()
        }, Modifier.fillMaxWidth())
    }
}

private object VoicePackCheck {
    fun hasPack(ctx: Context): Boolean = ctx.assets.list("voice")?.any { it.endsWith(".mp3") } ?: false
}

@Composable
private fun ReminderBlock(state: AppState, store: Store) {
    val ctx = LocalContext.current
    NotificationPermissionButton()
    Spacer(Modifier.height(16.dp))
    ToggleRow(
        "Follow-ups",
        "If a session is still open, you get a nudge 20 minutes later and a last call at 50.",
        state.settings.nudges,
    ) { on -> store.update { it.copy(settings = it.settings.copy(nudges = on)) } }
    ToggleRow(
        "Voice coach",
        "Calls out each exercise, counts you in, counts your reps and tells you when to switch sides. Music lowers while it talks.",
        state.settings.voice,
    ) { on -> store.update { it.copy(settings = it.settings.copy(voice = on)) } }
    if (state.settings.voice) {
        ToggleRow(
            "Form tips",
            "Before each exercise in the first round, the coach reads one form tip.",
            state.settings.voiceTips,
        ) { on -> store.update { it.copy(settings = it.settings.copy(voiceTips = on)) } }
        val hasPack = remember { runCatching { VoicePackCheck.hasPack(ctx) }.getOrDefault(false) }
        Text(
            if (hasPack) "Using the studio voice." else "Using your phone's voice. A studio voice can be added; see the README.",
            style = Type.small,
            color = Sb.InkSoft,
        )
        Spacer(Modifier.height(6.dp))
    }
    ToggleRow(
        "Sound during sessions",
        "A soft tick on each rep, a lighter cue when it's time to push, and a chime when you finish. Uses media volume.",
        state.settings.sound,
    ) { on -> store.update { it.copy(settings = it.settings.copy(sound = on)) } }
    ToggleRow(
        "Saturday recap",
        "A short summary of your week on Saturday evening: sessions done, what moved up, and what changes next week.",
        state.settings.recap,
    ) { on -> store.update { it.copy(settings = it.settings.copy(recap = on)) } }
    ToggleRow(
        "Vibration during sessions",
        "A tick on each rep and in the last three seconds of a hold.",
        state.settings.haptics,
    ) { on -> store.update { it.copy(settings = it.settings.copy(haptics = on)) } }
}

@Composable
private fun ToggleRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.body, color = Sb.Ink)
            Text(detail, style = Type.small, color = Sb.InkSoft)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Sb.Ink,
                checkedThumbColor = Sb.Snow,
                uncheckedTrackColor = Sb.Ice,
                uncheckedBorderColor = Sb.GlacierFaint,
                uncheckedThumbColor = Sb.InkSoft,
            ),
        )
    }
}

@Composable
private fun LadderBlock(state: AppState, store: Store) {
    var demo by remember { mutableStateOf<RungRef?>(null) }
    demo?.let { ref -> ExerciseSheet(state, ref) { demo = null } }
    Text(
        "Each exercise climbs its own ladder from your ratings. If something starts too hard or too easy, move it here.",
        style = Type.small,
        color = Sb.InkSoft,
    )
    Spacer(Modifier.height(12.dp))
    Catalog.all.forEach { fam ->
        val fp = Planner.progressFor(state, fam.id)
        val level = fp.level.coerceIn(0, fam.ladder.lastIndex)
        val v = fam.ladder[level]
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(30.dp)) { PisteMark(Planner.grade(fam.id, level), size = 12.dp) }
            Column(Modifier.weight(1f).clickable(role = Role.Button) { demo = RungRef(fam.id, level) }) {
                Text(v.name, style = Type.bodyBold, color = Sb.Ink)
                Text("${fam.name}, step ${level + 1} of ${fam.ladder.size}", style = Type.small, color = Sb.InkSoft)
            }
            StepButton("−", enabled = level > 0) { store.update { Planner.shiftLevel(it, fam.id, -1) } }
            Spacer(Modifier.width(8.dp))
            StepButton("+", enabled = level < fam.ladder.lastIndex) { store.update { Planner.shiftLevel(it, fam.id, 1) } }
        }
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .border(1.5.dp, if (enabled) Sb.Ink else Sb.Ice, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Type.bodyBold, color = if (enabled) Sb.Ink else Sb.GlacierFaint)
    }
}

@Composable
private fun UpdateBlock() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by Updater.state.collectAsStateWithLifecycle()
    SettingRow("Installed version", BuildConfig.VERSION_NAME)
    val text = when (val s = st) {
        UpdateState.Idle -> "New versions install themselves when they're published."
        UpdateState.Checking -> "Checking GitHub."
        UpdateState.UpToDate -> "You're on the latest version."
        is UpdateState.Downloading -> "Downloading version 1.${s.build}: ${s.percent}%"
        is UpdateState.Installing -> "Installing version 1.${s.build}."
        is UpdateState.NeedsPermission -> "Version 1.${s.build} is ready. Allow Switchback to install updates first."
        is UpdateState.Ready -> "Version 1.${s.build} is downloaded. It installs when you leave the app, or now if you tap below."
        is UpdateState.Failed -> s.message
    }
    Text(text, style = Type.small, color = Sb.InkSoft)
    Spacer(Modifier.height(14.dp))
    if (st is UpdateState.NeedsPermission) {
        BeaconButton("Allow app updates", {
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
    }
    if (st is UpdateState.Ready) {
        BeaconButton("Install now", { Updater.installIfReady(ctx.applicationContext) }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
    }
    QuietButton("Check for updates", {
        scope.launch { Updater.checkAndInstall(ctx.applicationContext, fromUser = true) }
    })
}

@Composable
private fun TravelBlock(state: AppState, store: Store) {
    var picking by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    if (Planner.traveling(state, today)) {
        val until = LocalDate.parse(state.travelUntil!!)
        Text("On through ${until.format(DateTimeFormatter.ofPattern("EEEE, MMMM d"))}.", style = Type.bodyBold, color = Sb.Ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "Anything that needs the bar or dumbbells swaps for a towel, door or bodyweight version. Your ladders hold where they are.",
            style = Type.small,
            color = Sb.InkSoft,
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            QuietButton("Change dates", { picking = true })
            QuietButton("I'm back home", { store.update { it.copy(travelUntil = null) } })
        }
    } else {
        Text(
            "Away from your pull-up bar and dumbbells? Travel mode swaps in towel, door and bodyweight versions so the chain keeps going.",
            style = Type.body,
            color = Sb.InkSoft,
        )
        Spacer(Modifier.height(12.dp))
        QuietButton("Turn on travel mode", { picking = true })
    }
    if (picking) {
        DateDialog(today.plusDays(7), onDismiss = { picking = false }, title = "When are you back with your equipment?") { picked ->
            picking = false
            if (!picked.isBefore(today)) store.update { it.copy(travelUntil = picked.minusDays(1).coerceAtLeast(today).toString()) }
        }
    }
}

@Composable
private fun HealthBlock(state: AppState, store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val availability = remember { dev.anderson.switchback.cloud.Health.availability(ctx) }
    var message by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(
        androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.containsAll(dev.anderson.switchback.cloud.Health.PERMISSIONS)) {
            store.update { it.copy(healthSync = true, healthSyncedUntil = 0) }
            scope.launch {
                val n = runCatching { dev.anderson.switchback.cloud.Health.sync(ctx.applicationContext, store) }.getOrDefault(0)
                message = if (n > 0) "Sent $n ${if (n == 1) "session" else "sessions"} to Health Connect." else "Connected. New sessions will appear there."
            }
        } else {
            message = "Health Connect didn't get permission. You can allow it in the Health Connect app under App permissions."
        }
    }
    val readLauncher = rememberLauncherForActivityResult(
        androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.any { it in dev.anderson.switchback.cloud.Health.READ_PERMISSIONS }) {
            store.update { it.copy(healthRead = true) }
            scope.launch {
                runCatching { dev.anderson.switchback.cloud.Health.refresh(ctx.applicationContext, store) }
                val st = store.state.value
                val withHr = st.log.count { it.hrAvg > 0 }
                val rec = st.recovery
                message = when {
                    withHr > 0 -> "Found heart rate for $withHr recent ${if (withHr == 1) "session" else "sessions"}."
                    rec != null && (rec.sleepMinutes > 0 || rec.restingHr > 0) -> "Connected. Last night came through (see the bottom of Stats); session heart rate appears after your next session."
                    else -> "Connected. Nothing to show yet: heart rate appears after a session done while your watch is measuring, and last night's summary once sleep reaches Health Connect."
                }
            }
        } else {
            message = "Health Connect didn't get permission. You can allow it in the Health Connect app under App permissions."
        }
    }
    when (availability) {
        dev.anderson.switchback.cloud.Health.Availability.MISSING,
        dev.anderson.switchback.cloud.Health.Availability.NEEDS_UPDATE -> {
            Text(
                if (availability == dev.anderson.switchback.cloud.Health.Availability.MISSING) "Health Connect isn't installed on this phone."
                else "Health Connect needs an update before Switchback can use it.",
                style = Type.body,
                color = Sb.InkSoft,
            )
            Spacer(Modifier.height(12.dp))
            QuietButton("Open the Play Store", { runCatching { ctx.startActivity(dev.anderson.switchback.cloud.Health.storeIntent()) } })
        }
        dev.anderson.switchback.cloud.Health.Availability.READY -> {
            ToggleRow(
                "Send sessions to Health Connect",
                "Each finished session is saved as a strength-training workout with its exercises in the notes, so it shows up in Fit and other health apps.",
                state.healthSync,
            ) { on ->
                if (on) launcher.launch(dev.anderson.switchback.cloud.Health.PERMISSIONS)
                else store.update { it.copy(healthSync = false) }
            }
            ToggleRow(
                "Use heart rate and sleep from your watch",
                "Shows your heart rate for each session and offers a lighter day after a short night or a raised resting heart rate. Your watch data has to reach Health Connect first: for a Suunto, the Health Sync app does that. Switchback keeps only each session's average and peak and a summary of last night.",
                state.healthRead,
            ) { on ->
                if (on) readLauncher.launch(dev.anderson.switchback.cloud.Health.READ_PERMISSIONS)
                else store.update { it.copy(healthRead = false, recovery = null) }
            }
            if (state.healthRead) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "For steadier numbers, start a workout on your watch (Gym or Indoor training) when you start a session.",
                    style = Type.small,
                    color = Sb.InkSoft,
                )
            }
        }
    }
    message?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, style = Type.small, color = Sb.Ink)
    }
}
