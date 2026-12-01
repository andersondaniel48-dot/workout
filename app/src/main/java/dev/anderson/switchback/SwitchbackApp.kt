package dev.anderson.switchback

import android.app.Application
import android.content.Context
import dev.anderson.switchback.cloud.Cloud
import dev.anderson.switchback.data.Store
import dev.anderson.switchback.notify.Reminders
import dev.anderson.switchback.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class SwitchbackApp : Application() {
    lateinit var store: Store
        private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        Reminders.createChannels(this)
        store.onChange { Reminders.scheduleNext(this, it) }
        Reminders.scheduleNext(this, store.state.value)
        Updater.schedulePeriodic(this)
        Cloud.init(this, store, scope)
    }

    companion object {
        fun of(context: Context): SwitchbackApp = context.applicationContext as SwitchbackApp
    }
}
