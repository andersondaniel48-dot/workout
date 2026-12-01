package dev.anderson.switchback.ui

import android.content.Context
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.anderson.switchback.plan.Dose
import dev.anderson.switchback.plan.Variant

/**
 * Rendered demo clips live in assets/demos (built by the Remotion project in /demos).
 * Each rep clip is exactly one rep long at that exercise's tempo.
 */
object Demos {
    /** Tests turn this off; Robolectric can't decode video. */
    @Volatile
    var enabled = true

    @Volatile
    private var available: Set<String>? = null

    fun clipId(v: Variant): String =
        v.art.replace('_', '-') + if (v.dose == Dose.HOLD) "-hold" else "-t${v.tempo}"

    fun has(ctx: Context, v: Variant): Boolean {
        if (!enabled) return false
        val set = available ?: runCatching { ctx.assets.list("demos")?.toSet() ?: emptySet() }
            .getOrDefault(emptySet()).also { available = it }
        return "${clipId(v)}.mp4" in set
    }
}

/**
 * Looping exercise demo. Pass [repKey] to restart the clip at the start of
 * each rep so the figure moves in step with the count. Falls back to the
 * drawn animation if a clip is missing.
 */
@OptIn(UnstableApi::class)
@Composable
fun DemoVideo(
    variant: Variant,
    modifier: Modifier = Modifier,
    repKey: Any? = null,
    paused: Boolean = false,
    /** Playback speed, so a clip rendered at one tempo matches the real pace of the set. */
    speed: Float = 1f,
) {
    val ctx = LocalContext.current
    if (!Demos.has(ctx, variant)) {
        Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(Sb.Night)) {
            MoveArt(variant, Modifier.matchParentSize(), night = true)
        }
        return
    }
    val clip = Demos.clipId(variant)
    val player = remember(clip) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri("asset:///demos/$clip.mp4"))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, repKey) {
        if (repKey != null) {
            player.seekTo(0)
        }
    }

    // Stop decoding when the app isn't on screen, and honour the workout's pause.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(player, paused, resumed) { player.playWhenReady = !paused && resumed }
    LaunchedEffect(player, speed) { player.setPlaybackSpeed(speed.coerceIn(0.25f, 4f)) }

    AndroidView(
        // Attach the surface once. Re-attaching on every recomposition (the player
        // recomposes 20 times a second) makes the video flicker.
        factory = { c -> TextureView(c).also { player.setVideoTextureView(it) } },
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(24.dp))
            .background(Sb.Night)
            .semantics { contentDescription = "Video showing how to do a ${variant.name.lowercase()}" },
    )
}
