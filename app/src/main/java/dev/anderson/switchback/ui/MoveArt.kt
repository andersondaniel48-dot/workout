package dev.anderson.switchback.ui

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.anderson.switchback.data.AppJson
import dev.anderson.switchback.plan.Dose
import dev.anderson.switchback.plan.Variant
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Serializable
data class ArtFrame(
    val t: Float,
    val hip: List<Float>,
    val torso: Float,
    val head: Float? = null,
    val aN: List<Float>,
    val aF: List<Float>,
    val lN: List<Float>,
    val lF: List<Float>,
)

@Serializable
data class ArtProp(
    val type: String,
    val x0: Float = 0f,
    val x1: Float = 0f,
    val y: Float = 0f,
    val x: Float = 0f,
    val w: Float = 0f,
    val back: String? = null,
)

@Serializable
data class ArtMove(
    /** "down": the controlled phase comes first (push-ups, squats). "up": the lift comes first (curls, pull-ups). */
    val order: String = "down",
    /** Two reps per cycle, one per side. */
    val alt: Boolean = false,
    /** Point in the cycle where the movement turns around. */
    val turn: Float = 0.5f,
    /** Front-on view: both sides drawn at full strength. */
    val front: Boolean = false,
    val focus: List<String> = emptyList(),
    val props: List<ArtProp> = emptyList(),
    val db: List<String> = emptyList(),
    val frames: List<ArtFrame>,
)

@Serializable
private data class ArtFile(val moves: Map<String, ArtMove>)

/** Jointed figure, side view, facing right, floor at y = 0 (y grows downward). */
object Art {
    private const val TORSO = 0.30f
    private const val SHOULDER_AT = 0.27f
    private const val NECK = 0.075f
    const val HEAD = 0.058f
    private const val UPPER_ARM = 0.155f
    private const val FOREARM = 0.15f
    private const val THIGH = 0.24f
    private const val SHIN = 0.23f
    private const val FOOT = 0.075f

    @Volatile
    private var cache: Map<String, ArtMove>? = null

    fun moves(ctx: Context): Map<String, ArtMove> = cache ?: synchronized(this) {
        cache ?: runCatching {
            ctx.assets.open("moves.json").bufferedReader().use { AppJson.decodeFromString(ArtFile.serializer(), it.readText()).moves }
        }.getOrDefault(emptyMap()).also { cache = it }
    }

    class Joints(val p: Map<String, Offset>) {
        operator fun get(k: String): Offset = p.getValue(k)
    }

    private fun dir(deg: Float): Offset {
        val r = deg * PI.toFloat() / 180f
        return Offset(cos(r), sin(r))
    }

    fun fk(f: ArtFrame): Joints {
        val hip = Offset(f.hip[0], f.hip[1])
        val sh = hip + dir(f.torso) * SHOULDER_AT
        val neck = hip + dir(f.torso) * TORSO
        val head = neck + dir(f.head ?: f.torso) * NECK
        val m = mutableMapOf("hip" to hip, "sh" to sh, "neck" to neck, "head" to head)
        for ((side, arm, leg) in listOf(Triple("N", f.aN, f.lN), Triple("F", f.aF, f.lF))) {
            val e = sh + dir(arm[0]) * UPPER_ARM
            val h = e + dir(arm[1]) * FOREARM
            val k = hip + dir(leg[0]) * THIGH
            val an = k + dir(leg[1]) * SHIN
            val to = an + dir(leg[2]) * FOOT
            m["e$side"] = e; m["h$side"] = h; m["k$side"] = k; m["an$side"] = an; m["to$side"] = to
        }
        return Joints(m)
    }

    private fun lerpAngle(a: Float, b: Float, t: Float): Float {
        val d = ((b - a + 540f) % 360f) - 180f
        return a + d * t
    }

    private fun smooth(t: Float) = t * t * (3 - 2 * t)

