package dev.anderson.switchback.cloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import dev.anderson.switchback.data.SlotRecord
import dev.anderson.switchback.data.Status
import dev.anderson.switchback.data.Store
import dev.anderson.switchback.plan.Catalog
import dev.anderson.switchback.plan.SessionType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId

/**
 * Writes each finished session to Health Connect as a strength-training workout,
 * so it shows up in Fit, Samsung Health or a watch app. Write-only: nothing is read back.
 */
object Health {
    private const val PROVIDER = "com.google.android.apps.healthdata"
    val PERMISSIONS: Set<String> = setOf(HealthPermission.getWritePermission(ExerciseSessionRecord::class))
    private val lock = Mutex()

    enum class Availability { READY, NEEDS_UPDATE, MISSING }

    fun availability(ctx: Context): Availability = when (runCatching { HealthConnectClient.getSdkStatus(ctx, PROVIDER) }.getOrDefault(HealthConnectClient.SDK_UNAVAILABLE)) {
        HealthConnectClient.SDK_AVAILABLE -> Availability.READY
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Availability.NEEDS_UPDATE
        else -> Availability.MISSING
    }

    fun storeIntent(): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PROVIDER&url=healthconnect%3A%2F%2Fonboarding"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    suspend fun granted(ctx: Context): Boolean = availability(ctx) == Availability.READY && runCatching {
        HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions().containsAll(PERMISSIONS)
    }.getOrDefault(false)

    private fun notes(r: SlotRecord): String = r.moves.joinToString(", ") { m ->
        val fam = runCatching { Catalog[m.f] }.getOrNull()
        val name = when {
            fam == null -> m.f
            m.travel -> "${fam.name} (travel)"
            else -> fam.ladder.getOrNull(m.l)?.name ?: fam.name
        }
        val amount = if (m.hold) "${m.d}s" else "${m.d}"
        val sides = if (m.sides > 1) " each side" else ""
        "$name $amount$sides x${r.rounds.coerceAtLeast(1)}"
    }

    private fun title(r: SlotRecord): String {
        val type = runCatching { SessionType.valueOf(r.type).title }.getOrDefault("Session")
        return if (r.status == Status.MINI) "Switchback: 60-second $type" else "Switchback: $type"
    }

    /** Sends sessions not yet written. Returns how many were written. */
    suspend fun sync(ctx: Context, store: Store): Int = lock.withLock {
        val st = store.state.value
        if (!st.healthSync || !granted(ctx)) return@withLock 0
        val pending = st.log.filter {
            (it.status == Status.DONE || it.status == Status.MINI) && it.at > st.healthSyncedUntil && it.at > 0
        }
        if (pending.isEmpty()) return@withLock 0
        val records = pending.map { r ->
            val end = Instant.ofEpochMilli(r.at)
            val start = end.minusSeconds(r.seconds.toLong().coerceAtLeast(30))
            val offset = ZoneId.systemDefault().rules.getOffset(end)
            ExerciseSessionRecord(
                startTime = start,
                startZoneOffset = offset,
                endTime = end,
                endZoneOffset = offset,
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
                title = title(r),
                notes = notes(r).ifBlank { null },
                // Same id for the same session, so a re-sync updates instead of duplicating.
                metadata = Metadata(clientRecordId = "switchback-${r.date}-${r.slot}"),
            )
        }
        HealthConnectClient.getOrCreate(ctx).insertRecords(records)
        val until = pending.maxOf { it.at }
        store.update { it.copy(healthSyncedUntil = maxOf(it.healthSyncedUntil, until)) }
        records.size
    }
}
