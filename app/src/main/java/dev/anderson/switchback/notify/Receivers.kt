package dev.anderson.switchback.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.anderson.switchback.SwitchbackApp
import dev.anderson.switchback.data.slotKey
import java.time.LocalDate

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = SwitchbackApp.of(context)
        val state = app.store.state.value
        val date = intent.getStringExtra(Reminders.EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val slot = intent.getIntExtra(Reminders.EXTRA_SLOT, -1)
        val kind = intent.getStringExtra(Reminders.EXTRA_KIND)?.let { runCatching { Reminders.Kind.valueOf(it) }.getOrNull() }
        if (kind == Reminders.Kind.RECAP && date != null) {
            Reminders.postRecap(context, state, date)
            Reminders.scheduleNext(context, state)
            return
        }
        // Don't buzz someone who's already mid-workout.
        if (date != null && slot >= 0 && kind != null && state.record(date.toString(), slot) == null && !dev.anderson.switchback.MainActivity.inWorkout) {
            Reminders.post(context, state, date, slot, kind)
            if (kind == Reminders.Kind.SNOOZE) {
                app.store.update { it.copy(snoozes = it.snoozes - slotKey(date.toString(), slot)) }
            }
        }
        Reminders.scheduleNext(context, app.store.state.value)
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Reminders.ACTION_SNOOZE) return
        val date = intent.getStringExtra(Reminders.EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val slot = intent.getIntExtra(Reminders.EXTRA_SLOT, -1)
        if (slot < 0) return
        snooze(context, date, slot)
    }

    companion object {
        fun snooze(context: Context, date: LocalDate, slot: Int) {
            val until = System.currentTimeMillis() + Reminders.SNOOZE_MIN * 60_000
            SwitchbackApp.of(context).store.update {
                it.copy(snoozes = it.snoozes + (slotKey(date.toString(), slot) to until))
            }
            Reminders.cancel(context, date, slot)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.scheduleNext(context, SwitchbackApp.of(context).store.state.value)
    }
}
