package dev.anderson.switchback.cloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dev.anderson.switchback.data.RecoverySnapshot
import dev.anderson.switchback.data.slotKey
import dev.anderson.switchback.data.SlotRecord
import dev.anderson.switchback.data.Status
import dev.anderson.switchback.data.Store
import dev.anderson.switchback.plan.Catalog
import dev.anderson.switchback.plan.SessionType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Writes each finished session to Health Connect as a strength-training workout, and,
 * when reading is on, reads back heart rate around sessions plus last night's sleep and
 * resting heart rate. Whatever put the data there (a watch app, Health Sync) doesn't matter.
 */
object Health {
    private const val PROVIDER = "com.google.android.apps.healthdata"
    val PERMISSIONS: Set<String> = setOf(HealthPermission.getWritePermission(ExerciseSessionRecord::class))
    val READ_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
    )
    private val HR_READ = HealthPermission.getReadPermission(HeartRateRecord::class)
    private val lock = Mutex()
    private val readLock = Mutex()

    /** Watch data can arrive hours late, so keep looking this long after a session. */
    private const val BACKFILL_MS = 4L * 24 * 60 * 60 * 1000
    private const val RECOVERY_EVERY_MS = 30L * 60 * 1000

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

    suspend fun readGranted(ctx: Context): Boolean = availability(ctx) == Availability.READY && runCatching {
        HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions().contains(HR_READ)
    }.getOrDefault(false)

    /**
     * Fills in heart rate for recent sessions and refreshes last night's recovery snapshot.
     * Health Connect only allows reads while the app is in the foreground, so call this on resume.
     */
    suspend fun refresh(ctx: Context, store: Store, now: Long = System.currentTimeMillis()): Unit = readLock.withLock {
        val st = store.state.value
        if (!st.healthRead || availability(ctx) != Availability.READY) return@withLock
        val client = HealthConnectClient.getOrCreate(ctx)
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        val hrOk = HR_READ in granted
        val restOk = HealthPermission.getReadPermission(RestingHeartRateRecord::class) in granted
        val sleepOk = HealthPermission.getReadPermission(SleepSessionRecord::class) in granted
        if (!hrOk && !restOk && !sleepOk) return@withLock

        // Heart rate during each recent session.
        val found = mutableMapOf<String, Pair<Int, Int>>()
        if (hrOk) {
            st.log.filter {
                (it.status == Status.DONE || it.status == Status.MINI) && it.at > 0 && it.hrAvg == 0 && now - it.at < BACKFILL_MS
            }.forEach { r ->
                val end = Instant.ofEpochMilli(r.at)
                val start = end.minusSeconds(r.seconds.toLong().coerceAtLeast(30))
                val result = runCatching {
                    client.aggregate(
                        AggregateRequest(
                            metrics = setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MAX),
                            timeRangeFilter = TimeRangeFilter.between(start.minusSeconds(15), end.plusSeconds(15)),
                        )
                    )
                }.getOrNull() ?: return@forEach
                val avg = result[HeartRateRecord.BPM_AVG]?.toInt() ?: 0
                val max = result[HeartRateRecord.BPM_MAX]?.toInt() ?: 0
                if (avg > 0) found[slotKey(r.date, r.slot) + "@" + r.at] = avg to maxOf(max, avg)
            }
        }

        // Last night, at most every half hour.
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val old = st.recovery
        val snapshot = if (old != null && old.date == today.toString() && now - old.fetchedAt < RECOVERY_EVERY_MS) null else runCatching {
            recovery(client, today, zone, now, hrOk, restOk, sleepOk)
        }.getOrNull()

        if (found.isEmpty() && snapshot == null) return@withLock
        store.update { s ->
            s.copy(
                log = s.log.map { r -> found[slotKey(r.date, r.slot) + "@" + r.at]?.let { (a, m) -> r.copy(hrAvg = a, hrMax = m) } ?: r },
                recovery = snapshot ?: s.recovery,
            )
        }
    }

    private suspend fun recovery(
        client: HealthConnectClient,
        today: LocalDate,
        zone: ZoneId,
        now: Long,
        hrOk: Boolean,
        restOk: Boolean,
        sleepOk: Boolean,
    ): RecoverySnapshot {
        val nowI = Instant.ofEpochMilli(now)

        // Sleep: everything from 6 pm yesterday to 2 pm today, overlaps from several apps merged.
        var sleepMin = 0
        if (sleepOk) {
            val from = today.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
            val to = minOf(today.atTime(14, 0).atZone(zone).toInstant(), nowI)
            val spans = client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(from, to)))
                .records.map { maxOf(it.startTime, from).toEpochMilli() to minOf(it.endTime, to).toEpochMilli() }
                .filter { it.second > it.first }
            sleepMin = (mergedMillis(spans) / 60_000).toInt()
        }

        // Resting heart rate: the watch app's own reading if there is one, else the overnight low.
        var resting = 0
        var base = 0
        var estimated = false
        if (restOk) {
            val readings = client.readRecords(
                ReadRecordsRequest(
                    RestingHeartRateRecord::class,
                    TimeRangeFilter.between(today.minusDays(15).atStartOfDay(zone).toInstant(), nowI),
                )
            ).records
            val byDay = readings.groupBy { it.time.atZone(zone).toLocalDate() }
                .mapValues { (_, rs) -> rs.maxBy { it.time }.beatsPerMinute.toInt() }
            resting = byDay[today] ?: 0
            base = typical(byDay.filterKeys { it.isBefore(today) }.values.toList())
        }
        if (resting == 0 && hrOk) {
            val lows = (0..14).mapNotNull { back ->
                val day = today.minusDays(back.toLong())
                val from = day.atTime(LocalTime.of(0, 30)).atZone(zone).toInstant()
                val to = day.atTime(LocalTime.of(6, 30)).atZone(zone).toInstant()
                if (!from.isBefore(nowI)) return@mapNotNull null
                val low = runCatching {
                    client.aggregate(AggregateRequest(setOf(HeartRateRecord.BPM_MIN), TimeRangeFilter.between(from, minOf(to, nowI))))[HeartRateRecord.BPM_MIN]
                }.getOrNull()?.toInt() ?: return@mapNotNull null
                day to low
            }.toMap()
            if (lows[today] != null) {
                resting = lows.getValue(today)
                base = typical(lows.filterKeys { it.isBefore(today) }.values.toList())
                estimated = true
            }
        }
        return RecoverySnapshot(today.toString(), sleepMin, resting, base, estimated, now)
    }

    /** Median of at least four days, else 0 (not enough history to call anything raised). */
    fun typical(values: List<Int>): Int {
        val v = values.filter { it > 0 }.sorted()
        if (v.size < 4) return 0
        return if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2
    }

    /** Total time covered by possibly overlapping spans. */
    fun mergedMillis(spans: List<Pair<Long, Long>>): Long {
        var total = 0L
        var curStart = Long.MIN_VALUE
        var curEnd = Long.MIN_VALUE
        spans.sortedBy { it.first }.forEach { (a, b) ->
            if (a > curEnd) {
                if (curEnd > curStart) total += curEnd - curStart
                curStart = a
                curEnd = b
            } else if (b > curEnd) curEnd = b
        }
        if (curEnd > curStart) total += curEnd - curStart
        return total
    }
}
