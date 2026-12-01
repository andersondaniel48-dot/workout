package dev.anderson.switchback.data

import android.content.Context
import dev.anderson.switchback.plan.Catalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** Single JSON file on disk, mirrored in a StateFlow. Small, atomic, easy to back up. */
class Store(context: Context) {
    private val file = File(context.filesDir, "state.json")
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state.asStateFlow()
    private val listeners = mutableListOf<(AppState) -> Unit>()

    fun onChange(listener: (AppState) -> Unit) {
        listeners += listener
    }

    @Synchronized
    fun update(transform: (AppState) -> AppState) {
        val current = _state.value
        val next = transform(current)
        if (next == current) return
        commit(next.copy(updatedAt = System.currentTimeMillis()))
    }

    /** Replace everything (cloud restore). Keeps the incoming timestamp. */
    @Synchronized
    fun replace(state: AppState) {
        commit(migrate(state))
    }

    /** Ladders changed: start every exercise fresh at its new starting rung. History is kept. */
    private fun migrate(s: AppState): AppState =
        if (s.catalog < Catalog.VERSION) s.copy(families = emptyMap(), catalog = Catalog.VERSION) else s

    private fun commit(next: AppState) {
        _state.value = next
        save(next)
        listeners.forEach { runCatching { it(next) } }
    }

    private fun load(): AppState = runCatching {
        migrate(if (file.exists()) AppJson.decodeFromString(AppState.serializer(), file.readText()) else AppState())
    }.getOrDefault(AppState(catalog = Catalog.VERSION))

    private fun save(state: AppState) {
        runCatching {
            val tmp = File(file.parentFile, "state.json.tmp")
            tmp.writeText(AppJson.encodeToString(AppState.serializer(), state))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }
}
