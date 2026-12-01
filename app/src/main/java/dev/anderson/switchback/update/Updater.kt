package dev.anderson.switchback.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.anderson.switchback.BuildConfig
import dev.anderson.switchback.MainActivity
import dev.anderson.switchback.notify.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Downloading(val build: Int, val percent: Int) : UpdateState
    data class Installing(val build: Int) : UpdateState
    data class NeedsPermission(val build: Int) : UpdateState
    data class Waiting(val build: Int) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Every push to main builds a signed APK and publishes it as a GitHub release.
 * The app installs newer releases itself: when a push arrives (if Firebase is
 * set up), on launch, and once a day as a fallback.
 */
object Updater {
    data class Release(val build: Int, val apkUrl: String, val notes: String)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    fun set(s: UpdateState) {
        _state.value = s
    }

    private val networked = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedulePeriodic(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "update-daily",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS).setConstraints(networked).build(),
        )
    }

    fun enqueueNow(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            "update-now",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(networked).build(),
        )
    }

    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val conn = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode != 200) return@withContext null
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val build = o.optString("tag_name").filter { it.isDigit() }.toIntOrNull() ?: return@withContext null
            val assets = o.optJSONArray("assets") ?: return@withContext null
            var url: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) url = a.optString("browser_download_url")
            }
            url?.let { Release(build, it, o.optString("body")) }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * @param fromUser true when the person tapped "Check for updates" in settings.
     */
    suspend fun checkAndInstall(ctx: Context, fromUser: Boolean): UpdateState {
        set(UpdateState.Checking)
        val rel = runCatching { latest() }.getOrNull()
        val result: UpdateState = when {
            rel == null -> if (fromUser) UpdateState.Failed("Couldn't reach GitHub. Check your connection.") else UpdateState.Idle
            rel.build <= BuildConfig.VERSION_CODE -> UpdateState.UpToDate
            Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls() -> UpdateState.NeedsPermission(rel.build)
            MainActivity.inWorkout && !fromUser -> UpdateState.Waiting(rel.build)
            else -> try {
                val apk = download(ctx, rel)
                install(ctx, apk, rel.build)
                UpdateState.Installing(rel.build)
            } catch (e: Exception) {
                UpdateState.Failed("Update failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        set(result)
        return result
    }

    private suspend fun download(ctx: Context, rel: Release): File = withContext(Dispatchers.IO) {
        val out = File(ctx.cacheDir, "update.apk")
        val conn = URL(rel.apkUrl).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var read: Int
                    var sum = 0L
                    while (input.read(buf).also { read = it } >= 0) {
                        output.write(buf, 0, read)
                        sum += read
                        if (total > 0) set(UpdateState.Downloading(rel.build, ((sum * 100) / total).toInt()))
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        out
    }

    private fun install(ctx: Context, apk: File, build: Int) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = if (Build.VERSION.SDK_INT >= 31) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pi = PendingIntent.getBroadcast(
                ctx, id, Intent(ctx, InstallReceiver::class.java).putExtra("build", build), flags
            )
            session.commit(pi.intentSender)
        }
    }
}

class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Updater.checkAndInstall(applicationContext, fromUser = false)
        return Result.success()
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (MainActivity.visible) {
                    runCatching { context.startActivity(confirm) }
                        .onFailure { Reminders.postUpdateReady(context, confirm) }
                } else {
                    Reminders.postUpdateReady(context, confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.set(UpdateState.UpToDate)
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Updater.set(UpdateState.Failed("Install stopped (code $status). ${msg ?: ""}".trim()))
            }
        }
    }
}
