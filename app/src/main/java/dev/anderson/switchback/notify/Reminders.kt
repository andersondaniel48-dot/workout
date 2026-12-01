package dev.anderson.switchback.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.anderson.switchback.MainActivity
import dev.anderson.switchback.R
import dev.anderson.switchback.data.AppState
import dev.anderson.switchback.data.slotKey
import dev.anderson.switchback.plan.Planner
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Reminders are exact, on-device alarms: the phone sleeps until the moment a
 * session is due, wakes once, posts, and arms the next one. Nothing polls and
 * nothing runs in the background between alarms.
 */
object Reminders {
    const val CH_CALLS = "calls"
    const val CH_NUDGES = "nudges"
    const val CH_UPDATES = "updates"
    const val CH_RECAP = "recap"
    const val EXTRA_SCREEN = "screen"

    const val EXTRA_DATE = "date"
    const val EXTRA_SLOT = "slot"
    const val EXTRA_KIND = "kind"
    const val EXTRA_MODE = "mode"
    const val ACTION_SNOOZE = "dev.anderson.switchback.SNOOZE"

    const val NUDGE_AFTER_MIN = 20L
    const val LAST_CALL_AFTER_MIN = 50L
    const val SNOOZE_MIN = 15L

    enum class Kind { REMIND, NUDGE, LAST, SNOOZE, RECAP }

    data class Event(val at: LocalDateTime, val date: LocalDate, val slot: Int, val kind: Kind)

