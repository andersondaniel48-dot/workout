package dev.anderson.switchback.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import dev.anderson.switchback.R

enum class Cue { TICK, DRIVE, COUNT, GO, DONE, FINISH }

/** Soft audio cues for a session. Short, mixed under whatever else is playing. */
class Cues(ctx: Context) {
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val ids: Map<Cue, Int> = mapOf(
        Cue.TICK to pool.load(ctx, R.raw.cue_tick, 1),
        Cue.DRIVE to pool.load(ctx, R.raw.cue_drive, 1),
        Cue.COUNT to pool.load(ctx, R.raw.cue_count, 1),
        Cue.GO to pool.load(ctx, R.raw.cue_go, 1),
        Cue.DONE to pool.load(ctx, R.raw.cue_done, 1),
        Cue.FINISH to pool.load(ctx, R.raw.cue_finish, 1),
    )

    fun play(cue: Cue) {
        val id = ids[cue] ?: return
        val volume = when (cue) {
            Cue.DRIVE -> 0.55f
            Cue.TICK -> 0.8f
            else -> 0.9f
        }
        runCatching { pool.play(id, volume, volume, 1, 0, 1f) }
    }

    fun release() = pool.release()
}