    fun at(move: ArtMove, t: Float): ArtFrame {
        val fr = move.frames
        if (fr.size == 1) return fr[0]
        val tt = t.coerceIn(0f, 1f)
        for (i in 0 until fr.size - 1) {
            val a = fr[i]
            val b = fr[i + 1]
            if (tt >= a.t && tt <= b.t) {
                val u = if (b.t == a.t) 0f else smooth((tt - a.t) / (b.t - a.t))
                fun l(x: List<Float>, y: List<Float>) = x.indices.map { lerpAngle(x[it], y[it], u) }
                return ArtFrame(
                    t = tt,
                    hip = listOf(a.hip[0] + (b.hip[0] - a.hip[0]) * u, a.hip[1] + (b.hip[1] - a.hip[1]) * u),
                    torso = lerpAngle(a.torso, b.torso, u),
                    head = lerpAngle(a.head ?: a.torso, b.head ?: b.torso, u),
                    aN = l(a.aN, b.aN), aF = l(a.aF, b.aF), lN = l(a.lN, b.lN), lF = l(a.lF, b.lF),
                )
            }
        }
        return fr.last()
    }

    data class Bounds(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float)

    fun bounds(move: ArtMove): Bounds {
        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = 0f
        fun take(o: Offset) {
            x0 = min(x0, o.x); x1 = max(x1, o.x); y0 = min(y0, o.y); y1 = max(y1, o.y)
        }
        move.frames.forEach { f -> fk(f).p.values.forEach(::take) }
        move.props.forEach { p ->
            when (p.type) {
                "bar" -> { take(Offset(p.x0, p.y)); take(Offset(p.x1, p.y)) }
                "chair" -> { take(Offset(p.x, p.y - if (p.back != null) 0.28f else 0f)); take(Offset(p.x + p.w, 0f)) }
                "wall" -> { take(Offset(p.x, -0.9f)); take(Offset(p.x, 0f)) }
            }
        }
        val pad = HEAD + 0.06f
        return Bounds(x0 - pad, y0 - pad, x1 + pad, y1 + 0.05f)
    }

    /**
     * Maps progress through one rep to animation time, so the figure moves with
     * the pacing bar: one second of drive, the rest controlled.
     */
    fun repTime(move: ArtMove, within: Float, tempo: Int): Float {
        val drive = (1f / tempo).coerceIn(0.2f, 0.5f)
        val firstLen = if (move.order == "up") drive else 1f - drive
        return if (within < firstLen) {
            within / firstLen * move.turn
        } else {
            move.turn + (within - firstLen) / (1f - firstLen) * (1f - move.turn)
        }
    }

    fun driveFirst(move: ArtMove) = move.order == "up"
}

/**
 * Exercise demonstration in the app's survey-map style: ink figure, beacon
 * orange on the muscles doing the work, glacier-blue floor contours and props,
 * and a faint ghost of the far end of the movement.
 *
 * @param time when non-null, drives the pose directly (0..1 through one rep);
 *             otherwise the demo loops on its own at the exercise's tempo.
 */