    private val clock = DateTimeFormatter.ofPattern("h:mm")

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_CALLS, "Session calls", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a session is due"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_NUDGES, "Follow-ups", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a session is still open"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_UPDATES, "App updates", NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RECAP, "Weekly recap", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Saturday summary of your week"
            }
        )
    }

    fun events(state: AppState, from: LocalDate, days: Int): List<Event> {
        if (!state.onboarded) return emptyList()
        val s = state.settings
        val zone = ZoneId.systemDefault()
        val out = mutableListOf<Event>()
        for (offset in 0..days) {
            val d = from.plusDays(offset.toLong())
            if (s.recap && d.dayOfWeek == java.time.DayOfWeek.SATURDAY && !Planner.onTrip(d, s) &&
                !d.isBefore(Planner.origin(s))
            ) {
                out += Event(recapTime(d, s), d, -1, Kind.RECAP)
            }
            val times = Planner.slotsFor(d, s)
            times.forEachIndexed { i, t ->
                if (state.record(d.toString(), i) != null) return@forEachIndexed
                val at = d.atTime(t)
                val nextAt = times.getOrNull(i + 1)?.let { d.atTime(it) }
                val snoozeEnd = state.snoozes[slotKey(d.toString(), i)]
                    ?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone) }

                fun ok(e: LocalDateTime) =
                    (nextAt == null || e.isBefore(nextAt)) && (snoozeEnd == null || !e.isBefore(snoozeEnd))

                if (ok(at)) out += Event(at, d, i, Kind.REMIND)
                if (s.nudges) {
                    val nudge = at.plusMinutes(NUDGE_AFTER_MIN)
                    val last = at.plusMinutes(LAST_CALL_AFTER_MIN)
                    if (ok(nudge)) out += Event(nudge, d, i, Kind.NUDGE)
                    if (ok(last)) out += Event(last, d, i, Kind.LAST)
                }
                if (snoozeEnd != null) out += Event(snoozeEnd, d, i, Kind.SNOOZE)
            }
        }
        return out.sortedBy { it.at }
    }

    /** An hour after Saturday's last session, but not before 5:30 pm or after 8 pm. */
    fun recapTime(d: LocalDate, s: dev.anderson.switchback.data.Settings): LocalDateTime {
        val last = Planner.slotsFor(d, s).lastOrNull()?.plusMinutes(LAST_CALL_AFTER_MIN + 10)
        val floor = java.time.LocalTime.of(17, 30)
        val t = if (last != null && last.isAfter(floor)) last else floor
        return d.atTime(minOf(t, java.time.LocalTime.of(20, 0)))
    }

    fun postRecap(ctx: Context, state: AppState, saturday: LocalDate) {
        if (!canPost(ctx)) return
        val r = Recap.build(state, saturday)
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SCREEN, "stats")
        }
        val pi = PendingIntent.getActivity(ctx, 7001, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CH_RECAP)
            .setSmallIcon(R.drawable.ic_stat_switchback)
            .setColor(ContextCompat.getColor(ctx, R.color.beacon))
            .setContentTitle(r.title)
            .setContentText(r.lines.firstOrNull() ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.lines.joinToString("\n")))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(7001, n) }
    }

    private fun alarmIntent(ctx: Context, e: Event?): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java)
        if (e != null) {
            i.putExtra(EXTRA_DATE, e.date.toString())
            i.putExtra(EXTRA_SLOT, e.slot)
            i.putExtra(EXTRA_KIND, e.kind.name)
        }
        return PendingIntent.getBroadcast(
            ctx, 1, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun scheduleNext(ctx: Context, state: AppState) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val now = LocalDateTime.now()
        val next = events(state, now.toLocalDate(), 8).firstOrNull { it.at.isAfter(now.plusSeconds(5)) }
        val pi = alarmIntent(ctx, next)
        if (next == null) {
            am.cancel(pi)
            return
        }
        val ms = next.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
        }
    }

    fun notificationId(date: LocalDate, slot: Int): Int = ((date.toEpochDay() % 100_000).toInt() * 10) + slot

    fun canPost(ctx: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    fun openIntent(ctx: Context, date: LocalDate, slot: Int, mode: String, code: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_DATE, date.toString())
            putExtra(EXTRA_SLOT, slot)
            putExtra(EXTRA_MODE, mode)
        }
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun post(ctx: Context, state: AppState, date: LocalDate, slot: Int, kind: Kind) {
        if (!canPost(ctx)) return
        val s = state.settings
        val time = Planner.slotsFor(date, s).getOrNull(slot) ?: return
        val session = Planner.buildSession(state, date, slot)
        val chain = Planner.chain(state, date)
        val daysLeft = ChronoUnit.DAYS.between(LocalDate.now(), Planner.trip(s))
        val minutes = (session.seconds + 30) / 60
        val first = session.moves.first()

        val (title, text) = when (kind) {
            Kind.REMIND, Kind.SNOOZE ->
                "${session.type.title}, about $minutes min" to
                    "${first.variant.name} first. No sweat, ${session.moves.size} moves at your desk."
            Kind.NUDGE ->
                "Still open: ${session.type.title}" to
                    (if (chain > 0) "Your chain is at $chain. Under five minutes keeps it going."
                    else "Under five minutes. Start where you're sitting.")
            Kind.LAST ->
                "Last call for the ${time.format(clock)} session" to
                    "Short on time? The 60-second version still counts for the chain."
            Kind.RECAP -> return
        }
        val big = Planner.countdown(s)?.let { "$text\n$it" } ?: text
        val id = notificationId(date, slot)
        val snooze = Intent(ctx, ActionReceiver::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_DATE, date.toString())
            putExtra(EXTRA_SLOT, slot)
        }
        val snoozePi = PendingIntent.getBroadcast(
            ctx, id * 4 + 1, snooze, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val channel = if (kind == Kind.REMIND || kind == Kind.SNOOZE) CH_CALLS else CH_NUDGES
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_switchback)
            .setColor(ContextCompat.getColor(ctx, R.color.beacon))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openIntent(ctx, date, slot, "open", id * 4))
            .addAction(0, "Start", openIntent(ctx, date, slot, "start", id * 4 + 2))
            .addAction(0, "60 seconds", openIntent(ctx, date, slot, "mini", id * 4 + 3))
            .apply { if (kind != Kind.LAST) addAction(0, "Snooze 15 min", snoozePi) }
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }

    fun cancel(ctx: Context, date: LocalDate, slot: Int) {
        NotificationManagerCompat.from(ctx).cancel(notificationId(date, slot))
    }

    fun postUpdateReady(ctx: Context, confirm: Intent) {
        if (!canPost(ctx)) return
        val pi = PendingIntent.getActivity(
            ctx, 9001, confirm, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_switchback)
            .setColor(ContextCompat.getColor(ctx, R.color.beacon))
            .setContentTitle("Update ready")
            .setContentText("Tap to install the new version of Switchback.")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(9001, n) }
    }
}
