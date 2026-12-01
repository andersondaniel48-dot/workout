package dev.anderson.switchback.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class Status { DONE, MINI, SKIPPED, FROZEN }

@Serializable
enum class Rating { EASY, SOLID, BRUTAL }

@Serializable
enum class Goal { SKI, STRENGTH }

@Serializable
data class Settings(
    /** First day on the mountain. */
    val tripDate: String = "2027-01-25",
    /** Day the program started (set at onboarding). */
    val startDate: String = "",
    /** java.time DayOfWeek values that get sessions. Sunday (7) is never scheduled. */
    val weekdays: Set<Int> = setOf(1, 2, 3, 4, 5, 6),
    /** Weekday session times, "HH:mm". Two or three entries. */
    val times: List<String> = listOf("10:30", "15:00"),
    /** Saturday gets the first N weekday times. */
    val saturdaySnacks: Int = 1,
    val nudges: Boolean = true,
    val haptics: Boolean = true,
    val recap: Boolean = true,
    /** Soft audio cues during sessions. Off unless turned on. */
    val sound: Boolean = false,
    /** Spoken coaching: names, counts, switches. */
    val voice: Boolean = false,
    /** The coach also reads a one-line form tip before each move. */
    val voiceTips: Boolean = true,
    /** SKI counts down to a trip; STRENGTH runs a block that ends on [tripDate]. */
    val goal: Goal = Goal.SKI,
    /** First day ever trained. Chains and stats run from here even when a new block starts. */
    val originDate: String = "",
)

@Serializable
data class FamilyProgress(
    val level: Int = 0,
    val step: Int = 0,
    /** ISO date this movement was last trained. */
    val last: String? = null,
)

/** What was actually done for one exercise in a session, kept for stats. */
@Serializable
data class MoveLog(
    /** Exercise family id. */
    val f: String,
    /** Rung on the ladder. */
    val l: Int,
    /** Step within the rung before this session. */
    val s: Int = 0,
    /** Reps, or seconds for holds, per side per round. */
    val d: Int,
    val sides: Int = 1,
    val hold: Boolean = false,
    /** Done as the no-equipment travel version. */
    val travel: Boolean = false,
)

@Serializable
data class SlotRecord(
    val date: String,
    val slot: Int,
    val status: Status,
    val type: String = "",
    val ratings: Map<String, Rating> = emptyMap(),
    val reason: String? = null,
    val seconds: Int = 0,
    val at: Long = 0,
    val moves: List<MoveLog> = emptyList(),
    val rounds: Int = 0,
    /** Average and peak heart rate during the session, read back from Health Connect. 0 = none yet. */
    val hrAvg: Int = 0,
    val hrMax: Int = 0,
)

/** Last night, as read from Health Connect. Zero means no reading. */
@Serializable
data class RecoverySnapshot(
    /** The morning this describes. */
    val date: String,
    val sleepMinutes: Int = 0,
    val restingHr: Int = 0,
    /** Typical resting heart rate over the two weeks before. */
    val restingBase: Int = 0,
    /** True when resting heart rate is the overnight low, not a reading the watch app saved. */
    val restingEstimated: Boolean = false,
    val fetchedAt: Long = 0,
)

@Serializable
data class AppState(
    val onboarded: Boolean = false,
    val settings: Settings = Settings(),
    val families: Map<String, FamilyProgress> = emptyMap(),
    val log: List<SlotRecord> = emptyList(),
    /** User load dial: 0.8 ease off, 1.0 steady, 1.15 push me. */
    val dial: Float = 1f,
    /** Temporary ease-off end date (inclusive). */
    val easeUntil: String? = null,
    /** slotKey -> epoch millis the snooze ends. */
    val snoozes: Map<String, Long> = emptyMap(),
    /** ISO week keys where the weekly check-in was answered. */
    val checkIns: List<String> = emptyList(),
    val dismissedAdvice: List<String> = emptyList(),
    /** Travel mode runs through this date (inclusive). */
    val travelUntil: String? = null,
    /** Write finished sessions to Health Connect. */
    val healthSync: Boolean = false,
    /** Sessions logged at or before this time are already in Health Connect. */
    val healthSyncedUntil: Long = 0,
    /** Read heart rate and sleep from Health Connect (from a watch app or Health Sync). */
    val healthRead: Boolean = false,
    val recovery: RecoverySnapshot? = null,
    /** Goal end date whose "what's next" card has been answered. */
    val goalHandled: String? = null,
    /** Exercise catalog version these levels were saved against. */
    val catalog: Int = 0,
    val updatedAt: Long = 0,
) {
    fun record(date: String, slot: Int): SlotRecord? =
        log.lastOrNull { it.date == date && it.slot == slot }
}

fun slotKey(date: String, slot: Int) = "$date#$slot"

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