@Composable
fun MoveArt(
    variant: Variant,
    modifier: Modifier = Modifier,
    night: Boolean = false,
    time: Float? = null,
) {
    val ctx = LocalContext.current
    val move = remember(variant.art) { Art.moves(ctx)[variant.art] } ?: return
    val bounds = remember(variant.art) { Art.bounds(move) }
    val still = reducedMotion()
    val period = if (variant.dose == Dose.HOLD) 3000 else (variant.tempo * 1000).coerceAtLeast(2400)
    val loop = if (time == null && !still && move.frames.size > 1) {
        val transition = rememberInfiniteTransition(label = "move")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Restart),
            label = "cycle",
        ).value
    } else {
        0f
    }
    val t = time ?: if (still) move.turn else loop
    val ghost = remember(variant.art) { if (move.frames.size > 1) Art.fk(Art.at(move, move.turn)) else null }

    val ink = if (night) Sb.Snow else Sb.Ink
    val paper = if (night) Sb.Night else Sb.Snow
    Canvas(modifier.semantics { contentDescription = "Animation showing how to do a ${variant.name.lowercase()}" }) {
        val w = bounds.maxX - bounds.minX
        val h = bounds.maxY - bounds.minY
        val s = min(size.width / w, size.height / h)
        val ox = (size.width - w * s) / 2f - bounds.minX * s
        val oy = (size.height - h * s) / 2f - bounds.minY * s
        fun P(o: Offset) = Offset(o.x * s + ox, o.y * s + oy)

        // Floor, drawn as contour lines.
        val floorY = P(Offset(0f, 0f)).y
        for (i in 0..2) {
            val y = floorY + i * 5f * density
            drawLine(
                Sb.Glacier.copy(alpha = if (i == 0) 0.9f else 0.35f / i),
                Offset(size.width * (0.04f + 0.08f * i), y),
                Offset(size.width * (0.96f - 0.08f * i), y),
                strokeWidth = if (i == 0) 1.6f * density else 1f * density,
            )
        }

        val propColor = Sb.Glacier
        move.props.forEach { p ->
            when (p.type) {
                "bar" -> drawLine(propColor, P(Offset(p.x0, p.y)), P(Offset(p.x1, p.y)), 0.022f * s, StrokeCap.Round)
                "wall" -> {
                    drawLine(propColor, P(Offset(p.x, -1.0f)), P(Offset(p.x, 0f)), 0.018f * s)
                    var y = -0.95f
                    while (y < 0f) {
                        drawLine(propColor.copy(alpha = 0.4f), P(Offset(p.x, y)), P(Offset(p.x - 0.04f, y + 0.04f)), 1f * density)
                        y += 0.07f
                    }
                }
                "chair" -> {
                    val sw = 0.02f * s
                    drawLine(propColor, P(Offset(p.x, p.y)), P(Offset(p.x + p.w, p.y)), sw * 1.2f, StrokeCap.Round)
                    drawLine(propColor, P(Offset(p.x + 0.02f, p.y)), P(Offset(p.x + 0.02f, 0f)), sw * 0.8f)
                    drawLine(propColor, P(Offset(p.x + p.w - 0.02f, p.y)), P(Offset(p.x + p.w - 0.02f, 0f)), sw * 0.8f)
                    when (p.back) {
                        "left" -> drawLine(propColor, P(Offset(p.x + 0.01f, p.y)), P(Offset(p.x + 0.01f, p.y - 0.28f)), sw * 0.8f, StrokeCap.Round)
                        "right" -> drawLine(propColor, P(Offset(p.x + p.w - 0.01f, p.y)), P(Offset(p.x + p.w - 0.01f, p.y - 0.28f)), sw * 0.8f, StrokeCap.Round)
                    }
                }
            }
        }

        // Ghost of the far end of the movement.
        ghost?.let { g -> figure(g, move, ::P, s, Sb.Glacier.copy(alpha = 0.22f), Sb.Glacier.copy(alpha = 0.22f), paper, outline = true) }

        val j = Art.fk(Art.at(move, t))
        figure(j, move, ::P, s, ink, Sb.Beacon, paper, outline = false)
    }
}

private fun DrawScope.figure(
    j: Art.Joints,
    move: ArtMove,
    P: (Offset) -> Offset,
    s: Float,
    ink: Color,
    accent: Color,
    paper: Color,
    outline: Boolean,
) {
    val focus = move.focus.toSet()
    fun seg(a: String, b: String, color: Color, width: Float) =
        drawLine(color, P(j[a]), P(j[b]), width * s, StrokeCap.Round)

    fun side(sd: String, far: Boolean) {
        val fade = far && !move.front && !outline
        val arm = (if ("a$sd" in focus) accent else ink).let { if (fade) it.copy(alpha = it.alpha * 0.32f) else it }
        val leg = (if ("l$sd" in focus) accent else ink).let { if (fade) it.copy(alpha = it.alpha * 0.32f) else it }
        val k = if (outline) 0.6f else 1f
        seg("hip", "k$sd", leg, 0.052f * k)
        seg("k$sd", "an$sd", leg, 0.046f * k)
        seg("an$sd", "to$sd", leg, 0.034f * k)
        seg("sh", "e$sd", arm, 0.042f * k)
        seg("e$sd", "h$sd", arm, 0.038f * k)
        if (!outline && sd in move.db) {
            val c = P(j["h$sd"])
            drawCircle(Sb.Glacier, radius = 0.042f * s, center = c)
            drawCircle(ink, radius = 0.042f * s, center = c, style = Stroke(0.012f * s))
            drawCircle(paper, radius = 0.012f * s, center = c)
        }
    }

    side("F", far = true)
    val torso = if ("torso" in focus) accent else ink
    seg("hip", "neck", torso, if (outline) 0.04f else 0.07f)
    drawCircle(if (outline) ink else (if (ink == accent) accent else ink), radius = Art.HEAD * s, center = P(j["head"]))
    side("N", far = false)
}
